package com.lean.board.board;

import com.lean.board.Concurrency;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** 国际象棋：完整走法/将军/将死/王车易位/吃过路兵/升变(自动后)。AI：迭代加深 Alpha-Beta + 置换表 + 自适应用时。 */
public class ChessGame implements SquareGame {

    private final int[][] b = new int[8][8];
    private int turn = 1;
    private boolean over = false;
    private int winner = 0;
    private boolean[] castle = new boolean[4]; // wK,wQ,bK,bQ
    private int ep = -1; // en passant target square index
    private int difficulty = 1;
    private int rule = 0; // 0 标准 / 1 无王车易位
    private final List<Snap> history = new ArrayList<>();

    private static final class Snap {
        final int[][] b;
        final int turn, ep, winner;
        final boolean over;
        final boolean[] castle;

        Snap(int[][] b, int turn, int ep, boolean over, int winner, boolean[] castle) {
            this.b = b;
            this.turn = turn;
            this.ep = ep;
            this.over = over;
            this.winner = winner;
            this.castle = castle;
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

    private void push() {
        int[][] cp = new int[8][8];
        for (int y = 0; y < 8; y++) System.arraycopy(b[y], 0, cp[y], 0, 8);
        history.add(new Snap(cp, turn, ep, over, winner, castle.clone()));
    }

    @Override
    public boolean undo() {
        if (history.isEmpty()) return false;
        Snap s = history.remove(history.size() - 1);
        for (int y = 0; y < 8; y++) System.arraycopy(s.b[y], 0, b[y], 0, 8);
        turn = s.turn;
        ep = s.ep;
        over = s.over;
        winner = s.winner;
        castle = s.castle.clone();
        return true;
    }

    @Override
    public void restore(int[][] board, int turn, boolean over, int winner) {
        for (int y = 0; y < 8; y++) System.arraycopy(board[y], 0, b[y], 0, 8);
        this.turn = turn;
        this.over = over;
        this.winner = winner;
        ep = -1;
        history.clear();
        // 易位权：只有王和对应的车都还在初始位置时才保留
        castle[0] = b[7][4] == 6 && b[7][7] == 4;
        castle[1] = b[7][4] == 6 && b[7][0] == 4;
        castle[2] = b[0][4] == -6 && b[0][7] == -4;
        castle[3] = b[0][4] == -6 && b[0][0] == -4;
    }

    @Override
    public SquareGame copy() {
        ChessGame c = new ChessGame();
        for (int y = 0; y < 8; y++) System.arraycopy(b[y], 0, c.b[y], 0, 8);
        c.turn = turn;
        c.over = over;
        c.winner = winner;
        c.castle = castle.clone();
        c.ep = ep;
        c.difficulty = difficulty;
        c.rule = rule;
        for (Snap sn : history) {
            int[][] cp = new int[8][8];
            for (int y = 0; y < 8; y++) System.arraycopy(sn.b[y], 0, cp[y], 0, 8);
            c.history.add(new Snap(cp, sn.turn, sn.ep, sn.over, sn.winner, sn.castle.clone()));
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

    public ChessGame() {
        int[] back = {4, 2, 3, 5, 6, 3, 2, 4};
        for (int c = 0; c < 8; c++) {
            b[0][c] = -back[c];
            b[1][c] = -1;
            b[6][c] = 1;
            b[7][c] = back[c];
        }
        castle[0] = castle[1] = castle[2] = castle[3] = true;
    }

    @Override
    public int rows() {
        return 8;
    }

    /** 输出给 Stockfish 等 UCI 引擎的 FEN（行 0 为黑方底线 = 第 8 横线）。 */
    @Override
    public String engineFen() {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            int empty = 0;
            for (int c = 0; c < 8; c++) {
                int v = b[r][c];
                if (v == 0) {
                    empty++;
                    continue;
                }
                if (empty > 0) {
                    sb.append(empty);
                    empty = 0;
                }
                char ch = "PNBRQK".charAt(Math.abs(v) - 1);
                sb.append(v > 0 ? ch : Character.toLowerCase(ch));
            }
            if (empty > 0) sb.append(empty);
            if (r < 7) sb.append('/');
        }
        sb.append(turn == 1 ? " w " : " b ");
        String cast = "";
        if (rule == 0) {
            if (castle[0]) cast += "K";
            if (castle[1]) cast += "Q";
            if (castle[2]) cast += "k";
            if (castle[3]) cast += "q";
        }
        sb.append(cast.isEmpty() ? "-" : cast).append(' ');
        if (ep >= 0 && ep < 64) {
            int er = ep / 8, ec = ep % 8;
            sb.append((char) ('a' + ec)).append(8 - er);
        } else {
            sb.append('-');
        }
        sb.append(" 0 1");
        return sb.toString();
    }

    @Override
    public int cols() {
        return 8;
    }

    @Override
    public boolean valid(int r, int c) {
        return r >= 0 && r < 8 && c >= 0 && c < 8;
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
        String[] w = {"", "P", "N", "B", "R", "Q", "K"};
        return w[type];
    }

    private int side(int v) {
        return v > 0 ? 1 : 2;
    }

    private List<int[]> pseudo(int r, int c) {
        List<int[]> out = new ArrayList<>();
        int v = b[r][c];
        if (v == 0) return out;
        int s = side(v), t = Math.abs(v);
        int dir = s == 1 ? -1 : 1;
        if (t == 1) {
            if (valid(r + dir, c) && b[r + dir][c] == 0) {
                out.add(new int[]{r + dir, c});
                int start = s == 1 ? 6 : 1;
                if (r == start && b[r + 2 * dir][c] == 0) out.add(new int[]{r + 2 * dir, c});
            }
            for (int dc : new int[]{-1, 1}) {
                int ny = r + dir, nx = c + dc;
                if (!valid(ny, nx)) continue;
                if (b[ny][nx] != 0 && side(b[ny][nx]) != s) out.add(new int[]{ny, nx});
                else if (ny * 8 + nx == ep) out.add(new int[]{ny, nx});
            }
        } else if (t == 2) {
            for (int[] d : new int[][]{{1, 2}, {2, 1}, {-1, 2}, {-2, 1}, {1, -2}, {2, -1}, {-1, -2}, {-2, -1}})
                addStep(out, r, c, d[0], d[1], s);
        } else if (t == 6) {
            for (int dy = -1; dy <= 1; dy++)
                for (int dc = -1; dc <= 1; dc++)
                    if (dy != 0 || dc != 0) addStep(out, r, c, dy, dc, s);
            // castling
            int home = s == 1 ? 7 : 0;
            if (rule == 0 && r == home && c == 4 && !inCheck(s)) {
                int kingV = s == 1 ? 6 : -6, rookV = s == 1 ? 4 : -4;
                if (castle[s == 1 ? 0 : 2] && b[home][4] == kingV && b[home][7] == rookV
                        && b[home][5] == 0 && b[home][6] == 0
                        && !attacked(home, 5, 3 - s) && !attacked(home, 6, 3 - s)) out.add(new int[]{home, 6});
                if (castle[s == 1 ? 1 : 3] && b[home][4] == kingV && b[home][0] == rookV
                        && b[home][3] == 0 && b[home][2] == 0 && b[home][1] == 0
                        && !attacked(home, 3, 3 - s) && !attacked(home, 2, 3 - s)) out.add(new int[]{home, 2});
            }
        } else {
            int[][] dirs = t == 3 ? new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}
                    : t == 4 ? new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}
                    : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : dirs) {
                int ny = r + d[0], nx = c + d[1];
                while (valid(ny, nx)) {
                    if (b[ny][nx] == 0) out.add(new int[]{ny, nx});
                    else {
                        if (side(b[ny][nx]) != s) out.add(new int[]{ny, nx});
                        break;
                    }
                    ny += d[0];
                    nx += d[1];
                }
            }
        }
        return out;
    }

    private void addStep(List<int[]> out, int r, int c, int dy, int dc, int s) {
        int ny = r + dy, nx = c + dc;
        if (valid(ny, nx) && (b[ny][nx] == 0 || side(b[ny][nx]) != s)) out.add(new int[]{ny, nx});
    }

    private int[] kingPos(int s) {
        for (int y = 0; y < 8; y++)
            for (int x = 0; x < 8; x++)
                if (b[y][x] == (s == 1 ? 6 : -6)) return new int[]{y, x};
        return new int[]{-1, -1};
    }

    private static final int[][] KNIGHT = {{1, 2}, {2, 1}, {-1, 2}, {-2, 1}, {1, -2}, {2, -1}, {-1, -2}, {-2, -1}};

    /** 快速判断 (r,c) 是否被 by 方攻击（从目标格反向扫描，不依赖走子方，比逐子生成走法快一个量级）。 */
    private boolean attacked(int r, int c, int by) {
        int pawn = by == 1 ? 1 : -1;
        int pawnRow = by == 1 ? r + 1 : r - 1;
        if (pawnRow >= 0 && pawnRow < 8) {
            if (c > 0 && b[pawnRow][c - 1] == pawn) return true;
            if (c < 7 && b[pawnRow][c + 1] == pawn) return true;
        }
        int kn = by == 1 ? 2 : -2;
        for (int[] d : KNIGHT) {
            int y = r + d[0], x = c + d[1];
            if (valid(y, x) && b[y][x] == kn) return true;
        }
        int kg = by == 1 ? 6 : -6;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++) {
                if (dy == 0 && dx == 0) continue;
                int y = r + dy, x = c + dx;
                if (valid(y, x) && b[y][x] == kg) return true;
            }
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int y = r + d[0], x = c + d[1];
            while (valid(y, x)) {
                int v = b[y][x];
                if (v != 0) {
                    if (side(v) == by && (Math.abs(v) == 4 || Math.abs(v) == 5)) return true;
                    break;
                }
                y += d[0];
                x += d[1];
            }
        }
        for (int[] d : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            int y = r + d[0], x = c + d[1];
            while (valid(y, x)) {
                int v = b[y][x];
                if (v != 0) {
                    if (side(v) == by && (Math.abs(v) == 3 || Math.abs(v) == 5)) return true;
                    break;
                }
                y += d[0];
                x += d[1];
            }
        }
        return false;
    }

    @Override
    public boolean inCheck(int s) {
        int[] k = kingPos(s);
        return k[0] >= 0 && attacked(k[0], k[1], 3 - s);
    }

    /** 伪合法但走后己方仍被将军（含送将、王走进攻击格等）——用于错棋提示。 */
    @Override
    public boolean wouldSelfCheck(int fr, int fc, int tr, int tc) {
        if (over || !valid(fr, fc) || !valid(tr, tc)) return false;
        int v = b[fr][fc];
        if (v == 0 || side(v) != turn) return false;
        boolean pseudoOk = false;
        for (int[] m : pseudo(fr, fc)) if (m[0] == tr && m[1] == tc) pseudoOk = true;
        if (!pseudoOk) return false;
        int cap = b[tr][tc];
        boolean epCap = Math.abs(v) == 1 && cap == 0 && tr * 8 + tc == ep;
        int savedEp = 0;
        if (epCap) {
            savedEp = b[fr][tc];
            b[fr][tc] = 0;
        }
        b[tr][tc] = v;
        b[fr][fc] = 0;
        boolean bad = inCheck(turn);
        b[fr][fc] = v;
        b[tr][tc] = cap;
        if (epCap) b[fr][tc] = savedEp;
        return bad;
    }

    @Override
    public List<int[]> moves(int r, int c) {
        List<int[]> out = new ArrayList<>();
        if (over || b[r][c] == 0 || side(b[r][c]) != turn) return out;
        for (int[] m : pseudo(r, c)) {
            int v = b[r][c];
            int cap = b[m[0]][m[1]];
            boolean epCap = Math.abs(v) == 1 && b[m[0]][m[1]] == 0 && m[0] * 8 + m[1] == ep;
            int saved = 0;
            if (epCap) {
                saved = b[r][m[1]];
                b[r][m[1]] = 0;
            }
            b[m[0]][m[1]] = v;
            b[r][c] = 0;
            boolean ok = !inCheck(turn);
            b[r][c] = v;
            b[m[0]][m[1]] = cap;
            if (epCap) b[r][m[1]] = saved;
            if (ok) out.add(new int[]{r, c, m[0], m[1]});
        }
        return out;
    }

    private List<int[]> allMoves(int s) {
        List<int[]> out = new ArrayList<>();
        for (int y = 0; y < 8; y++)
            for (int x = 0; x < 8; x++)
                if (b[y][x] != 0 && side(b[y][x]) == s) out.addAll(moves(y, x));
        return out;
    }

    @Override
    public boolean play(int fr, int fc, int tr, int tc) {
        if (over) return false;
        List<int[]> legal = moves(fr, fc);
        boolean ok = false;
        for (int[] m : legal) if (m[2] == tr && m[3] == tc) ok = true;
        if (!ok) return false;
        push();
        int v = b[fr][fc];
        int t = Math.abs(v), s = side(v);
        // ep capture
        if (t == 1 && tr * 8 + tc == ep && b[tr][tc] == 0) b[fr][tc] = 0;
        ep = -1;
        if (t == 1 && Math.abs(tr - fr) == 2) ep = ((fr + tr) / 2) * 8 + fc;
        // castle move rook
        if (t == 6 && Math.abs(tc - fc) == 2) {
            int home = s == 1 ? 7 : 0;
            if (tc == 6) {
                b[home][5] = b[home][7];
                b[home][7] = 0;
            } else {
                b[home][3] = b[home][0];
                b[home][0] = 0;
            }
        }
        if (t == 6) {
            if (s == 1) castle[0] = castle[1] = false;
            else castle[2] = castle[3] = false;
        }
        if (t == 4) {
            if (fr == 7 && fc == 0) castle[1] = false;
            if (fr == 7 && fc == 7) castle[0] = false;
            if (fr == 0 && fc == 0) castle[3] = false;
            if (fr == 0 && fc == 7) castle[2] = false;
        }
        b[tr][tc] = v;
        b[fr][fc] = 0;
        if (tr == 7 && tc == 0) castle[1] = false;
        if (tr == 7 && tc == 7) castle[0] = false;
        if (tr == 0 && tc == 0) castle[3] = false;
        if (tr == 0 && tc == 7) castle[2] = false;
        if (t == 1 && (tr == 0 || tr == 7)) b[tr][tc] = s == 1 ? 5 : -5;
        turn = 3 - turn;
        if (allMoves(turn).isEmpty()) {
            over = true;
            winner = inCheck(turn) ? 3 - turn : 0;
        }
        return true;
    }

    // ==================== AI：迭代加深 Alpha-Beta + 置换表 + 静态搜索 + 自适应用时 ====================

    private static final int INF = 1_000_000;
    private static final int MATE = 90000;

    private static final int[] MATERIAL = {0, 100, 320, 330, 500, 900, 0};

    /** 棋子位置价值表（白方视角，第 0 行是黑方底线；黑方镜像取 7-r）。 */
    private static final int[][] PST = {
            new int[64],
            { // 兵
                    0, 0, 0, 0, 0, 0, 0, 0,
                    50, 50, 50, 50, 50, 50, 50, 50,
                    10, 10, 20, 30, 30, 20, 10, 10,
                    5, 5, 10, 25, 25, 10, 5, 5,
                    0, 0, 0, 20, 20, 0, 0, 0,
                    5, -5, -10, 0, 0, -10, -5, 5,
                    5, 10, 10, -20, -20, 10, 10, 5,
                    0, 0, 0, 0, 0, 0, 0, 0
            },
            { // 马
                    -50, -40, -30, -30, -30, -30, -40, -50,
                    -40, -20, 0, 0, 0, 0, -20, -40,
                    -30, 0, 10, 15, 15, 10, 0, -30,
                    -30, 5, 15, 20, 20, 15, 5, -30,
                    -30, 0, 15, 20, 20, 15, 0, -30,
                    -30, 5, 10, 15, 15, 10, 5, -30,
                    -40, -20, 0, 5, 5, 0, -20, -40,
                    -50, -40, -30, -30, -30, -30, -40, -50
            },
            { // 象
                    -20, -10, -10, -10, -10, -10, -10, -20,
                    -10, 0, 0, 0, 0, 0, 0, -10,
                    -10, 0, 5, 10, 10, 5, 0, -10,
                    -10, 5, 5, 10, 10, 5, 5, -10,
                    -10, 0, 10, 10, 10, 10, 0, -10,
                    -10, 10, 10, 10, 10, 10, 10, -10,
                    -10, 5, 0, 0, 0, 0, 5, -10,
                    -20, -10, -10, -10, -10, -10, -10, -20
            },
            { // 车
                    0, 0, 0, 0, 0, 0, 0, 0,
                    5, 10, 10, 10, 10, 10, 10, 5,
                    -5, 0, 0, 0, 0, 0, 0, -5,
                    -5, 0, 0, 0, 0, 0, 0, -5,
                    -5, 0, 0, 0, 0, 0, 0, -5,
                    -5, 0, 0, 0, 0, 0, 0, -5,
                    -5, 0, 0, 0, 0, 0, 0, -5,
                    0, 0, 0, 5, 5, 0, 0, 0
            },
            { // 后
                    -20, -10, -10, -5, -5, -10, -10, -20,
                    -10, 0, 0, 0, 0, 0, 0, -10,
                    -10, 0, 5, 5, 5, 5, 0, -10,
                    -5, 0, 5, 5, 5, 5, 0, -5,
                    0, 0, 5, 5, 5, 5, 0, -5,
                    -10, 5, 5, 5, 5, 5, 0, -10,
                    -10, 0, 5, 0, 0, 0, 0, -10,
                    -20, -10, -10, -5, -5, -10, -10, -20
            },
            { // 王（中局）
                    -30, -40, -40, -50, -50, -40, -40, -30,
                    -30, -40, -40, -50, -50, -40, -40, -30,
                    -30, -40, -40, -50, -50, -40, -40, -30,
                    -30, -40, -40, -50, -50, -40, -40, -30,
                    -20, -30, -30, -40, -40, -30, -30, -20,
                    -10, -20, -20, -20, -20, -20, -20, -10,
                    20, 20, 0, 0, 0, 0, 20, 20,
                    20, 30, 10, 0, 0, 10, 30, 20
            }
    };

    private static final int[] KING_EG = {
            -50, -40, -30, -20, -20, -30, -40, -50,
            -30, -20, -10, 0, 0, -10, -20, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -40, -30, -10, 0, 0, -10, -30, -40,
            -50, -40, -30, -20, -20, -30, -40, -50
    };

    private static final int[] PAWN_PASSED = {0, 8, 18, 35, 60, 95};

    // 固定种子的 Zobrist 表：仅用于置换表，保证搜索完全确定
    private static final long[][] ZP = new long[13][64];
    private static final long[] ZC = new long[4];
    private static final long ZE = 0x9e3779b97f4a7c15L;
    private static final long ZS = 0xd1b54a32d192ed03L;

    static {
        Random zr = new Random(20240607L);
        for (int p = 0; p < 13; p++)
            for (int i = 0; i < 64; i++) ZP[p][i] = zr.nextLong();
        for (int i = 0; i < 4; i++) ZC[i] = zr.nextLong();
    }

    // ---- 与五子棋一致的三档规格（包内可见，便于测试缩短预算）----
    long easyBudgetMs = AiProfile.EASY_BUDGET_MS, normalBudgetMs = AiProfile.NORMAL_BUDGET_MS, hardBudgetMs = AiProfile.HARD_BUDGET_MS;
    int easyWidth = AiProfile.EASY_WIDTH, normalWidth = AiProfile.NORMAL_WIDTH, hardWidth = AiProfile.HARD_WIDTH;
    int easyMaxDepth = AiProfile.EASY_MAX_DEPTH, normalMaxDepth = AiProfile.NORMAL_MAX_DEPTH, hardMaxDepth = AiProfile.HARD_MAX_DEPTH;
    boolean adaptiveBudget = true;
    int adaptiveMul = AiProfile.ADAPTIVE_MUL, hardExpandMul = AiProfile.HARD_EXPAND_MUL;
    int adaptiveOpeningMoves = AiProfile.OPENING_MOVES;
    int adaptiveMinDepth = 8;
    int adaptiveEps = 45;

    private int nodeCount;
    private int reachedDepth;
    private int lastScore;
    private boolean aborted;
    private long deadline;
    private long softDeadline, hardDeadline;
    private long startTime;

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
        long h = 0;
        for (int r = 0; r < 8; r++)
            for (int c = 0; c < 8; c++) {
                int v = b[r][c];
                if (v != 0) h ^= ZP[v + 6][r * 8 + c];
            }
        if (castle[0]) h ^= ZC[0];
        if (castle[1]) h ^= ZC[1];
        if (castle[2]) h ^= ZC[2];
        if (castle[3]) h ^= ZC[3];
        h ^= ((long) (ep + 2)) * ZE;
        if (turn == 2) h ^= ZS;
        return h;
    }

    private int encode(int[] m) {
        return (((m[0] & 7) << 3 | (m[1] & 7)) << 6) | ((m[2] & 7) << 3) | (m[3] & 7);
    }

    private int[] decode(int code) {
        int to = code & 63, from = (code >> 6) & 63;
        return new int[]{from >> 3, from & 7, to >> 3, to & 7};
    }

    @Override
    public int[] ai() {
        List<int[]> all = allMoves(turn);
        if (all.isEmpty()) return null;
        ensureTt();
        java.util.Arrays.fill(ttValid, false);
        for (int[] k : killer) {
            k[0] = -1;
            k[1] = -1;
        }
        for (int[] h : historyHeur) java.util.Arrays.fill(h, 0);

        // 外部 Stockfish 不可用时的兜底：0/1/2/3 为旧档；大于 3 视为 1–100 百分比强度
        int lv = difficulty;
        if (difficulty > 3) lv = difficulty <= 30 ? 0 : difficulty <= 70 ? 1 : 2;
        long budget = lv == 0 ? easyBudgetMs : lv >= 2 ? hardBudgetMs : normalBudgetMs;
        int width = lv == 0 ? easyWidth : lv >= 2 ? hardWidth : normalWidth;
        int maxDepth = lv == 0 ? easyMaxDepth : lv >= 2 ? hardMaxDepth : normalMaxDepth;

        startTime = System.currentTimeMillis();
        softDeadline = startTime + Math.max(1, budget);
        hardDeadline = adaptiveBudget ? startTime + Math.max(1, budget) * (lv >= 2 ? hardExpandMul : adaptiveMul) : softDeadline;
        deadline = softDeadline;
        aborted = false;
        nodeCount = 0;
        reachedDepth = 0;
        lastScore = 0;
        boolean opening = history.size() < adaptiveOpeningMoves;

        List<int[]> orderedAll = orderMoves(all, -1, 0, true);
        List<int[]> root = new ArrayList<>(orderedAll.subList(0, Math.min(width, orderedAll.size())));
        int[] bestMove = root.get(0);
        int[] prevBest = null;
        int prevScore = 0;
        long prevMs = 0, prevCost = 0;

        // 多线程：每个根着法在独立棋盘副本上并行搜索（共享 alpha 窗口，按根顺序汇总保证确定性）
        List<ChessGame> workers = new ArrayList<>();
        if (ParallelRoots.canParallel(root.size())) {
            for (int[] m : root) {
                ChessGame wk = (ChessGame) copy();
                wk.apply(m);
                wk.ensureTt();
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
                                ChessGame wk = workers.remove(i);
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
                    int[] u = apply(m);
                    int sc = -search(depth - 1, -INF, -alpha, 1);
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
                java.util.concurrent.atomic.AtomicInteger sharedAlpha = new java.util.concurrent.atomic.AtomicInteger(-INF);
                List<java.util.concurrent.Callable<int[]>> tasks = new ArrayList<>();
                final int d = depth;
                final long dl = deadline;
                for (int i = 0; i < workers.size(); i++) {
                    final ChessGame wk = workers.get(i);
                    tasks.add(() -> {
                        wk.deadline = dl;
                        wk.aborted = false;
                        wk.nodeCount = 0;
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

        List<int[]> ms = allMoves(turn);
        if (ms.isEmpty()) return inCheck(turn) ? -MATE + ply * 100 : 0;
        List<int[]> ordered = orderMoves(ms, ttCode, ply, false);
        int best = -INF;
        int bestCode = -1;
        for (int[] m : ordered) {
            int[] u = apply(m);
            int sc = -search(depth - 1, -beta, -alpha, ply + 1);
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
        boolean check = inCheck(turn);
        if (check) {
            if (qply >= 10) return evaluate();
            List<int[]> ms = allMoves(turn);
            if (ms.isEmpty()) return -MATE + ply * 100;
            List<int[]> ordered = orderMoves(ms, -1, Math.min(ply, 63), false);
            int best = -INF;
            for (int[] m : ordered) {
                int[] u = apply(m);
                int sc = -quiesce(-beta, -alpha, ply + 1, qply + 1);
                unapply(u);
                if (aborted) return 0;
                if (sc > best) best = sc;
                if (sc >= beta) return beta;
                if (sc > alpha) alpha = sc;
            }
            return best;
        }
        int stand = evaluate();
        if (qply >= 8) return stand;
        if (stand >= beta) return beta;
        if (stand > alpha) alpha = stand;
        List<int[]> caps = legalCaptures();
        if (caps.isEmpty()) return alpha;
        List<int[]> ordered = orderMoves(caps, -1, Math.min(ply, 63), false);
        for (int[] m : ordered) {
            int[] u = apply(m);
            int sc = -quiesce(-beta, -alpha, ply + 1, qply + 1);
            unapply(u);
            if (aborted) return 0;
            if (sc >= beta) return beta;
            if (sc > alpha) alpha = sc;
        }
        return alpha;
    }

    private List<int[]> legalCaptures() {
        List<int[]> out = new ArrayList<>();
        for (int r = 0; r < 8; r++)
            for (int c = 0; c < 8; c++) {
                int v = b[r][c];
                if (v == 0 || side(v) != turn) continue;
                int t = Math.abs(v);
                for (int[] m : pseudo(r, c)) {
                    int tr = m[0], tc = m[1];
                    int cap = b[tr][tc];
                    boolean epCap = t == 1 && cap == 0 && tr * 8 + tc == ep;
                    boolean promo = t == 1 && (tr == 0 || tr == 7);
                    if (cap == 0 && !epCap && !promo) continue;
                    int saved = 0;
                    if (epCap) {
                        saved = b[r][tc];
                        b[r][tc] = 0;
                    }
                    b[tr][tc] = v;
                    b[r][c] = 0;
                    boolean ok = !inCheck(turn);
                    b[r][c] = v;
                    b[tr][tc] = cap;
                    if (epCap) b[r][tc] = saved;
                    if (ok) out.add(new int[]{r, c, tr, tc});
                }
            }
        return out;
    }

    private List<int[]> orderMoves(List<int[]> ms, int ttCode, int ply, boolean detectChecks) {
        List<int[]> out = new ArrayList<>(ms.size());
        for (int[] m : ms) {
            int sc = 0;
            int code = encode(m);
            if (code == ttCode) sc += 1_000_000;
            int v = b[m[0]][m[1]];
            int cap = b[m[2]][m[3]];
            int t = Math.abs(v);
            if (cap != 0) sc += 100_000 + MATERIAL[Math.abs(cap)] * 10 - MATERIAL[t];
            else if (t == 1 && m[2] * 8 + m[3] == ep) sc += 100_000 + 100 - 100;
            if (t == 1 && (m[2] == 0 || m[2] == 7)) sc += 90_000 + 800;
            if (ply < 64) {
                if (killer[ply][0] == code) sc += 80_000;
                else if (killer[ply][1] == code) sc += 70_000;
            }
            sc += Math.min(50_000, historyHeur[turn - 1][code & 4095]);
            // 安静着法的位置提示：优先中心兵、出子、易位，避免根宽度截断时只剩边兵
            int fr = v > 0 ? m[0] : 7 - m[0], tr = v > 0 ? m[2] : 7 - m[2];
            sc += (PST[t][tr * 8 + m[3]] - PST[t][fr * 8 + m[1]]) * 2;
            if (t == 1 && (m[1] == 3 || m[1] == 4) && history.size() < 20) sc += 28;
            if ((t == 2 || t == 3) && (m[0] == 7 || m[0] == 0)) sc += 22;
            if (t == 6 && Math.abs(m[3] - m[1]) == 2) sc += 90;
            if (detectChecks) {
                int[] u = apply(m);
                if (inCheck(turn)) sc += 6000;
                unapply(u);
            }
            out.add(new int[]{m[0], m[1], m[2], m[3], sc, code});
        }
        Collections.sort(out, (a, b) -> {
            int c = Integer.compare(b[4], a[4]);
            return c != 0 ? c : Integer.compare(a[5], b[5]);
        });
        return out;
    }

    /** 从走子方视角评估局面（百分兵）。 */
    private int evaluate() {
        int white = 0;
        int wb = 0, bb = 0;
        int phase = 0;
        int wPawnMask = 0, bPawnMask = 0;
        for (int r = 0; r < 8; r++)
            for (int c = 0; c < 8; c++) {
                int v = b[r][c];
                if (v == 1) wPawnMask |= 1 << c;
                else if (v == -1) bPawnMask |= 1 << c;
            }
        for (int row = 0; row < 8; row++)
            for (int col = 0; col < 8; col++) {
                int v = b[row][col];
                if (v == 0) continue;
                int t = Math.abs(v);
                if (t == 6) continue;
                int idx = (v > 0 ? row : 7 - row) * 8 + col;
                int sc = MATERIAL[t] + PST[t][idx];
                if (t == 3) {
                    if (v > 0) wb++;
                    else bb++;
                }
                if (t == 1) {
                    int dir = v > 0 ? -1 : 1;
                    int enemyMask = v > 0 ? bPawnMask : wPawnMask;
                    boolean passed = true;
                    for (int dc = -1; dc <= 1; dc++) {
                        int f = col + dc;
                        if (f < 0 || f > 7) continue;
                        if ((enemyMask & (1 << f)) == 0) continue;
                        for (int rr = row + dir; rr >= 0 && rr < 8; rr += dir) {
                            if (b[rr][f] == (v > 0 ? -1 : 1)) {
                                passed = false;
                                break;
                            }
                        }
                        if (!passed) break;
                    }
                    if (passed) {
                        int adv = v > 0 ? 6 - row : row - 1;
                        sc += PAWN_PASSED[Math.max(0, Math.min(5, adv))];
                    }
                }
                if (t == 4) {
                    int own = v > 0 ? wPawnMask : bPawnMask;
                    int opp = v > 0 ? bPawnMask : wPawnMask;
                    boolean ownFile = (own & (1 << col)) != 0;
                    boolean oppFile = (opp & (1 << col)) != 0;
                    if (!ownFile) sc += oppFile ? 9 : 18;
                }
                if (t >= 2 && t <= 5) phase += MATERIAL[t];
                if (v > 0) white += sc;
                else white -= sc;
            }
        int[] wk = kingPos(1), bk = kingPos(2);
        if (wk[0] < 0) return turn == 1 ? -MATE : MATE;
        if (bk[0] < 0) return turn == 1 ? MATE : -MATE;
        boolean endgame = phase < 2600;
        white += kingScore(1, wk[0], wk[1], endgame);
        white -= kingScore(2, bk[0], bk[1], endgame);
        if (wb >= 2) white += 30;
        if (bb >= 2) white -= 30;
        return turn == 1 ? white : -white;
    }

    private int kingScore(int s, int r, int c, boolean endgame) {
        int idx = (s == 1 ? r : 7 - r) * 8 + c;
        int sc = endgame ? KING_EG[idx] : PST[6][idx];
        int dir = s == 1 ? -1 : 1;
        int sr = r + dir;
        if (sr >= 0 && sr < 8) {
            for (int dc = -1; dc <= 1; dc++) {
                int f = c + dc;
                if (f < 0 || f > 7) continue;
                int p = b[sr][f];
                if (p == (s == 1 ? 1 : -1)) sc += endgame ? 6 : 12;
                else if (p == 0) sc -= endgame ? 4 : 10;
            }
        }
        return sc;
    }

    /** 搜索用快速落子（不写历史、不判终局），返回撤销信息。 */
    private int[] apply(int[] m) {
        int fr = m[0], fc = m[1], tr = m[2], tc = m[3];
        int v = b[fr][fc];
        int t = Math.abs(v);
        int s = side(v);
        int cap = b[tr][tc];
        int epSq = -1, epVal = 0;
        if (t == 1 && tr * 8 + tc == ep && b[tr][tc] == 0) {
            epSq = fr * 8 + tc;
            epVal = b[fr][tc];
            b[fr][tc] = 0;
        }
        int oldEp = ep;
        int rookFrom = -1, rookTo = -1;
        if (t == 6 && Math.abs(tc - fc) == 2) {
            int home = s == 1 ? 7 : 0;
            if (tc == 6) {
                rookFrom = home * 8 + 7;
                rookTo = home * 8 + 5;
            } else {
                rookFrom = home * 8;
                rookTo = home * 8 + 3;
            }
            b[rookTo / 8][rookTo % 8] = b[rookFrom / 8][rookFrom % 8];
            b[rookFrom / 8][rookFrom % 8] = 0;
        }
        int mask = (castle[0] ? 1 : 0) | (castle[1] ? 2 : 0) | (castle[2] ? 4 : 0) | (castle[3] ? 8 : 0);
        if (t == 6) {
            if (s == 1) castle[0] = castle[1] = false;
            else castle[2] = castle[3] = false;
        }
        if (t == 4) {
            if (fr == 7 && fc == 0) castle[1] = false;
            if (fr == 7 && fc == 7) castle[0] = false;
            if (fr == 0 && fc == 0) castle[3] = false;
            if (fr == 0 && fc == 7) castle[2] = false;
        }
        if (tr == 7 && tc == 0) castle[1] = false;
        if (tr == 7 && tc == 7) castle[0] = false;
        if (tr == 0 && tc == 0) castle[3] = false;
        if (tr == 0 && tc == 7) castle[2] = false;
        b[tr][tc] = v;
        b[fr][fc] = 0;
        if (t == 1 && (tr == 0 || tr == 7)) b[tr][tc] = s == 1 ? 5 : -5;
        ep = (t == 1 && Math.abs(tr - fr) == 2) ? ((fr + tr) / 2) * 8 + fc : -1;
        turn = 3 - turn;
        return new int[]{fr, fc, tr, tc, v, cap, oldEp, epSq, epVal, rookFrom, rookTo, mask};
    }

    private void unapply(int[] u) {
        int fr = u[0], fc = u[1], tr = u[2], tc = u[3];
        b[fr][fc] = u[4];
        b[tr][tc] = u[5];
        if (u[7] >= 0) b[u[7] / 8][u[7] % 8] = u[8];
        if (u[9] >= 0) {
            b[u[9] / 8][u[9] % 8] = b[u[10] / 8][u[10] % 8];
            b[u[10] / 8][u[10] % 8] = 0;
        }
        ep = u[6];
        castle[0] = (u[11] & 1) != 0;
        castle[1] = (u[11] & 2) != 0;
        castle[2] = (u[11] & 4) != 0;
        castle[3] = (u[11] & 8) != 0;
        turn = 3 - turn;
    }
}
