package com.lean.board.xiangqi;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** 精简中国象棋规则 / 引擎单元测试。 */
public class XiangqiGameTest {

    private static final int RED = XiangqiGame.RED, BLACK = XiangqiGame.BLACK;
    private static final int K = XiangqiGame.KING, A = XiangqiGame.ADVISOR, E = XiangqiGame.ELEPHANT,
            H = XiangqiGame.HORSE, R = XiangqiGame.ROOK, C = XiangqiGame.CANNON, P = XiangqiGame.PAWN;

    // ---------- 辅助 ----------

    private static XiangqiGame empty(int side) {
        XiangqiGame g = new XiangqiGame();
        Arrays.fill(g.board, 0);
        g.side = side;
        g.over = false;
        g.winner = -1;
        g.rebuildState();
        return g;
    }

    private static void put(XiangqiGame g, int r, int c, int type, int color) {
        g.board[r * 9 + c] = XiangqiGame.piece(type, color);
        g.rebuildState();
    }

    private static boolean hasTarget(List<int[]> list, int r, int c) {
        for (int[] t : list) if (t[0] == r && t[1] == c) return true;
        return false;
    }

    private static int countTargets(List<int[]> list) {
        return list.size();
    }

    private static long perft(XiangqiGame g, int side, int depth) {
        if (depth == 0) return 1;
        int[] buf = new int[128];
        int n = g.genLegalMoves(side, buf);
        if (depth == 1) return n;
        long total = 0;
        for (int i = 0; i < n; i++) {
            int mv = buf[i];
            int cap = g.makeMove(mv, side);
            total += perft(g, side ^ 1, depth - 1);
            g.unmakeMove(mv, side, cap);
        }
        return total;
    }

    // ---------- 规则 ----------

    @Test
    public void initialPosition() {
        XiangqiGame g = new XiangqiGame();
        int cnt = 0;
        for (int v : g.board) if (v != 0) cnt++;
        assertEquals(32, cnt);
        assertEquals(RED, g.side);
        assertEquals(XiangqiGame.piece(K, RED), g.board[9 * 9 + 4]);
        assertEquals(XiangqiGame.piece(K, BLACK), g.board[0 * 9 + 4]);
        assertEquals(XiangqiGame.piece(R, RED), g.board[9 * 9 + 0]);
        assertEquals(XiangqiGame.piece(C, BLACK), g.board[2 * 9 + 1]);
        assertEquals(XiangqiGame.piece(P, RED), g.board[6 * 9 + 4]);
        assertEquals(XiangqiGame.piece(P, BLACK), g.board[3 * 9 + 4]);
    }

    /** perft：与公认的中国象棋初始局面 perft 值逐层一致（44 / 1920 / 79666 / 3290240）。 */
    @Test
    public void perftMatchesPublishedCounts() {
        XiangqiGame g = new XiangqiGame();
        assertEquals(44, perft(g, RED, 1));
        assertEquals(1920, perft(g, RED, 2));
        assertEquals(79666, perft(g, RED, 3));
        assertEquals(3290240, perft(g, RED, 4));
    }

    @Test
    public void horseLegIsBlocked() {
        XiangqiGame g = empty(RED);
        put(g, 0, 4, K, BLACK);
        put(g, 9, 4, K, RED);
        put(g, 4, 4, P, RED);  // 红兵挡在马腿位置 (4,4)
        put(g, 5, 4, H, RED);
        List<int[]> t = g.legalMovesFrom(5, 4);
        assertFalse(hasTarget(t, 3, 3));
        assertFalse(hasTarget(t, 3, 5));
        assertTrue(hasTarget(t, 4, 2));
        assertTrue(hasTarget(t, 4, 6));
        assertTrue(hasTarget(t, 6, 2));
        assertTrue(hasTarget(t, 6, 6));
        assertTrue(hasTarget(t, 7, 3));
        assertTrue(hasTarget(t, 7, 5));
        assertEquals(6, countTargets(t));
    }

    @Test
    public void elephantEyeAndRiver() {
        XiangqiGame g = empty(RED);
        put(g, 0, 4, K, BLACK);
        put(g, 9, 3, K, RED);
        put(g, 7, 2, E, RED);
        put(g, 6, 1, P, RED); // 塞住 (7,2)->(5,0) 的象眼
        List<int[]> t = g.legalMovesFrom(7, 2);
        assertFalse(hasTarget(t, 5, 0));
        assertTrue(hasTarget(t, 5, 4));
        assertTrue(hasTarget(t, 9, 0));
        assertTrue(hasTarget(t, 9, 4));

        // 象在河边 (5,0)：不能过河到 (3,2)
        XiangqiGame g2 = empty(RED);
        put(g2, 0, 3, K, BLACK);
        put(g2, 9, 4, K, RED);
        put(g2, 5, 0, E, RED);
        List<int[]> t2 = g2.legalMovesFrom(5, 0);
        assertFalse(hasTarget(t2, 3, 2));
        assertTrue(hasTarget(t2, 7, 2));
        assertEquals(1, countTargets(t2));
    }

    @Test
    public void advisorStaysInPalace() {
        XiangqiGame g = empty(RED);
        put(g, 0, 3, K, BLACK);
        put(g, 9, 4, K, RED);
        put(g, 8, 4, A, RED);
        List<int[]> t = g.legalMovesFrom(8, 4);
        assertEquals(4, countTargets(t));
        assertTrue(hasTarget(t, 7, 3));
        assertTrue(hasTarget(t, 7, 5));
        assertTrue(hasTarget(t, 9, 3));
        assertTrue(hasTarget(t, 9, 5));

        XiangqiGame g2 = empty(RED);
        put(g2, 0, 3, K, BLACK);
        put(g2, 9, 4, K, RED);
        put(g2, 9, 3, A, RED);
        List<int[]> t2 = g2.legalMovesFrom(9, 3);
        assertEquals(1, countTargets(t2));
        assertTrue(hasTarget(t2, 8, 4));
    }

    @Test
    public void kingPalaceAndFacingRule() {
        XiangqiGame g = empty(RED);
        put(g, 0, 5, K, BLACK);
        put(g, 7, 3, K, RED);
        List<int[]> t = g.legalMovesFrom(7, 3);
        assertTrue(hasTarget(t, 8, 3));
        assertTrue(hasTarget(t, 7, 4));
        assertFalse(hasTarget(t, 6, 3)); // 出九宫
        assertFalse(hasTarget(t, 7, 2)); // 出九宫

        // 将帅照面：红帅 (7,3) 不能平到 (7,4) 与黑将 (0,4) 对脸
        XiangqiGame g2 = empty(RED);
        put(g2, 0, 4, K, BLACK);
        put(g2, 7, 3, K, RED);
        List<int[]> t2 = g2.legalMovesFrom(7, 3);
        assertFalse(hasTarget(t2, 7, 4));
        assertFalse(g2.canPlay(7, 3, 7, 4));
        assertTrue(g2.canPlay(7, 3, 8, 3));
    }

    @Test
    public void cannonNeedsExactlyOneScreen() {
        XiangqiGame g = empty(RED);
        put(g, 0, 3, K, BLACK);
        put(g, 9, 4, K, RED);
        put(g, 5, 4, C, RED);
        put(g, 5, 2, P, BLACK); // 炮架
        put(g, 5, 0, R, BLACK); // 炮架后面的目标
        List<int[]> t = g.legalMovesFrom(5, 4);
        assertTrue(hasTarget(t, 5, 0));  // 隔一子可吃
        assertFalse(hasTarget(t, 5, 1)); // 炮架后没有第二个子不能吃、也不能落
        assertFalse(hasTarget(t, 5, 2)); // 不能吃炮架本身（非吃子不能落在有子的格子）
        assertTrue(hasTarget(t, 5, 3));  // 炮架前可以像车一样走空位
        assertTrue(hasTarget(t, 5, 5));
        // 没有炮架时不能吃 (5,0) 方向再远一点的子：在 (5,0) 后面再放个子也不行
        XiangqiGame g2 = empty(RED);
        put(g2, 0, 3, K, BLACK);
        put(g2, 9, 4, K, RED);
        put(g2, 5, 4, C, RED);
        put(g2, 5, 1, R, BLACK); // 直接相邻的敌子：没有炮架，不能吃
        List<int[]> t2 = g2.legalMovesFrom(5, 4);
        assertFalse(hasTarget(t2, 5, 1));
    }

    @Test
    public void pawnCrossingRiver() {
        XiangqiGame g = empty(RED);
        put(g, 0, 3, K, BLACK);
        put(g, 9, 4, K, RED);
        put(g, 6, 4, P, RED); // 未过河
        List<int[]> t = g.legalMovesFrom(6, 4);
        assertEquals(1, countTargets(t));
        assertTrue(hasTarget(t, 5, 4));

        XiangqiGame g2 = empty(RED);
        put(g2, 0, 3, K, BLACK);
        put(g2, 9, 4, K, RED);
        put(g2, 4, 4, P, RED); // 已过河
        List<int[]> t2 = g2.legalMovesFrom(4, 4);
        assertEquals(3, countTargets(t2));
        assertTrue(hasTarget(t2, 3, 4));
        assertTrue(hasTarget(t2, 4, 3));
        assertTrue(hasTarget(t2, 4, 5));
        assertFalse(hasTarget(t2, 5, 4)); // 不能后退

        // 黑卒镜像
        XiangqiGame g3 = empty(BLACK);
        put(g3, 0, 4, K, BLACK);
        put(g3, 9, 3, K, RED);
        put(g3, 3, 4, P, BLACK); // 未过河
        List<int[]> t3 = g3.legalMovesFrom(3, 4);
        assertEquals(1, countTargets(t3));
        assertTrue(hasTarget(t3, 4, 4));
        XiangqiGame g4 = empty(BLACK);
        put(g4, 0, 4, K, BLACK);
        put(g4, 9, 3, K, RED);
        put(g4, 5, 4, P, BLACK); // 已过河
        List<int[]> t4 = g4.legalMovesFrom(5, 4);
        assertEquals(3, countTargets(t4));
        assertTrue(hasTarget(t4, 6, 4));
        assertTrue(hasTarget(t4, 5, 3));
        assertTrue(hasTarget(t4, 5, 5));
    }

    @Test
    public void playRejectsIllegalAndSelfCheck() {
        XiangqiGame g = new XiangqiGame();
        assertFalse(g.play(9, 0, 8, 1));     // 车不能斜走
        assertFalse(g.play(0, 0, 1, 0));     // 不是红方的子
        assertFalse(g.play(6, 4, 4, 4));     // 兵不能一次走两步
        assertTrue(g.play(7, 7, 7, 4));      // 炮二平五
        assertEquals(BLACK, g.side);
        assertFalse(g.play(9, 0, 8, 0));     // 现在是黑方回合，红车不能动
        assertTrue(g.play(2, 1, 2, 4));      // 炮8平5（黑方合法）
    }

    @Test
    public void pinnedPieceCannotExposeKing() {
        // 红帅 (9,4)，红车 (8,4) 挡在黑车 (0,4) 与帅之间：红车不能横移离开这一列
        XiangqiGame g = empty(RED);
        put(g, 0, 4, R, BLACK);
        put(g, 0, 3, K, BLACK);
        // 黑方不能同时有车和将……把黑将挪到别处会破坏“黑车 (0,4)”的合法性？黑将 (0,3) 与黑车 (0,4) 相邻没问题
        put(g, 8, 4, R, RED);
        put(g, 9, 4, K, RED);
        assertFalse(g.inCheck(RED));
        assertFalse(g.canPlay(8, 4, 8, 3)); // 横移 -> 帅被黑车照着，非法
        assertTrue(g.canPlay(8, 4, 7, 4));  // 沿同列走，仍挡着
    }

    @Test
    public void checkmateIsDetectedAndScoresWin() {
        // 黑将 (0,4)，红车 (0,0) 横向将军，红车 (1,0) 封住第 1 行，黑将无处可走
        XiangqiGame g = empty(BLACK);
        put(g, 0, 4, K, BLACK);
        put(g, 0, 0, R, RED);
        put(g, 1, 0, R, RED);
        put(g, 9, 3, K, RED);
        assertTrue(g.inCheck(BLACK));
        assertFalse(g.hasLegalMove(BLACK));

        // 红方走一步成杀：红车 (2,0)->(0,0) 将军；另一红车 (1,8) 封第 1 行
        XiangqiGame g2 = empty(RED);
        put(g2, 0, 4, K, BLACK);
        put(g2, 2, 0, R, RED);
        put(g2, 1, 8, R, RED);
        put(g2, 9, 3, K, RED);
        assertTrue(g2.play(2, 0, 0, 0));
        assertTrue(g2.over);
        assertEquals(RED, g2.winner);
        assertTrue(g2.inCheck(BLACK));
    }

    @Test
    public void stalemateIsLossForSideToMove() {
        // 黑将 (0,4) 没被将军，但 (0,3)/(0,5)/(1,4) 全被红车控制 -> 困毙
        XiangqiGame g = empty(BLACK);
        put(g, 0, 4, K, BLACK);
        put(g, 1, 0, R, RED); // 封第 1 行 (1,4)
        put(g, 2, 3, R, RED); // 封第 3 列 (0,3)
        put(g, 2, 5, R, RED); // 封第 5 列 (0,5)
        put(g, 9, 3, K, RED);
        assertFalse(g.inCheck(BLACK));
        assertFalse(g.hasLegalMove(BLACK));
    }

    // ---------- 悔棋 / 存档 / 棋谱 ----------

    @Test
    public void undoInPvpAndAiModes() {
        XiangqiGame g = new XiangqiGame();
        g.mode = 1;
        assertTrue(g.play(7, 7, 7, 4));
        assertTrue(g.play(2, 1, 2, 4));
        assertEquals(2, g.history.size());
        assertTrue(g.undo());
        assertEquals(1, g.history.size());
        assertEquals(BLACK, g.side);
        assertTrue(g.undo());
        assertEquals(0, g.history.size());
        assertEquals(RED, g.side);

        XiangqiGame g2 = new XiangqiGame();
        g2.mode = 2;
        assertTrue(g2.play(7, 7, 7, 4)); // 红（玩家）
        assertTrue(g2.play(2, 1, 2, 4)); // 黑（AI）
        assertEquals(RED, g2.side);
        assertTrue(g2.undo());          // 轮到玩家时悔棋：撤两着
        assertEquals(0, g2.history.size());
        assertEquals(RED, g2.side);
        assertEquals(XiangqiGame.piece(C, RED), g2.board[7 * 9 + 7]);
    }

    @Test
    public void undoAfterWinRestoresPosition() {
        XiangqiGame g = empty(RED);
        g.mode = 1;
        put(g, 0, 4, K, BLACK);
        put(g, 2, 0, R, RED);
        put(g, 1, 8, R, RED);
        put(g, 9, 3, K, RED);
        assertTrue(g.play(2, 0, 0, 0));
        assertTrue(g.over);
        assertTrue(g.undo());
        assertFalse(g.over);
        assertEquals(-1, g.winner);
        assertEquals(RED, g.side);
        assertEquals(XiangqiGame.piece(R, RED), g.board[2 * 9 + 0]);
        assertEquals(0, g.board[0 * 9 + 0]);
    }

    @Test
    public void serializationRoundTrip() {
        XiangqiGame g = new XiangqiGame();
        g.mode = 2;
        g.difficulty = XiangqiGame.HARD;
        assertTrue(g.play(7, 7, 7, 4));
        assertTrue(g.play(2, 1, 2, 4));
        assertTrue(g.play(9, 7, 7, 6)); // 马二进三
        String s = g.serialize();
        XiangqiGame r = XiangqiGame.deserialize(s);
        assertNotNull(r);
        assertEquals(g.mode, r.mode);
        assertEquals(g.difficulty, r.difficulty);
        assertEquals(g.side, r.side);
        assertEquals(g.history.size(), r.history.size());
        assertArrayEquals(g.board, r.board);
        // 重放后的增量状态一致：双方都没被将军
        assertFalse(r.inCheck(RED));
        assertFalse(r.inCheck(BLACK));
    }

    @Test
    public void deserializeRejectsGarbage() {
        assertNull(XiangqiGame.deserialize(null));
        assertNull(XiangqiGame.deserialize(""));
        assertNull(XiangqiGame.deserialize("X1"));
        assertNull(XiangqiGame.deserialize("X9\n1,1\n"));
        assertNull(XiangqiGame.deserialize("X1\n9,1\n"));
        assertNull(XiangqiGame.deserialize("X1\n1,101\n"));
        XiangqiGame pct = XiangqiGame.deserialize("X1\n1,65\n");
        assertNotNull(pct);
        assertEquals(65, pct.difficulty);
        assertEquals(65, XiangqiGame.deserialize(pct.serialize()).difficulty);
        assertNull(XiangqiGame.deserialize("X1\n1,1\n0,0,0,0"));
        assertNull(XiangqiGame.deserialize("X1\n1,1\n9,0,0,0;")); // 车不能横飞全盘
    }

    @Test
    public void gameLogRenderContainsMovesAndBoard() {
        XiangqiGame g = new XiangqiGame();
        g.mode = 2;
        g.difficulty = XiangqiGame.NORMAL;
        assertTrue(g.play(7, 7, 7, 4));
        g.markLastMove(123, 5, 4567, 12);
        String txt = GameLog.render(g);
        assertTrue(txt.contains("# 精简中国象棋 棋谱"));
        assertTrue(txt.contains("H8-E8"));
        assertTrue(txt.contains("123 5 4567 12"));
        assertTrue(txt.contains("r h e a k a e h r"));
        assertTrue(txt.contains("R H E A K A E H R"));
    }

    // ---------- AI ----------

    @Test
    public void aiCapturesFreeRook() {
        XiangqiGame g = empty(BLACK);
        g.difficulty = XiangqiGame.NORMAL;
        g.normalBudgetMs = 100;
        put(g, 0, 3, K, BLACK);
        put(g, 9, 4, K, RED);
        put(g, 5, 0, R, BLACK);
        put(g, 5, 8, R, RED);
        int[] mv = g.aiMove(BLACK);
        assertNotNull(mv);
        assertArrayEquals(new int[]{5, 0, 5, 8}, mv);
        assertTrue(g.play(mv[0], mv[1], mv[2], mv[3]));
        assertEquals(XiangqiGame.piece(R, BLACK), g.board[5 * 9 + 8]);
    }

    @Test
    public void aiEscapesCheck() {
        XiangqiGame g = empty(BLACK);
        g.difficulty = XiangqiGame.NORMAL;
        g.normalBudgetMs = 100;
        put(g, 0, 4, K, BLACK);
        put(g, 0, 8, R, RED);
        put(g, 9, 3, K, RED);
        assertTrue(g.inCheck(BLACK));
        int[] mv = g.aiMove(BLACK);
        assertNotNull(mv);
        assertTrue(g.play(mv[0], mv[1], mv[2], mv[3]));
        assertFalse(g.inCheck(BLACK));
    }

    @Test
    public void aiFindsMateInOne() {
        XiangqiGame g = empty(RED);
        g.difficulty = XiangqiGame.NORMAL;
        g.normalBudgetMs = 300;
        put(g, 0, 4, K, BLACK);
        put(g, 2, 0, R, RED);
        put(g, 1, 8, R, RED);
        put(g, 9, 3, K, RED);
        int[] mv = g.aiMove(RED);
        assertNotNull(mv);
        assertTrue(g.play(mv[0], mv[1], mv[2], mv[3]));
        assertTrue(g.over);
        assertEquals(RED, g.winner);
    }

    @Test
    public void easyAiIsDeterministic() {
        int oldThreads = XiangqiGame.searchThreads;
        XiangqiGame.searchThreads = 1;
        try {
            XiangqiGame.clearSearchCache();
            XiangqiGame g1 = new XiangqiGame();
            g1.mode = 2;
            g1.difficulty = XiangqiGame.EASY;
            assertTrue(g1.play(7, 7, 7, 4));
            int[] m1 = g1.aiMove();
            XiangqiGame.clearSearchCache();
            XiangqiGame g2 = XiangqiGame.deserialize(g1.serialize());
            assertNotNull(g2);
            int[] m2 = g2.aiMove();
            assertNotNull(m1);
            assertArrayEquals(m1, m2);
            assertTrue(g1.play(m1[0], m1[1], m1[2], m1[3]));
        } finally {
            XiangqiGame.searchThreads = oldThreads;
            XiangqiGame.clearSearchCache();
        }
    }

    @Test
    public void allDifficultiesProduceLegalMovesInSelfPlay() {
        int oldThreads = XiangqiGame.searchThreads;
        XiangqiGame.searchThreads = 1;
        try {
            for (int diff = 0; diff < 3; diff++) {
                XiangqiGame g = new XiangqiGame();
                g.difficulty = diff;
                g.adaptiveBudget = false;
                g.easyBudgetMs = 40;
                g.normalBudgetMs = 40;
                g.hardBudgetMs = 40;
                if (diff == 0) g.easyMaxDepth = 2;
                for (int i = 0; i < 20 && !g.over; i++) {
                    int side = g.side;
                    int[] mv = g.aiMove();
                    assertNotNull("difficulty " + diff + " ply " + i, mv);
                    assertTrue("illegal move difficulty " + diff + " ply " + i,
                            g.play(mv[0], mv[1], mv[2], mv[3]));
                    assertEquals(side ^ 1, g.side);
                }
            }
        } finally {
            XiangqiGame.searchThreads = oldThreads;
            XiangqiGame.clearSearchCache();
        }
    }

    @Test
    public void parallelSearchSmoke() {
        int oldThreads = XiangqiGame.searchThreads;
        XiangqiGame.searchThreads = 4;
        try {
            XiangqiGame.clearSearchCache();
            XiangqiGame g = new XiangqiGame();
            g.mode = 2;
            g.difficulty = XiangqiGame.HARD;
            g.hardBudgetMs = 400;
            assertTrue(g.play(7, 7, 7, 4));
            int[] mv = g.aiMove();
            assertNotNull(mv);
            assertTrue("depth " + g.reachedDepth(), g.reachedDepth() >= 1);
            assertTrue(g.play(mv[0], mv[1], mv[2], mv[3]));
        } finally {
            XiangqiGame.searchThreads = oldThreads;
            XiangqiGame.clearSearchCache();
        }
    }

    @Test(timeout = 20_000)
    public void hardSearchFinishesQuicklyOnMidBoard() {
        XiangqiGame g = new XiangqiGame();
        g.difficulty = XiangqiGame.HARD;
        g.hardBudgetMs = 600;
        // 走几步形成中盘形状
        assertTrue(g.play(7, 7, 7, 4));
        assertTrue(g.play(2, 1, 2, 4));
        assertTrue(g.play(9, 7, 7, 6));
        assertTrue(g.play(0, 7, 2, 6));
        assertTrue(g.play(6, 4, 5, 4));
        assertTrue(g.play(3, 2, 4, 2));
        int[] mv = g.aiMove();
        assertNotNull(mv);
        assertTrue(g.play(mv[0], mv[1], mv[2], mv[3]));
    }

    @Test(timeout = 12_000)
    public void aiTimeStaysWithinAdaptiveCap() {
        XiangqiGame g = new XiangqiGame();
        g.difficulty = XiangqiGame.NORMAL; // 软 1.2s，自适应上限 2.4s
        assertTrue(g.play(7, 7, 7, 4));
        long t0 = System.currentTimeMillis();
        int[] mv = g.aiMove();
        long ms = System.currentTimeMillis() - t0;
        assertNotNull(mv);
        assertTrue("took " + ms + "ms", ms <= 3500);
    }

    @Test
    public void threefoldRepetitionIsDraw() {
        XiangqiGame g = empty(RED);
        put(g, 0, 4, K, BLACK);
        put(g, 9, 3, K, RED);
        put(g, 5, 0, R, RED);
        put(g, 4, 8, R, BLACK);
        int[][] seq = {
                {5, 0, 5, 1}, {4, 8, 4, 7}, {5, 1, 5, 0}, {4, 7, 4, 8},
                {5, 0, 5, 1}, {4, 8, 4, 7}, {5, 1, 5, 0}, {4, 7, 4, 8},
                {5, 0, 5, 1}, {4, 8, 4, 7}, {5, 1, 5, 0}, {4, 7, 4, 8},
        };
        for (int[] m : seq) {
            if (g.over) break;
            assertTrue("move " + Arrays.toString(m), g.play(m[0], m[1], m[2], m[3]));
        }
        assertTrue(g.over);
        assertTrue(g.winner < 0);
    }

    @Test
    public void noCaptureLimitIsDraw() {
        XiangqiGame g = new XiangqiGame();
        g.noCapturePlies = XiangqiGame.DRAW_PLY_LIMIT - 1;
        assertTrue(g.play(9, 0, 8, 0)); // 车九进一，不吃子
        assertTrue(g.over);
        assertTrue(g.winner < 0);
    }

    // ---------- 合集新增：执子选择 ----------

    @Test
    public void humanBlackAiRedOpens() {
        XiangqiGame g = new XiangqiGame();
        g.mode = 2;
        g.difficulty = XiangqiGame.EASY;
        g.humanSide = BLACK;
        g.easyBudgetMs = 60;
        int[] mv = g.aiMove(RED); // AI 执红先行
        assertNotNull(mv);
        assertTrue(g.play(mv[0], mv[1], mv[2], mv[3]));
        assertEquals(BLACK, g.side);
        assertEquals(1, g.history.size());
        assertTrue(g.undo()); // AI 思考中（轮到玩家）只撤一着？此处轮到玩家 BLACK==humanSide 且 size1 -> 1
        assertEquals(0, g.history.size());
        assertEquals(RED, g.side);
    }

    @Test
    public void serializeKeepsHumanSideX() {
        XiangqiGame g = new XiangqiGame();
        g.mode = 2;
        g.humanSide = BLACK;
        assertTrue(g.play(7, 7, 7, 4));
        XiangqiGame h = XiangqiGame.deserialize(g.serialize());
        assertNotNull(h);
        assertEquals(BLACK, h.humanSide);
        assertEquals(BLACK, h.side);
        assertArrayEquals(g.board, h.board);
    }
}
