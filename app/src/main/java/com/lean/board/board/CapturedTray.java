package com.lean.board.board;

/**
 * 被吃棋子托盘工具：按棋种给出初始子力表、固定兵种列顺序与缺失数量统计。
 * 约定：上方托盘展示「执下方棋的一方被吃掉的子」，下方托盘展示「执下方一方吃到的对方子」。
 */
public final class CapturedTray {

    private CapturedTray() {
    }

    public static final String XIANGQI = "xiangqi";
    public static final String CHESS = "chess";
    public static final String JUNGLE = "jungle";
    public static final String JUNQI = "junqi";

    private static final int[] XIANGQI_INIT = {0, 1, 2, 2, 2, 2, 2, 5};
    private static final int[] XIANGQI_ORDER = {7, 6, 5, 4, 3, 2, 1};

    // 国际象棋绝对值：1兵 2马 3象 4车 5后 6王
    private static final int[] CHESS_INIT = {0, 8, 2, 2, 2, 1, 1};
    private static final int[] CHESS_ORDER = {1, 2, 3, 4, 5, 6};

    // 斗兽棋：1鼠 2猫 3狗 4狼 5豹 6虎 7狮 8象
    private static final int[] JUNGLE_INIT = {0, 1, 1, 1, 1, 1, 1, 1, 1};
    private static final int[] JUNGLE_ORDER = {8, 7, 6, 5, 4, 3, 2, 1};

    // 军棋：1司令 .. 9工兵 10炸弹 11军旗 12地雷
    private static final int[] JUNQI_INIT = {0, 1, 1, 2, 2, 2, 2, 3, 3, 3, 2, 1, 3};
    private static final int[] JUNQI_ORDER = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};

    public static int[] initial(String kind) {
        switch (kind) {
            case XIANGQI: return XIANGQI_INIT.clone();
            case CHESS: return CHESS_INIT.clone();
            case JUNGLE: return JUNGLE_INIT.clone();
            case JUNQI: return JUNQI_INIT.clone();
            default: return new int[0];
        }
    }

    public static int[] order(String kind) {
        switch (kind) {
            case XIANGQI: return XIANGQI_ORDER.clone();
            case CHESS: return CHESS_ORDER.clone();
            case JUNGLE: return JUNGLE_ORDER.clone();
            case JUNQI: return JUNQI_ORDER.clone();
            default: return new int[0];
        }
    }

    /** 某方缺失（被吃）的棋子数量，present 下标为兵种绝对值。 */
    public static int[] missing(String kind, int[] present) {
        int[] init = initial(kind);
        int[] out = new int[init.length];
        for (int t = 1; t < init.length; t++) {
            int have = t < present.length ? present[t] : 0;
            out[t] = Math.max(0, init[t] - have);
        }
        return out;
    }

    /** 托盘一列最多会有多少枚同类棋子（用于给托盘预留高度）。 */
    public static int maxColumn(String kind) {
        int[] init = initial(kind);
        int m = 0;
        for (int v : init) m = Math.max(m, v);
        return m;
    }
}
