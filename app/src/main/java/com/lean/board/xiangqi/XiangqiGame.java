package com.lean.board.xiangqi;

import com.lean.board.Concurrency;

import java.util.ArrayList;
import java.util.List;

/**
 * 中国象棋（精简版）：完整走子规则 + 三级本地 AI + 存档序列化。
 *
 * 棋盘：10 行 × 9 列（行 0 在最上=黑方底线，行 9 在最下=红方底线），
 * 坐标 index = r * 9 + c。红方先行，红兵向上（行号减小），黑卒向下（行号增大）。
 *
 * 规则：马蹩腿、象塞眼且不过河、士/将不出九宫、炮隔一子吃、兵过河可横走、
 * 将帅不可照面（对脸）、将死或困毙（无合法着法）判负、60 回合无吃子判和、
 * 同一局面三次重复判和。不含长将/长捉的复杂裁判规则。
 *
 * 棋子编码：红方 = 类型 1..7，黑方 = 类型 | 8（9..15）。colorOf(p) = (p>>3)&1（0 红，1 黑）。
 *
 * AI：迭代加深 Negamax + Alpha-Beta/PVS + 置换表(Zobrist) + 杀手/历史启发 +
 *     静态搜索(吃子延伸) + 增量评估（子力价值 + 位置分）+ 根节点多线程动态分发，
 *     并带自适应用时（简单 0.5s / 正常 1.2s / 困难无固定时限，看清了提前落子、关键手加时）。
 */
public class XiangqiGame {

    public static final int ROWS = 10, COLS = 9, SQUARES = 90;
    public static final int EMPTY = 0;
    /** 颜色：0 = 红方，1 = 黑方。 */
    public static final int RED = 0, BLACK = 1;

    /** 棋子类型（与颜色位组合成棋子编码）。 */
    public static final int KING = 1, ADVISOR = 2, ELEPHANT = 3, HORSE = 4, ROOK = 5, CANNON = 6, PAWN = 7;

    /** 难度：0 简单，1 正常，2 困难。 */
    public static final int EASY = 0, NORMAL = 1, HARD = 2;

    public static int piece(int type, int color) {
        return type | (color << 3);
    }

    public static int typeOf(int p) {
        return p & 7;
    }

    public static int colorOf(int p) {
        return (p >> 3) & 1;
    }

    private static final int MATE = 10_000_000;
    private static final int INF = 20_000_000;
    private static final int MAX_PLY = 64;
    /** 连续 120 个半回合（60 回合）双方都没有吃子 -> 判和。 */
    static final int DRAW_PLY_LIMIT = 120;

    // ==================== 对局状态 ====================

    /** 棋盘：90 格，0 为空，否则为棋子编码。 */
    public int[] board = new int[SQUARES];
    /** 轮到谁走：RED / BLACK。 */
    public int side = RED;
    public boolean over = false;
    /** 胜方：RED=0 / BLACK=1；-1 表示未分胜负或和棋。 */
    public int winner = -1;
    /** 1 = 双人同屏，2 = 人机对战（玩家执红，AI 执黑）。 */
    public int mode = 0;
    public int difficulty = NORMAL;
    /** 人机模式下玩家执子（RED/BLACK），AI 执另一色 */
    public int humanSide = RED;

    /** 走子历史：每项 {fromRow, fromCol, toRow, toCol}。 */
    public List<int[]> history = new ArrayList<>();
    /** 与 history 平行：{耗时ms, 深度, 节点, 评分}；人工着法深度记 -1。 */
    public List<int[]> moveInfo = new ArrayList<>();
    /** 内部：与 history 平行 {from, to, piece, captured}，用于悔棋恢复。 */
    private List<int[]> undoStack = new ArrayList<>();
    /** 每个局面（走完一步之后、轮到 side 走）的 Zobrist key，用于三次重复判和。 */
    private List<Long> positionKeys = new ArrayList<>();
    public int noCapturePlies = 0;

    // ==================== 增量状态（由 rebuildState 维护） ====================
    long zhash;
    int redKing = -1, blackKing = -1;
    int scoreRed = 0, scoreBlack = 0;

    // ==================== 搜索参数（包内可见，便于测试覆盖） ====================

    int easyMaxDepth = 2;
    long easyBudgetMs = 500;

    int normalMaxDepth = 12;
    long normalBudgetMs = 1200;

    int hardMaxDepth = 30;
    long hardBudgetMs = 1500;

    // ---- 自适应用时 ----
    /** 简单/正常：软预算到点后最多放宽到 预算 × adaptiveMul。 */
    static int adaptiveMul = 2;
    /** 困难：最多放宽到 预算 × hardExpandMul（1500ms × 10 = 15 秒安全阀）。 */
    static int hardExpandMul = 10;
    /** 允许“提前收手”的最小深度。 */
    static int adaptiveMinDepth = 5;
    /** 相邻两层评分差 ≤ 此值（单位：1 兵=100）且最佳着法相同，才算“看清了”。 */
    static int adaptiveEps = 30;
    /** 开局保护：总手数少于这个数时不启用“关键手加时”，避免开局磨蹭。 */
    static int adaptiveOpeningMoves = 6;
    /** true = 开启自适应用时（测试可关）。 */
    boolean adaptiveBudget = true;
    /** 软/硬截止的绝对时刻（并行路径自适应用）。 */
    private long softDeadlineMs, hardDeadlineMs;

    // ==================== 搜索运行时字段 ====================
    private int nodeCount;
    private long deadline;
    private boolean aborted;
    private int reachedDepth;
    private int lastScore;
    private int[][] killers = new int[MAX_PLY][2];
    private int[][] hist = new int[2][SQUARES * SQUARES];

    /** 根节点并行搜索线程数：0 = 按 CPU 核数自动（封顶 8）。 */
    static int searchThreads = 0;

    private static int autoWorkers() {
        int c = Runtime.getRuntime().availableProcessors();
        if (c <= 1) return 1;
        return Math.min(8, c);
    }

    private int workerCount() {
        return searchThreads > 0 ? searchThreads : autoWorkers();
    }

    private static final java.util.concurrent.ExecutorService SEARCH_POOL =
            java.util.concurrent.Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "xiangqi-search");
                t.setDaemon(true);
                return t;
            });

    // ==================== 置换表（静态共享，key = zhash ^ side） ====================
    static final int TT_SIZE = 1 << 18;
    static final int TT_MASK = TT_SIZE - 1;
    static final long[] TT_KEY = new long[TT_SIZE];
    static final byte[] TT_FLAG = new byte[TT_SIZE]; // 0 空 / 1 精确 / 2 下界 / 3 上界
    static final byte[] TT_DEPTH = new byte[TT_SIZE];
    static final int[] TT_VAL = new int[TT_SIZE];
    static final int[] TT_MOVE = new int[TT_SIZE];
    static final byte TT_EXACT = 1, TT_LOWER = 2, TT_UPPER = 3;

    /** 清空置换表（测试/基准用）。 */
    static void clearSearchCache() {
        java.util.Arrays.fill(TT_FLAG, (byte) 0);
    }

    // ==================== Zobrist 与评估表 ====================
    private static final long[][] ZOBRIST = new long[SQUARES][16];
    private static final long SIDE_KEY;

    static {
        java.util.Random rnd = new java.util.Random(20261221L);
        for (int s = 0; s < SQUARES; s++)
            for (int p = 1; p < 16; p++) ZOBRIST[s][p] = rnd.nextLong();
        SIDE_KEY = rnd.nextLong();
    }

    /** 基础子力价值（1 兵 = 100）。 */
    static final int[] PIECE_VAL = {0, 10000, 200, 200, 400, 900, 450, 100};
    /** PST[棋子编码][格子] = 子力价值 + 位置分；黑方按上下镜像取红方表。 */
    private static final int[][] PST = new int[16][SQUARES];

    static {
        for (int t = 1; t <= 7; t++) {
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    int v = PIECE_VAL[t] + posBonus(t, r, c);
                    PST[piece(t, RED)][r * COLS + c] = v;
                    PST[piece(t, BLACK)][(ROWS - 1 - r) * COLS + c] = v;
                }
            }
        }
    }

    /** 位置分（红方视角，行 0 = 敌方底线，行 9 = 己方底线）。 */
    private static int posBonus(int t, int r, int c) {
        int adv = 9 - r;                    // 过河推进程度 0..9
        int center = 4 - Math.abs(c - 4);   // 距中路 0..4
        switch (t) {
            case KING:
                return r == 9 ? 0 : (r == 8 ? -30 : -60);
            case ADVISOR:
                return 0;
            case ELEPHANT:
                return 0;
            case HORSE:
                return adv * 4 + center * 8 - 12;
            case ROOK:
                return adv * 3 + center * 5;
            case CANNON:
                return adv * 2 + center * 6;
            case PAWN: {
                int[] pr = {50, 70, 80, 70, 50, 15, 0, 0, 0, 0};
                int b = pr[r];
                if (r <= 4) b += center * 5; // 过河兵越靠中路越有用
                return b;
            }
            default:
                return 0;
        }
    }

    // ==================== 初始化 / 重置 ====================

    public XiangqiGame() {
        reset();
    }

    /** 摆好初始局面（红方先行）。 */
    public void reset() {
        java.util.Arrays.fill(board, 0);
        int[] back = {ROOK, HORSE, ELEPHANT, ADVISOR, KING, ADVISOR, ELEPHANT, HORSE, ROOK};
        for (int c = 0; c < COLS; c++) board[0 * COLS + c] = piece(back[c], BLACK);
        board[2 * COLS + 1] = piece(CANNON, BLACK);
        board[2 * COLS + 7] = piece(CANNON, BLACK);
        for (int c = 0; c < COLS; c += 2) board[3 * COLS + c] = piece(PAWN, BLACK);
        for (int c = 0; c < COLS; c++) board[9 * COLS + c] = piece(back[c], RED);
        board[7 * COLS + 1] = piece(CANNON, RED);
        board[7 * COLS + 7] = piece(CANNON, RED);
        for (int c = 0; c < COLS; c += 2) board[6 * COLS + c] = piece(PAWN, RED);

        history.clear();
        moveInfo.clear();
        undoStack.clear();
        positionKeys.clear();
        side = RED;
        over = false;
        winner = -1;
        noCapturePlies = 0;
        rebuildState();
        positionKeys.add(positionKey());
    }

    /** 根据当前 board 重算 zhash / 将帅位置 / 双方评估总分。 */
    void rebuildState() {
        zhash = 0;
        redKing = -1;
        blackKing = -1;
        scoreRed = 0;
        scoreBlack = 0;
        for (int s = 0; s < SQUARES; s++) {
            int p = board[s];
            if (p == 0) continue;
            zhash ^= ZOBRIST[s][p];
            if ((p & 7) == KING) {
                if (colorOf(p) == RED) redKing = s;
                else blackKing = s;
            }
            if (colorOf(p) == RED) scoreRed += PST[p][s];
            else scoreBlack += PST[p][s];
        }
    }

    private long positionKey() {
        return zhash ^ (side == BLACK ? SIDE_KEY : 0L);
    }

    // ==================== 走子 / 撤销（搜索用，假定着法伪合法） ====================

    /** 落子并返回被吃棋子（0 表示空）。若吃到将/帅则返回将/帅编码，调用方须立即 unmake。 */
    int makeMove(int mv, int side) {
        int from = mv >> 7;
        int to = mv & 127;
        int moving = board[from];
        int cap = board[to];
        zhash ^= ZOBRIST[from][moving] ^ ZOBRIST[to][moving];
        if (cap != 0) zhash ^= ZOBRIST[to][cap];
        board[to] = moving;
        board[from] = 0;
        if ((moving & 7) == KING) {
            if (side == RED) redKing = to;
            else blackKing = to;
        }
        if (side == RED) {
            scoreRed += PST[moving][to] - PST[moving][from];
            if (cap != 0) scoreBlack -= PST[cap][to];
        } else {
            scoreBlack += PST[moving][to] - PST[moving][from];
            if (cap != 0) scoreRed -= PST[cap][to];
        }
        if (cap != 0 && (cap & 7) == KING) {
            if (side == RED) blackKing = -1;
            else redKing = -1;
        }
        return cap;
    }

    void unmakeMove(int mv, int side, int cap) {
        int from = mv >> 7;
        int to = mv & 127;
        int moving = board[to];
        board[from] = moving;
        board[to] = cap;
        zhash ^= ZOBRIST[from][moving] ^ ZOBRIST[to][moving];
        if (cap != 0) zhash ^= ZOBRIST[to][cap];
        if ((moving & 7) == KING) {
            if (side == RED) redKing = from;
            else blackKing = from;
        }
        if (cap != 0 && (cap & 7) == KING) {
            if (side == RED) blackKing = to;
            else redKing = to;
        }
        if (side == RED) {
            scoreRed += PST[moving][from] - PST[moving][to];
            if (cap != 0) scoreBlack += PST[cap][to];
        } else {
            scoreBlack += PST[moving][from] - PST[moving][to];
            if (cap != 0) scoreRed += PST[cap][to];
        }
    }

    // ==================== 将军判断 ====================

    private static final int[] DR4 = {-1, 1, 0, 0};
    private static final int[] DC4 = {0, 0, -1, 1};
    private static final int[] HDR = {-2, -2, -1, -1, 1, 1, 2, 2};
    private static final int[] HDC = {-1, 1, -2, 2, -2, 2, -1, 1};

    /**
     * side 方的将/帅是否正被攻击（含“将帅照面”）。
     * 同时被用作“该局面是否合法”的判据：走后自己被将军 = 非法着法。
     */
    public boolean inCheck(int side) {
        int k = (side == RED) ? redKing : blackKing;
        if (k < 0) return false;
        int kr = k / COLS, kc = k % COLS;
        int enemy = side ^ 1;

        // 1) 直线：车 / 炮 / 对脸将
        for (int d = 0; d < 4; d++) {
            int dr = DR4[d], dc = DC4[d];
            int r = kr + dr, c = kc + dc;
            int count = 0;
            while (r >= 0 && r < ROWS && c >= 0 && c < COLS) {
                int p = board[r * COLS + c];
                if (p != 0) {
                    count++;
                    if (count == 1) {
                        if (colorOf(p) == enemy) {
                            int t = p & 7;
                            if (t == ROOK) return true;
                            if (t == KING && dc == 0) return true; // 将帅照面
                        }
                    } else if (count == 2) {
                        if (colorOf(p) == enemy && (p & 7) == CANNON) return true;
                        break;
                    }
                }
                r += dr;
                c += dc;
            }
        }

        // 2) 马（看马腿）
        for (int i = 0; i < 8; i++) {
            int hr = kr + HDR[i], hc = kc + HDC[i];
            if (hr < 0 || hr >= ROWS || hc < 0 || hc >= COLS) continue;
            int p = board[hr * COLS + hc];
            if (p != 0 && colorOf(p) == enemy && (p & 7) == HORSE) {
                int lr, lc;
                if (Math.abs(HDR[i]) == 2) {
                    lr = hr - HDR[i] / 2;
                    lc = hc;
                } else {
                    lr = hr;
                    lc = hc - HDC[i] / 2;
                }
                if (board[lr * COLS + lc] == 0) return true;
            }
        }

        // 3) 兵/卒
        if (side == RED) {
            // 黑卒向下（行 +1）走：上方一格有黑卒
            if (kr - 1 >= 0 && board[(kr - 1) * COLS + kc] == piece(PAWN, BLACK)) return true;
            // 黑卒过河（行 >= 5）后可横走
            if (kr >= 5) {
                if (kc - 1 >= 0 && board[kr * COLS + kc - 1] == piece(PAWN, BLACK)) return true;
                if (kc + 1 < COLS && board[kr * COLS + kc + 1] == piece(PAWN, BLACK)) return true;
            }
        } else {
            // 红兵向上（行 -1）走：下方一格有红兵
            if (kr + 1 < ROWS && board[(kr + 1) * COLS + kc] == piece(PAWN, RED)) return true;
            if (kr <= 4) {
                if (kc - 1 >= 0 && board[kr * COLS + kc - 1] == piece(PAWN, RED)) return true;
                if (kc + 1 < COLS && board[kr * COLS + kc + 1] == piece(PAWN, RED)) return true;
            }
        }
        return false;
    }

    // ==================== 着法生成 ====================

    private int addMove(int[] out, int n, int from, int to, int side, boolean capturesOnly) {
        int q = board[to];
        if (q != 0 && colorOf(q) == side) return n; // 不能吃己方
        if (capturesOnly && q == 0) return n;
        out[n] = (from << 7) | to;
        return n + 1;
    }

    /**
     * 生成 side 方的伪合法着法（走后可能留下己方被将军，由调用方过滤）。
     * capturesOnly = true 时只生成吃子着法（静态搜索用）。
     */
    int genMoves(int side, int[] out, boolean capturesOnly) {
        int n = 0;
        for (int s = 0; s < SQUARES; s++) {
            int p = board[s];
            if (p == 0 || colorOf(p) != side) continue;
            int r = s / COLS, c = s % COLS;
            int t = p & 7;

            if (t == KING) {
                int rMin = (side == RED) ? 7 : 0;
                int rMax = (side == RED) ? 9 : 2;
                for (int i = 0; i < 4; i++) {
                    int nr = r + DR4[i], nc = c + DC4[i];
                    if (nr < rMin || nr > rMax || nc < 3 || nc > 5) continue;
                    n = addMove(out, n, s, nr * COLS + nc, side, capturesOnly);
                }
                // 飞将：同列对脸时可将吃对方将（正常对局不会出现，用于搜索中“吃掉暴露的将”）
                int step = (side == RED) ? -1 : 1;
                int rr = r + step;
                while (rr >= 0 && rr < ROWS) {
                    int q = board[rr * COLS + c];
                    if (q != 0) {
                        if ((q & 7) == KING && colorOf(q) != side) {
                            n = addMove(out, n, s, rr * COLS + c, side, capturesOnly);
                        }
                        break;
                    }
                    rr += step;
                }
            } else if (t == ADVISOR) {
                int rMin = (side == RED) ? 7 : 0;
                int rMax = (side == RED) ? 9 : 2;
                for (int dr = -1; dr <= 1; dr += 2) {
                    for (int dc = -1; dc <= 1; dc += 2) {
                        int nr = r + dr, nc = c + dc;
                        if (nr < rMin || nr > rMax || nc < 3 || nc > 5) continue;
                        n = addMove(out, n, s, nr * COLS + nc, side, capturesOnly);
                    }
                }
            } else if (t == ELEPHANT) {
                for (int dr = -2; dr <= 2; dr += 4) {
                    for (int dc = -2; dc <= 2; dc += 4) {
                        int nr = r + dr, nc = c + dc;
                        if (nr < 0 || nr >= ROWS || nc < 0 || nc >= COLS) continue;
                        if (board[(r + dr / 2) * COLS + (c + dc / 2)] != 0) continue; // 塞象眼
                        if (side == RED) {
                            if (nr < 5) continue; // 红相不过河
                        } else {
                            if (nr > 4) continue; // 黑象不过河
                        }
                        n = addMove(out, n, s, nr * COLS + nc, side, capturesOnly);
                    }
                }
            } else if (t == HORSE) {
                for (int i = 0; i < 8; i++) {
                    int nr = r + HDR[i], nc = c + HDC[i];
                    if (nr < 0 || nr >= ROWS || nc < 0 || nc >= COLS) continue;
                    int lr, lc;
                    if (Math.abs(HDR[i]) == 2) {
                        lr = r + HDR[i] / 2;
                        lc = c;
                    } else {
                        lr = r;
                        lc = c + HDC[i] / 2;
                    }
                    if (board[lr * COLS + lc] != 0) continue; // 蹩马腿
                    n = addMove(out, n, s, nr * COLS + nc, side, capturesOnly);
                }
            } else if (t == ROOK) {
                for (int d = 0; d < 4; d++) {
                    int nr = r + DR4[d], nc = c + DC4[d];
                    while (nr >= 0 && nr < ROWS && nc >= 0 && nc < COLS) {
                        int q = board[nr * COLS + nc];
                        if (q == 0) {
                            if (!capturesOnly) out[n++] = (s << 7) | (nr * COLS + nc);
                        } else {
                            if (colorOf(q) != side) out[n++] = (s << 7) | (nr * COLS + nc);
                            break;
                        }
                        nr += DR4[d];
                        nc += DC4[d];
                    }
                }
            } else if (t == CANNON) {
                for (int d = 0; d < 4; d++) {
                    int nr = r + DR4[d], nc = c + DC4[d];
                    boolean screen = false;
                    while (nr >= 0 && nr < ROWS && nc >= 0 && nc < COLS) {
                        int q = board[nr * COLS + nc];
                        if (!screen) {
                            if (q == 0) {
                                if (!capturesOnly) out[n++] = (s << 7) | (nr * COLS + nc);
                            } else {
                                screen = true; // 找到炮架
                            }
                        } else {
                            if (q != 0) {
                                if (colorOf(q) != side) out[n++] = (s << 7) | (nr * COLS + nc);
                                break;
                            }
                        }
                        nr += DR4[d];
                        nc += DC4[d];
                    }
                }
            } else if (t == PAWN) {
                int step = (side == RED) ? -1 : 1;
                int nr = r + step;
                if (nr >= 0 && nr < ROWS) {
                    n = addMove(out, n, s, nr * COLS + c, side, capturesOnly);
                }
                boolean crossed = (side == RED) ? r <= 4 : r >= 5;
                if (crossed) {
                    if (c - 1 >= 0) n = addMove(out, n, s, r * COLS + c - 1, side, capturesOnly);
                    if (c + 1 < COLS) n = addMove(out, n, s, r * COLS + c + 1, side, capturesOnly);
                }
            }
        }
        return n;
    }

    /** 生成 side 方的全部合法着法（过滤走后己方被将军 / 吃将的着法）。 */
    int genLegalMoves(int side, int[] out) {
        int[] tmp = new int[128];
        int n = genMoves(side, tmp, false);
        int m = 0;
        for (int i = 0; i < n; i++) {
            int mv = tmp[i];
            int cap = makeMove(mv, side);
            boolean ok = ((cap & 7) != KING) && !inCheck(side);
            unmakeMove(mv, side, cap);
            if (ok) out[m++] = mv;
        }
        return m;
    }

    /** side 方是否还有至少一步合法着法（将死 / 困毙判定）。 */
    public boolean hasLegalMove(int side) {
        int[] tmp = new int[128];
        return genLegalMoves(side, tmp) > 0;
    }

    /** 从 (r,c) 出发的所有合法目标点列表，每项 {toRow, toCol}（界面高亮用）。 */
    public List<int[]> legalMovesFrom(int r, int c) {
        List<int[]> out = new ArrayList<>();
        if (over || !inBoard(r, c)) return out;
        int from = r * COLS + c;
        int p = board[from];
        if (p == 0 || colorOf(p) != side) return out;
        int[] buf = new int[128];
        int n = genLegalMoves(side, buf);
        for (int i = 0; i < n; i++) {
            int mv = buf[i];
            if ((mv >> 7) != from) continue;
            int to = mv & 127;
            out.add(new int[]{to / COLS, to % COLS});
        }
        return out;
    }

    public boolean inBoard(int r, int c) {
        return r >= 0 && r < ROWS && c >= 0 && c < COLS;
    }

    // ==================== 玩家 / 对局操作 ====================

    /** 校验 (fr,fc)->(tr,tc) 是否为当前 side 的合法着法；合法返回编码后的着法，否则 0。 */
    private int encodeLegalMove(int fr, int fc, int tr, int tc) {
        if (!inBoard(fr, fc) || !inBoard(tr, tc)) return 0;
        if (fr == tr && fc == tc) return 0;
        int from = fr * COLS + fc, to = tr * COLS + tc;
        int p = board[from];
        if (p == 0 || colorOf(p) != side) return 0;
        int mv = (from << 7) | to;
        int[] buf = new int[128];
        int n = genMoves(side, buf, false);
        boolean found = false;
        for (int i = 0; i < n; i++) {
            if (buf[i] == mv) {
                found = true;
                break;
            }
        }
        if (!found) return 0;
        int cap = makeMove(mv, side);
        boolean ok = ((cap & 7) != KING) && !inCheck(side);
        unmakeMove(mv, side, cap);
        return ok ? mv : 0;
    }

    public boolean canPlay(int fr, int fc, int tr, int tc) {
        return !over && encodeLegalMove(fr, fc, tr, tc) != 0;
    }

    /** 走法本身符合棋子走子规则，但走后己方将/帅仍被将军（送将）——用于错棋提示。 */
    public boolean wouldSelfCheck(int fr, int fc, int tr, int tc) {
        if (over || !inBoard(fr, fc) || !inBoard(tr, tc) || (fr == tr && fc == tc)) return false;
        int from = fr * COLS + fc, to = tr * COLS + tc;
        int p = board[from];
        if (p == 0 || colorOf(p) != side) return false;
        int mv = (from << 7) | to;
        int[] buf = new int[128];
        int n = genMoves(side, buf, false);
        boolean found = false;
        for (int i = 0; i < n; i++) if (buf[i] == mv) { found = true; break; }
        if (!found) return false;
        int cap = makeMove(mv, side);
        boolean bad = inCheck(side);
        unmakeMove(mv, side, cap);
        return bad;
    }

    /** 走一步棋。非法（不是你的子、走法不合规则、走后自己被将军）返回 false。 */
    public boolean play(int fr, int fc, int tr, int tc) {
        if (over) return false;
        int mv = encodeLegalMove(fr, fc, tr, tc);
        if (mv == 0) return false;
        int from = mv >> 7, to = mv & 127;
        int p = board[from];
        int cap = makeMove(mv, side);
        history.add(new int[]{fr, fc, tr, tc});
        moveInfo.add(new int[]{0, -1, 0, 0});
        undoStack.add(new int[]{from, to, p, cap});
        if (cap != 0) noCapturePlies = 0;
        else noCapturePlies++;

        int mover = side;
        side ^= 1;
        positionKeys.add(positionKey());

        if (!hasLegalMove(side)) {
            over = true;
            winner = mover; // 将死或困毙，均判负
        } else if (noCapturePlies >= DRAW_PLY_LIMIT || countCurrentKey() >= 3) {
            over = true;
            winner = -1; // 和棋
        }
        return true;
    }

    private int countCurrentKey() {
        long k = positionKeys.get(positionKeys.size() - 1);
        int cnt = 0;
        for (int i = 0; i < positionKeys.size(); i++) {
            if (positionKeys.get(i) == k) cnt++;
        }
        return cnt;
    }

    /** 记录最近一手（AI）的搜索开销，供棋谱导出。 */
    public void markLastMove(int ms, int depth, int nodes, int score) {
        if (moveInfo.isEmpty()) return;
        moveInfo.set(moveInfo.size() - 1, new int[]{ms, depth, nodes, score});
    }

    /** 悔棋：人机模式下撤两着（AI 的 + 你的），双人模式撤一着。 */
    public boolean undo() {
        if (history.isEmpty()) return false;
        // 人机模式：轮到玩家（红方）走时，撤掉 AI 的上一着 + 自己的上一着；AI 还在思考时只撤自己这一着
        int steps = (mode == 2 && side == humanSide && history.size() >= 2) ? 2 : 1;
        for (int i = 0; i < steps && !history.isEmpty(); i++) {
            int[] u = undoStack.remove(undoStack.size() - 1);
            int from = u[0], to = u[1], p = u[2], cap = u[3];
            board[from] = p;
            board[to] = cap;
            history.remove(history.size() - 1);
            if (!moveInfo.isEmpty()) moveInfo.remove(moveInfo.size() - 1);
            if (positionKeys.size() > 1) positionKeys.remove(positionKeys.size() - 1);
        }
        rebuildState();
        side = (history.size() % 2 == 0) ? RED : BLACK;
        over = false;
        winner = -1;
        int nc = 0;
        for (int i = undoStack.size() - 1; i >= 0; i--) {
            if (undoStack.get(i)[3] != 0) break;
            nc++;
        }
        noCapturePlies = nc;
        return true;
    }

    // ==================== AI 入口 ====================

    /** AI 替当前行棋方走一步，返回 {fromRow, fromCol, toRow, toCol}；无棋可走返回 null。 */
    public int[] aiMove() {
        return aiMove(side);
    }

    /** 指定颜色走一步（双 AI 自对弈 / 测试用）。 */
    public int[] aiMove(int color) {
        if (over) return null;
        switch (difficulty) {
            case EASY:
                return searchMove(color, easyMaxDepth, easyBudgetMs);
            case HARD:
                return searchMove(color, hardMaxDepth, hardBudgetMs);
            default:
                return searchMove(color, normalMaxDepth, normalBudgetMs);
        }
    }

    private static int[] decode(int mv) {
        int from = mv >> 7, to = mv & 127;
        return new int[]{from / COLS, from % COLS, to / COLS, to % COLS};
    }

    private static boolean isMateScore(int v) {
        return v >= MATE - 1000 || v <= -MATE + 1000;
    }

    // ==================== 搜索：根节点 ====================

    private void sortPairs(int[] moves, int[] scores, int n) {
        for (int i = 1; i < n; i++) {
            int mv = moves[i], sc = scores[i];
            int j = i - 1;
            while (j >= 0 && scores[j] < sc) {
                moves[j + 1] = moves[j];
                scores[j + 1] = scores[j];
                j--;
            }
            moves[j + 1] = mv;
            scores[j + 1] = sc;
        }
    }

    /** 根着法初始排序：先看吃子（被吃子价值高、用子价值低的靠前）。 */
    private void orderRootInitial(int[] moves, int[] scores, int n) {
        for (int i = 0; i < n; i++) {
            int mv = moves[i];
            int victim = board[mv & 127];
            if (victim != 0) {
                scores[i] = 1_000_000 + PIECE_VAL[victim & 7] * 32 - PIECE_VAL[board[mv >> 7] & 7];
            } else {
                scores[i] = 0;
            }
        }
        sortPairs(moves, scores, n);
    }

    int[] searchMove(int color, int maxDepth, long budgetMs) {
        int[] rootMoves = new int[128];
        int rootCount = genLegalMoves(color, rootMoves);
        if (rootCount == 0) return null;

        long t0 = System.currentTimeMillis();
        long softDeadline = t0 + budgetMs;
        long hardDeadline = adaptiveBudget
                ? t0 + budgetMs * (difficulty == HARD ? hardExpandMul : adaptiveMul)
                : softDeadline;
        softDeadlineMs = softDeadline;
        hardDeadlineMs = hardDeadline;
        deadline = softDeadline;
        aborted = false;
        nodeCount = 0;
        reachedDepth = 0;
        lastScore = 0;
        java.util.Arrays.fill(killers[0], 0);

        if (rootCount == 1) {
            reachedDepth = 1;
            return decode(rootMoves[0]);
        }

        int[] rootScores = new int[128];
        orderRootInitial(rootMoves, rootScores, rootCount);

        int workers = workerCount();
        if (workers > 1) {
            return searchParallel(color, maxDepth, rootMoves, rootCount, workers, t0, softDeadline, hardDeadline);
        }

        // ---------- 单线程迭代加深 ----------
        int opp = color ^ 1;
        int bestMove = rootMoves[0];
        int prevBestMove = 0, prevScore = 0;
        long prevMs = 0, prevCost = 0;
        boolean opening = history.size() < adaptiveOpeningMoves;

        for (int depth = 1; depth <= maxDepth; depth++) {
            int alpha = -INF;
            int bestAtDepth = 0;
            int bestScore = -INF;
            for (int i = 0; i < rootCount; i++) {
                int mv = rootMoves[i];
                int cap = makeMove(mv, color);
                int v;
                if (i == 0) {
                    v = -negamax(depth - 1, -INF, INF, 1, opp);
                } else {
                    v = -negamax(depth - 1, -alpha - 1, -alpha, 1, opp);
                    if (v > alpha && !aborted) v = -negamax(depth - 1, -INF, -alpha, 1, opp);
                }
                unmakeMove(mv, color, cap);
                if (aborted) break;
                rootScores[i] = v;
                if (v > bestScore) {
                    bestScore = v;
                    bestAtDepth = mv;
                }
                if (v > alpha) alpha = v;
            }
            if (aborted || bestAtDepth == 0) break; // 丢弃未完成的一轮，保留上一层结果
            bestMove = bestAtDepth;
            reachedDepth = depth;
            lastScore = bestScore;
            sortPairs(rootMoves, rootScores, rootCount);
            if (Math.abs(bestScore) >= MATE - 100) break; // 已算到必胜 / 必败
            if (depth >= maxDepth) break;

            if (adaptiveBudget) {
                long nowMs = System.currentTimeMillis() - t0;
                long cost = Math.max(1, nowMs - prevMs);
                boolean sameMove = prevBestMove == bestMove;
                int diff = prevBestMove == 0 ? Integer.MAX_VALUE : Math.abs(bestScore - prevScore);
                boolean calm = sameMove && diff <= adaptiveEps;
                // 1) 早停：看清了，提前落子
                if (depth >= adaptiveMinDepth && calm) break;
                // 2) 延时：还摇摆的“关键手”，若下一层估计装不进软预算 -> 放宽到硬截止
                if (depth >= 4 && !calm && !opening) {
                    double ratio = prevCost > 0 ? Math.min(5.0, Math.max(1.5, (double) cost / prevCost)) : 2.5;
                    long est = (long) (cost * ratio);
                    long remainSoft = softDeadline - System.currentTimeMillis();
                    long remainHard = hardDeadline - System.currentTimeMillis();
                    if (est > remainSoft) {
                        if (est <= remainHard && deadline < hardDeadline) deadline = hardDeadline;
                        else break;
                    }
                }
                prevBestMove = bestMove;
                prevScore = bestScore;
                prevMs = nowMs;
                prevCost = cost;
            } else {
                prevBestMove = bestMove;
                prevScore = bestScore;
            }
        }
        return decode(bestMove);
    }

    // ==================== 搜索：并行（根节点动态分发） ====================

    private java.util.concurrent.atomic.AtomicInteger sharedAlpha;
    private java.util.concurrent.atomic.AtomicInteger sharedCursor;
    private int[] sharedRoot;
    private int sharedRootCount;
    private RootResult rootRes;

    private static final class RootResult {
        final int move;
        final int score;
        final long key;

        RootResult(int move, int score, long key) {
            this.move = move;
            this.score = score;
            this.key = key;
        }
    }

    /** 并行 worker 的一轮：从共享游标逐个领取根着法来搜，直到领完或超时。 */
    void searchRootDynamic(int color, int depth) {
        int opp = color ^ 1;
        int alpha = -INF;
        int bestScore = -INF;
        long bestKey = Long.MIN_VALUE;
        int bestMove = 0;
        int n = sharedRootCount;
        int[] rm = sharedRoot;
        java.util.concurrent.atomic.AtomicInteger sa = sharedAlpha;
        while (!aborted) {
            int k = sharedCursor.getAndIncrement();
            if (k >= n) break;
            int mv = rm[k];
            int cap = makeMove(mv, color);
            int v;
            int a = alpha;
            if ((cap & 7) == KING) {
                v = MATE - 1;
            } else {
                if (sa != null) {
                    int ga = sa.get();
                    if (ga > a) a = ga;
                }
                v = -negamax(depth - 1, -INF, -a, 1, opp);
                if (sa != null && v > a) Concurrency.raiseMax(sa, v);
            }
            unmakeMove(mv, color, cap);
            if (aborted) break;
            boolean bound = (sa != null && v <= a); // 被共享 alpha 截断的只是上界，排序时略降
            long key = ((long) v << 10) - (bound ? 1024 : 0) + (1023 - Math.min(k, 1023));
            if (key > bestKey) {
                bestKey = key;
                bestScore = v;
                bestMove = mv;
            }
            if (v > alpha) alpha = v;
        }
        rootRes = (bestMove == 0) ? null : new RootResult(bestMove, bestScore, bestKey);
    }

    private XiangqiGame forkWorker() {
        XiangqiGame w = new XiangqiGame();
        w.board = board.clone();
        w.zhash = zhash;
        w.redKing = redKing;
        w.blackKing = blackKing;
        w.scoreRed = scoreRed;
        w.scoreBlack = scoreBlack;
        w.side = side;
        w.deadline = deadline;
        w.aborted = false;
        w.nodeCount = 0;
        w.killers = new int[MAX_PLY][2];
        w.hist = new int[2][SQUARES * SQUARES];
        return w;
    }

    private int[] searchParallel(int color, int maxDepth, int[] rootMoves, int rootCount,
                                 int workers, long t0, long softDeadline, long hardDeadline) {
        int w = Math.min(workers, rootCount);
        XiangqiGame[] ws = new XiangqiGame[w];
        ws[0] = this;
        for (int i = 1; i < w; i++) ws[i] = forkWorker();
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger cursor = new java.util.concurrent.atomic.AtomicInteger(0);

        int bestMove = rootMoves[0];
        int prevBestMove = 0, prevScore = 0;
        long prevMs = 0, prevCost = 0;
        long nodesTotal = 0;
        boolean opening = history.size() < adaptiveOpeningMoves;

        for (int depth = 1; depth <= maxDepth; depth++) {
            java.util.concurrent.atomic.AtomicInteger sa = new java.util.concurrent.atomic.AtomicInteger(-INF);
            cursor.set(0);
            this.sharedAlpha = sa;
            this.sharedCursor = cursor;
            this.sharedRoot = rootMoves;
            this.sharedRootCount = rootCount;
            this.nodeCount = 0;
            this.aborted = false;
            this.rootRes = null;
            futures.clear();
            final int curDepth = depth;
            for (int i = 1; i < w; i++) {
                final XiangqiGame wk = ws[i];
                wk.sharedAlpha = sa;
                wk.sharedCursor = cursor;
                wk.sharedRoot = rootMoves;
                wk.sharedRootCount = rootCount;
                wk.deadline = deadline;
                wk.nodeCount = 0;
                wk.aborted = false;
                wk.rootRes = null;
                futures.add(SEARCH_POOL.submit(() -> wk.searchRootDynamic(color, curDepth)));
            }
            this.searchRootDynamic(color, depth);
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
            bestMove = best.move;
            reachedDepth = depth;
            lastScore = best.score;
            // 把最佳着法挪到队首，下一层更早提升共享 alpha
            for (int i = 0; i < rootCount; i++) {
                if (rootMoves[i] == bestMove) {
                    for (int j = i; j > 0; j--) rootMoves[j] = rootMoves[j - 1];
                    rootMoves[0] = bestMove;
                    break;
                }
            }
            if (Math.abs(best.score) >= MATE - 100) break;
            if (depth >= maxDepth) break;

            if (adaptiveBudget) {
                long nowMs = System.currentTimeMillis() - t0;
                long cost = Math.max(1, nowMs - prevMs);
                boolean sameMove = prevBestMove == bestMove;
                int diff = prevBestMove == 0 ? Integer.MAX_VALUE : Math.abs(best.score - prevScore);
                boolean calm = sameMove && diff <= adaptiveEps;
                if (depth >= adaptiveMinDepth && calm) break;
                if (depth >= 4 && !calm && !opening) {
                    double ratio = prevCost > 0 ? Math.min(5.0, Math.max(1.5, (double) cost / prevCost)) : 2.5;
                    long est = (long) (cost * ratio);
                    long remainSoft = softDeadlineMs - System.currentTimeMillis();
                    long remainHard = hardDeadlineMs - System.currentTimeMillis();
                    if (est > remainSoft) {
                        if (est <= remainHard && deadline < hardDeadlineMs) deadline = hardDeadlineMs;
                        else break;
                    }
                }
                prevBestMove = bestMove;
                prevScore = best.score;
                prevMs = nowMs;
                prevCost = cost;
            } else {
                prevBestMove = bestMove;
                prevScore = best.score;
            }
        }
        this.sharedAlpha = null;
        this.sharedCursor = null;
        this.sharedRoot = null;
        this.sharedRootCount = 0;
        this.nodeCount = (int) Math.min(nodesTotal, Integer.MAX_VALUE);
        return decode(bestMove);
    }

    // ==================== 搜索：Negamax / 静态搜索 ====================

    private int evalSide(int side) {
        return side == RED ? (scoreRed - scoreBlack) : (scoreBlack - scoreRed);
    }

    /** 着法排序：置换表着法 > 吃子(MVV-LVA) > 杀手 > 历史。 */
    private void orderMoves(int[] moves, int[] scores, int n, int side, int ttMove, int ply) {
        int k1 = killers[ply][0], k2 = killers[ply][1];
        for (int i = 0; i < n; i++) {
            int mv = moves[i];
            int sc;
            if (mv == ttMove) {
                sc = 1 << 28;
            } else {
                int to = mv & 127;
                int victim = board[to];
                if (victim != 0) {
                    sc = 1_000_000 + PIECE_VAL[victim & 7] * 32 - PIECE_VAL[board[mv >> 7] & 7];
                } else if (mv == k1) {
                    sc = 900_000;
                } else if (mv == k2) {
                    sc = 800_000;
                } else {
                    sc = hist[side][(mv >> 7) * SQUARES + to];
                    if (sc > 700_000) sc = 700_000;
                }
            }
            scores[i] = sc;
        }
        sortPairs(moves, scores, n);
    }

    private int negamax(int depth, int alpha, int beta, int ply, int side) {
        nodeCount++;
        if ((nodeCount & 511) == 0 && System.currentTimeMillis() > deadline) aborted = true;
        if (aborted) return 0;
        if (ply >= MAX_PLY - 1) return evalSide(side);

        long key = zhash ^ (side == BLACK ? SIDE_KEY : 0L);
        int idx = (int) (key & TT_MASK);
        int ttMove = 0;
        if (TT_FLAG[idx] != 0 && TT_KEY[idx] == key) {
            ttMove = TT_MOVE[idx];
            if (TT_DEPTH[idx] >= depth) {
                int v = TT_VAL[idx];
                int f = TT_FLAG[idx];
                if (f == TT_EXACT) return v;
                if (f == TT_LOWER && v >= beta) return v;
                if (f == TT_UPPER && v <= alpha) return v;
            }
        }

        if (depth <= 0) {
            if (inCheck(side)) {
                depth = 1; // 被将军：延伸一层，避免在“被将死”的前一步断线
            } else {
                return quiesce(alpha, beta, ply, side);
            }
        }

        int alphaOrig = alpha;
        int[] moves = new int[128];
        int[] scores = new int[128];
        int n = genMoves(side, moves, false);
        orderMoves(moves, scores, n, side, ttMove, ply);

        int best = -INF;
        int bestMove = 0;
        int legal = 0;
        for (int i = 0; i < n; i++) {
            int mv = moves[i];
            int from = mv >> 7, to = mv & 127;
            int cap = makeMove(mv, side);
            if ((cap & 7) == KING) { // 对方留下暴露的将：直接吃将
                unmakeMove(mv, side, cap);
                return MATE - ply;
            }
            if (inCheck(side)) { // 走后己方被将军：非法着法
                unmakeMove(mv, side, cap);
                continue;
            }
            legal++;
            int v;
            if (legal == 1) {
                v = -negamax(depth - 1, -beta, -alpha, ply + 1, side ^ 1);
            } else {
                v = -negamax(depth - 1, -alpha - 1, -alpha, ply + 1, side ^ 1);
                if (v > alpha && v < beta && !aborted) {
                    v = -negamax(depth - 1, -beta, -alpha, ply + 1, side ^ 1);
                }
            }
            unmakeMove(mv, side, cap);
            if (aborted) return 0;
            if (v > best) {
                best = v;
                bestMove = mv;
                if (v > alpha) {
                    alpha = v;
                    if (alpha >= beta) {
                        if (cap == 0 && ply < MAX_PLY) { // 安静着法引发剪枝 -> 杀手/历史
                            int k1 = killers[ply][0];
                            if (k1 != mv) {
                                killers[ply][1] = k1;
                                killers[ply][0] = mv;
                            }
                            int hi = hist[side][from * SQUARES + to] + depth * depth;
                            if (hi > 500_000) hi = 500_000;
                            hist[side][from * SQUARES + to] = hi;
                        }
                        break;
                    }
                }
            }
        }
        if (legal == 0) return -MATE + ply; // 将死或困毙

        if (!isMateScore(best)) {
            int flag = best <= alphaOrig ? TT_UPPER : (best >= beta ? TT_LOWER : TT_EXACT);
            if (TT_FLAG[idx] == 0 || TT_KEY[idx] == key || TT_DEPTH[idx] <= depth) {
                TT_KEY[idx] = key;
                TT_DEPTH[idx] = (byte) depth;
                TT_VAL[idx] = best;
                TT_FLAG[idx] = (byte) flag;
                TT_MOVE[idx] = bestMove;
            }
        }
        return best;
    }

    /** 静态搜索：只走吃子（被将军时走全部应将着法），避免“吃一半断线”的视野效应。 */
    private int quiesce(int alpha, int beta, int ply, int side) {
        nodeCount++;
        if ((nodeCount & 511) == 0 && System.currentTimeMillis() > deadline) aborted = true;
        if (aborted) return 0;
        if (ply >= MAX_PLY - 2) return evalSide(side);

        boolean inChk = inCheck(side);
        if (!inChk) {
            int stand = evalSide(side);
            if (stand >= beta) return stand;
            if (stand > alpha) alpha = stand;
        }
        int[] moves = new int[128];
        int[] scores = new int[128];
        int n = genMoves(side, moves, !inChk);
        for (int i = 0; i < n; i++) {
            int mv = moves[i];
            int victim = board[mv & 127];
            if (victim != 0) {
                scores[i] = 1_000_000 + PIECE_VAL[victim & 7] * 32 - PIECE_VAL[board[mv >> 7] & 7];
            } else {
                scores[i] = 0;
            }
        }
        sortPairs(moves, scores, n);
        for (int i = 0; i < n; i++) {
            int mv = moves[i];
            int cap = makeMove(mv, side);
            if ((cap & 7) == KING) {
                unmakeMove(mv, side, cap);
                return MATE - ply;
            }
            if (inCheck(side)) {
                unmakeMove(mv, side, cap);
                continue;
            }
            int v = -quiesce(-beta, -alpha, ply + 1, side ^ 1);
            unmakeMove(mv, side, cap);
            if (aborted) return 0;
            if (v >= beta) return v;
            if (v > alpha) alpha = v;
        }
        return alpha;
    }

    // ==================== 搜索信息（测试 / 棋谱用） ====================

    public int reachedDepth() {
        return reachedDepth;
    }

    public int lastScore() {
        return lastScore;
    }

    public int lastNodes() {
        return nodeCount;
    }

    // ==================== 存档序列化 ====================

    /**
     * 格式：
     * X1
     * mode,difficulty
     * fr,fc,tr,tc;fr,fc,tr,tc;...
     */
    public String serialize() {
        StringBuilder sb = new StringBuilder();
        sb.append("X2\n");
        sb.append(mode).append(',').append(difficulty).append(',').append(humanSide).append('\n');
        for (int i = 0; i < history.size(); i++) {
            int[] m = history.get(i);
            if (i > 0) sb.append(';');
            sb.append(m[0]).append(',').append(m[1]).append(',').append(m[2]).append(',').append(m[3]);
        }
        return sb.toString();
    }

    /** 解析存档；内容非法时返回 null。着法按顺序重放，胜负与回合自动推导。 */
    public static XiangqiGame deserialize(String text) {
        if (text == null) return null;
        try {
            String[] lines = text.split("\n");
            if (lines.length < 2) return null;
            String ver = lines[0].trim();
            if (!"X1".equals(ver) && !"X2".equals(ver)) return null;
            String[] cfg = lines[1].split(",");
            XiangqiGame g = new XiangqiGame();
            g.mode = Integer.parseInt(cfg[0].trim());
            g.difficulty = Integer.parseInt(cfg[1].trim());
            if (g.mode != 1 && g.mode != 2) return null;
            if (g.difficulty < 0 || g.difficulty > 100) return null; // Advanced：1–100 为百分比强度
            if ("X2".equals(ver) && cfg.length >= 3) {
                g.humanSide = Integer.parseInt(cfg[2].trim());
                if (g.humanSide != RED && g.humanSide != BLACK) return null;
            }
            if (lines.length >= 3 && lines[2].trim().length() > 0) {
                String[] moves = lines[2].trim().split(";");
                for (String token : moves) {
                    if (token.length() == 0) continue;
                    String[] p = token.split(",");
                    if (p.length != 4) return null;
                    int fr = Integer.parseInt(p[0].trim());
                    int fc = Integer.parseInt(p[1].trim());
                    int tr = Integer.parseInt(p[2].trim());
                    int tc = Integer.parseInt(p[3].trim());
                    if (!g.play(fr, fc, tr, tc)) return null;
                }
            }
            return g;
        } catch (Exception e) {
            return null;
        }
    }

    /** 输出给 Pikafish 等 UCI 象棋引擎的 FEN（行 0 为黑方底线，行 9 为红方底线）。 */
    public String engineFen() {
        char[] letters = {' ', 'k', 'a', 'b', 'n', 'r', 'c', 'p'};
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < ROWS; r++) {
            int empty = 0;
            for (int c = 0; c < COLS; c++) {
                int p = board[r * COLS + c];
                if (p == 0) {
                    empty++;
                    continue;
                }
                if (empty > 0) {
                    sb.append(empty);
                    empty = 0;
                }
                char ch = letters[typeOf(p)];
                sb.append(colorOf(p) == BLACK ? ch : Character.toUpperCase(ch));
            }
            if (empty > 0) sb.append(empty);
            if (r < ROWS - 1) sb.append('/');
        }
        sb.append(side == RED ? " w" : " b");
        sb.append(" - - 0 1");
        return sb.toString();
    }
}