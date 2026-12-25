package com.lean.board.board;

import com.lean.board.Concurrency;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** 斗兽棋 7x9：等级吃子、陷阱、兽穴、河流、狮虎跳河、鼠吃象。AI：迭代加深 Alpha-Beta + 置换表 + 自适应用时。 */
public class JungleGame implements SquareGame {

    private final int[][] b = new int[9][7];
    private int turn = 1;
    private boolean over = false;
    private int winner = 0;
    private int difficulty = 1;
    private int rule = 0; // 0 标准(鼠可吃象) / 1 鼠不能吃象
    private final Random r = new Random();
    private final List<Snap> history = new ArrayList<>();

    private static final class Snap {
        final int[][] b;
        final int turn, winner;
        final boolean over;

        Snap(int[][] b, int turn, boolean over, int winner) {
            this.b = b;
            this.turn = turn;
            this.over = over;
            this.winner = winner;
        }
    }

    @Override
    public void setDifficulty(int d) {
        difficulty = d;
    }

    @Override
    public void setRule(int rule) {
        this.rule = rule == 1 ? 1 : 0;
    }

    @Override
    public boolean undo() {
        if (history.isEmpty()) return false;
        Snap s = history.remove(history.size() - 1);
        for (int y = 0; y < 9; y++) System.arraycopy(s.b[y], 0, b[y], 0, 7);
        turn = s.turn;
        over = s.over;
        winner = s.winner;
        return true;
    }

    @Override
    public void restore(int[][] board, int turn, boolean over, int winner) {
        for (int y = 0; y < 9; y++) System.arraycopy(board[y], 0, b[y], 0, 7);
        this.turn = turn;
        this.over = over;
        this.winner = winner;
        history.clear();
    }

    @Override
    public SquareGame copy() {
        JungleGame c = new JungleGame();
        for (int y = 0; y < 9; y++) System.arraycopy(b[y], 0, c.b[y], 0, 7);
        c.turn = turn;
        c.over = over;
        c.winner = winner;
        c.difficulty = difficulty;
        c.rule = rule;
        for (Snap sn : history) {
            int[][] cp = new int[9][7];
            for (int y = 0; y < 9; y++) System.arraycopy(sn.b[y], 0, cp[y], 0, 7);
            c.history.add(new Snap(cp, sn.turn, sn.over, sn.winner));
        }
        return c;
    }

    @Override
    public boolean resign(int side) {
        if (over) return false;
        over = true;
        winner = 3 - side;
        return true;
    }

    public JungleGame() {
        b[0][0] = -7;
        b[0][6] = -6;
        b[1][1] = -3;
        b[1][5] = -2;
        b[2][0] = -1;
        b[2][2] = -4;
        b[2][4] = -5;
        b[2][6] = -8;
        b[8][6] = 7;
        b[8][0] = 6;
        b[7][5] = 3;
        b[7][1] = 2;
        b[6][6] = 1;
        b[6][4] = 4;
        b[6][2] = 5;
        b[6][0] = 8;
    }

    @Override
    public int rows() {
        return 9;
    }

    @Override
    public int cols() {
        return 7;
    }

    @Override
    public boolean valid(int r, int c) {
        return r >= 0 && r < 9 && c >= 0 && c < 7;
    }

    @Override
    public int at(int r, int c) {
        return b[r][c];
    }

    @Override
    public int turn() {
        return turn;
    }

    @Override
    public boolean over() {
        return over;
    }

    @Override
    public int winner() {
        return winner;
    }

    @Override
    public boolean isPlacement() {
        return false;
    }

    @Override
    public String label(int type, int side) {
        String[] zh = {"", "鼠", "猫", "狗", "狼", "豹", "虎", "狮", "象"};
        return zh[type];
    }

    private boolean river(int r, int c) {
        return r >= 3 && r <= 5 && (c == 1 || c == 2 || c == 4 || c == 5);
    }

    private int trapOwner(int r, int c) {
        if ((r == 0 && (c == 2 || c == 4)) || (r == 1 && c == 3)) return 2;
        if ((r == 8 && (c == 2 || c == 4)) || (r == 7 && c == 3)) return 1;
        return 0;
    }

    private int denOwner(int r, int c) {
        if (r == 0 && c == 3) return 2;
        if (r == 8 && c == 3) return 1;
        return 0;
    }

    private int rank(int v, int r, int c) {
        int t = Math.abs(v);
        int to = trapOwner(r, c);
        if (to != 0 && to != (v > 0 ? 1 : 2)) return 0; // 敌方陷阱内等级0
        return t;
    }

    private boolean canCapture(int av, int ar, int ac, int dv, int dr, int dc) {
        int as = av > 0 ? 1 : 2, ds = dv > 0 ? 1 : 2;
        if (as == ds) return false;
        int at = Math.abs(av), dt = Math.abs(dv);
        int arank = rank(av, ar, ac), drank = rank(dv, dr, dc);
        if (drank == 0) return true; // 敌子站在我方陷阱里，任何子都能吃
        boolean aw = river(ar, ac), dw = river(dr, dc);
        // 水中的鼠只能被同在河中的对方鼠吃；陆上的棋子（含狮虎跳河）不能吃水中的鼠
        if (dw && !aw && dt == 1) return false;
        // 水中的鼠不能隔岸吃陆地上的棋子（包括象）
        if (aw && !dw) return false;
        if (at == 1 && dt == 8) return rule == 0;
        if (at == 8 && dt == 1) return false;
        return arank >= drank;
    }

    @Override
    public List<int[]> moves(int r, int c) {
        List<int[]> out = new ArrayList<>();
        int v = b[r][c];
        if (over || v == 0 || (v > 0 ? 1 : 2) != turn) return out;
        int s = v > 0 ? 1 : 2;
        int t = Math.abs(v);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int ny = r + d[0], nx = c + d[1];
            if (!valid(ny, nx)) continue;
            if (denOwner(ny, nx) == s) continue; // 不能进自己穴
            if (river(ny, nx) && t != 1) {
                // 狮虎跳河
                if (t == 6 || t == 7) {
                    int ly = ny, lx = nx;
                    boolean blocked = false;
                    while (river(ly, lx)) {
                        if (b[ly][lx] != 0) blocked = true; // 鼠挡
                        ly += d[0];
                        lx += d[1];
                    }
                    if (!blocked && valid(ly, lx) && denOwner(ly, lx) != s) {
                        int dv = b[ly][lx];
                        if (dv == 0 || canCapture(v, r, c, dv, ly, lx)) out.add(new int[]{r, c, ly, lx});
                    }
                }
                continue;
            }
            int dv = b[ny][nx];
            if (dv == 0 || canCapture(v, r, c, dv, ny, nx)) out.add(new int[]{r, c, ny, nx});
        }
        return out;
    }

    @Override
    public boolean play(int fr, int fc, int tr, int tc) {
        if (over) return false;
        boolean ok = false;
        for (int[] m : moves(fr, fc)) if (m[2] == tr && m[3] == tc) ok = true;
        if (!ok) return false;
        int[][] cp = new int[9][7];
        for (int y = 0; y < 9; y++) System.arraycopy(b[y], 0, cp[y], 0, 7);
        history.add(new Snap(cp, turn, over, winner));
        int v = b[fr][fc];
        b[tr][tc] = v;
        b[fr][fc] = 0;
        int s = v > 0 ? 1 : 2;
        if (denOwner(tr, tc) == 3 - s) {
            over = true;
            winner = s;
        } else {
            boolean has = false;
            for (int[] row : b) for (int x : row) if (x != 0 && (x > 0 ? 1 : 2) == 3 - s) has = true;
            if (!has) {
                over = true;
                winner = s;
            }
        }
        turn = 3 - turn;
        if (!over && !hasAnyMove(turn)) {
            over = true;
            winner = s; // 对方无子可走，困毙判负
        }
        return true;
    }

    // ==================== AI：迭代加深 Alpha-Beta + 置换表 + 捕捉静态搜索 + 自适应用时 ====================

    private static final int INF = 1_000_000;
    private static final int MATE = 90000;

    private static int pieceValue(int t) {
        switch (t) {
            case 1: return 30;   // 鼠
            case 2: return 45;   // 猫
            case 3: return 60;   // 狗
            case 4: return 80;   // 狼
            case 5: return 105;  // 豹
            case 6: return 140;  // 虎
            case 7: return 175;  // 狮
            case 8: return 215;  // 象
            default: return 0;
        }
    }

    // 固定种子 Zobrist：仅用于置换表，保证确定性
    private static final long[][] ZP = new long[19][63];
    private static final long ZS = 0xd1b54a32d192ed03L;

    static {
        Random zr = new Random(20240608L);
        for (int p = 0; p < 19; p++)
            for (int i = 0; i < 63; i++) ZP[p][i] = zr.nextLong();
    }

    // ---- 与五子棋一致的三档规格（包内可见，便于测试缩短预算）----
    long easyBudgetMs = AiProfile.EASY_BUDGET_MS, normalBudgetMs = AiProfile.NORMAL_BUDGET_MS, hardBudgetMs = AiProfile.HARD_BUDGET_MS;
    int easyWidth = AiProfile.EASY_WIDTH, normalWidth = AiProfile.NORMAL_WIDTH, hardWidth = AiProfile.HARD_WIDTH;
    int easyMaxDepth = AiProfile.EASY_MAX_DEPTH, normalMaxDepth = AiProfile.NORMAL_MAX_DEPTH, hardMaxDepth = AiProfile.HARD_MAX_DEPTH;
    boolean adaptiveBudget = true;
    int adaptiveMul = AiProfile.ADAPTIVE_MUL, hardExpandMul = AiProfile.HARD_EXPAND_MUL;
    int adaptiveOpeningMoves = AiProfile.OPENING_MOVES;
    int adaptiveMinDepth = 8;
    int adaptiveEps = 22;

    private int nodeCount, reachedDepth, lastScore;
    private boolean aborted;
    private long deadline, softDeadline, hardDeadline, startTime;

    private static final int TT_SIZE = 1 << 14, TT_MASK = TT_SIZE - 1;
    private long[] ttKey;
    private int[] ttScore, ttDepth, ttMove, ttFlag;
    private boolean[] ttValid;
    private final int[][] killer = new int[64][2];
    private final int[][] historyHeur = new int[2][4096];

    public int reachedDepth() {
        return reachedDepth;
    }

    public int lastScore() {
        return lastScore;
    }

    public int lastNodes() {
        return nodeCount;
    }

    private void ensureTt() {
        if (ttKey != null) return;
        ttKey = new long[TT_SIZE];
        ttScore = new int[TT_SIZE];
        ttDepth = new int[TT_SIZE];
        ttMove = new int[TT_SIZE];
        ttFlag = new int[TT_SIZE];
        ttValid = new boolean[TT_SIZE];
    }

    private long hash() {
        return hashBoard(b, turn);
    }

    private static long hashBoard(int[][] board, int side) {
        long h = side == 1 ? 0 : ZS;
        for (int y = 0; y < 9; y++)
            for (int x = 0; x < 7; x++) {
                int v = board[y][x];
                if (v != 0) h ^= ZP[v + 9][y * 7 + x];
            }
        return h;
    }

    private int encode(int[] m) {
        return (((m[0] * 7 + m[1]) << 6) | ((m[2] * 7 + m[3]) & 63));
    }

    private int[] decode(int code) {
        int to = code & 63, from = code >> 6;
        return new int[]{from / 7, from % 7, to / 7, to % 7};
    }

    private List<int[]> allMoves() {
        List<int[]> all = new ArrayList<>();
        for (int y = 0; y < 9; y++)
            for (int x = 0; x < 7; x++)
                if (b[y][x] != 0 && (b[y][x] > 0 ? 1 : 2) == turn) all.addAll(moves(y, x));
        return all;
    }

    @Override
    public int[] ai() {
        List<int[]> all = allMoves();
        if (all.isEmpty()) return null;
        ensureTt();
        java.util.Arrays.fill(ttValid, false);
        for (int[] k : killer) {
            k[0] = -1;
            k[1] = -1;
        }
        for (int[] h : historyHeur) java.util.Arrays.fill(h, 0);

        long budget = difficulty == 0 ? easyBudgetMs : difficulty >= 2 ? hardBudgetMs : normalBudgetMs;
        int width = difficulty == 0 ? easyWidth : difficulty >= 2 ? hardWidth : normalWidth;
        int maxDepth = difficulty == 0 ? easyMaxDepth : difficulty >= 2 ? hardMaxDepth : normalMaxDepth;
        startTime = System.currentTimeMillis();
        softDeadline = startTime + Math.max(1, budget);
        hardDeadline = adaptiveBudget ? startTime + Math.max(1, budget) * (difficulty >= 2 ? hardExpandMul : adaptiveMul) : softDeadline;
        deadline = softDeadline;
        aborted = false;
        nodeCount = 0;
        reachedDepth = 0;
        lastScore = 0;
        boolean opening = history.size() < adaptiveOpeningMoves;

        // 记录最近出现过的局面（含当前局面），用于避免无意义的来回重复走子（连啄）
        java.util.HashSet<Long> seenPos = new java.util.HashSet<>();
        seenPos.add(hash());
        int fromSnap = Math.max(0, history.size() - 24);
        for (int i = fromSnap; i < history.size(); i++) {
            Snap sn = history.get(i);
            seenPos.add(hashBoard(sn.b, sn.turn));
        }

        List<int[]> orderedAll = orderMoves(all, -1, 0);
        List<int[]> root = new ArrayList<>(orderedAll.subList(0, Math.min(width, orderedAll.size())));
        int[] bestMove = root.get(0);
        int[] prevBest = null;
        int prevScore = 0;
        long prevMs = 0, prevCost = 0;

        final int REPEAT_PENALTY = 60;
        List<JungleGame> workers = new ArrayList<>();
        List<Integer> termScores = new ArrayList<>();
        List<Integer> repPenalties = new ArrayList<>();
        if (ParallelRoots.canParallel(root.size())) {
            for (int[] m : root) {
                JungleGame wk = (JungleGame) copy();
                wk.ensureTt();
                int[] u = wk.apply(m);
                termScores.add(u[6] != 0 ? MATE - 1 : Integer.MIN_VALUE);
                repPenalties.add(seenPos.contains(wk.hash()) ? REPEAT_PENALTY : 0);
                workers.add(wk);
            }
        }

        for (int depth = 1; depth <= maxDepth; depth++) {
            if (depth > 1 && prevBest != null) {
                for (int i = 0; i < root.size(); i++) {
                    if (sameMove(root.get(i), prevBest)) {
                        if (i > 0) {
                            root.remove(i);
                            root.add(0, prevBest);
                            if (!workers.isEmpty()) {
                                JungleGame wk = workers.remove(i);
                                workers.add(0, wk);
                                Integer ts = termScores.remove(i);
                                termScores.add(0, ts);
                                Integer rp = repPenalties.remove(i);
                                repPenalties.add(0, rp);
                            }
                        }
                        break;
                    }
                }
            }
            int curScore = -INF;
            int[] curBest = null;
            if (workers.isEmpty()) {
                int alpha = -INF;
                for (int[] m : root) {
                    int[] u = apply(m);
                    int sc;
                    if (u[6] != 0) {
                        sc = MATE - 1;
                    } else {
                        sc = -search(depth - 1, -INF, -alpha, 1);
                        if (seenPos.contains(hash())) sc -= REPEAT_PENALTY;
                    }
                    unapply(u);
                    if (aborted) break;
                    if (sc > curScore) {
                        curScore = sc;
                        curBest = m;
                    }
                    if (sc > alpha) alpha = sc;
                    if (sc >= MATE - 100) break;
                }
            } else {
                final int d = depth;
                final long dl = deadline;
                java.util.concurrent.atomic.AtomicInteger sharedAlpha = new java.util.concurrent.atomic.AtomicInteger(-INF);
                List<java.util.concurrent.Callable<int[]>> tasks = new ArrayList<>();
                for (int i = 0; i < workers.size(); i++) {
                    final JungleGame wk = workers.get(i);
                    final int ts = termScores.get(i);
                    final int rp = repPenalties.get(i);
                    tasks.add(() -> {
                        wk.deadline = dl;
                        wk.aborted = false;
                        wk.nodeCount = 0;
                        if (ts != Integer.MIN_VALUE) return new int[]{ts, 0, 0};
                        int a = sharedAlpha.get();
                        int sc = -wk.search(d - 1, -INF, -a, 1) - rp;
                        if (!wk.aborted && sc > a) Concurrency.raiseMax(sharedAlpha, sc);
                        return new int[]{sc, wk.aborted ? 1 : 0, wk.nodeCount};
                    });
                }
                List<java.util.concurrent.Future<int[]>> fs = ParallelRoots.submitAll(tasks);
                boolean anyAbort = false;
                for (int i = 0; i < fs.size(); i++) {
                    int[] r;
                    try {
                        r = fs.get(i).get();
                    } catch (Exception e) {
                        anyAbort = true;
                        continue;
                    }
                    nodeCount += r[2];
                    if (r[1] != 0) {
                        anyAbort = true;
                        continue;
                    }
                    if (r[0] > curScore) {
                        curScore = r[0];
                        curBest = root.get(i);
                    }
                }
                if (anyAbort) aborted = true;
            }
            if (aborted) break;
            if (curBest != null) {
                bestMove = curBest;
                reachedDepth = depth;
                lastScore = curScore;
            }
            if (curScore >= MATE - 100) break;
            long now = System.currentTimeMillis();
            long nowMs = now - startTime;
            long stepCost = Math.max(1, nowMs - prevMs);
            boolean same = prevBest != null && curBest != null && sameMove(curBest, prevBest);
            int diff = prevBest == null ? Integer.MAX_VALUE : Math.abs(curScore - prevScore);
            boolean calm = same && diff <= adaptiveEps;
            if (adaptiveBudget) {
                if (depth >= adaptiveMinDepth && calm) break;
                if (depth >= 4 && !calm && !opening) {
                    double ratio = prevCost > 0 ? Math.min(5.0, Math.max(1.5, (double) stepCost / prevCost)) : 2.5;
                    long est = (long) (stepCost * ratio);
                    long remainSoft = softDeadline - now;
                    long remainHard = hardDeadline - now;
                    if (est > remainSoft) {
                        if (est <= remainHard && deadline < hardDeadline) deadline = hardDeadline;
                        else break;
                    }
                }
            }
            prevBest = curBest;
            prevScore = curScore;
            prevMs = nowMs;
            prevCost = stepCost;
        }
        return new int[]{bestMove[0], bestMove[1], bestMove[2], bestMove[3]};
    }

    private boolean sameMove(int[] a, int[] b) {
        return a[0] == b[0] && a[1] == b[1] && a[2] == b[2] && a[3] == b[3];
    }

    /** 该子落到 (tr,tc) 后，下一步是否可直接走进对方兽穴（兽穴四邻格：side1 进 (0,3)，side2 进 (8,3)）。 */
    private boolean threatensDen(int v, int tr, int tc) {
        int s = v > 0 ? 1 : 2;
        int denR = s == 1 ? 0 : 8;
        return Math.abs(tr - denR) + Math.abs(tc - 3) == 1;
    }

    /** (r,c) 是否为我方兽穴的邻格（敌方进穴的必经格，也可用于卡位防守）。 */
    private boolean guardsOwnDen(int v, int r, int c) {
        int s = v > 0 ? 1 : 2;
        int denR = s == 1 ? 8 : 0;
        return Math.abs(r - denR) + Math.abs(c - 3) == 1;
    }

    /** 走子方是否还有至少一步合法着法（用于困毙判定）。 */
    private boolean hasAnyMove(int side) {
        int saved = turn;
        turn = side;
        boolean any = false;
        for (int y = 0; y < 9 && !any; y++)
            for (int x = 0; x < 7 && !any; x++)
                if (b[y][x] != 0 && (b[y][x] > 0 ? 1 : 2) == side && !moves(y, x).isEmpty()) any = true;
        turn = saved;
        return any;
    }

    private int search(int depth, int alpha, int beta, int ply) {
        if (aborted) return 0;
        if ((++nodeCount & 63) == 0 && System.currentTimeMillis() > deadline) {
            aborted = true;
            return 0;
        }
        if (depth <= 0) return quiesce(alpha, beta, ply, 0);

        long key = hash();
        int origAlpha = alpha;
        int ttCode = -1;
        int idx = (int) (key & TT_MASK);
        if (ttValid[idx] && ttKey[idx] == key) {
            ttCode = ttMove[idx];
            int s = ttScore[idx];
            if (ttDepth[idx] >= depth && Math.abs(s) < MATE - 1000) {
                int fl = ttFlag[idx];
                if (fl == 1) return s;
                if (fl == 2 && s >= beta) return beta;
                if (fl == 3 && s <= alpha) return alpha;
            }
        }

        List<int[]> ms = allMoves();
        if (ms.isEmpty()) return -MATE + ply * 100;
        List<int[]> ordered = orderMoves(ms, ttCode, ply);
        int best = -INF;
        int bestCode = -1;
        for (int[] m : ordered) {
            int[] u = apply(m);
            int sc = u[6] != 0 ? MATE - ply * 100 : -search(depth - 1, -beta, -alpha, ply + 1);
            unapply(u);
            if (aborted) return 0;
            if (sc > best) {
                best = sc;
                bestCode = m[5];
            }
            if (sc >= beta) {
                if (ply < 64) {
                    if (killer[ply][0] != m[5]) {
                        killer[ply][1] = killer[ply][0];
                        killer[ply][0] = m[5];
                    }
                }
                historyHeur[turn - 1][m[5] & 4095] += depth * depth;
                break;
            }
            if (sc > alpha) alpha = sc;
        }
        if (!aborted) {
            if (!ttValid[idx] || ttKey[idx] != key || depth >= ttDepth[idx]) {
                ttValid[idx] = true;
                ttKey[idx] = key;
                ttScore[idx] = best;
                ttDepth[idx] = depth;
                ttMove[idx] = bestCode;
                ttFlag[idx] = best <= origAlpha ? 3 : best >= beta ? 2 : 1;
            }
        }
        return best;
    }

    private int quiesce(int alpha, int beta, int ply, int qply) {
        if (aborted) return 0;
        if ((++nodeCount & 63) == 0 && System.currentTimeMillis() > deadline) {
            aborted = true;
            return 0;
        }
        int stand = evaluate();
        if (qply >= 8) return stand;
        if (stand >= beta) return beta;
        if (stand > alpha) alpha = stand;
        List<int[]> ms = allMoves();
        List<int[]> caps = new ArrayList<>();
        for (int[] m : ms) {
            if (b[m[2]][m[3]] != 0 || denOwner(m[2], m[3]) != 0) caps.add(m);
        }
        if (caps.isEmpty()) return alpha;
        List<int[]> ordered = orderMoves(caps, -1, Math.min(ply, 63));
        for (int[] m : ordered) {
            int[] u = apply(m);
            int sc = u[6] != 0 ? MATE - ply * 100 : -quiesce(-beta, -alpha, ply + 1, qply + 1);
            unapply(u);
            if (aborted) return 0;
            if (sc >= beta) return beta;
            if (sc > alpha) alpha = sc;
        }
        return alpha;
    }

    private List<int[]> orderMoves(List<int[]> ms, int ttCode, int ply) {
        List<int[]> out = new ArrayList<>(ms.size());
        for (int[] m : ms) {
            int sc = 0;
            int code = encode(m);
            if (code == ttCode) sc += 1_000_000;
            int dv = b[m[2]][m[3]];
            int av = b[m[0]][m[1]];
            if (dv != 0) sc += 500 + pieceValue(Math.abs(dv)) * 10 - pieceValue(Math.abs(av));
            if (denOwner(m[2], m[3]) != 0) sc += 200_000;
            else if (threatensDen(av, m[2], m[3])) sc += 150_000; // 落点下一步可直接进穴：关键进攻着必须进根着法
            if (guardsOwnDen(av, m[2], m[3])) sc += 600; // 守住己方兽穴邻格，避免关键防守着被宽度截掉
            int to = trapOwner(m[2], m[3]);
            if (to != 0 && to != (av > 0 ? 1 : 2)) sc -= 150;
            sc += (av > 0 ? m[0] - m[2] : m[2] - m[0]) * 8;
            if (ply < 64) {
                if (killer[ply][0] == code) sc += 80_000;
                else if (killer[ply][1] == code) sc += 70_000;
            }
            sc += Math.min(50_000, historyHeur[turn - 1][code & 4095]);
            out.add(new int[]{m[0], m[1], m[2], m[3], sc, code});
        }
        Collections.sort(out, (a, b) -> {
            int c = Integer.compare(b[4], a[4]);
            return c != 0 ? c : Integer.compare(a[5], b[5]);
        });
        return out;
    }

    /** 从走子方视角评估：子力价值 + 攻防兽穴距离 + 陷阱/河流/鼠象关系。 */
    private int evaluate() {
        int white = 0;
        boolean rat1 = false, rat2 = false, ele1 = false, ele2 = false;
        for (int y = 0; y < 9; y++)
            for (int x = 0; x < 7; x++) {
                int v = b[y][x];
                if (v == 1) rat1 = true;
                else if (v == -1) rat2 = true;
                else if (v == 8) ele1 = true;
                else if (v == -8) ele2 = true;
            }
        if (!rat1 && !ele1 && !rat2 && !ele2) {
            // 双方都只剩零子？交给终局判断；这里只防异常
        }
        for (int y = 0; y < 9; y++)
            for (int x = 0; x < 7; x++) {
                int v = b[y][x];
                if (v == 0) continue;
                int s = v > 0 ? 1 : 2;
                int t = Math.abs(v);
                int val = pieceValue(t);
                if (t == 1) {
                    if ((s == 1 && ele2) || (s == 2 && ele1)) val += 20;
                    if (river(y, x)) val += 6; // 鼠在河里免受陆上棋子威胁
                } else if (t == 8) {
                    if ((s == 1 && rat2) || (s == 2 && rat1)) val -= 28;
                    else val += 8;
                }
                int tr = s == 1 ? 0 : 8;
                int dist = Math.abs(y - tr) + Math.abs(x - 3);
                val += (14 - dist) * 3;
                val += (3 - Math.abs(x - 3)) * 2;
                // 逼近敌方兽穴：一步可进穴的威慑、两步内的压制
                if (dist == 1) val += 115;
                else if (dist == 2) val += 28;
                int to = trapOwner(y, x);
                if (to != 0 && to != s) val -= val / 3 + 25;
                // 局部攻防：能白吃相邻敌子加分，被相邻敌子克制扣分（含陷阱/鼠象/河流规则）
                int opp = 3 - s;
                int adjEnemy = 0;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int ny = y + d[0], nx = x + d[1];
                    if (!valid(ny, nx)) continue;
                    int dv = b[ny][nx];
                    if (dv == 0) continue;
                    if ((dv > 0 ? 1 : 2) == opp) {
                        adjEnemy++;
                        if (canCapture(v, y, x, dv, ny, nx)) {
                            val += pieceValue(Math.abs(dv)) * 22 / 100;
                        } else if (canCapture(dv, ny, nx, v, y, x)) {
                            // 我吃不掉相邻敌子、它却能吃我：被压制，扣分
                            val -= pieceValue(t) * 26 / 100;
                        }
                    }
                }
                // 站在对方陷阱里的子等级为 0：旁边只要有敌子就能白吃它（“送子”漏洞）。
                // 之前只扣 1/3 价值，“一步进穴”的 +115 威胁分把它盖过去了，AI 会往陷阱里送大子。
                if (to != 0 && to != s && adjEnemy > 0) val = val / 8;
                if (s == 1) white += val;
                else white -= val;
            }
        return turn == 1 ? white : -white;
    }

    /** 搜索用快速落子，返回 {fr,fc,tr,tc,v,cap,winSide}。 */
    private int[] apply(int[] m) {
        int fr = m[0], fc = m[1], tr = m[2], tc = m[3];
        int v = b[fr][fc];
        int cap = b[tr][tc];
        int s = v > 0 ? 1 : 2;
        b[tr][tc] = v;
        b[fr][fc] = 0;
        int win = 0;
        if (denOwner(tr, tc) == 3 - s) {
            win = s;
        } else {
            boolean has = false;
            for (int y = 0; y < 9 && !has; y++)
                for (int x = 0; x < 7; x++)
                    if (b[y][x] != 0 && (b[y][x] > 0 ? 1 : 2) == 3 - s) {
                        has = true;
                        break;
                    }
            if (!has) win = s;
        }
        turn = 3 - turn;
        return new int[]{fr, fc, tr, tc, v, cap, win};
    }

    private void unapply(int[] u) {
        b[u[0]][u[1]] = u[4];
        b[u[2]][u[3]] = u[5];
        turn = 3 - turn;
    }
}
