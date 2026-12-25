package com.lean.board.gomoku;

import com.lean.board.Concurrency;

import java.util.ArrayList;
import java.util.List;

/**
 * 五子棋逻辑、三级本地 AI 与存档序列化。
 * 三个难度均为确定性算法：迭代加深 Alpha-Beta + 置换表 + 自适应用时。
 *  EASY   软预算 0.5 秒（宽度 8，最深 8 层；自适应最多放宽到 1 秒）
 *  NORMAL 软预算 1.2 秒（宽度 12，最深 12 层；自适应最多放宽到 2.4 秒）
 *  HARD   无固定时限：软预算 1.5 秒起步，关键手按自适应规则继续深算，安全阀 15 秒
 * 各难度都会“看清了就提前落子、摇摆的关键手多想一会儿”。
 * 纯内存计算，不联网。
 */
public class GomokuGame {
    public static final int N = 15;
    public static final int EMPTY = 0, BLACK = 1, WHITE = 2;

    /** 难度：0 简单，1 正常，2 困难 */
    public static final int EASY = 0, NORMAL = 1, HARD = 2;

    private static final int FIVE_SCORE = 1_000_000;
    private static final int MATE = 10_000_000;
    private static final int INF = MATE * 2;

    public int[][] board = new int[N][N];
    public int current = BLACK;
    public boolean over = false;
    public int winner = EMPTY;
    /** 1 = 双人同屏，2 = 人机对战 */
    public int mode = 0;
    public int difficulty = NORMAL;
    /** 专业模式（连珠规则）：黑方禁手（三三、四四、长连），黑方必须恰好五连才算胜 */
    public boolean renju = false;
    /** 人机模式下玩家执子（BLACK/WHITE），AI 执另一色 */
    public int humanSide = BLACK;
    public List<int[]> history = new ArrayList<>();
    /** 与 history 平行：每手的搜索信息 {耗时ms, 深度, 节点, 评分}；人工着法深度记 -1。 */
    public List<int[]> moveInfo = new ArrayList<>();
    public List<int[]> winLine = new ArrayList<>();

    private static final int[][] DIRS = {{0, 1}, {1, 0}, {1, 1}, {1, -1}};

    // ---- 搜索参数（包内可见，便于测试覆盖）----
    int easyMaxDepth = 8;
    int easyWidth = 8;
    long easyBudgetMs = 500;

    int normalMaxDepth = 12;
    int normalWidth = 12;
    long normalBudgetMs = 1200;

    int hardMaxDepth = 30;
    int hardWidth = 16;
    long hardBudgetMs = 1500;

    // ---- 自适应用时（v1.2.2）----
    /** 简单/正常：软预算到点后最多放宽到 预算 × adaptiveMul。 */
    static int adaptiveMul = 2;
    /** 困难：最多放宽到 预算 × hardExpandMul（1500ms × 10 = 15 秒安全阀）。 */
    static int hardExpandMul = 10;
    /** 允许“提前收手”的最小层数：8 层以前不早停（6 层就停会明显变弱）。 */
    static int adaptiveMinDepth = 8;
    /** 相邻两层评分差 ≤ 此值且最佳点相同，才算“看清了”。 */
    static int adaptiveEps = 300;
    /** 开局限定：双方总手数少于这个数时（开局定式阶段，各点价值相近）不启用“关键手加时”，
     *  避免前几步没东西可想却磨好几秒；调子慢下来、局面有形状后再自适应加时。 */
    static int adaptiveOpeningMoves = 10;
    /** true = 开启自适应用时（测试可关）。 */
    boolean adaptiveBudget = true;
    /** 软/硬截止的绝对时刻（并行路径自适应用）。 */
    private long softDeadlineMs, hardDeadlineMs;

    /** 搜索节点计数与限时状态 */
    private int nodeCount;
    private long deadline;
    private boolean aborted;
    private int reachedDepth;
    /** 最近一次搜索对根局面的评分（AI 视角，正=有利，±MATE 附近表示已算到必胜/必败）。 */
    private int lastScore;

    /** 根节点并行搜索的线程数：0 = 按 CPU 核数自动（8 核手机用满 8 线程，封顶 8）。 */
    static int searchThreads = 0;

    private static int autoWorkers() {
        int c = Runtime.getRuntime().availableProcessors();
        if (c <= 1) return 1;
        return Math.min(8, c); // 8 核 → 主线程 + 7 个 worker，共 8 线程
    }

    private int workerCount() {
        return searchThreads > 0 ? searchThreads : autoWorkers();
    }

    /** 常驻线程池（守护线程），避免每步都新建线程。 */
    private static final java.util.concurrent.ExecutorService SEARCH_POOL =
            java.util.concurrent.Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "gomoku-search");
                t.setDaemon(true);
                return t;
            });

    /** 单个并行 worker 在其根着法子集上的最好结果。 */
    private static final class RootResult {
        final int[] move;
        final int score;
        final long key;
        RootResult(int[] move, int score, long key) { this.move = move; this.score = score; this.key = key; }
    }

    private RootResult rootRes;

    /** 并行搜索时各 worker 共享的“目前已知最高分”（只增不减，用来提前剪掉明显更差的候选）。 */
    private java.util.concurrent.atomic.AtomicInteger sharedAlpha;

    /** 每个空位半径 2 内的棋子数，供搜索节点快速生成候选 */
    private final int[][] hint = new int[N][N];
    /** 半径 1（切比雪夫距离 1）内有子的格子计数，供 candidates(1) 快速判空用。 */
    private final int[][] hint1 = new int[N][N];

    // ---- 增量评估：每落一子只更新经过它的 ≤20 个窗口，叶节点评估降到 O(1) ----
    private final byte[] winW = new byte[WINDOW_R.length];
    private final byte[] winB = new byte[WINDOW_R.length];
    private final int[] winVal = new int[WINDOW_R.length];
    private int whiteSum, blackSum;
    /** 调试开关：置 true 时每次叶节点评估都与全盘重算比对，测试用。 */
    static boolean EVAL_DEBUG = false;

    // ---- Zobrist 哈希 + 置换表（多个实例共享，靠 64 位键区分局面）----
    private static final long[][] ZOBRIST = new long[N * N][3];
    private static final long TURN_SALT, AI_BLACK_SALT, RENJU_SALT;

    static {
        java.util.Random rnd = new java.util.Random(0x5EED2024L);
        for (int i = 0; i < N * N; i++) {
            ZOBRIST[i][BLACK] = rnd.nextLong();
            ZOBRIST[i][WHITE] = rnd.nextLong();
        }
        TURN_SALT = rnd.nextLong();
        AI_BLACK_SALT = rnd.nextLong();
        RENJU_SALT = rnd.nextLong();
    }

    private static final int TT_SIZE = 1 << 17;
    private static final int TT_MASK = TT_SIZE - 1;
    private static final long[] TT_KEY = new long[TT_SIZE];
    private static final int[] TT_DEPTH = new int[TT_SIZE];
    private static final int[] TT_VAL = new int[TT_SIZE];
    private static final int[] TT_MOVE = new int[TT_SIZE];
    private static final byte[] TT_FLAG = new byte[TT_SIZE]; // 1 精确 2 下界 3 上界
    private static final byte TT_EXACT = 1, TT_LOWER = 2, TT_UPPER = 3;

    private long zHash;

    /** 清空置换表（测试/基准用）。 */
    static void clearSearchCache() {
        java.util.Arrays.fill(TT_KEY, 0L);
        java.util.Arrays.fill(TT_FLAG, (byte) 0);
        java.util.Arrays.fill(TT_DEPTH, 0);
    }

    private void rebuildZHash() {
        long h = 0;
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++) {
                int v = board[r][c];
                if (v != EMPTY) h ^= ZOBRIST[r * N + c][v];
            }
        zHash = h;
    }

    public void reset() {
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++) board[r][c] = EMPTY;
        history.clear();
        moveInfo.clear();
        winLine.clear();
        current = BLACK;
        over = false;
        winner = EMPTY;
    }

    public boolean play(int r, int c) {
        if (over || !inBoard(r, c) || board[r][c] != EMPTY) return false;
        if (renju && current == BLACK && isForbidden(r, c)) return false; // 专业模式：黑方禁手点不能下
        board[r][c] = current;
        history.add(new int[]{r, c, current});
        moveInfo.add(new int[]{0, -1, 0, 0});
        if (checkWin(r, c, current)) {
            over = true;
            winner = current;
            return true;
        }
        if (history.size() == N * N) {
            over = true;
            winner = EMPTY;
            return true;
        }
        current = current == BLACK ? WHITE : BLACK;
        return true;
    }

    /** 记录最近一手（AI）的搜索开销，供棋谱导出。 */
    public void markLastMove(int ms, int depth, int nodes, int score) {
        if (moveInfo.isEmpty()) return;
        moveInfo.set(moveInfo.size() - 1, new int[]{ms, depth, nodes, score});
    }

    public boolean inBoard(int r, int c) {
        return r >= 0 && r < N && c >= 0 && c < N;
    }

    boolean checkWinPub(int r, int c, int color) {
        return checkWin(r, c, color);
    }

    private boolean checkWin(int r, int c, int color) {
        for (int[] d : DIRS) {
            List<int[]> line = new ArrayList<>();
            line.add(new int[]{r, c});
            int dr = d[0], dc = d[1];
            int fr = r + dr, fc = c + dc;
            while (inBoard(fr, fc) && board[fr][fc] == color) {
                line.add(new int[]{fr, fc});
                fr += dr;
                fc += dc;
            }
            int br = r - dr, bc = c - dc;
            while (inBoard(br, bc) && board[br][bc] == color) {
                line.add(new int[]{br, bc});
                br -= dr;
                bc -= dc;
            }
            if (line.size() >= 5) {
                if (renju && color == BLACK && line.size() > 5) continue; // 长连不算黑方胜
                winLine = line;
                return true;
            }
        }
        return false;
    }

    public boolean undo() {
        if (history.isEmpty()) return false;
        int steps;
        if (mode == 2) {
            if (over) steps = history.size() >= 2 ? 2 : 1;
            else if (current == humanSide) steps = history.size() >= 2 ? 2 : 0;
            else steps = 1; // AI 思考中：只撤玩家自己这一着
        } else steps = 1;
        if (steps == 0) return false;
        for (int i = 0; i < steps && !history.isEmpty(); i++) {
            int[] m = history.remove(history.size() - 1);
            if (!moveInfo.isEmpty()) moveInfo.remove(moveInfo.size() - 1);
            board[m[0]][m[1]] = EMPTY;
        }
        winLine.clear();
        over = false;
        winner = EMPTY;
        if (history.isEmpty()) {
            current = BLACK;
        } else {
            int last = history.get(history.size() - 1)[2];
            current = last == BLACK ? WHITE : BLACK;
        }
        return true;
    }

    // ==================== AI ====================

    /** 人机模式下 AI 默认执白，返回落点；无落点时返回 null。 */
    public int[] aiMove() {
        return aiMove(humanSide == BLACK ? WHITE : BLACK);
    }

    /** 指定执子颜色（BLACK/WHITE）的 AI 落点；双 AI 自对弈与测试用。 */
    public int[] aiMove(int color) {
        if (over) return null;
        if (history.isEmpty()) return new int[]{7, 7};
        rebuildHint(); // 让 hint / hint1 / 增量评估与棋盘同步（play() 是直接写盘的）
        int opp = (color == BLACK) ? WHITE : BLACK;

        // 三个难度都具备最基本的“能赢就赢、遇五连必堵”
        int[] win = findWinningMove(color);
        if (win != null) return win;
        int[] block = findWinningMove(opp);
        if (block != null) return block;

        int[] vcf = findVCF(color, 12);
        if (vcf != null) return vcf;
        switch (difficulty) {
            case EASY:
                return searchMove(color, easyMaxDepth, easyWidth, easyBudgetMs);
            case HARD:
                return searchMove(color, hardMaxDepth, hardWidth, hardBudgetMs);
            default:
                return searchMove(color, normalMaxDepth, normalWidth, normalBudgetMs);
        }
    }

    /** 假设 (r,c) 落 color 后，统计形成的“四”和“活三”个数（用于识别双威胁叉点）。 */
    private int[] shapeCounts(int r, int c, int color) {
        board[r][c] = color;
        int fours = 0, threes = 0;
        for (int[] d : DIRS) {
            int count = 1, open = 0;
            int dr = d[0], dc = d[1];
            int fr = r + dr, fc = c + dc;
            while (inBoard(fr, fc) && board[fr][fc] == color) { count++; fr += dr; fc += dc; }
            if (inBoard(fr, fc) && board[fr][fc] == EMPTY) open++;
            int br = r - dr, bc = c - dc;
            while (inBoard(br, bc) && board[br][bc] == color) { count++; br -= dr; bc -= dc; }
            if (inBoard(br, bc) && board[br][bc] == EMPTY) open++;
            if (count >= 4 && open >= 1) fours++;
            else if (count == 3 && open == 2) threes++;
        }
        board[r][c] = EMPTY;
        return new int[]{fours, threes};
    }

    /** 对手的“必应点”：落子后成活四/双四/四三/双活三的叉点。 */
    private List<int[]> criticalOppPoints(int opp) {
        List<int[]> out = new ArrayList<>();
        for (int[] p : candidates(2)) {
            int ps = placementScore(p[0], p[1], opp);
            if (ps >= 100_000) { out.add(p); continue; } // 活四点
            if (ps >= 10_000) {
                int[] sc = shapeCounts(p[0], p[1], opp);
                if (sc[0] >= 2 || (sc[0] >= 1 && sc[1] >= 1) || sc[1] >= 2) out.add(p);
            }
        }
        return out;
    }
    // ---------- VCF（连续冲四杀） ----------

    /** 返回 color 通过连续冲四强制成五的首着；没有则 null。depth 为攻击手数上限。 */
    int[] findVCF(int color, int depth) {
        rebuildHint();
        return findVCFNoRebuild(color, depth);
    }

    /** 顶层 VCF 搜索的节点/时间上限：VCF 只用来“捡现成的杀”，不能在没有杀的局面里爆炸（曾出现单手 7.4 秒）。 */
    static int VCF_NODE_CAP = 80000;
    static long VCF_TIME_MS = 250;
    private int vcfLeft;
    private long vcfCapAt;

    /** 同 findVCF，但假定 hint/增量评估已与棋盘同步（搜索循环里用 putStone/removeStone 维护时可直接调用）。 */
    private int[] findVCFNoRebuild(int color, int depth) {
        List<int[]> seq = new ArrayList<>();
        vcfLeft = VCF_NODE_CAP;
        vcfCapAt = System.currentTimeMillis() + VCF_TIME_MS;
        if (vcfSearch(color, depth, seq)) return seq.get(seq.size() - 1);
        return null;
    }

    private boolean vcfSearch(int color, int depth, List<int[]> seq) {
        if (depth <= 0) return false;
        if (vcfLeft-- <= 0) return false;
        if ((vcfLeft & 1023) == 0 && System.currentTimeMillis() > vcfCapAt) { vcfLeft = 0; return false; }
        int opp = (color == BLACK) ? WHITE : BLACK;
        // 用半径 2 的候选：做四的点不一定与已有棋子相邻（如 B_BBB 的缺口“跳四”点在距离 2）
        List<int[]> cand = candidates(2);
        for (int[] p : cand) {
            int r = p[0], c = p[1];
            if (renju && color == BLACK && isForbidden(r, c)) continue;
            int ps = placementScore(r, c, color);
            if (ps < 10_000) continue; // 只考虑做四/成五
            putStone(r, c, color);
            if (winsWith(r, c, color)) {
                removeStone(r, c);
                seq.add(p);
                return true;
            }
            // 对手必须堵的唯一成五点；若对手有两个成五点则双四直接胜
            int fivePts = 0, br = -1, bc = -1;
            // 对手若自己能直接成五（有冲四/活四点）就会反杀，此时任何 VCF 都是假杀
            boolean counter = false;
            for (int[] q : candidates(1)) {
                if (placementScore(q[0], q[1], color) >= FIVE_SCORE) {
                    fivePts++;
                    br = q[0];
                    bc = q[1];
                }
                if (!counter && placementScore(q[0], q[1], opp) >= FIVE_SCORE) counter = true;
            }
            boolean ok = false;
            if (!counter) {
                if (fivePts >= 2) {
                    ok = true;
                } else if (fivePts == 1) {
                    putStone(br, bc, opp);
                    ok = vcfSearch(color, depth - 1, seq);
                    removeStone(br, bc);
                }
            }
            removeStone(r, c);
            if (ok) {
                seq.add(p);
                return true;
            }
        }
        return false;
    }

    // ---------- 迭代加深 Alpha-Beta 搜索 ----------

    /**
     * 迭代加深搜索：依次尝试深度 2,4,...,maxDepth，
     * 任一深度超时则保留上一深度的最佳结果。
     * 候选排序同时考虑“己方进攻分”和“对手在该点的进攻分”，
     * 保证堵对手的防点一定会进入候选。
     */
    /** 复制一份独立的搜索状态（同一盘面，各自的 hint / 增量评估 / 缓冲数组），供并行 worker 使用。 */
    private GomokuGame forkWorker() {
        GomokuGame w = new GomokuGame();
        w.mode = mode;
        w.difficulty = difficulty;
        w.renju = renju;
        for (int r = 0; r < N; r++) {
            System.arraycopy(board[r], 0, w.board[r], 0, N);
            System.arraycopy(hint[r], 0, w.hint[r], 0, N);
            System.arraycopy(hint1[r], 0, w.hint1[r], 0, N);
        }
        System.arraycopy(winW, 0, w.winW, 0, winW.length);
        System.arraycopy(winB, 0, w.winB, 0, winB.length);
        System.arraycopy(winVal, 0, w.winVal, 0, winVal.length);
        w.whiteSum = whiteSum;
        w.blackSum = blackSum;
        w.zHash = zHash;
        w.deadline = deadline;
        w.nodeCount = 0;
        w.aborted = false;
        w.reachedDepth = 0;
        return w;
    }

    /** 动态任务游标：各 worker 抢同一个根着法下标，谁空谁多干，比静态轮询分配更均衡。 */
    private java.util.concurrent.atomic.AtomicInteger sharedCursor;
    /** 本轮共享的根着法列表（只读）。 */
    private List<int[]> sharedRoot;

    /** 并行 worker 的一轮深度搜索：从共享游标逐个领取根着法来搜，直到领完或超时。 */
    void searchRootDynamic(int color, int depth, int width) {
        int opp = (color == BLACK) ? WHITE : BLACK;
        int alpha = -INF;
        int curScore = -INF;
        long curKey = Long.MIN_VALUE;
        int[] curBest = null;
        List<int[]> root = sharedRoot;
        int n = root.size();
        while (!aborted) {
            int k = sharedCursor.getAndIncrement();
            if (k >= n) break;
            int[] p = root.get(k);
            int r = p[0], c = p[1];
            putStone(r, c, color);
            int v;
            if (winsWith(r, c, color)) {
                v = MATE - 1;
            } else {
                int a = alpha;
                java.util.concurrent.atomic.AtomicInteger sa = sharedAlpha;
                if (sa != null) {
                    int ga = sa.get();
                    if (ga > a) a = ga;
                }
                v = minimax(depth - 1, a, INF, opp, 2, width, color);
                if (sa != null && v > a) Concurrency.raiseMax(sa, v);
            }
            removeStone(r, c);
            if (aborted) break;
            int tie = Math.min(placementScore(r, c, opp) / 1000, 900) + centerBias(r, c);
            long key = (long) v * 1000L + tie;
            if (key > curKey) { curKey = key; curScore = v; curBest = p; }
            if (v > alpha) alpha = v;
            if (v >= MATE - 100) break; // 已找到必赢着法，这个 worker 不用再领活
        }
        rootRes = curBest == null ? null : new RootResult(curBest, curScore, curKey);
    }

    /** 根节点并行：worker 池一次建成、各层迭代复用；每层用共享游标动态分发根着法。 */
    private int[] searchParallel(int color, int maxDepth, int width, List<int[]> root, int[] bestCell, int workers) {
        int w = Math.min(workers, root.size());
        // worker 池：整次搜索只复制一次盘面状态（旧版每层都 fork，白复制几十份）
        GomokuGame[] ws = new GomokuGame[w];
        ws[0] = this;
        for (int i = 1; i < w; i++) ws[i] = forkWorker();
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger cursor = new java.util.concurrent.atomic.AtomicInteger(0);
        long t0 = System.currentTimeMillis();
        int[] prevBest = null;
        int prevScore = 0;
        long prevMs = 0, prevCost = 0;
        long nodesTotal = 0;
        boolean opening = history.size() < adaptiveOpeningMoves;

        for (int depth = 2; depth <= maxDepth; depth += 2) {
            java.util.concurrent.atomic.AtomicInteger sa = new java.util.concurrent.atomic.AtomicInteger(-INF);
            cursor.set(0);
            this.sharedAlpha = sa;
            this.sharedCursor = cursor;
            this.sharedRoot = root;
            this.nodeCount = 0;
            this.aborted = false;
            this.rootRes = null;
            futures.clear();
            final int curDepth = depth;
            for (int i = 1; i < w; i++) {
                final GomokuGame wk = ws[i];
                wk.sharedAlpha = sa;
                wk.sharedCursor = cursor;
                wk.sharedRoot = root;
                wk.deadline = deadline;
                wk.nodeCount = 0;
                wk.aborted = false;
                wk.rootRes = null;
                futures.add(SEARCH_POOL.submit(() -> wk.searchRootDynamic(color, curDepth, width)));
            }
            this.searchRootDynamic(color, depth, width);
            boolean anyAbort = this.aborted;
            for (java.util.concurrent.Future<?> f : futures) {
                try {
                    f.get();
                } catch (Exception e) {
                    anyAbort = true;
                }
            }
            RootResult best = this.rootRes;
            nodesTotal += this.nodeCount;
            for (int i = 1; i < w; i++) {
                nodesTotal += ws[i].nodeCount;
                if (ws[i].aborted) anyAbort = true;
                RootResult rr = ws[i].rootRes;
                if (rr != null && (best == null || rr.key > best.key)) best = rr;
            }
            if (anyAbort || best == null) break; // 丢弃未完成的一轮，保留上一层结果
            bestCell = best.move;
            reachedDepth = depth;
            lastScore = best.score;
            root.remove(best.move);
            root.add(0, best.move);
            if (best.score >= MATE - 100) break;
            if (adaptiveBudget) {
                long nowMs = System.currentTimeMillis() - t0;
                long cost = Math.max(1, nowMs - prevMs);
                boolean sameMove = prevBest != null && best.move != null
                        && best.move[0] == prevBest[0] && best.move[1] == prevBest[1];
                int diff = prevBest == null ? Integer.MAX_VALUE : Math.abs(best.score - prevScore);
                boolean calm = sameMove && diff <= adaptiveEps;
                // 1) 早停：8 层以后，最佳点与上一层相同、分数基本不变 -> 看清了，提前落子
                if (depth >= adaptiveMinDepth && calm) break;
                // 2) 延时：局面还摇摆（换点 / 分数大跳），且下一层按层增速估计装不进软预算
                //    -> 关键手多想：放宽到硬截止（困难模式可到 15 秒安全阀）
                if (depth >= 4 && !calm && !opening) {
                    double ratio = prevCost > 0 ? Math.min(5.0, Math.max(1.5, (double) cost / prevCost)) : 2.5;
                    long est = (long) (cost * ratio);
                    long remainSoft = softDeadlineMs - System.currentTimeMillis();
                    long remainHard = hardDeadlineMs - System.currentTimeMillis();
                    if (est > remainSoft) {
                        if (est <= remainHard && deadline < hardDeadlineMs) deadline = hardDeadlineMs;
                        else break; // 放宽后也来不及算完 -> 不浪费，直接收手
                    }
                }
                prevBest = best.move;
                prevScore = best.score;
                prevMs = nowMs;
                prevCost = cost;
            } else {
                prevBest = best.move;
                prevScore = best.score;
            }
        }
        this.sharedAlpha = null;
        this.sharedCursor = null;
        this.sharedRoot = null;
        this.nodeCount = (int) Math.min(nodesTotal, Integer.MAX_VALUE);
        return bestCell;
    }

    private int[] searchMove(int color, int maxDepth, int width, long budgetMs) {
        rebuildHint();
        rebuildZHash();
        java.util.Arrays.fill(TT_FLAG, (byte) 0); // 每次搜索清空置换表，避免不同宽度的旧结果干扰
        long now0 = System.currentTimeMillis();
        long softDeadline = now0 + budgetMs;
        // 自适应用时：软预算只是“正常节奏”；摇摆的关键手可以放宽——
        // 简单/正常最多 ×adaptiveMul，困难模式最多 ×hardExpandMul（1500ms × 10 = 15 秒安全阀）
        long hardDeadline = adaptiveBudget
                ? now0 + budgetMs * (difficulty == HARD ? hardExpandMul : adaptiveMul)
                : softDeadline;
        softDeadlineMs = softDeadline;
        hardDeadlineMs = hardDeadline;
        deadline = softDeadline;
        // 根节点的 VCF 预过滤要跑很多次 findVCF，必须单独设一条更早的死线，
        // 否则复杂局面下会把整份预算吃光，正式搜索一层都搜不到
        long filterDeadline = now0 + (budgetMs * 2) / 5;
        nodeCount = 0;
        aborted = false;
        reachedDepth = 0;
        lastScore = 0;

        int opp = (color == BLACK) ? WHITE : BLACK;
        List<int[]> root = orderedCandidates(color, width);
        if (root.isEmpty()) return firstEmpty();
        // 对手存在 VCF（连续冲四杀）时：只保留能化解的候选（自己成四/成五反先、或堵住杀棋），
        // 搜索层数看不到 6 手以上的长 VCF，这一步把 horizon 外的必败着直接筛掉
        boolean oppVcfNow = findVCF(opp, 12) != null;
        if (oppVcfNow) {
            List<int[]> safe = new ArrayList<>();
            boolean safeTimeout = false;
            for (int[] p : candidates(2)) {
                if (System.currentTimeMillis() > filterDeadline) { safeTimeout = true; break; }
                if (renju && color == BLACK && isForbidden(p[0], p[1])) continue;
                putStone(p[0], p[1], color);
                boolean ok = winsWith(p[0], p[1], color) || findVCF(opp, 12) == null;
                removeStone(p[0], p[1]);
                if (ok) safe.add(p);
            }
            if (safeTimeout) safe.clear(); // 没筛完就整批作废，退回未筛选的候选，避免误杀好着
            if (!safe.isEmpty()) {
                // 按“己方进攻 + 对手威胁 + 中心”排序，供迭代加深使用
                java.util.Collections.sort(safe, (a, b) -> Integer.compare(
                        placementScore(b[0], b[1], color) * 2 + placementScore(b[0], b[1], opp) * 2 + centerBias(b[0], b[1]),
                        placementScore(a[0], a[1], color) * 2 + placementScore(a[0], a[1], opp) * 2 + centerBias(a[0], a[1])));
                root = safe;
            }
        }
        // 对手存在活四/叉点时，根候选强制并入这些必应点与己方反先点，杜绝“漏防”
        // （已被 VCF 防守筛选接管时不再额外加叉点，避免把已证明会输的着法重新放回来）
        List<int[]> crit = oppVcfNow ? new ArrayList<>() : criticalOppPoints(opp);
        if (!crit.isEmpty()) {
            java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
            List<int[]> focused = new ArrayList<>();
            for (int[] p : crit) { focused.add(p); seen.add(p[0] + "," + p[1]); }
            for (int[] p : root) {
                int ps = placementScore(p[0], p[1], color);
                if (ps >= 10_000 && seen.add(p[0] + "," + p[1])) focused.add(p); // 己方冲四/活四反先
            }
            for (int[] p : root) { if (seen.add(p[0] + "," + p[1])) focused.add(p); }
            root = focused;
        }

        // 落子后若把 VCF（连续冲四必胜）交给对手，这一手等于送死：只要还有活路就直接排除
        // （对手当前已有 VCF 时上面的分支已处理，这里补的是“一手之后才形成”的杀）
        if (!oppVcfNow && root.size() >= 2 && root.size() <= 24) {
            List<int[]> safe = new ArrayList<>();
            boolean timeout = false;
            for (int[] p : root) {
                if (System.currentTimeMillis() > filterDeadline) { timeout = true; break; }
                if (renju && color == BLACK && isForbidden(p[0], p[1])) continue;
                putStone(p[0], p[1], color);
                boolean ok = winsWith(p[0], p[1], color) || findVCFNoRebuild(opp, 12) == null;
                removeStone(p[0], p[1]);
                if (ok) safe.add(p);
            }
            if (!timeout && !safe.isEmpty()) root = safe;
        }

        // 己方“杀棋威胁”优先：若某步能让自己在下一手拥有 VCF 连续冲四杀（且对手在该步之后没有 VCF），
        // 就把根候选收缩到这类先手强手——弥补浅层搜索看不到长 VCF 的短板
        if (!root.isEmpty() && root.size() <= 24) {
            List<int[]> threat = new ArrayList<>();
            boolean timeout = false;
            for (int[] p : root) {
                if (System.currentTimeMillis() > filterDeadline) { timeout = true; break; }
                putStone(p[0], p[1], color);
                boolean ok = winsWith(p[0], p[1], color)
                        || (findVCFNoRebuild(color, 10) != null && findVCFNoRebuild(opp, 10) == null);
                removeStone(p[0], p[1]);
                if (ok) threat.add(p);
            }
            if (!timeout && !threat.isEmpty() && threat.size() < root.size()) root = threat;
        }

        int[] bestCell = root.get(0);

        int workers = workerCount();
        if (workers > 1 && root.size() >= 2) {
            return searchParallel(color, maxDepth, width, root, bestCell, workers);
        }

        int[] prevBest = null;
        int prevScore = 0;
        long prevMs = 0, prevCost = 0;
        boolean opening = history.size() < adaptiveOpeningMoves;
        for (int depth = 2; depth <= maxDepth; depth += 2) {
            int alpha = -INF;
            int curScore = -INF;
            long curKey = Long.MIN_VALUE;
            int[] curBest = null;

            for (int[] p : root) {
                int r = p[0], c = p[1];
                putStone(r, c, color);
                int v;
                if (winsWith(r, c, color)) {
                    v = MATE - 1;
                } else {
                    v = minimax(depth - 1, alpha, INF, opp, 2, width, color);
                }
                removeStone(r, c);
                if (aborted) break;

                // 同分破平：优先堵对手威胁最大（进攻分最高）的点，其次才看靠中心
                int tie = Math.min(placementScore(r, c, opp) / 1000, 900)
                        + centerBias(r, c);
                long key = (long) v * 1000L + tie;

                if (key > curKey) {
                    curKey = key;
                    curScore = v;
                    curBest = p;
                }
                if (v > alpha) alpha = v;
                // 已经找到必赢路线，没必要再评估其它根着法
                if (v >= MATE - 100) break;
            }

            if (aborted) break; // 丢弃未完成的一轮

            if (curBest != null) {
                bestCell = curBest;
                reachedDepth = depth;
                lastScore = curScore;
                root.remove(curBest);
                root.add(0, curBest); // 最佳着法前置，下一轮剪枝更高效
            }
            if (curScore >= MATE - 100) break; // 已有必胜结论
            if (adaptiveBudget) {
                long nowMs = System.currentTimeMillis() - now0;
                long cost = Math.max(1, nowMs - prevMs);
                boolean sameMove = prevBest != null && curBest != null
                        && curBest[0] == prevBest[0] && curBest[1] == prevBest[1];
                int diff = prevBest == null ? Integer.MAX_VALUE : Math.abs(curScore - prevScore);
                boolean calm = sameMove && diff <= adaptiveEps;
                // 1) 早停：8 层以后，最佳点与上一层相同、分数基本不变 -> 看清了，提前落子
                if (depth >= adaptiveMinDepth && calm) break;
                // 2) 延时：局面还摇摆（换点 / 分数大跳），且下一层按层增速估计装不进软预算
                //    -> 关键手多想：放宽到硬截止（困难模式可到 15 秒安全阀）
                if (depth >= 4 && !calm && !opening) {
                    double ratio = prevCost > 0 ? Math.min(5.0, Math.max(1.5, (double) cost / prevCost)) : 2.5;
                    long est = (long) (cost * ratio);
                    long remainSoft = softDeadline - System.currentTimeMillis();
                    long remainHard = hardDeadline - System.currentTimeMillis();
                    if (est > remainSoft) {
                        if (est <= remainHard && deadline < hardDeadline) deadline = hardDeadline;
                        else break; // 放宽后也来不及算完 -> 不浪费，直接收手
                    }
                }
                prevBest = curBest;
                prevScore = curScore;
                prevMs = nowMs;
                prevCost = cost;
            } else {
                prevBest = curBest;
                prevScore = curScore;
            }
        }
        return bestCell;
    }



    /** 最近一次搜索完成的最大深度（测试/调试用）。 */
    public int reachedDepth() {
        return reachedDepth;
    }

    /** 最近一次搜索对根局面的评分（棋谱导出用）。 */
    public int lastScore() {
        return lastScore;
    }

    /** 最近一次搜索走过的节点数（测试/调试用）。 */
    public int lastNodes() {
        return nodeCount;
    }

    /**
     * Alpha-Beta 搜索（零和：aiColor 视角）。
     * turnColor == aiColor 时取最大，否则取最小；返回值越大对 aiColor 越有利。
     */
    private int minimax(int depth, int alpha, int beta,
                        int turnColor, int ply, int width, int aiColor) {
        nodeCount++;
        if ((nodeCount & 255) == 0 && System.currentTimeMillis() > deadline) aborted = true;
        if (aborted) return 0;

        long key = zHash ^ (turnColor == WHITE ? TURN_SALT : 0L)
                ^ (aiColor == BLACK ? AI_BLACK_SALT : 0L)
                ^ (renju ? RENJU_SALT : 0L);
        int idx = (int) (key & TT_MASK);
        int ttMoveCell = -1;
        if (TT_FLAG[idx] != 0 && TT_KEY[idx] == key) {
            ttMoveCell = TT_MOVE[idx];
            if (TT_DEPTH[idx] >= depth) {
                int tv = TT_VAL[idx];
                byte fl = TT_FLAG[idx];
                if (fl == TT_EXACT) return tv;
                if (fl == TT_LOWER) {
                    if (tv > alpha) alpha = tv;
                } else {
                    if (tv < beta) beta = tv;
                }
                if (alpha >= beta) return tv;
            }
        }

        if (depth <= 0) {
            if (EVAL_DEBUG && evaluateBoard(aiColor) != evaluateBoardSlow(aiColor))
                throw new IllegalStateException("eval drift at leaf: ai=" + aiColor + " inc=" + evaluateBoard(aiColor)
                        + " slow=" + evaluateBoardSlow(aiColor) + " wS=" + whiteSum + " bS=" + blackSum + " | " + evalDiag());
            return evaluateBoard(aiColor);
        }

        if (ply >= MAX_PLY) return evaluateBoard(aiColor);
        int cnt = fillOrdered(turnColor, width, ply);
        if (cnt == 0) return evaluateBoard(aiColor);
        int[] mr = bufR[ply], mc = bufC[ply];

        boolean maximizing = (turnColor == aiColor);

        // ---- 强制手剪枝：五连与“成五点”是精确的，不必展开 ----
        // 1) 行棋方自己有直接成五点 → 立即取胜
        if (ownWinCnt[ply] > 0) {
            return maximizing ? MATE - ply : -MATE + ply;
        }
        // 2) 对手有两个成五点（活四/双四）→ 挡不住，下一手必输
        if (oppWinCnt[ply] >= 2) {
            int mate = MATE - (ply + 1);
            return maximizing ? -mate : mate;
        }
        if (oppWinCnt[ply] == 1) {
            // 3) 对手冲四（唯一成五点）→ 只能堵这一点，其他候选全部剪掉
            mr[0] = oppWinR[ply];
            mc[0] = oppWinC[ply];
            cnt = 1;
        } else if (ttMoveCell >= 0) {
            // 置换表里的最佳着法前置，提高剪枝效率
            int tr = ttMoveCell / N, tc = ttMoveCell % N;
            for (int i = 1; i < cnt; i++) {
                if (mr[i] == tr && mc[i] == tc) {
                    int rr = mr[i], cc = mc[i];
                    System.arraycopy(mr, 0, mr, 1, i);
                    System.arraycopy(mc, 0, mc, 1, i);
                    mr[0] = rr;
                    mc[0] = cc;
                    break;
                }
            }
        }

        int alphaOrig = alpha;
        int betaOrig = beta;
        int bestMoveCell = -1;
        int best = maximizing ? -INF : INF;
        int nextTurn = (turnColor == BLACK) ? WHITE : BLACK;

        boolean firstMove = true;
        for (int i = 0; i < cnt; i++) {
            int r = mr[i], c = mc[i];
            int nd = depth - 1;
            putStone(r, c, turnColor);
            int v;
            if (winsWith(r, c, turnColor)) {
                v = maximizing ? MATE - ply : -MATE + ply;
            } else if (firstMove || alpha + 1 >= beta) {
                v = minimax(nd, alpha, beta, nextTurn, ply + 1, width, aiColor);
            } else if (maximizing) {
                // PVS 零窗试探：绝大多数后续着法几步内就被剪掉，不必开全窗口
                v = minimax(nd, alpha, alpha + 1, nextTurn, ply + 1, width, aiColor);
                if (!aborted && v > alpha && v < beta) {
                    v = minimax(nd, alpha, beta, nextTurn, ply + 1, width, aiColor);
                }
            } else {
                v = minimax(nd, beta - 1, beta, nextTurn, ply + 1, width, aiColor);
                if (!aborted && v < beta && v > alpha) {
                    v = minimax(nd, alpha, beta, nextTurn, ply + 1, width, aiColor);
                }
            }
            removeStone(r, c);
            if (aborted) return 0;
            firstMove = false;

            if (maximizing) {
                if (v > best) {
                    best = v;
                    bestMoveCell = r * N + c;
                }
                if (best > alpha) alpha = best;
                if (best >= MATE - 1000) return best; // 已找到最快的必胜路线，不再看其它着法
            } else {
                if (v < best) {
                    best = v;
                    bestMoveCell = r * N + c;
                }
                if (best < beta) beta = best;
                if (best <= -MATE + 1000) return best; // 已确认必败，不再看其它着法
            }
            if (alpha >= beta) break;
        }

        // 写入置换表（胜负分依赖 ply，不进表，避免不同深度复用出偏差）
        if (best > -MATE + 1000 && best < MATE - 1000) {
            byte flag = best <= alphaOrig ? TT_UPPER
                    : (best >= betaOrig ? TT_LOWER : TT_EXACT);
            if (TT_FLAG[idx] == 0 || TT_KEY[idx] != key || TT_DEPTH[idx] <= depth) {
                TT_KEY[idx] = key;
                TT_DEPTH[idx] = depth;
                TT_VAL[idx] = best;
                TT_FLAG[idx] = flag;
                TT_MOVE[idx] = bestMoveCell;
            }
        }
        return best;
    }

    /**
     * 候选空位排序：综合分 = 己方在该点的进攻分 ×2 + 对手在该点的进攻分 + 中心偏置。
     * 第二项保证“堵对手的防点”不会被筛掉。
     * 结果按分数从高到低写入按 ply 预分配好的缓冲，避免在搜索热路径里反复 new。
     */
    private static final int MAX_PLY = 40;
    private static final int MAX_WIDTH = 32;
    private final int[][] bufTopScore = new int[MAX_PLY][MAX_WIDTH];
    private final int[][] bufR = new int[MAX_PLY][MAX_WIDTH];
    private final int[][] bufC = new int[MAX_PLY][MAX_WIDTH];
    /** 该节点上“行棋方能直接成五的点数 / 对手能直接成五的点数”及其中一个点的坐标 */
    private final int[] ownWinCnt = new int[MAX_PLY];
    private final int[] oppWinCnt = new int[MAX_PLY];
    private final int[] ownWinR = new int[MAX_PLY], ownWinC = new int[MAX_PLY];
    private final int[] oppWinR = new int[MAX_PLY], oppWinC = new int[MAX_PLY];

    private int fillOrdered(int color, int width, int ply) {
        if (width > MAX_WIDTH) width = MAX_WIDTH;
        int opp = (color == BLACK) ? WHITE : BLACK;
        int[] topScore = bufTopScore[ply];
        int[] topR = bufR[ply];
        int[] topC = bufC[ply];
        int count = 0;
        int ownWins = 0, oppWins = 0;
        int ownWR = -1, ownWC = -1, oppWR = -1, oppWC = -1;

        for (int r = 0; r < N; r++) {
            int[] boardRow = board[r];
            int[] hintRow = hint[r];
            for (int c = 0; c < N; c++) {
                if (boardRow[c] != EMPTY) continue;
                if (hintRow[c] == 0) continue;

                long pair = placementPair(r, c, color);
                int own = (int) (pair >>> 32);
                int oppScore = (int) pair;
                // 专业模式：黑方禁手点直接跳过（进攻分不足 5000 不可能构成禁手，省去判定）
                if (renju && color == BLACK && own >= 5000 && isForbidden(r, c)) continue;

                if (own >= FIVE_SCORE) {
                    ownWins++;
                    ownWR = r;
                    ownWC = c;
                }
                if (oppScore >= FIVE_SCORE) {
                    oppWins++;
                    oppWR = r;
                    oppWC = c;
                }
                int s = own * 2 + oppScore * 2 + centerBias(r, c);

                if (count < width) {
                    int i = count;
                    while (i > 0 && topScore[i - 1] < s) {
                        topScore[i] = topScore[i - 1];
                        topR[i] = topR[i - 1];
                        topC[i] = topC[i - 1];
                        i--;
                    }
                    topScore[i] = s;
                    topR[i] = r;
                    topC[i] = c;
                    count++;
                } else if (s > topScore[width - 1]) {
                    int i = width - 1;
                    while (i > 0 && topScore[i - 1] < s) {
                        topScore[i] = topScore[i - 1];
                        topR[i] = topR[i - 1];
                        topC[i] = topC[i - 1];
                        i--;
                    }
                    topScore[i] = s;
                    topR[i] = r;
                    topC[i] = c;
                }
            }
        }
        ownWinCnt[ply] = ownWins;
        ownWinR[ply] = ownWR;
        ownWinC[ply] = ownWC;
        oppWinCnt[ply] = oppWins;
        oppWinR[ply] = oppWR;
        oppWinC[ply] = oppWC;
        return count;
    }

    private List<int[]> orderedCandidates(int color, int width) {
        int cnt = fillOrdered(color, width, 0);
        List<int[]> out = new ArrayList<>(cnt);
        for (int i = 0; i < cnt; i++) out.add(new int[]{bufR[0][i], bufC[0][i]});
        return out;
    }

    // ---- 搜索期间的轻量提示数组 ----

    private void rebuildHint() {
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++) { hint[r][c] = 0; hint1[r][c] = 0; }
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++)
                if (board[r][c] != EMPTY) addHint(r, c, 1);
        rebuildEval();
    }

    private void addHint(int r, int c, int delta) {
        int r0 = Math.max(0, r - 2), r1 = Math.min(N - 1, r + 2);
        int c0 = Math.max(0, c - 2), c1 = Math.min(N - 1, c + 2);
        for (int nr = r0; nr <= r1; nr++) {
            int[] h = hint[nr];
            for (int nc = c0; nc <= c1; nc++) h[nc] += delta;
        }
        int a0 = Math.max(0, r - 1), a1 = Math.min(N - 1, r + 1);
        int b0 = Math.max(0, c - 1), b1 = Math.min(N - 1, c + 1);
        for (int nr = a0; nr <= a1; nr++) {
            int[] h1 = hint1[nr];
            for (int nc = b0; nc <= b1; nc++) h1[nc] += delta;
        }
        hint[r][c] -= delta;
        hint1[r][c] -= delta;
    }

    private void putStone(int r, int c, int color) {
        board[r][c] = color;
        zHash ^= ZOBRIST[r * N + c][color];
        addHint(r, c, 1);
        evalUpdate(r * N + c, color, 1);
    }

    private void removeStone(int r, int c) {
        int color = board[r][c];
        zHash ^= ZOBRIST[r * N + c][color];
        board[r][c] = EMPTY;
        addHint(r, c, -1);
        evalUpdate(r * N + c, color, -1);
    }

    /**
     * 窗口式全盘静态评估：沿四个方向，对每个长度为 5 的连续窗口计数，
     * 窗口里只有白子则给白方加分（按子数 1/2/3/4 档），只有黑子则给黑方扣分。
     * 这种写法能自然识别带空隙的棋形（如 XX_XX 断四、X_XXX 等），
     * 返回白方总分 - 黑方总分（AI 执白，越大越有利）。
     */
    private static final int[] WINDOW_SCORE = {0, 1, 10, 100, 1000, 100_000};

    /** 预计算全部 572 个长度 5 的窗口坐标（每窗口 5 个格子），评估时只读不构造。 */
    private static final short[][] WINDOW_R;
    private static final short[][] WINDOW_C;
    private static final short[][] WINDOW_END_R;
    private static final short[][] WINDOW_END_C;

    static {
        int total = 0;
        for (int di = 0; di < 4; di++) {
            int dr = DIRS[di][0], dc = DIRS[di][1];
            for (int sr = 0; sr < N; sr++) {
                for (int sc = 0; sc < N; sc++) {
                    if (inBoardStatic(sr - dr, sc - dc)) continue;
                    int len = 0, r = sr, c = sc;
                    while (inBoardStatic(r, c)) {
                        len++;
                        r += dr;
                        c += dc;
                    }
                    if (len >= 5) total += len - 4;
                }
            }
        }
        WINDOW_R = new short[total][5];
        WINDOW_C = new short[total][5];
        WINDOW_END_R = new short[total][2];
        WINDOW_END_C = new short[total][2];
        int idx = 0;
        for (int di = 0; di < 4; di++) {
            int dr = DIRS[di][0], dc = DIRS[di][1];
            for (int sr = 0; sr < N; sr++) {
                for (int sc = 0; sc < N; sc++) {
                    if (inBoardStatic(sr - dr, sc - dc)) continue;
                    int len = 0, r = sr, c = sc;
                    int[] lr = new int[N], lc = new int[N];
                    while (inBoardStatic(r, c)) {
                        lr[len] = r;
                        lc[len] = c;
                        len++;
                        r += dr;
                        c += dc;
                    }
                    for (int s = 0; s <= len - 5; s++) {
                        for (int k = 0; k < 5; k++) {
                            WINDOW_R[idx][k] = (short) lr[s + k];
                            WINDOW_C[idx][k] = (short) lc[s + k];
                        }
                        WINDOW_END_R[idx][0] = (short) (s - 1 >= 0 ? lr[s - 1] : -1);
                        WINDOW_END_C[idx][0] = (short) (s - 1 >= 0 ? lc[s - 1] : -1);
                        WINDOW_END_R[idx][1] = (short) (s + 5 < len ? lr[s + 5] : -1);
                        WINDOW_END_C[idx][1] = (short) (s + 5 < len ? lc[s + 5] : -1);
                        idx++;
                    }
                }
            }
        }
    }

    /** 包含该格子的窗口索引（落子会改变窗口内子数）。 */
    private static final short[][] CELL_IN = new short[N * N][];
    /** 以该格子为端点的窗口索引（落子只影响活三/活四的 openness，不改子数）。 */
    private static final short[][] CELL_EDGE = new short[N * N][];
    static {
        int[] ci = new int[N * N], ce = new int[N * N];
        for (int i = 0; i < WINDOW_R.length; i++) {
            for (int k = 0; k < 5; k++) ci[WINDOW_R[i][k] * N + WINDOW_C[i][k]]++;
            for (int e = 0; e < 2; e++) {
                int er = WINDOW_END_R[i][e], ec = WINDOW_END_C[i][e];
                if (er >= 0) ce[er * N + ec]++;
            }
        }
        for (int i = 0; i < N * N; i++) {
            CELL_IN[i] = new short[ci[i]];
            CELL_EDGE[i] = new short[ce[i]];
        }
        int[] fi = new int[N * N], fe = new int[N * N];
        for (int i = 0; i < WINDOW_R.length; i++) {
            for (int k = 0; k < 5; k++) {
                int cell = WINDOW_R[i][k] * N + WINDOW_C[i][k];
                CELL_IN[cell][fi[cell]++] = (short) i;
            }
            for (int e = 0; e < 2; e++) {
                int er = WINDOW_END_R[i][e], ec = WINDOW_END_C[i][e];
                if (er >= 0) {
                    int cell = er * N + ec;
                    CELL_EDGE[cell][fe[cell]++] = (short) i;
                }
            }
        }
    }

    private static boolean inBoardStatic(int r, int c) {
        return r >= 0 && r < N && c >= 0 && c < N;
    }

    private int evaluateBoard(int aiColor) {
        int mine = (aiColor == WHITE) ? whiteSum : blackSum;
        int theirs = (aiColor == WHITE) ? blackSum : whiteSum;
        return mine * 11 / 10 - theirs;
    }

    /** 单个窗口在给定两色子数下的分值（含活三/活四 openness 加成）。 */
    private int windowValue(int i, int w, int b) {
        if ((w > 0 && b > 0) || (w == 0 && b == 0)) return 0;
        int cnt = w + b;
        int base = WINDOW_SCORE[cnt];
        if (cnt == 3 || cnt == 4) {
            int e0r = WINDOW_END_R[i][0], e0c = WINDOW_END_C[i][0];
            int e1r = WINDOW_END_R[i][1], e1c = WINDOW_END_C[i][1];
            boolean o0 = e0r >= 0 && board[e0r][e0c] == EMPTY;
            boolean o1 = e1r >= 0 && board[e1r][e1c] == EMPTY;
            if (cnt == 3 && o0 && o1) base += 1500;
            else if (cnt == 4 && (o0 || o1)) base += 8000;
            if (cnt == 4 && o0 && o1) base += 20000;
        }
        return base;
    }

    /** 从棋盘全量重建增量评估状态（搜索开始 / VCF 前调用）。 */
    private void rebuildEval() {
        int ws = 0, bs = 0;
        for (int i = 0; i < WINDOW_R.length; i++) {
            short[] wr = WINDOW_R[i], wc = WINDOW_C[i];
            int w = 0, b = 0;
            for (int k = 0; k < 5; k++) {
                int v = board[wr[k]][wc[k]];
                if (v == WHITE) w++; else if (v == BLACK) b++;
            }
            winW[i] = (byte) w;
            winB[i] = (byte) b;
            int val = windowValue(i, w, b);
            winVal[i] = val;
            if (val != 0) { if (w > 0) ws += val; else bs += val; }
        }
        whiteSum = ws;
        blackSum = bs;
    }

    /** 落子(delta=+1)/提子(delta=-1)后增量更新受影响窗口的计数与总分。 */
    private void evalUpdate(int cell, int color, int delta) {
        // 1) 包含该格子的窗口：子数变了，重算窗口分
        for (short si : CELL_IN[cell]) {
            int i = si;
            int w = winW[i], b = winB[i];
            int old = winVal[i];
            if (old != 0) {
                if (w > 0) whiteSum -= old; else blackSum -= old;
            }
            if (color == WHITE) w += delta; else b += delta;
            winW[i] = (byte) w;
            winB[i] = (byte) b;
            int nv = ((w == 0 && b == 0) || (w > 0 && b > 0)) ? 0 : windowValue(i, w, b);
            winVal[i] = nv;
            if (nv != 0) {
                if (w > 0) whiteSum += nv; else blackSum += nv;
            }
        }
        // 2) 以该格子为端点的窗口：子数没变，只有纯色的活三(3 子)/活四(4 子)才受 openness 影响
        for (short si : CELL_EDGE[cell]) {
            int i = si;
            int w = winW[i], b = winB[i];
            int cnt = w + b;
            if (cnt != 3 && cnt != 4) continue;
            if (w > 0 && b > 0) continue;
            int old = winVal[i];
            int nv = windowValue(i, w, b);
            if (nv != old) {
                winVal[i] = nv;
                if (w > 0) whiteSum += nv - old; else blackSum += nv - old;
            }
        }
    }

    /** 调试：逐窗口比对增量状态与全盘重算，返回第一处不一致的描述。 */
    String evalDiag() {
        int ws = 0, bs = 0;
        for (int i = 0; i < WINDOW_R.length; i++) {
            short[] wr = WINDOW_R[i], wc = WINDOW_C[i];
            int w = 0, b = 0;
            for (int k = 0; k < 5; k++) {
                int v = board[wr[k]][wc[k]];
                if (v == WHITE) w++; else if (v == BLACK) b++;
            }
            int val = windowValue(i, w, b);
            if (w != winW[i] || b != winB[i] || val != winVal[i])
                return "win " + i + " cells=(" + wr[0] + "," + wc[0] + "..) real=(" + w + "," + b + "," + val
                        + ") have=(" + winW[i] + "," + winB[i] + "," + winVal[i] + ")";
            if (val != 0) { if (w > 0) ws += val; else bs += val; }
        }
        return "windows ok, realSum w=" + ws + " b=" + bs + " have w=" + whiteSum + " b=" + blackSum;
    }

    /** 旧的全盘窗口扫描评估（仅测试/校验用）。 */
    int evaluateBoardSlow(int aiColor) {
        int white = 0, black = 0;
        for (int i = 0; i < WINDOW_R.length; i++) {
            short[] wr = WINDOW_R[i], wc = WINDOW_C[i];
            int cnt = 0, col = 0;
            boolean ok = true;
            for (int k = 0; k < 5; k++) {
                int v = board[wr[k]][wc[k]];
                if (v == EMPTY) continue;
                if (col == 0) col = v;
                else if (col != v) {
                    ok = false;
                    break;
                }
                cnt++;
            }
            if (!ok || cnt == 0) continue;
            int base = WINDOW_SCORE[cnt];
            if (cnt == 3 || cnt == 4) {
                int e0r = WINDOW_END_R[i][0], e0c = WINDOW_END_C[i][0];
                int e1r = WINDOW_END_R[i][1], e1c = WINDOW_END_C[i][1];
                boolean o0 = e0r >= 0 && board[e0r][e0c] == EMPTY;
                boolean o1 = e1r >= 0 && board[e1r][e1c] == EMPTY;
                // 活三/活四的两端 openness 加成，让静态评估能看见“下一步成杀”的棋形
                if (cnt == 3 && o0 && o1) base += 1500;
                else if (cnt == 4 && (o0 || o1)) base += 8000;
                if (cnt == 4 && o0 && o1) base += 20000;
            }
            if (col == WHITE) white += base;
            else black += base;
        }
        int mine = (aiColor == WHITE) ? white : black;
        int theirs = (aiColor == WHITE) ? black : white;
        // 进攻倾向：己方棋形加权 10%，均势时更愿意主动做棋而不是一味跟堵
        return mine * 11 / 10 - theirs;
    }

    /** 找到 color 下一步能直接五连的点，没有则 null（专业模式下跳过黑方禁手点）。 */
    private int[] findWinningMove(int color) {
        for (int[] p : candidates(1)) {
            int r = p[0], c = p[1];
            if (renju && color == BLACK && isForbidden(r, c)) continue;
            board[r][c] = color;
            boolean five = winsWith(r, c, color);
            board[r][c] = EMPTY;
            if (five) return p;
        }
        return null;
    }

    /** (r,c) 已落下 color 后，这一手是否构成胜利（专业模式下黑方必须恰好五连）。 */
    private boolean winsWith(int r, int c, int color) {
        int run = maxRun(r, c, color);
        if (run < 5) return false;
        if (renju && color == BLACK) return run == 5;
        return true;
    }

    // ---------- 专业模式（连珠）禁手判定 ----------

    private final int[] localLine = new int[9];

    private int runLen(int r, int c, int color, int di) {
        int dr = DIRS[di][0], dc = DIRS[di][1];
        int count = 1;
        int nr = r + dr, nc = c + dc;
        while (inBoard(nr, nc) && board[nr][nc] == color) {
            count++;
            nr += dr;
            nc += dc;
        }
        nr = r - dr;
        nc = c - dc;
        while (inBoard(nr, nc) && board[nr][nc] == color) {
            count++;
            nr -= dr;
            nc -= dc;
        }
        return count;
    }

    /** 把经过 (r,c) 的第 di 个方向 9 格写入 localLine：0 阻挡/白子，1 空，2 黑子，中心下标 4。 */
    private void buildLocalLine(int r, int c, int di) {
        int dr = DIRS[di][0], dc = DIRS[di][1];
        for (int i = -4; i <= 4; i++) {
            int nr = r + dr * i, nc = c + dc * i;
            int v;
            if (!inBoard(nr, nc)) {
                v = 0;
            } else {
                int cell = board[nr][nc];
                v = (cell == BLACK) ? 2 : (cell == EMPTY ? 1 : 0);
            }
            localLine[i + 4] = v;
        }
    }

    /** localLine 里是否存在包含中心（下标 4）的连续 5 黑子。 */
    private boolean localFiveThroughCenter() {
        for (int st = 0; st <= 4; st++) {
            boolean all = true;
            for (int k = 0; k < 5; k++) {
                if (localLine[st + k] != 2) {
                    all = false;
                    break;
                }
            }
            if (all) return true;
        }
        return false;
    }

    /** localLine 里是否存在包含中心的“活四”：.XXXX. */
    private boolean localOpenFourThroughCenter() {
        for (int st = 0; st <= 4; st++) {
            if (st > 4 || 4 > st + 3) continue;          // 四连窗口必须包含中心
            if (st - 1 < 0 || st + 4 >= 9) continue;
            if (localLine[st - 1] != 1 || localLine[st + 4] != 1) continue;
            boolean all = true;
            for (int k = 0; k < 4; k++) {
                if (localLine[st + k] != 2) {
                    all = false;
                    break;
                }
            }
            if (all) return true;
        }
        return false;
    }

    /** 该方向是否构成一个“四”（再下一子可成五连）。 */
    private boolean localIsFour() {
        for (int j = 0; j < 9; j++) {
            if (localLine[j] != 1) continue;
            localLine[j] = 2;
            boolean ok = localFiveThroughCenter();
            localLine[j] = 1;
            if (ok) return true;
        }
        return false;
    }

    /** 该方向是否构成一个“活三”（再下一子可成活四 .XXXX.）。 */
    private boolean localIsOpenThree() {
        for (int j = 0; j < 9; j++) {
            if (localLine[j] != 1) continue;
            localLine[j] = 2;
            boolean ok = localOpenFourThroughCenter();
            localLine[j] = 1;
            if (ok) return true;
        }
        return false;
    }

    /**
     * 专业模式（连珠）禁手判定：黑方能否在空点 (r,c) 落子。
     * 禁手 = 长连（六连及以上）/ 四四 / 三三（同时形成两个及以上活三，且不成四）。
     * 若该点能直接成恰好五连，五连优先，不算禁手。
     */
    public boolean isForbidden(int r, int c) {
        if (!renju || !inBoard(r, c) || board[r][c] != EMPTY) return false;
        board[r][c] = BLACK;
        boolean five = false, overline = false;
        for (int di = 0; di < 4; di++) {
            int run = runLen(r, c, BLACK, di);
            if (run == 5) five = true;
            else if (run >= 6) overline = true;
        }
        if (five) { // 成五即胜，不算禁手
            board[r][c] = EMPTY;
            return false;
        }
        if (overline) {
            board[r][c] = EMPTY;
            return true;
        }
        int fours = 0, threes = 0;
        for (int di = 0; di < 4; di++) {
            buildLocalLine(r, c, di);
            if (localIsFour()) fours++;
            else if (localIsOpenThree()) threes++;
        }
        board[r][c] = EMPTY;
        if (fours >= 2) return true;              // 四四禁手
        return fours == 0 && threes >= 2;         // 三三禁手（成四时按四处理）
    }

    /** 返回禁手类型描述（无禁手返回 null），供界面提示用。 */
    public String forbiddenReason(int r, int c) {
        if (!isForbidden(r, c)) return null;
        board[r][c] = BLACK;
        boolean overline = false;
        for (int di = 0; di < 4; di++) {
            if (runLen(r, c, BLACK, di) >= 6) overline = true;
        }
        int fours = 0, threes = 0;
        for (int di = 0; di < 4; di++) {
            buildLocalLine(r, c, di);
            if (localIsFour()) fours++;
            else if (localIsOpenThree()) threes++;
        }
        board[r][c] = EMPTY;
        if (overline) return "长连禁手";
        if (fours >= 2) return "四四禁手";
        if (fours == 0 && threes >= 2) return "三三禁手";
        return "禁手";
    }

    /** 候选空位：距离任意棋子 radius 格以内。 */
    List<int[]> candidates(int radius) {
        List<int[]> list = new ArrayList<>();
        for (int r = 0; r < N; r++) {
            for (int c = 0; c < N; c++) {
                if (board[r][c] != EMPTY) continue;
                if (hasStoneNear(r, c, radius)) list.add(new int[]{r, c});
            }
        }
        return list;
    }

    private boolean hasStoneNear(int r, int c, int radius) {
        if (radius == 1) return hint1[r][c] > 0;
        if (radius == 2) return hint[r][c] > 0;
        for (int dr = -radius; dr <= radius; dr++) {
            for (int dc = -radius; dc <= radius; dc++) {
                if (dr == 0 && dc == 0) continue;
                int nr = r + dr, nc = c + dc;
                if (inBoard(nr, nc) && board[nr][nc] != EMPTY) return true;
            }
        }
        return false;
    }

    private int[] firstEmpty() {
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++)
                if (board[r][c] == EMPTY) return new int[]{r, c};
        return null;
    }

    /** 临时在 (r,c) 放 color，评估该点四个方向的棋形总分，然后还原。 */
    int placementScore(int r, int c, int color) {
        return (int) (placementPair(r, c, color) >>> 32);
    }

    /**
     * 9 格直线棋形查表：下标 = ownMask（9 位己方） | (emptyMask << 9)，中心格（bit 4）恒为己方。
     * 覆盖连续棋形，也覆盖“跳四/跳三”（如 B_BBB、_X_XX_）这类带缺口的棋形。
     */
    private static final int[] PATTERN = new int[1 << 18];

    private static boolean hasFive(int mask) {
        for (int st = 0; st <= 4; st++) {
            if (((mask >> st) & 31) == 31) return true;
        }
        return false;
    }

    private static int classifyLine(int own, int em) {
        if (hasFive(own)) return FIVE_SCORE;
        // 成五点个数：再补一子即可成五的空点数
        int fivePts = 0;
        for (int bits = em; bits != 0; bits &= bits - 1) {
            int j = bits & -bits;
            if (hasFive(own | j)) fivePts++;
        }
        if (fivePts >= 2) return 100_000; // 活四 / 双四点
        if (fivePts == 1) return 10_000;  // 冲四（含跳四）
        // 活三：再下一子能成活四（有两个成五点）；眠三：再下一子能成冲四
        boolean fourMove = false;
        for (int bits = em; bits != 0; bits &= bits - 1) {
            int j = bits & -bits;
            int m = own | j;
            int pts = 0;
            for (int b2 = em ^ j; b2 != 0; b2 &= b2 - 1) {
                int k = b2 & -b2;
                if (hasFive(m | k)) {
                    pts++;
                    if (pts >= 2) break;
                }
            }
            if (pts >= 2) return 5_000;
            if (pts == 1) fourMove = true;
        }
        if (fourMove) return 500;
        // 其余按连续连子数×活端数计分（与原评分一致）
        int len = 1, lo = 4, hi = 4;
        while (lo > 0 && (own & (1 << (lo - 1))) != 0) { len++; lo--; }
        while (hi < 8 && (own & (1 << (hi + 1))) != 0) { len++; hi++; }
        int open = 0;
        if (lo > 0 && (em & (1 << (lo - 1))) != 0) open++;
        if (hi < 8 && (em & (1 << (hi + 1))) != 0) open++;
        if (open == 0) return 0;
        switch (len) {
            case 4: return open == 2 ? 100_000 : 10_000;
            case 3: return open == 2 ? 5_000 : 500;
            case 2: return open == 2 ? 200 : 50;
            default: return 10;
        }
    }

    static {
        for (int own = 0; own < 512; own++) {
            if ((own & 16) == 0) continue; // 中心格必须为己方
            int free = (~own) & 511;
            for (int em = free; ; em = (em - 1) & free) {
                PATTERN[own | (em << 9)] = classifyLine(own, em);
                if (em == 0) break;
            }
        }
    }

    /**
     * 一次扫描同时算出：(r,c) 当作 color 落子时的棋形分（返回值高 32 位）
     * 与当作对手落子时的棋形分（低 32 位）。不修改棋盘。
     */
    private long placementPair(int r, int c, int color) {
        int opp = (color == BLACK) ? WHITE : BLACK;
        int sa = 0, sb = 0;
        for (int di = 0; di < 4; di++) {
            int dr = DIRS[di][0], dc = DIRS[di][1];
            // 先按棋盘边界收紧 i 的合法范围（出界=阻挡，位序仍对应 i+4）
            int i0 = -4, i1 = 4;
            if (dr == 1) { if (-r > i0) i0 = -r; if (14 - r < i1) i1 = 14 - r; }
            if (dc == 1) { if (-c > i0) i0 = -c; if (14 - c < i1) i1 = 14 - c; }
            else if (dc == -1) { if (c - 14 > i0) i0 = c - 14; if (c < i1) i1 = c; }
            int ownA = 0, emA = 0, ownB = 0, emB = 0;
            int nr = r + i0 * dr, nc = c + i0 * dc;
            for (int i = i0; i <= i1; i++, nr += dr, nc += dc) {
                int bit = 1 << (i + 4);
                if (i == 0) { // 中心格（偏移 0 → bit 4）
                    ownA |= bit;
                    ownB |= bit;
                } else {
                    int v = board[nr][nc];
                    if (v == color) ownA |= bit;
                    else if (v == opp) ownB |= bit;
                    else if (v == EMPTY) { emA |= bit; emB |= bit; }
                }
            }
            sa += PATTERN[ownA | (emA << 9)];
            sb += PATTERN[ownB | (emB << 9)];
        }
        return ((long) sa << 32) | (sb & 0xffffffffL);
    }

    /** 经过 (r,c) 的最长同色连子数（假设该点已是 color）。 */
    int maxRun(int r, int c, int color) {
        int max = 1;
        for (int[] d : DIRS) {
            int count = 1;
            int dr = d[0], dc = d[1];
            int nr = r + dr, nc = c + dc;
            while (inBoard(nr, nc) && board[nr][nc] == color) {
                count++;
                nr += dr;
                nc += dc;
            }
            nr = r - dr;
            nc = c - dc;
            while (inBoard(nr, nc) && board[nr][nc] == color) {
                count++;
                nr -= dr;
                nc -= dc;
            }
            if (count > max) max = count;
        }
        return max;
    }

    private int patternScore(int count, int open) {
        if (count >= 5) return FIVE_SCORE;
        if (open == 0) return 0;
        switch (count) {
            case 4:
                return open == 2 ? 100_000 : 10_000;
            case 3:
                return open == 2 ? 5_000 : 500;
            case 2:
                return open == 2 ? 200 : 50;
            default:
                return 10;
        }
    }

    /** 靠近中心的微小加分，仅用于接近同分时打破平局。 */
    private int centerBias(int r, int c) {
        int dist = Math.abs(r - 7) + Math.abs(c - 7);
        return 14 - dist;
    }

    // ==================== 存档序列化 ====================

    /**
     * 格式：
     * G2
     * mode,difficulty,renju
     * r,c,color;r,c,color;...
     * 兼容旧版 G1（无 renju 字段，视为 false）
     */
    public String serialize() {
        StringBuilder sb = new StringBuilder();
        sb.append("G3\n");
        sb.append(mode).append(',').append(difficulty).append(',').append(renju ? 1 : 0).append(',').append(humanSide).append('\n');
        for (int i = 0; i < history.size(); i++) {
            int[] m = history.get(i);
            if (i > 0) sb.append(';');
            sb.append(m[0]).append(',').append(m[1]).append(',').append(m[2]);
        }
        return sb.toString();
    }

    /** 解析存档；内容非法时返回 null。落子按顺序重放，胜负与回合自动推导。 */
    public static GomokuGame deserialize(String text) {
        if (text == null) return null;
        try {
            String[] lines = text.split("\n");
            if (lines.length < 2) return null;
            String ver = lines[0].trim();
            if (!"G1".equals(ver) && !"G2".equals(ver) && !"G3".equals(ver)) return null;

            String[] cfg = lines[1].split(",");
            GomokuGame g = new GomokuGame();
            g.mode = Integer.parseInt(cfg[0].trim());
            g.difficulty = Integer.parseInt(cfg[1].trim());
            if (("G2".equals(ver) || "G3".equals(ver)) && cfg.length >= 3) {
                g.renju = Integer.parseInt(cfg[2].trim()) != 0;
            }
            if ("G3".equals(ver) && cfg.length >= 4) {
                g.humanSide = Integer.parseInt(cfg[3].trim());
                if (g.humanSide != BLACK && g.humanSide != WHITE) return null;
            }

            if (lines.length >= 3 && lines[2].trim().length() > 0) {
                String[] moves = lines[2].trim().split(";");
                for (String token : moves) {
                    if (token.length() == 0) continue;
                    String[] p = token.split(",");
                    int r = Integer.parseInt(p[0].trim());
                    int c = Integer.parseInt(p[1].trim());
                    if (!g.play(r, c)) return null; // 非法对局，存档损坏
                }
            }
            return g;
        } catch (Exception e) {
            return null;
        }
    }
}