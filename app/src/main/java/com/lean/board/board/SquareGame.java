package com.lean.board.board;

import java.util.List;

/** 星形/方格棋盘通用引擎接口。at: 0 空, >0 玩家1, <0 玩家2, 绝对值=兵种。 */
public interface SquareGame {

    int rows();

    int cols();

    boolean valid(int r, int c);

    int at(int r, int c);

    int turn();

    boolean over();

    int winner();

    /** 该子的合法落点；放置类(围棋)返回空点 {r,c,r,c}。 */
    List<int[]> moves(int r, int c);

    boolean play(int fr, int fc, int tr, int tc);

    int[] ai();

    boolean isPlacement();

    /** 棋子显示字符。 */
    String label(int type, int side);

    /** true 表示 at() 的返回值本身就是玩家编号(1/2)，而非符号编码。 */
    default boolean sideByValue() {
        return false;
    }

    // ---------- 以下为各棋可选的扩展能力，默认空实现 ----------

    /** 0 简单 / 1 普通 / 2 困难。 */
    default void setDifficulty(int d) {
    }

    /** 可选规则索引，含义由各棋自行定义。 */
    default void setRule(int rule) {
    }

    /** 悔一手；返回是否成功。 */
    default boolean undo() {
        return false;
    }

    /** 放置类棋盘点一下是否合法（避免每次落子重算整盘）。 */
    default boolean legalAt(int r, int c) {
        return false;
    }

    /** 认输。 */
    default boolean resign(int side) {
        return false;
    }

    /** 终局比分 {先手, 后手}，无则为 null。 */
    default double[] finalScores() {
        return null;
    }

    /** 从存档恢复盘面（撤销历史清空）。 */
    default void restore(int[][] board, int turn, boolean over, int winner) {
    }

    /** 复制一份完整对局状态，供 AI 后台线程在独立棋盘上搜索，避免与界面操作竞态。 */
    default SquareGame copy() {
        return null;
    }

    /** 该方当前是否被将军（仅国际象棋实现）。 */
    default boolean inCheck(int side) {
        return false;
    }

    /** 这步棋是否属于“伪合法但会让己方被将军/送将”的错棋（用于被将军时提示）。 */
    default boolean wouldSelfCheck(int fr, int fc, int tr, int tc) {
        return false;
    }

    /** 最近一次 AI 搜索实际完成的迭代加深层数（测试/诊断用）。 */
    default int reachedDepth() {
        return 0;
    }

    /** 最近一次 AI 搜索访问的节点数（测试/诊断用）。 */
    default int lastNodes() {
        return 0;
    }

    /** 给外部棋类引擎的 FEN 字符串（目前国际象棋实现；其它棋种返回空串）。 */
    default String engineFen() {
        return "";
    }
}
