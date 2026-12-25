package com.lean.board.board;

import com.lean.board.Concurrency;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** 中国跳棋（六角星，双人）：单步+连跳，全部进入对方三角获胜。AI：迭代加深 Alpha-Beta + 置换表 + 自适应用时。 */
public class CheckersGame implements SquareGame {

    /** 六角坐标方向：{dq, dr}；方格下标为 [row = r+8][col = q+8]。 */
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, -1}, {-1, 1}};
    private static final int[][] HOME1_POINTS = {{-4, 5}, {-3, 5}, {-2, 5}, {-1, 5}, {-4, 6}, {-3, 6}, {-2, 6}, {-4, 7}, {-3, 7}, {-4, 8}};

    private final boolean[][] cell = new boolean[17][17];
    private final int[][] camp = new int[17][17];
    private final int[][] grid = new int[17][17];
    private final int[][] home1 = new int[10][2];
    private final int[][] home2 = new int[10][2];
    /** dist[side-1][r*17+c][hole]：格子到该方目标营 10 个孔的距离。 */
    private final int[][][] dist = new int[2][289][10];
    private final int[][] minTarget = new int[2][289];

    private int turn = 1;
    private boolean over = false;
    private int winner = 0;
    private int difficulty = 1;
    private int rule = 0; // 0 连跳 / 1 仅单步
    private final List<Snap> history = new ArrayList<>();

    private static final class Snap {
        final int[][] grid;
        final int turn, winner;
        final boolean over;

        Snap(int[][] grid, int turn, boolean over, int winner) {
            this.grid = grid;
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
        this.rule = rule == 1 ? 1 : rule == 2 ? 2 : 0;
    }

    private static int[][] copyGrid(int[][] src) {
        int[][] cp = new int[17][17];
        for (int r = 0; r < 17; r++) System.arraycopy(src[r], 0, cp[r], 0, 17);
        return cp;
    }

    @Override
    public boolean undo() {
        if (history.isEmpty()) return false;
        Snap s = history.remove(history.size() - 1);
        for (int r = 0; r < 17; r++) System.arraycopy(s.grid[r], 0, grid[r], 0, 17);
        turn = s.turn;
        over = s.over;
        winner = s.winner;
        return true;
    }

    @Override
    public SquareGame copy() {
        CheckersGame c = new CheckersGame();
        for (int r = 0; r < 17; r++) System.arraycopy(grid[r], 0, c.grid[r], 0, 17);
        c.turn = turn;
        c.over = over;
        c.winner = winner;
        c.difficulty = difficulty;
        c.rule = rule;
        for (Snap sn : history) c.history.add(new Snap(copyGrid(sn.grid), sn.turn, sn.over, sn.winner));
        return c;
    }

    @Override
    public void restore(int[][] board, int turn, boolean over, int winner) {
        for (int r = 0; r < 17; r++)
            for (int c = 0; c < 17; c++) grid[r][c] = 0;
        for (int r = 0; r < Math.min(17, board.length); r++)
            for (int c = 0; c < Math.min(17, board[r].length); c++) {
                int v = board[r][c];
                if (v != 0 && cell[r][c]) grid[r][c] = v;
            }
        this.turn = turn;
        this.over = over;
        this.winner = winner;
        history.clear();
    }

    public int campOf(int r, int c) {
        return r >= 0 && r < 17 && c >= 0 && c < 17 ? camp[r][c] : -1;
    }

    @Override
    public boolean resign(int side) {
        if (over) return false;
        over = true;
        winner = 3 - side;
        return true;
    }

    public CheckersGame() {
        for (int r = 0; r < 17; r++) for (int c = 0; c < 17; c++) camp[r][c] = -1;
        for (int q = -4; q <= 4; q++)
            for (int r = -4; r <= 4; r++)
                if (Math.abs(q + r) <= 4) cell[r + 8][q + 8] = true;
        int h1n = 0, h2n = 0;
        // 同一三角形旋转 6 次得到完整六角星；双人使用正对的两个营地（0 与 3）。
        for (int k = 0; k < 6; k++) {
            for (int[] p0 : HOME1_POINTS) {
                int q = p0[0], r = p0[1];
                for (int n = 0; n < k; n++) {
                    int nq = -r, nr = q + r;
                    q = nq;
                    r = nr;
                }
                int row = r + 8, col = q + 8;
                cell[row][col] = true;
                camp[row][col] = k;
                if (k == 0) {
                    home1[h1n][0] = row;
                    home1[h1n][1] = col;
                    h1n++;
                    grid[row][col] = 1;
                } else if (k == 3) {
                    home2[h2n][0] = row;
                    home2[h2n][1] = col;
                    h2n++;
                    grid[row][col] = 2;
                }
            }
        }
        for (int s = 1; s <= 2; s++) {
            int[][] target = s == 1 ? home2 : home1;
            for (int r = 0; r < 17; r++)
                for (int c = 0; c < 17; c++) {
                    if (!cell[r][c]) continue;
                    int idx = r * 17 + c;
                    int best = 99;
                    for (int k = 0; k < 10; k++) {
                        int d = hexDist(r, c, target[k][0], target[k][1]);
                        dist[s - 1][idx][k] = d;
                        if (d < best) best = d;
                    }
                    minTarget[s - 1][idx] = best;
                }
        }
    }

    @Override
    public int rows() {
        return 17;
    }

    @Override
    public int cols() {
        return 17;
    }

    @Override
    public boolean valid(int r, int c) {
        return r >= 0 && r < 17 && c >= 0 && c < 17 && cell[r][c];
    }

    @Override
    public int at(int r, int c) {
        return r >= 0 && r < 17 && c >= 0 && c < 17 ? grid[r][c] : 0;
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
    public boolean sideByValue() {
        return true;
    }

    @Override
    public String label(int type, int side) {
        return "";
    }

    private int hexDist(int r1, int c1, int r2, int c2) {
        int q1 = c1 - 8, a1 = r1 - 8, q2 = c2 - 8, a2 = r2 - 8;
        int dq = q1 - q2, dr = a1 - a2;
        return (Math.abs(dq) + Math.abs(dr) + Math.abs(dq + dr)) / 2;
    }

    @Override
    public List<int[]> moves(int r, int c) {
        List<int[]> out = new ArrayList<>();
        if (over || r < 0 || r > 16 || c < 0 || c > 16) return out;
        int v = grid[r][c];
        if (v == 0 || v != turn) return out;
        int targetCamp = v == 1 ? 3 : 0;
        boolean inTarget = camp[r][c] == targetCamp;
        // 起跳后原格已腾空：连跳/隔空跳的后续跳跃不能再把起跳格当成支点（否则会“越过自己”跳到非法落点）
        grid[r][c] = 0;
        try {
            for (int[] d : DIRS) {
                int nr = r + d[1], nc = c + d[0];
                if (!valid(nr, nc) || grid[nr][nc] != 0) continue;
                if (inTarget && camp[nr][nc] != targetCamp) continue;
                out.add(new int[]{r, c, nr, nc});
            }
            if (rule == 0) {
                boolean[][] seen = new boolean[17][17];
                ArrayDeque<int[]> stack = new ArrayDeque<>();
                stack.push(new int[]{r, c});
                seen[r][c] = true;
                while (!stack.isEmpty()) {
                    int[] cur = stack.pop();
                    boolean curIn = camp[cur[0]][cur[1]] == targetCamp;
                    for (int[] d : DIRS) {
                        int mr = cur[0] + d[1], mc = cur[1] + d[0];
                        int nr = cur[0] + 2 * d[1], nc = cur[1] + 2 * d[0];
                        if (!valid(mr, mc) || !valid(nr, nc)) continue;
                        if (grid[mr][mc] == 0 || grid[nr][nc] != 0) continue;
                        if (seen[nr][nc]) continue;
                        boolean landIn = camp[nr][nc] == targetCamp;
                        if (curIn && !landIn) continue; // 已在目标营内：只能营内移动
                        seen[nr][nc] = true;
                        out.add(new int[]{r, c, nr, nc});
                        // 落入目标营后，后续从该点继续时 curIn=true 只允许营内落点，不能跳出营地
                        stack.push(new int[]{nr, nc});
                    }
                }
            } else if (rule == 2) {
                // 隔空跳（搭桥）：沿 6 个方向的第一枚棋子（己方/对方均可）作支点，
                // 起点与支点相隔 k 个空位，就落到支点另一侧同样相隔 k 个空位的空孔上，可连跳。
                boolean[][] seen = new boolean[17][17];
                ArrayDeque<int[]> stack = new ArrayDeque<>();
                stack.push(new int[]{r, c});
                seen[r][c] = true;
                while (!stack.isEmpty()) {
                    int[] cur = stack.pop();
                    boolean curIn = camp[cur[0]][cur[1]] == targetCamp;
                    for (int[] d : DIRS) {
                        int step = 1;
                        int mr = cur[0] + d[1], mc = cur[1] + d[0];
                        while (valid(mr, mc) && grid[mr][mc] == 0) {
                            step++;
                            mr += d[1];
                            mc += d[0];
                        }
                        if (!valid(mr, mc)) continue; // 该方向没有可作为支点的棋子
                        int nr = cur[0] + 2 * step * d[1], nc = cur[1] + 2 * step * d[0];
                        if (!valid(nr, nc) || grid[nr][nc] != 0) continue;
                        boolean clear = true;
                        for (int k = step + 1; k < 2 * step; k++) {
                            int tr = cur[0] + k * d[1], tc = cur[1] + k * d[0];
                            if (!valid(tr, tc) || grid[tr][tc] != 0) {
                                clear = false;
                                break;
                            }
                        }
                        if (!clear) continue; // 支点另一侧有棋子/出界阻挡，不能起跳
                        boolean landIn = camp[nr][nc] == targetCamp;
                        if (curIn && !landIn) continue; // 已在目标营内：只能营内移动
                        if (seen[nr][nc]) continue;
                        seen[nr][nc] = true;
                        out.add(new int[]{r, c, nr, nc});
                        stack.push(new int[]{nr, nc});
                    }
                }
            }
        } finally {
            grid[r][c] = v;
        }
        return out;
    }

    private boolean won(int side) {
        int[][] target = side == 1 ? home2 : home1;
        for (int k = 0; k < 10; k++)
            if (grid[target[k][0]][target[k][1]] != side) return false;
        return true;
    }

    @Override
    public boolean play(int fr, int fc, int tr, int tc) {
        if (over) return false;
        boolean ok = false;
        for (int[] m : moves(fr, fc)) if (m[2] == tr && m[3] == tc) ok = true;
        if (!ok) return false;
        history.add(new Snap(copyGrid(grid), turn, over, winner));
        int v = grid[fr][fc];
        grid[fr][fc] = 0;
        grid[tr][tc] = v;
        if (won(v)) {
            over = true;
            winner = v;
        }
        turn = 3 - turn;
        return true;
    }

    // ==================== AI：迭代加深 Alpha-Beta + 置换表 + 自适应用时 ====================

    private static final int INF = 1_000_000;
    private static final int MATE = 90000;

    private static final long[][] ZP = new long[3][289];
    private static final long ZS = 0xd1b54a32d192ed03L;

    static {
        Random zr = new Random(20240609L);
        for (int p = 0; p < 3; p++)
            for (int i = 0; i < 289; i++) ZP[p][i] = zr.nextLong();
    }

    // ---- 与五子棋一致的三档规格（包内可见，便于测试缩短预算）----
    long easyBudgetMs = AiProfile.EASY_BUDGET_MS, normalBudgetMs = AiProfile.NORMAL_BUDGET_MS, hardBudgetMs = AiProfile.HARD_BUDGET_MS;
    int easyWidth = AiProfile.EASY_WIDTH, normalWidth = AiProfile.NORMAL_WIDTH, hardWidth = AiProfile.HARD_WIDTH;
    int easyMaxDepth = AiProfile.EASY_MAX_DEPTH, normalMaxDepth = AiProfile.NORMAL_MAX_DEPTH, hardMaxDepth = AiProfile.HARD_MAX_DEPTH;
    boolean adaptiveBudget = true;
    int adaptiveMul = AiProfile.ADAPTIVE_MUL, hardExpandMul = AiProfile.HARD_EXPAND_MUL;
    int adaptiveOpeningMoves = AiProfile.OPENING_MOVES;
    int adaptiveMinDepth = 8;
    int adaptiveEps = 12;

    private int nodeCount, reachedDepth, lastScore;
    private boolean aborted;
    private long deadline, softDeadline, hardDeadline, startTime;
    private int searchWidth = 8;

    private static final int TT_SIZE = 1 << 14, TT_MASK = TT_SIZE - 1;
    private long[] ttKey;
    private int[] ttScore, ttDepth, ttMove, ttFlag;
    private boolean[] ttValid;
    private final int[][] killer = new int[64][2];
    private final int[][] historyHeur = new int[2][8192];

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
        for (int r = 0; r < 17; r++)
            for (int c = 0; c < 17; c++) {
                int v = grid[r][c];
                if (v != 0) h ^= ZP[v][r * 17 + c];
            }
        return h;
    }

    private int encode(int[] m) {
        int from = m[0] * 17 + m[1], to = m[2] * 17 + m[3];
        return (from << 9) | to; // 289 < 512
    }

    private List<int[]> allMoves() {
        List<int[]> all = new ArrayList<>();
        for (int r = 0; r < 17; r++)
            for (int c = 0; c < 17; c++) {
                int v = grid[r][c];
                if (v != 0 && v == turn) all.addAll(moves(r, c));
            }
        return all;
    }

    /** 当前局面下该方离最近空目标孔的最近距离推进和。 */
    private int progress(int side) {
        int[][] target = side == 1 ? home2 : home1;
        int total = 0;
        int done = 0;
        for (int r = 0; r < 17; r++)
            for (int c = 0; c < 17; c++) {
                if (grid[r][c] != side) continue;
                if (camp[r][c] == (side == 1 ? 3 : 0)) {
                    done++;
                    continue;
                }
                int[] ds = dist[side - 1][r * 17 + c];
                int best = 99;
                for (int k = 0; k < 10; k++) {
                    int tr = target[k][0], tc = target[k][1];
                    if (grid[tr][tc] == 0 && ds[k] < best) best = ds[k];
                }
                if (best == 99) {
                    // 目标孔暂时被占满：退回离任意目标孔的距离
                    best = minTarget[side - 1][r * 17 + c];
                }
                total += best;
            }
        return -total * 12 + done * 26;
    }

    private int evaluate() {
        return progress(turn) - progress(3 - turn);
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

        List<CheckersGame> workers = new ArrayList<>();
        List<Integer> termScores = new ArrayList<>();
        if (ParallelRoots.canParallel(root.size())) {
            for (int[] m : root) {
                CheckersGame wk = (CheckersGame) copy();
                wk.ensureTt();
                wk.searchWidth = searchWidth;
                long[] u = wk.apply(m);
                termScores.add(wk.won((int) u[2]) ? MATE - 1 : Integer.MIN_VALUE);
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
                                CheckersGame wk = workers.remove(i);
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
                    long[] u = apply(m);
                    int v = (int) u[2];
                    int sc = won(v) ? MATE - 1 : -search(depth - 1, -INF, -alpha, 1);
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
                    final CheckersGame wk = workers.get(i);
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
        if (depth <= 0) return evaluate();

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
            long[] u = apply(m);
            int mover = (int) u[2];
            int sc = won(mover) ? MATE - ply * 100 : -search(depth - 1, -beta, -alpha, ply + 1);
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
                historyHeur[mover - 1][m[5] & 8191] += depth * depth;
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

    private List<int[]> orderMoves(List<int[]> ms, int ttCode, int ply) {
        int side = turn;
        int targetCamp = side == 1 ? 3 : 0;
        List<int[]> out = new ArrayList<>(ms.size());
        for (int[] m : ms) {
            int sc = 0;
            int code = encode(m);
            if (code == ttCode) sc += 1_000_000;
            int fromIdx = m[0] * 17 + m[1], toIdx = m[2] * 17 + m[3];
            int dFrom = minTarget[side - 1][fromIdx], dTo = minTarget[side - 1][toIdx];
            sc += (dFrom - dTo) * 25;
            if (camp[m[2]][m[3]] == targetCamp) sc += 60;
            if (hexDist(m[0], m[1], m[2], m[3]) > 1) sc += 12;
            if (ply < 64) {
                if (killer[ply][0] == code) sc += 80_000;
                else if (killer[ply][1] == code) sc += 70_000;
            }
            sc += Math.min(50_000, historyHeur[side - 1][code & 8191]);
            out.add(new int[]{m[0], m[1], m[2], m[3], sc, code});
        }
        Collections.sort(out, (a, b) -> {
            int c = Integer.compare(b[4], a[4]);
            return c != 0 ? c : Integer.compare(a[5], b[5]);
        });
        return out;
    }

    /** 搜索用快速落子，返回 {fromIdx,toIdx,piece}。 */
    private long[] apply(int[] m) {
        int from = m[0] * 17 + m[1], to = m[2] * 17 + m[3];
        int v = grid[m[0]][m[1]];
        grid[m[0]][m[1]] = 0;
        grid[m[2]][m[3]] = v;
        turn = 3 - turn;
        return new long[]{from, to, v};
    }

    private void unapply(long[] u) {
        int from = (int) u[0], to = (int) u[1];
        grid[to / 17][to % 17] = 0;
        grid[from / 17][from % 17] = (int) u[2];
        turn = 3 - turn;
    }
}
