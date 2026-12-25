package com.lean.board.board;

import com.lean.board.Concurrency;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 围棋：支持 9/13/19 路、中国规则(数子)/日本规则(数目+贴目)、提子、禁自杀、简单打劫、双 pass 终局。 */
public class GoGame implements SquareGame {

    /** 兼容旧代码的默认路数。 */
    public static final int N = 9;

    private final int n;
    private final int[][] b;
    private int turn = 1;
    private boolean over = false;
    private int winner = 0;
    private int passes = 0;
    private String prevBoard = "";
    private int cap1 = 0, cap2 = 0;
    private int rule = 0; // 0 中国规则(数子) / 1 日本规则(数目)
    private int difficulty = 1;
    private int lastR = -1, lastC = -1;
    private double sBlack = 0, sWhite = 0;
    private final List<Snap> history = new ArrayList<>();

    private static final class Snap {
        final int[][] b;
        final int turn, passes, cap1, cap2;
        final boolean over;
        final int winner;
        final String prev;

        Snap(int[][] b, int turn, int passes, int cap1, int cap2, boolean over, int winner, String prev) {
            this.b = b;
            this.turn = turn;
            this.passes = passes;
            this.cap1 = cap1;
            this.cap2 = cap2;
            this.over = over;
            this.winner = winner;
            this.prev = prev;
        }
    }

    public GoGame() {
        this(9);
    }

    public GoGame(int size) {
        n = size == 13 ? 13 : size == 19 ? 19 : 9;
        b = new int[n][n];
    }

    @Override
    public int rows() {
        return n;
    }

    @Override
    public int cols() {
        return n;
    }

    @Override
    public boolean valid(int r, int c) {
        return r >= 0 && r < n && c >= 0 && c < n;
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
        return true;
    }

    @Override
    public boolean sideByValue() {
        return true;
    }

    @Override
    public String label(int type, int side) {
        return "";
    }

    @Override
    public void setDifficulty(int d) {
        difficulty = d;
    }

    @Override
    public void setRule(int rule) {
        this.rule = rule == 1 ? 1 : 0;
    }

    public boolean japaneseRule() {
        return rule == 1;
    }

    private String key() {
        StringBuilder sb = new StringBuilder(n * n);
        for (int[] row : b) for (int v : row) sb.append(v);
        return sb.toString();
    }

    private List<int[]> group(int r, int c, int[][] board, Set<Integer> seen) {
        List<int[]> g = new ArrayList<>();
        List<int[]> stack = new ArrayList<>();
        stack.add(new int[]{r, c});
        seen.add(r * n + c);
        int color = board[r][c];
        while (!stack.isEmpty()) {
            int[] p = stack.remove(stack.size() - 1);
            g.add(p);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int ny = p[0] + d[0], nx = p[1] + d[1];
                if (!valid(ny, nx)) continue;
                int id = ny * n + nx;
                if (seen.contains(id)) continue;
                if (board[ny][nx] == color) {
                    seen.add(id);
                    stack.add(new int[]{ny, nx});
                }
            }
        }
        return g;
    }

    private int liberties(List<int[]> g, int[][] board) {
        Set<Integer> libs = new HashSet<>();
        for (int[] p : g)
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int ny = p[0] + d[0], nx = p[1] + d[1];
                if (valid(ny, nx) && board[ny][nx] == 0) libs.add(ny * n + nx);
            }
        return libs.size();
    }

    /** 试下，返回是否合法（不修改原盘）。 */
    private boolean legal(int r, int c, int color) {
        if (!valid(r, c) || b[r][c] != 0) return false;
        int[][] t = copyBoard();
        t[r][c] = color;
        int opp = 3 - color;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int ny = r + d[0], nx = c + d[1];
            if (valid(ny, nx) && t[ny][nx] == opp) {
                List<int[]> g = group(ny, nx, t, new HashSet<>());
                if (liberties(g, t) == 0) for (int[] p : g) t[p[0]][p[1]] = 0;
            }
        }
        List<int[]> own = group(r, c, t, new HashSet<>());
        if (liberties(own, t) == 0) return false;
        StringBuilder sb = new StringBuilder(n * n);
        for (int[] row : t) for (int v : row) sb.append(v);
        return !sb.toString().equals(prevBoard);
    }

    @Override
    public boolean legalAt(int r, int c) {
        return !over && legal(r, c, turn);
    }

    private int[][] copyBoard() {
        int[][] t = new int[n][n];
        for (int y = 0; y < n; y++) System.arraycopy(b[y], 0, t[y], 0, n);
        return t;
    }

    @Override
    public List<int[]> moves(int r, int c) {
        List<int[]> out = new ArrayList<>();
        if (over) return out;
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++)
                if (legal(y, x, turn)) out.add(new int[]{y, x, y, x});
        return out;
    }

    private void push() {
        history.add(new Snap(copyBoard(), turn, passes, cap1, cap2, over, winner, prevBoard));
    }

    @Override
    public boolean play(int fr, int fc, int tr, int tc) {
        if (over) return false;
        if (fr == -1) { // pass
            push();
            passes++;
            prevBoard = key();
            lastR = -1;
            lastC = -1;
            if (passes >= 2) score();
            turn = 3 - turn;
            return true;
        }
        if (!legal(tr, tc, turn)) return false;
        push();
        String before = key();
        int color = turn;
        b[tr][tc] = color;
        int opp = 3 - color;
        int taken = 0;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int ny = tr + d[0], nx = tc + d[1];
            if (valid(ny, nx) && b[ny][nx] == opp) {
                List<int[]> g = group(ny, nx, b, new HashSet<>());
                if (liberties(g, b) == 0) {
                    for (int[] p : g) b[p[0]][p[1]] = 0;
                    taken += g.size();
                }
            }
        }
        if (taken > 0) {
            if (color == 1) cap1 += taken;
            else cap2 += taken;
        }
        prevBoard = before;
        passes = 0;
        lastR = tr;
        lastC = tc;
        turn = 3 - turn;
        return true;
    }

    @Override
    public boolean undo() {
        if (history.isEmpty()) return false;
        Snap s = history.remove(history.size() - 1);
        for (int y = 0; y < n; y++) System.arraycopy(s.b[y], 0, b[y], 0, n);
        turn = s.turn;
        passes = s.passes;
        cap1 = s.cap1;
        cap2 = s.cap2;
        over = s.over;
        winner = s.winner;
        prevBoard = s.prev;
        sBlack = 0;
        sWhite = 0;
        lastR = -1;
        lastC = -1;
        return true;
    }

    @Override
    public boolean resign(int side) {
        if (over) return false;
        over = true;
        winner = 3 - side;
        return true;
    }

    @Override
    public void restore(int[][] board, int turn, boolean over, int winner) {
        for (int y = 0; y < n; y++) System.arraycopy(board[y], 0, b[y], 0, n);
        this.turn = turn;
        this.over = over;
        this.winner = winner;
        history.clear();
        passes = 0;
        prevBoard = "";
        cap1 = 0;
        cap2 = 0;
        sBlack = 0;
        sWhite = 0;
        lastR = -1;
        lastC = -1;
    }

    @Override
    public SquareGame copy() {
        GoGame c = new GoGame(n);
        for (int y = 0; y < n; y++) System.arraycopy(b[y], 0, c.b[y], 0, n);
        c.turn = turn;
        c.over = over;
        c.winner = winner;
        c.passes = passes;
        c.prevBoard = prevBoard;
        c.cap1 = cap1;
        c.cap2 = cap2;
        c.rule = rule;
        c.difficulty = difficulty;
        c.lastR = lastR;
        c.lastC = lastC;
        c.sBlack = sBlack;
        c.sWhite = sWhite;
        for (Snap sn : history) {
            int[][] cp = new int[n][n];
            for (int y = 0; y < n; y++) System.arraycopy(sn.b[y], 0, cp[y], 0, n);
            c.history.add(new Snap(cp, sn.turn, sn.passes, sn.cap1, sn.cap2, sn.over, sn.winner, sn.prev));
        }
        return c;
    }

    @Override
    public double[] finalScores() {
        if (!over || (sBlack == 0 && sWhite == 0)) return null;
        return new double[]{sBlack, sWhite};
    }

    private void score() {
        over = true;
        int stones1 = 0, stones2 = 0, terr1 = 0, terr2 = 0;
        boolean[][] seen = new boolean[n][n];
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                if (b[y][x] == 1) stones1++;
                else if (b[y][x] == 2) stones2++;
                else if (!seen[y][x]) {
                    List<int[]> stack = new ArrayList<>();
                    List<int[]> region = new ArrayList<>();
                    Set<Integer> border = new HashSet<>();
                    stack.add(new int[]{y, x});
                    seen[y][x] = true;
                    while (!stack.isEmpty()) {
                        int[] p = stack.remove(stack.size() - 1);
                        region.add(p);
                        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                            int ny = p[0] + d[0], nx = p[1] + d[1];
                            if (!valid(ny, nx)) continue;
                            if (b[ny][nx] == 0) {
                                if (!seen[ny][nx]) {
                                    seen[ny][nx] = true;
                                    stack.add(new int[]{ny, nx});
                                }
                            } else border.add(b[ny][nx]);
                        }
                    }
                    if (border.size() == 1) {
                        if (border.contains(1)) terr1 += region.size();
                        else terr2 += region.size();
                    }
                }
            }
        if (japaneseRule()) {
            sBlack = terr1 + cap1;
            sWhite = terr2 + cap2 + 6.5;
        } else {
            sBlack = stones1 + terr1;
            sWhite = stones2 + terr2 + 3.75;
        }
        winner = sBlack > sWhite ? 1 : sWhite > sBlack ? 2 : 0;
    }

    // ==================== AI：迭代加深 Alpha-Beta + 置换表 + 局面/目数评估 + 自适应用时 ====================

    private static final int[][] NB4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] NB8 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final int INF = 1_000_000;

    /** 固定种子 Zobrist：仅用于置换表，保证 AI 完全确定。 */
    private static final long[][] ZP = new long[3][361];
    private static final long ZS = 0xd1b54a32d192ed03L;

    static {
        java.util.Random zr = new java.util.Random(20240611L);
        for (int p = 0; p < 3; p++)
            for (int i = 0; i < 361; i++) ZP[p][i] = zr.nextLong();
    }

    // ---- 与五子棋一致的三档规格（包内可见，便于测试缩短预算）----
    long easyBudgetMs = AiProfile.EASY_BUDGET_MS, normalBudgetMs = AiProfile.NORMAL_BUDGET_MS, hardBudgetMs = AiProfile.HARD_BUDGET_MS;
    int easyWidth = AiProfile.EASY_WIDTH, normalWidth = AiProfile.NORMAL_WIDTH, hardWidth = AiProfile.HARD_WIDTH;
    int easyMaxDepth = AiProfile.EASY_MAX_DEPTH, normalMaxDepth = AiProfile.NORMAL_MAX_DEPTH, hardMaxDepth = AiProfile.HARD_MAX_DEPTH;
    boolean adaptiveBudget = true;
    int adaptiveMul = AiProfile.ADAPTIVE_MUL, hardExpandMul = AiProfile.HARD_EXPAND_MUL;
    int adaptiveOpeningMoves = AiProfile.OPENING_MOVES;
    /** 围棋每层分支极大，迭代深度按实际局面校准：2 层后最佳点稳定即可提前落子。 */
    int adaptiveMinDepth = 4;
    int adaptiveExtendDepth = 4;
    int adaptiveEps = 420; // 目数评估以「百分之一目」为单位，±4.2 目内视为看清

    private int nodeCount, reachedDepth, lastScore;
    private boolean aborted;
    private long deadline, softDeadline, hardDeadline, startTime;

    private static final int TT_SIZE = 1 << 14, TT_MASK = TT_SIZE - 1;
    private long[] ttKey;
    private int[] ttScore, ttDepth, ttMove, ttFlag;
    private boolean[] ttValid;
    private final int[][] killer = new int[64][2];
    private final int[][] historyHeur = new int[2][8192];

    // 评估复用的临时数组
    private int[] evalMark, evalStack, evalInfl;

    public int reachedDepth() {
        return reachedDepth;
    }

    public int lastScore() {
        return lastScore;
    }

    public int lastNodes() {
        return nodeCount;
    }

    private void ensureAiBuffers() {
        if (ttKey == null) {
            ttKey = new long[TT_SIZE];
            ttScore = new int[TT_SIZE];
            ttDepth = new int[TT_SIZE];
            ttMove = new int[TT_SIZE];
            ttFlag = new int[TT_SIZE];
            ttValid = new boolean[TT_SIZE];
        }
        if (evalMark == null) {
            evalMark = new int[n * n];
            evalStack = new int[n * n];
            evalInfl = new int[n * n];
        }
    }

    private long hash() {
        long h = turn == 1 ? 0 : ZS;
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                int v = b[r][c];
                if (v != 0) h ^= ZP[v][r * n + c];
            }
        return h;
    }

    private double estimateDiff(int color) {
        if (evalMark == null) {
            evalMark = new int[n * n];
            evalStack = new int[n * n];
        }
        int stamp = nextMark();
        int stones1 = 0, stones2 = 0, terr1 = 0, terr2 = 0;
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                int v = b[y][x];
                if (v == 1) stones1++;
                else if (v == 2) stones2++;
                else if (evalMark[y * n + x] != stamp) {
                    int top = 0;
                    evalStack[top++] = y * n + x;
                    evalMark[y * n + x] = stamp;
                    int region = 0, border = 0;
                    while (top > 0) {
                        int cur = evalStack[--top];
                        region++;
                        int cy = cur / n, cx = cur % n;
                        for (int[] d : NB4) {
                            int ny = cy + d[0], nx = cx + d[1];
                            if (!valid(ny, nx)) continue;
                            int nv = b[ny][nx];
                            if (nv == 0) {
                                int ni = ny * n + nx;
                                if (evalMark[ni] != stamp) {
                                    evalMark[ni] = stamp;
                                    evalStack[top++] = ni;
                                }
                            } else {
                                border |= nv == 1 ? 1 : 2;
                            }
                        }
                    }
                    if (border == 1) terr1 += region;
                    else if (border == 2) terr2 += region;
                }
            }
        double sBlack, sWhite;
        if (japaneseRule()) {
            sBlack = terr1 + cap1;
            sWhite = terr2 + cap2 + 6.5;
        } else {
            sBlack = stones1 + terr1;
            sWhite = stones2 + terr2 + 3.75;
        }
        return color == 1 ? sBlack - sWhite : sWhite - sBlack;
    }

    private int markCounter = 1;

    private int nextMark() {
        markCounter++;
        if (markCounter == Integer.MAX_VALUE) {
            java.util.Arrays.fill(evalMark, 0);
            markCounter = 2;
        }
        return markCounter;
    }

    /** 某空点是否属于己方围住的「眼位/自空」：小块仅被己方棋子包围的空区不主动填。 */
    private boolean isOwnEyeArea(int sr, int sc, int color) {
        if (b[sr][sc] != 0) return false;
        int limit = n <= 9 ? 12 : 20;
        int[] marks = evalMark;
        int stamp = nextMark();
        int[] stack = evalStack;
        int top = 0, region = 0, border = 0;
        stack[top++] = sr * n + sc;
        marks[sr * n + sc] = stamp;
        while (top > 0) {
            int cur = stack[--top];
            region++;
            if (region > limit) return false;
            int cy = cur / n, cx = cur % n;
            for (int[] d : NB4) {
                int ny = cy + d[0], nx = cx + d[1];
                if (!valid(ny, nx)) continue;
                int nv = b[ny][nx];
                if (nv == 0) {
                    int ni = ny * n + nx;
                    if (marks[ni] != stamp) {
                        marks[ni] = stamp;
                        stack[top++] = ni;
                    }
                } else {
                    border |= nv == 1 ? 1 : 2;
                }
            }
        }
        return border == (color == 1 ? 1 : 2);
    }

    /** 对 b 直接落子（不提 ko），返回 {落点, 提子数, 被提坐标...}；非法（自杀/占位）返回 null。 */
    private int[] simPlay(int r, int c, int color) {
        if (!valid(r, c) || b[r][c] != 0) return null;
        int[] rec = new int[2 + n * n];
        rec[0] = r * n + c;
        b[r][c] = color;
        int opp = 3 - color;
        int cap = 0;
        for (int[] d : NB4) {
            int ny = r + d[0], nx = c + d[1];
            if (!valid(ny, nx) || b[ny][nx] != opp) continue;
            List<int[]> g = group(ny, nx, b, new HashSet<>());
            if (liberties(g, b) == 0) {
                for (int[] p : g) {
                    b[p[0]][p[1]] = 0;
                    rec[2 + cap++] = p[0] * n + p[1];
                }
            }
        }
        List<int[]> own = group(r, c, b, new HashSet<>());
        if (liberties(own, b) == 0) {
            // 还原提子与落子
            for (int i = 0; i < cap; i++) b[rec[2 + i] / n][rec[2 + i] % n] = opp;
            b[r][c] = 0;
            return null;
        }
        rec[1] = cap;
        return rec;
    }

    private void simUndo(int[] rec, int color) {
        int opp = 3 - color;
        b[rec[0] / n][rec[0] % n] = 0;
        int cap = rec[1];
        for (int i = 0; i < cap; i++) {
            int p = rec[2 + i];
            b[p / n][p % n] = opp;
        }
    }

    private int[] starPoints() {
        if (n == 9) return new int[]{4 * 9 + 4, 2 * 9 + 6, 6 * 9 + 2, 2 * 9 + 2, 6 * 9 + 6};
        if (n == 13) return new int[]{6 * 13 + 6, 3 * 13 + 9, 9 * 13 + 3, 3 * 13 + 3, 9 * 13 + 9};
        return new int[]{9 * 19 + 9, 3 * 19 + 3, 3 * 19 + 15, 15 * 19 + 3, 15 * 19 + 15,
                3 * 19 + 9, 9 * 19 + 3, 9 * 19 + 15, 15 * 19 + 9};
    }

    private int posBonus(int r, int c, int stones) {
        int line = Math.min(Math.min(r, c), Math.min(n - 1 - r, n - 1 - c)) + 1;
        int bonus;
        if (stones <= n * 2) {
            int want = n >= 13 ? 4 : 3;
            bonus = Math.max(0, 12 - Math.abs(line - want) * 4);
        } else {
            int want = n >= 13 ? 3 : 2;
            bonus = Math.max(0, 6 - Math.abs(line - want) * 2);
        }
        int mid = (n - 1) / 2;
        bonus += Math.max(0, 8 - (Math.abs(r - mid) + Math.abs(c - mid)));
        if (line == 1) bonus -= n > 9 ? 7 : 3;
        return bonus;
    }

    /**
     * 候选点生成：先按「提子/救子/叫吃 + 邻子/位置」粗排，再对靠前候选试下一手检查气与提子，
     * 返回按评分排序的候选（每项 {r,c,r,c,score,code}）。
     */
    private List<int[]> genCandidates(int color, int width, boolean root) {
        List<int[]> out = new ArrayList<>();
        int opp = 3 - color;
        int stones = 0;
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (b[y][x] != 0) stones++;
        int[] capBonus = new int[n * n];
        int[] rescue = new int[n * n];
        int[] atari = new int[n * n];
        int[][] dirs = NB4;
        boolean[] seen = new boolean[n * n];
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                int v = b[y][x];
                if (v == 0 || seen[y * n + x]) continue;
                List<int[]> g = group(y, x, b, new HashSet<>());
                for (int[] p : g) seen[p[0] * n + p[1]] = true;
                Set<Integer> libs = new HashSet<>();
                for (int[] p : g)
                    for (int[] d : dirs) {
                        int ny = p[0] + d[0], nx = p[1] + d[1];
                        if (valid(ny, nx) && b[ny][nx] == 0) libs.add(ny * n + nx);
                    }
                if (v == opp) {
                    if (libs.size() == 1) for (int id : libs) capBonus[id] += g.size();
                    else if (libs.size() == 2) for (int id : libs) atari[id] += g.size();
                } else {
                    if (libs.size() == 1) for (int id : libs) rescue[id] += g.size();
                }
            }
        boolean[] near = new boolean[n * n];
        if (stones == 0) {
            for (int id : starPoints()) near[id] = true;
        } else {
            int radius = stones < 8 ? 2 : 2;
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++) {
                    if (b[y][x] == 0) continue;
                    for (int dy = -radius; dy <= radius; dy++)
                        for (int dx = -radius; dx <= radius; dx++) {
                            int ny = y + dy, nx = x + dx;
                            if (valid(ny, nx) && b[ny][nx] == 0 && (Math.abs(dy) + Math.abs(dx) <= 2 || Math.abs(dy) <= 1 && Math.abs(dx) <= 1))
                                near[ny * n + nx] = true;
                        }
                }
            if (stones >= 4) {
                for (int id : starPoints()) if (b[id / n][id % n] == 0) near[id] = true;
            }
        }
        int[] pre = new int[n * n];
        List<int[]> pts = new ArrayList<>();
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                int idx = y * n + x;
                if (!near[idx] || b[y][x] != 0) continue;
                if (isOwnEyeArea(y, x, color)) continue;
                int ownAdj = 0, oppAdj = 0;
                for (int[] d : NB4) {
                    int ny = y + d[0], nx = x + d[1];
                    if (!valid(ny, nx)) continue;
                    if (b[ny][nx] == color) ownAdj++;
                    else if (b[ny][nx] == opp) oppAdj++;
                }
                int sc = capBonus[idx] * 120 + rescue[idx] * 80 + atari[idx] * 16;
                sc += ownAdj * 4 + oppAdj * 6 + posBonus(y, x, stones);
                if (lastR >= 0) {
                    int d = Math.abs(y - lastR) + Math.abs(x - lastC);
                    if (d <= 2) sc += 8;
                }
                pre[idx] = sc;
                pts.add(new int[]{y, x, idx});
            }
        java.util.Collections.sort(pts, (a, b) -> {
            int c = Integer.compare(pre[b[2]], pre[a[2]]);
            return c != 0 ? c : Integer.compare(a[2], b[2]);
        });
        int probe = Math.min(pts.size(), width * 2 + 6);
        int[] finalScore = new int[probe];
        for (int i = 0; i < probe; i++) {
            int[] p = pts.get(i);
            int r = p[0], c = p[1];
            int[] rec = simPlay(r, c, color);
            if (rec == null) {
                finalScore[i] = Integer.MIN_VALUE;
                continue;
            }
            List<int[]> own = group(r, c, b, new HashSet<>());
            int libs = liberties(own, b);
            int sc = pre[p[2]] + rec[1] * 160;
            if (libs == 1) sc -= own.size() * 35 + 70;
            else sc += Math.min(libs, 6) * 3;
            simUndo(rec, color);
            finalScore[i] = sc;
        }
        List<int[]> chosen = new ArrayList<>();
        for (int i = 0; i < probe; i++) {
            if (finalScore[i] == Integer.MIN_VALUE) continue;
            int[] p = pts.get(i);
            chosen.add(new int[]{p[0], p[1], p[0], p[1], finalScore[i], p[2]});
        }
        java.util.Collections.sort(chosen, (a, b) -> {
            int c = Integer.compare(b[4], a[4]);
            return c != 0 ? c : Integer.compare(a[5], b[5]);
        });
        for (int i = 0; i < chosen.size() && i < width; i++) out.add(chosen.get(i));
        return out;
    }

    private int evaluateGo(int color) {
        int score = (int) Math.round(estimateDiff(color) * 100);
        // 己方棋子位置感
        int pos = 0;
        int stones = 0;
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (b[y][x] != 0) stones++;
        // 影响力图：附近有己方子为正向，附近有对方子为负向
        java.util.Arrays.fill(evalInfl, 0);
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                int v = b[y][x];
                if (v == 0) continue;
                int sign = v == 1 ? 1 : -1;
                pos += sign * posBonus(y, x, stones) * 3;
                for (int dy = -2; dy <= 2; dy++)
                    for (int dx = -2; dx <= 2; dx++) {
                        int dist = Math.abs(dy) + Math.abs(dx);
                        if (dist > 2 || dist == 0) continue;
                        int ny = y + dy, nx = x + dx;
                        if (!valid(ny, nx) || b[ny][nx] != 0) continue;
                        evalInfl[ny * n + nx] += sign * (dist == 1 ? 3 : 1);
                    }
            }
        int inflDiff = 0;
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                if (b[y][x] != 0) continue;
                int inf = evalInfl[y * n + x];
                if (inf >= 3) inflDiff++;
                else if (inf <= -3) inflDiff--;
            }
        // 棋块安全：一口气（打吃）重罚，两口气轻罚
        int quality = 0;
        boolean[] seen = new boolean[n * n];
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                int v = b[y][x];
                if (v == 0 || seen[y * n + x]) continue;
                List<int[]> g = group(y, x, b, new HashSet<>());
                for (int[] p : g) seen[p[0] * n + p[1]] = true;
                int libs = liberties(g, b);
                int sign = v == 1 ? 1 : -1;
                int q;
                if (libs == 1) q = -(g.size() * 120 + 180);
                else if (libs == 2) q = -(g.size() * 12);
                else q = Math.min(libs, 5) * 3;
                quality += sign * q;
            }
        int blackTerms = pos + inflDiff * 45 + quality;
        // score 已按 color 视角（黑或白领先），blackTerms 固定为黑方角度
        return color == 1 ? score + blackTerms : score - blackTerms;
    }

    @Override
    public int[] ai() {
        if (over) return null;
        ensureAiBuffers();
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
        boolean opening = countStones() < adaptiveOpeningMoves;

        List<int[]> cand = genCandidates(turn, width, true);
        List<int[]> root = new ArrayList<>();
        for (int[] m : cand) {
            if (legal(m[0], m[1], turn)) root.add(m);
        }
        if (passes >= 1) {
            // 对手刚停一手：按规则估算若我方不输（领先）就直接停一手，双方连续停手终局，避免单方面铺满棋盘
            if (root.isEmpty() || estimateDiff(turn) > 0) return new int[]{-1, -1, -1, -1};
        }
        if (root.isEmpty()) return new int[]{-1, -1, -1, -1};

        int[] bestMove = root.get(0);
        int[] prevBest = null;
        int prevScore = 0;
        long prevMs = 0, prevCost = 0;

        List<GoGame> workers = new ArrayList<>();
        if (ParallelRoots.canParallel(root.size())) {
            int rootColor = turn;
            for (int[] m : root) {
                GoGame wk = (GoGame) copy();
                wk.ensureAiBuffers();
                if (wk.simPlay(m[0], m[1], rootColor) == null) continue;
                workers.add(wk);
            }
            if (workers.size() != root.size()) workers.clear();
        }

        for (int depth = 1; depth <= maxDepth; depth++) {
            if (depth > 1 && prevBest != null) {
                for (int i = 0; i < root.size(); i++) {
                    if (root.get(i)[0] == prevBest[0] && root.get(i)[1] == prevBest[1]) {
                        if (i > 0) {
                            root.remove(i);
                            root.add(0, prevBest);
                            if (!workers.isEmpty()) {
                                GoGame wk = workers.remove(i);
                                workers.add(0, wk);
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
                    int[] rec = simPlay(m[0], m[1], turn);
                    if (rec == null) continue;
                    int sc = -searchGo(depth - 1, -INF, -alpha, 3 - turn, 1);
                    simUndo(rec, turn);
                    if (aborted) break;
                    if (sc > curScore) {
                        curScore = sc;
                        curBest = m;
                    }
                    if (sc > alpha) alpha = sc;
                }
            } else {
                final int rootColor = turn;
                final int d = depth;
                final long dl = deadline;
                java.util.concurrent.atomic.AtomicInteger sharedAlpha = new java.util.concurrent.atomic.AtomicInteger(-INF);
                List<java.util.concurrent.Callable<int[]>> tasks = new ArrayList<>();
                for (int i = 0; i < workers.size(); i++) {
                    final GoGame wk = workers.get(i);
                    tasks.add(() -> {
                        wk.deadline = dl;
                        wk.aborted = false;
                        wk.nodeCount = 0;
                        int a = sharedAlpha.get();
                        int sc = -wk.searchGo(d - 1, -INF, -a, 3 - rootColor, 1);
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
            long now = System.currentTimeMillis();
            long nowMs = now - startTime;
            long stepCost = Math.max(1, nowMs - prevMs);
            boolean same = prevBest != null && curBest != null && prevBest[0] == curBest[0] && prevBest[1] == curBest[1];
            int diff = prevBest == null ? Integer.MAX_VALUE : Math.abs(curScore - prevScore);
            boolean calm = same && diff <= adaptiveEps;
            if (adaptiveBudget) {
                if (depth >= adaptiveMinDepth && calm) break;
                if (depth >= adaptiveExtendDepth && !calm && !opening) {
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

    private int searchGo(int depth, int alpha, int beta, int color, int ply) {
        if (aborted) return 0;
        if ((++nodeCount & 15) == 0 && System.currentTimeMillis() > deadline) {
            aborted = true;
            return 0;
        }
        if (depth <= 0) return evaluateGo(color);

        long key = hash() ^ (color == 1 ? 0 : ZS);
        int origAlpha = alpha;
        int ttCode = -1;
        int idx = (int) (key & TT_MASK);
        if (ttValid[idx] && ttKey[idx] == key) {
            ttCode = ttMove[idx];
            int s = ttScore[idx];
            if (ttDepth[idx] >= depth) {
                int fl = ttFlag[idx];
                if (fl == 1) return s;
                if (fl == 2 && s >= beta) return beta;
                if (fl == 3 && s <= alpha) return alpha;
            }
        }

        int width = difficulty == 0 ? easyWidth : difficulty >= 2 ? hardWidth : normalWidth;
        List<int[]> ordered = genCandidates(color, width, false);
        if (ordered.isEmpty()) return evaluateGo(color);
        // 置换表着法前置
        if (ttCode >= 0) {
            for (int i = 0; i < ordered.size(); i++) {
                if (ordered.get(i)[5] == ttCode) {
                    int[] hm = ordered.remove(i);
                    ordered.add(0, hm);
                    break;
                }
            }
        }
        int best = -INF;
        int bestCode = -1;
        for (int i = 0; i < ordered.size(); i++) {
            int[] m = ordered.get(i);
            int[] rec = simPlay(m[0], m[1], color);
            if (rec == null) continue;
            int sc = -searchGo(depth - 1, -beta, -alpha, 3 - color, ply + 1);
            simUndo(rec, color);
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
                historyHeur[color - 1][m[5] & 8191] += depth * depth;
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

    private int countStones() {
        int c = 0;
        for (int[] row : b) for (int v : row) if (v != 0) c++;
        return c;
    }

    private boolean onEdge(int r, int c) {
        return r == 0 || c == 0 || r == n - 1 || c == n - 1;
    }
}
