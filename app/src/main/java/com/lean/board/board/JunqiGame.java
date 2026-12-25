package com.lean.board.board;

import com.lean.board.Concurrency;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** 二人军棋（明棋）：12×5 标准点位，公路/铁路/行营/大本营、25 子与完整碰子规则。 */
public class JunqiGame implements SquareGame {

    public static final int ROWS = 12, COLS = 5;
    private final int[][] b = new int[ROWS][COLS];
    private int turn = 1;
    private boolean over = false;
    private int winner = 0;
    private int difficulty = 1;
    private int rule = 0; // 0 明棋 / 1 暗棋（对手棋子背面）
    private final Random random = new Random();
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

    public boolean hiddenRule() {
        return rule == 1;
    }

    @Override
    public boolean undo() {
        if (history.isEmpty()) return false;
        Snap s = history.remove(history.size() - 1);
        for (int r = 0; r < ROWS; r++) System.arraycopy(s.b[r], 0, b[r], 0, COLS);
        turn = s.turn;
        over = s.over;
        winner = s.winner;
        return true;
    }

    @Override
    public void restore(int[][] board, int turn, boolean over, int winner) {
        for (int r = 0; r < ROWS; r++) System.arraycopy(board[r], 0, b[r], 0, COLS);
        this.turn = turn;
        this.over = over;
        this.winner = winner;
        history.clear();
    }

    @Override
    public SquareGame copy() {
        JunqiGame c = new JunqiGame();
        for (int r = 0; r < ROWS; r++) System.arraycopy(b[r], 0, c.b[r], 0, COLS);
        c.turn = turn;
        c.over = over;
        c.winner = winner;
        c.difficulty = difficulty;
        c.rule = rule;
        for (Snap sn : history) {
            int[][] cp = new int[ROWS][COLS];
            for (int r = 0; r < ROWS; r++) System.arraycopy(sn.b[r], 0, cp[r], 0, COLS);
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

    public JunqiGame() {
        // 使用确定性的标准阵型初始化（AI 摆棋也走固定策略，不随机）
        int[][] one = JunqiSetup.aiLayout(1);
        int[][] two = JunqiSetup.aiLayout(2);
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++)
                b[r][c] = one[r][c] != 0 ? one[r][c] : two[r][c];
    }

    private void setup(int side) {
        int sign = side == 1 ? 1 : -1;
        int outer = side == 1 ? 11 : 0;
        int inner = side == 1 ? 10 : 1;
        int first = side == 1 ? 6 : 0;
        List<int[]> positions = new ArrayList<>();
        for (int r = first; r < first + 6; r++)
            for (int c = 0; c < COLS; c++)
                if (!isCamp(r, c)) positions.add(new int[]{r, c});
        putFixed(positions, outer, 1, 11 * sign);
        putFixed(positions, outer, 3, 12 * sign);
        putFixed(positions, inner, 0, 12 * sign);
        putFixed(positions, inner, 4, 12 * sign);
        putFixed(positions, inner, 1, 10 * sign);
        putFixed(positions, inner, 3, 10 * sign);
        int[] rest = {1, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 7, 8, 8, 8, 9, 9, 9};
        List<Integer> pieces = new ArrayList<>();
        for (int v : rest) pieces.add(v * sign);
        Collections.shuffle(pieces, random);
        for (int i = 0; i < positions.size(); i++) {
            int[] p = positions.get(i);
            b[p[0]][p[1]] = pieces.get(i);
        }
    }

    private void putFixed(List<int[]> positions, int r, int c, int value) {
        b[r][c] = value;
        for (int i = 0; i < positions.size(); i++) {
            int[] p = positions.get(i);
            if (p[0] == r && p[1] == c) {
                positions.remove(i);
                return;
            }
        }
    }

    @Override
    public int rows() {
        return ROWS;
    }

    @Override
    public int cols() {
        return COLS;
    }

    @Override
    public boolean valid(int r, int c) {
        return r >= 0 && r < ROWS && c >= 0 && c < COLS;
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
        String[] zh = {"", "司", "军", "师", "旅", "团", "营", "连", "排", "工", "炸", "旗", "雷"};
        return type >= 0 && type < zh.length ? zh[type] : "";
    }

    public static boolean isCamp(int r, int c) {
        int k = r < 6 ? r : 11 - r;
        return (k == 2 || k == 4) && (c == 1 || c == 3) || k == 3 && c == 2;
    }

    public static boolean isHeadquarters(int r, int c) {
        return (r == 0 || r == 11) && (c == 1 || c == 3);
    }

    /** 中央第 2、4 列为山界，不能由此横穿前线。 */
    private boolean roadConnected(int r, int c, int tr, int tc) {
        int dr = Math.abs(tr - r), dc = Math.abs(tc - c);
        if (dr + dc == 1) {
            if ((r == 5 && tr == 6 || r == 6 && tr == 5) && (c == 1 || c == 3)) return false;
            return true;
        }
        return dr == 1 && dc == 1 && (isCamp(r, c) || isCamp(tr, tc));
    }

    public static boolean isRail(int r, int c) {
        if (r == 1 || r == 5 || r == 6 || r == 10) return true;
        return (c == 0 || c == 4) && r >= 1 && r <= 10;
    }

    private boolean railConnected(int r, int c, int tr, int tc) {
        if (!valid(tr, tc)) return false;
        if (r == tr && Math.abs(tc - c) == 1 && (r == 1 || r == 5 || r == 6 || r == 10)) return true;
        if (c == tc && Math.abs(tr - r) == 1 && (c == 0 || c == 4)
                && r >= 1 && r <= 10 && tr >= 1 && tr <= 10) return true;
        return c == 2 && tc == 2 && (r == 5 && tr == 6 || r == 6 && tr == 5);
    }

    private int strength(int type) {
        return type >= 1 && type <= 9 ? 10 - type : 0;
    }

    /** 1 攻方占格；2 同尽；4 攻方败；0 不可碰。 */
    private int capture(int attacker, int defender) {
        int at = Math.abs(attacker), dt = Math.abs(defender);
        if ((attacker > 0) == (defender > 0)) return 0;
        if (dt == 11) return 1;
        if (at == 10 || dt == 10) return 2;
        if (dt == 12) return at == 9 ? 1 : 4;
        if (at == dt) return 2;
        return strength(at) > strength(dt) ? 1 : 4;
    }

    private boolean canEnter(int v, int tr, int tc) {
        int target = b[tr][tc];
        if (target == 0) return true;
        if ((target > 0) == (v > 0)) return false;
        return !isCamp(tr, tc) && capture(v, target) != 0;
    }

    private void add(List<int[]> out, int fr, int fc, int tr, int tc) {
        for (int[] m : out) if (m[2] == tr && m[3] == tc) return;
        out.add(new int[]{fr, fc, tr, tc});
    }

    @Override
    public List<int[]> moves(int r, int c) {
        List<int[]> out = new ArrayList<>();
        if (!valid(r, c) || over) return out;
        int v = b[r][c];
        if (v == 0 || (v > 0 ? 1 : 2) != turn) return out;
        int type = Math.abs(v);
        if (type == 11 || type == 12 || isHeadquarters(r, c)) return out;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            int tr = r + d[0], tc = c + d[1];
            if (valid(tr, tc) && roadConnected(r, c, tr, tc) && canEnter(v, tr, tc)) add(out, r, c, tr, tc);
        }
        if (type == 9) engineerRailMoves(r, c, v, out);
        else straightRailMoves(r, c, v, out);
        return out;
    }

    private void straightRailMoves(int r, int c, int v, List<int[]> out) {
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int pr = r, pc = c;
            int tr = r + d[0], tc = c + d[1];
            while (valid(tr, tc) && railConnected(pr, pc, tr, tc)) {
                int target = b[tr][tc];
                if (target == 0) {
                    add(out, r, c, tr, tc);
                } else {
                    if (canEnter(v, tr, tc)) add(out, r, c, tr, tc);
                    break;
                }
                pr = tr;
                pc = tc;
                tr += d[0];
                tc += d[1];
            }
        }
    }

    private void engineerRailMoves(int r, int c, int v, List<int[]> out) {
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        Set<Integer> seen = new HashSet<>();
        int start = r * COLS + c;
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            int cur = queue.removeFirst();
            int cr = cur / COLS, cc = cur % COLS;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int tr = cr + d[0], tc = cc + d[1];
                int id = tr * COLS + tc;
                if (!railConnected(cr, cc, tr, tc) || seen.contains(id)) continue;
                seen.add(id);
                int target = b[tr][tc];
                if (target == 0) {
                    add(out, r, c, tr, tc);
                    queue.addLast(id);
                } else if (canEnter(v, tr, tc)) {
                    add(out, r, c, tr, tc);
                }
            }
        }
    }

    @Override
    public boolean play(int fr, int fc, int tr, int tc) {
        if (over) return false;
        boolean legal = false;
        for (int[] m : moves(fr, fc)) if (m[2] == tr && m[3] == tc) legal = true;
        if (!legal) return false;
        int[][] cp = new int[ROWS][COLS];
        for (int r = 0; r < ROWS; r++) System.arraycopy(b[r], 0, cp[r], 0, COLS);
        history.add(new Snap(cp, turn, over, winner));
        int attacker = b[fr][fc], defender = b[tr][tc];
        int side = attacker > 0 ? 1 : 2;
        int result = defender == 0 ? 1 : capture(attacker, defender);
        b[fr][fc] = 0;
        if (defender != 0 && Math.abs(defender) == 11) {
            b[tr][tc] = attacker;
            over = true;
            winner = side;
        } else if (result == 2) {
            b[tr][tc] = 0;
        } else if (result == 1) {
            b[tr][tc] = attacker;
        }
        if (!over) {
            turn = 3 - turn;
            if (!hasMove(turn)) {
                over = true;
                winner = side;
            }
        }
        return true;
    }

    private boolean hasMove(int side) {
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++)
                if (b[r][c] != 0 && (b[r][c] > 0 ? 1 : 2) == side && !moves(r, c).isEmpty()) return true;
        return false;
    }

    // ==================== AI：迭代加深 Alpha-Beta + 置换表 + 吃子静态搜索 + 自适应用时 ====================

    private static final int INF = 1_000_000;
    private static final int MATE = 90000;
    /** 兵种价值：1 司令 … 9 工兵，10 炸弹，11 军旗，12 地雷。 */
    private static final int[] JV = {0, 140, 106, 84, 66, 51, 39, 29, 21, 24, 74, 800, 44};

    private static final long[][] ZP = new long[25][60];
    private static final long ZS = 0xd1b54a32d192ed03L;

    static {
        Random zr = new Random(20240610L);
        for (int p = 0; p < 25; p++)
            for (int i = 0; i < 60; i++) ZP[p][i] = zr.nextLong();
    }

    // ---- 与五子棋一致的三档规格（包内可见，便于测试缩短预算）----
    long easyBudgetMs = AiProfile.EASY_BUDGET_MS, normalBudgetMs = AiProfile.NORMAL_BUDGET_MS, hardBudgetMs = AiProfile.HARD_BUDGET_MS;
    int easyWidth = AiProfile.EASY_WIDTH, normalWidth = AiProfile.NORMAL_WIDTH, hardWidth = AiProfile.HARD_WIDTH;
    int easyMaxDepth = AiProfile.EASY_MAX_DEPTH, normalMaxDepth = AiProfile.NORMAL_MAX_DEPTH, hardMaxDepth = AiProfile.HARD_MAX_DEPTH;
    boolean adaptiveBudget = true;
    int adaptiveMul = AiProfile.ADAPTIVE_MUL, hardExpandMul = AiProfile.HARD_EXPAND_MUL;
    int adaptiveOpeningMoves = AiProfile.OPENING_MOVES;
    int adaptiveMinDepth = 8;
    int adaptiveEps = 55;

    private int nodeCount, reachedDepth, lastScore;
    private boolean aborted;
    private long deadline, softDeadline, hardDeadline, startTime;
    private int searchWidth = 8;

    private static final int TT_SIZE = 1 << 15, TT_MASK = TT_SIZE - 1;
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
        long h = turn == 1 ? 0 : ZS;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                int v = b[r][c];
                if (v != 0) h ^= ZP[v + 12][r * COLS + c];
            }
        return h;
    }

    private int encode(int[] m) {
        return (((m[0] * COLS + m[1]) & 63) << 6) | ((m[2] * COLS + m[3]) & 63);
    }

    private List<int[]> allMoves() {
        List<int[]> all = new ArrayList<>();
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                int v = b[r][c];
                if (v != 0 && (v > 0 ? 1 : 2) == turn) all.addAll(moves(r, c));
            }
        return all;
    }

    private int[] flagPos(int side) {
        int want = side == 1 ? 11 : -11;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++)
                if (b[r][c] == want) return new int[]{r, c};
        return null;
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
        searchWidth = width;
        startTime = System.currentTimeMillis();
        softDeadline = startTime + Math.max(1, budget);
        hardDeadline = adaptiveBudget ? startTime + Math.max(1, budget) * (difficulty >= 2 ? hardExpandMul : adaptiveMul) : softDeadline;
        deadline = softDeadline;
        aborted = false;
        nodeCount = 0;
        reachedDepth = 0;
        lastScore = 0;
        boolean opening = history.size() < adaptiveOpeningMoves;

        List<int[]> orderedAll = orderMoves(all, -1, 0);
        List<int[]> root = new ArrayList<>(orderedAll.subList(0, Math.min(width, orderedAll.size())));
        int[] bestMove = root.get(0);
        int[] prevBest = null;
        int prevScore = 0;
        long prevMs = 0, prevCost = 0;

        List<JunqiGame> workers = new ArrayList<>();
        List<Integer> termScores = new ArrayList<>();
        if (ParallelRoots.canParallel(root.size())) {
            for (int[] m : root) {
                JunqiGame wk = (JunqiGame) copy();
                wk.ensureTt();
                wk.searchWidth = searchWidth;
                int[] u = wk.apply(m);
                termScores.add(u[7] != 0 ? MATE - 1 : Integer.MIN_VALUE);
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
                                JunqiGame wk = workers.remove(i);
                                workers.add(0, wk);
                                Integer ts = termScores.remove(i);
                                termScores.add(0, ts);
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
                    int sc = u[7] != 0 ? MATE - 1 : -search(depth - 1, -INF, -alpha, 1);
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
                    final JunqiGame wk = workers.get(i);
                    final int ts = termScores.get(i);
                    tasks.add(() -> {
                        wk.deadline = dl;
                        wk.aborted = false;
                        wk.nodeCount = 0;
                        if (ts != Integer.MIN_VALUE) return new int[]{ts, 0, 0};
                        int a = sharedAlpha.get();
                        int sc = -wk.search(d - 1, -INF, -a, 1);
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
        int limit = Math.min(ordered.size(), searchWidth);
        for (int i = 0; i < limit; i++) {
            int[] m = ordered.get(i);
            int[] u = apply(m);
            int sc = u[7] != 0 ? MATE - ply * 100 : -search(depth - 1, -beta, -alpha, ply + 1);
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
            int dv = b[m[2]][m[3]];
            if (dv != 0) caps.add(m);
        }
        if (caps.isEmpty()) return alpha;
        List<int[]> ordered = orderMoves(caps, -1, Math.min(ply, 63));
        int limit = Math.min(ordered.size(), searchWidth + 4);
        for (int i = 0; i < limit; i++) {
            int[] m = ordered.get(i);
            int[] u = apply(m);
            int sc = u[7] != 0 ? MATE - ply * 100 : -quiesce(-beta, -alpha, ply + 1, qply + 1);
            unapply(u);
            if (aborted) return 0;
            if (sc >= beta) return beta;
            if (sc > alpha) alpha = sc;
        }
        return alpha;
    }

    private List<int[]> orderMoves(List<int[]> ms, int ttCode, int ply) {
        List<int[]> out = new ArrayList<>(ms.size());
        int opp = 3 - turn;
        int[] oppFlag = flagPos(opp);
        int side = turn;
        for (int[] m : ms) {
            int sc = 0;
            int code = encode(m);
            if (code == ttCode) sc += 1_000_000;
            int av = b[m[0]][m[1]];
            int dv = b[m[2]][m[3]];
            int at = Math.abs(av), dt = Math.abs(dv);
            if (dv != 0) {
                if (dt == 11) sc += 250_000;
                else {
                    int res = capture(av, dv);
                    if (res == 1) sc += 100_000 + JV[dt] * 10 - JV[at];
                    else if (res == 2) sc += 40_000 + JV[dt] * 8 - JV[at] * 4;
                    else if (res == 4) sc -= JV[at] * 6;
                }
            }
            if (isCamp(m[2], m[3])) sc += 45;
            if (at >= 1 && at <= 9) sc += (side == 1 ? m[0] - m[2] : m[2] - m[0]) * 6;
            if (oppFlag != null && at <= 10) {
                int d = Math.abs(m[2] - oppFlag[0]) + Math.abs(m[3] - oppFlag[1]);
                sc += Math.max(0, 10 - d) * 8;
            }
            if (ply < 64) {
                if (killer[ply][0] == code) sc += 80_000;
                else if (killer[ply][1] == code) sc += 70_000;
            }
            sc += Math.min(50_000, historyHeur[side - 1][code & 4095]);
            out.add(new int[]{m[0], m[1], m[2], m[3], sc, code});
        }
        Collections.sort(out, (a, b) -> {
            int c = Integer.compare(b[4], a[4]);
            return c != 0 ? c : Integer.compare(a[5], b[5]);
        });
        return out;
    }

    /** 从走子方视角评估：子力 + 军旗攻防距离 + 行营安全 + 工兵/炸弹动态价值。 */
    private int evaluate() {
        int side = turn;
        int[] f1 = flagPos(1), f2 = flagPos(2);
        if (f1 == null) return side == 2 ? MATE : -MATE;
        if (f2 == null) return side == 1 ? MATE : -MATE;
        int eng1 = 0, eng2 = 0, mine1 = 0, mine2 = 0, high1 = 0, high2 = 0;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                int v = b[r][c];
                if (v == 0) continue;
                int t = Math.abs(v);
                boolean s1 = v > 0;
                if (t == 9) {
                    if (s1) eng1++;
                    else eng2++;
                } else if (t == 12) {
                    if (s1) mine1++;
                    else mine2++;
                } else if (t <= 3) {
                    if (s1) high1++;
                    else high2++;
                }
            }
        int white = 0;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                int v = b[r][c];
                if (v == 0) continue;
                int s = v > 0 ? 1 : 2;
                int t = Math.abs(v);
                int val = JV[t];
                if (t == 9) {
                    val += (s == 1 ? mine2 : mine1) * 12 + (s == 1 ? high2 : high1) * 4;
                } else if (t == 10) {
                    // 炸弹价值看对方还剩多少大子（司令/军长/师长）：对方大子越多越不能随便兑掉
                    val += Math.min(3, s == 1 ? high2 : high1) * 16;
                } else if (t == 12) {
                    int fr = s == 1 ? f1[0] : f2[0], fc = s == 1 ? f1[1] : f2[1];
                    if (Math.abs(r - fr) + Math.abs(c - fc) <= 1) val += 16;
                } else if (t <= 9) {
                    val += (s == 1 ? (11 - r) : r) * 4;
                    val += (2 - Math.abs(c - 2)) * 2;
                    if (isCamp(r, c)) val += 14;
                }
                if (t <= 10) {
                    int[] ef = s == 1 ? f2 : f1;
                    int[] of = s == 1 ? f1 : f2;
                    int d = Math.abs(r - ef[0]) + Math.abs(c - ef[1]);
                    val += Math.max(0, 11 - d) * 3;
                    // 逼近对方军旗（<=3 步）：越近越值钱——既鼓励抢旗，也让对手必须回防
                    if (d <= 3) val += (4 - d) * 25;
                    // 守在自己军旗附近的子：提高回防意识（对手贴到旗边时同样按上面的“逼近”加分）
                    int dOwn = Math.abs(r - of[0]) + Math.abs(c - of[1]);
                    val += Math.max(0, 6 - dOwn) * 4;
                }
                if (s == 1) white += val;
                else white -= val;
            }
        return side == 1 ? white : -white;
    }

    /** 搜索用快速落子，镜像 play() 的碰子规则，返回撤销信息。 */
    private int[] apply(int[] m) {
        int fr = m[0], fc = m[1], tr = m[2], tc = m[3];
        int attacker = b[fr][fc], defender = b[tr][tc];
        int side = attacker > 0 ? 1 : 2;
        int result = defender == 0 ? 1 : capture(attacker, defender);
        b[fr][fc] = 0;
        int overFlag = 0, winnerFlag = 0;
        if (defender != 0 && Math.abs(defender) == 11) {
            b[tr][tc] = attacker;
            overFlag = 1;
            winnerFlag = side;
        } else if (result == 2) {
            b[tr][tc] = 0;
        } else if (result == 1) {
            b[tr][tc] = attacker;
        }
        int oldTurn = turn;
        turn = 3 - turn;
        return new int[]{fr, fc, tr, tc, attacker, defender, result, overFlag, winnerFlag, oldTurn};
    }

    private void unapply(int[] u) {
        b[u[0]][u[1]] = u[4];
        b[u[2]][u[3]] = u[5];
        turn = u[9];
    }
}
