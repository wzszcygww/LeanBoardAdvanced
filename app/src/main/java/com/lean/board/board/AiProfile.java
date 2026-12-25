package com.lean.board.board;

/**
 * 五种方形棋共用的 AI 三档规格（与五子棋保持一致）：
 *  EASY   软预算 0.5 秒，宽度 8，最深 8 层，自适应最多放宽到 1 秒
 *  NORMAL 软预算 1.2 秒，宽度 12，最深 12 层，自适应最多放宽到 2.4 秒
 *  HARD   软预算 1.5 秒起步，宽度 16，最深 30 层，关键手自适应可到 15 秒安全阀
 * 三档均为确定性算法：迭代加深 Alpha-Beta + 置换表；看清了提前落子，摇摆的关键手加时，
 * 开局前 10 手不启用关键手加时。
 */
final class AiProfile {
    static final int EASY = 0, NORMAL = 1, HARD = 2;
    static final long EASY_BUDGET_MS = 500, NORMAL_BUDGET_MS = 1200, HARD_BUDGET_MS = 1500;
    static final int EASY_MAX_DEPTH = 8, NORMAL_MAX_DEPTH = 12, HARD_MAX_DEPTH = 30;
    static final int EASY_WIDTH = 8, NORMAL_WIDTH = 12, HARD_WIDTH = 16;
    /** 简单/正常：软预算到点后最多放宽到 预算 × 2。 */
    static final int ADAPTIVE_MUL = 2;
    /** 困难：最多放宽到 预算 × 10（1500ms × 10 = 15 秒安全阀）。 */
    static final int HARD_EXPAND_MUL = 10;
    /** 开局阶段（双方总手数少于该值）不启用关键手加时。 */
    static final int OPENING_MOVES = 10;

    private AiProfile() {
    }

    static long softBudget(int difficulty) {
        return difficulty == EASY ? EASY_BUDGET_MS : difficulty == HARD ? HARD_BUDGET_MS : NORMAL_BUDGET_MS;
    }

    static int width(int difficulty) {
        return difficulty == EASY ? EASY_WIDTH : difficulty == HARD ? HARD_WIDTH : NORMAL_WIDTH;
    }

    static int maxDepth(int difficulty) {
        return difficulty == EASY ? EASY_MAX_DEPTH : difficulty == HARD ? HARD_MAX_DEPTH : NORMAL_MAX_DEPTH;
    }

    static long hardBudget(long soft, int difficulty) {
        return soft * (difficulty == HARD ? HARD_EXPAND_MUL : ADAPTIVE_MUL);
    }

    static int moveCode(int[] m) {
        return ((m[0] * 16 + m[1]) << 8) | ((m[2] & 0xf) << 4) | (m[3] & 0xf);
    }
}
