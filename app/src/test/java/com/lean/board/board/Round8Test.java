package com.lean.board.board;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** r8 回归：五类新棋 AI 规格/确定性/后台副本安全、战术与围棋停一手/眼位修复。 */
public class Round8Test {

    private static void tune(SquareGame g, long budget, int maxDepth) {
        if (g instanceof ChessGame) {
            ChessGame x = (ChessGame) g;
            x.easyBudgetMs = x.normalBudgetMs = x.hardBudgetMs = budget;
            x.easyMaxDepth = x.normalMaxDepth = x.hardMaxDepth = maxDepth;
        } else if (g instanceof JungleGame) {
            JungleGame x = (JungleGame) g;
            x.easyBudgetMs = x.normalBudgetMs = x.hardBudgetMs = budget;
            x.easyMaxDepth = x.normalMaxDepth = x.hardMaxDepth = maxDepth;
        } else if (g instanceof CheckersGame) {
            CheckersGame x = (CheckersGame) g;
            x.easyBudgetMs = x.normalBudgetMs = x.hardBudgetMs = budget;
            x.easyMaxDepth = x.normalMaxDepth = x.hardMaxDepth = maxDepth;
        } else if (g instanceof JunqiGame) {
            JunqiGame x = (JunqiGame) g;
            x.easyBudgetMs = x.normalBudgetMs = x.hardBudgetMs = budget;
            x.easyMaxDepth = x.normalMaxDepth = x.hardMaxDepth = maxDepth;
        } else if (g instanceof GoGame) {
            GoGame x = (GoGame) g;
            x.easyBudgetMs = x.normalBudgetMs = x.hardBudgetMs = budget;
            x.easyMaxDepth = x.normalMaxDepth = x.hardMaxDepth = maxDepth;
        }
    }

    private static void checkSpecs(SquareGame g) {
        boolean adaptive = false;
        int mul = 0, expand = 0, opening = 0, easyB = 0, normalB = 0, hardB = 0;
        int easyW = 0, normalW = 0, hardW = 0, easyD = 0, normalD = 0, hardD = 0;
        if (g instanceof ChessGame) {
            ChessGame x = (ChessGame) g;
            adaptive = x.adaptiveBudget; mul = x.adaptiveMul; expand = x.hardExpandMul; opening = x.adaptiveOpeningMoves;
            easyB = (int) x.easyBudgetMs; normalB = (int) x.normalBudgetMs; hardB = (int) x.hardBudgetMs;
            easyW = x.easyWidth; normalW = x.normalWidth; hardW = x.hardWidth;
            easyD = x.easyMaxDepth; normalD = x.normalMaxDepth; hardD = x.hardMaxDepth;
        } else if (g instanceof JungleGame) {
            JungleGame x = (JungleGame) g;
            adaptive = x.adaptiveBudget; mul = x.adaptiveMul; expand = x.hardExpandMul; opening = x.adaptiveOpeningMoves;
            easyB = (int) x.easyBudgetMs; normalB = (int) x.normalBudgetMs; hardB = (int) x.hardBudgetMs;
            easyW = x.easyWidth; normalW = x.normalWidth; hardW = x.hardWidth;
            easyD = x.easyMaxDepth; normalD = x.normalMaxDepth; hardD = x.hardMaxDepth;
        } else if (g instanceof CheckersGame) {
            CheckersGame x = (CheckersGame) g;
            adaptive = x.adaptiveBudget; mul = x.adaptiveMul; expand = x.hardExpandMul; opening = x.adaptiveOpeningMoves;
            easyB = (int) x.easyBudgetMs; normalB = (int) x.normalBudgetMs; hardB = (int) x.hardBudgetMs;
            easyW = x.easyWidth; normalW = x.normalWidth; hardW = x.hardWidth;
            easyD = x.easyMaxDepth; normalD = x.normalMaxDepth; hardD = x.hardMaxDepth;
        } else if (g instanceof JunqiGame) {
            JunqiGame x = (JunqiGame) g;
            adaptive = x.adaptiveBudget; mul = x.adaptiveMul; expand = x.hardExpandMul; opening = x.adaptiveOpeningMoves;
            easyB = (int) x.easyBudgetMs; normalB = (int) x.normalBudgetMs; hardB = (int) x.hardBudgetMs;
            easyW = x.easyWidth; normalW = x.normalWidth; hardW = x.hardWidth;
            easyD = x.easyMaxDepth; normalD = x.normalMaxDepth; hardD = x.hardMaxDepth;
        } else if (g instanceof GoGame) {
            GoGame x = (GoGame) g;
            adaptive = x.adaptiveBudget; mul = x.adaptiveMul; expand = x.hardExpandMul; opening = x.adaptiveOpeningMoves;
            easyB = (int) x.easyBudgetMs; normalB = (int) x.normalBudgetMs; hardB = (int) x.hardBudgetMs;
            easyW = x.easyWidth; normalW = x.normalWidth; hardW = x.hardWidth;
            easyD = x.easyMaxDepth; normalD = x.normalMaxDepth; hardD = x.hardMaxDepth;
        }
        String name = g.getClass().getSimpleName();
        assertTrue(name + " 应开启自适应用时", adaptive);
        assertEquals(name + " adaptiveMul", AiProfile.ADAPTIVE_MUL, mul);
        assertEquals(name + " hardExpandMul", AiProfile.HARD_EXPAND_MUL, expand);
        assertEquals(name + " openingMoves", AiProfile.OPENING_MOVES, opening);
        assertEquals(name + " easyBudget", AiProfile.EASY_BUDGET_MS, easyB);
        assertEquals(name + " normalBudget", AiProfile.NORMAL_BUDGET_MS, normalB);
        assertEquals(name + " hardBudget", AiProfile.HARD_BUDGET_MS, hardB);
        assertEquals(name + " easyWidth", AiProfile.EASY_WIDTH, easyW);
        assertEquals(name + " normalWidth", AiProfile.NORMAL_WIDTH, normalW);
        assertEquals(name + " hardWidth", AiProfile.HARD_WIDTH, hardW);
        assertEquals(name + " easyMaxDepth", AiProfile.EASY_MAX_DEPTH, easyD);
        assertEquals(name + " normalMaxDepth", AiProfile.NORMAL_MAX_DEPTH, normalD);
        assertEquals(name + " hardMaxDepth", AiProfile.HARD_MAX_DEPTH, hardD);
    }

    @Test
    public void allFiveAisShareGomokuSpecs() {
        for (SquareGame g : new SquareGame[]{new ChessGame(), new JungleGame(), new CheckersGame(), new JunqiGame(), new GoGame(9)}) {
            checkSpecs(g);
        }
    }

    @Test
    public void aiIsDeterministicOnSamePosition() {
        SquareGame[] games = {new ChessGame(), new JungleGame(), new CheckersGame(), new JunqiGame(), new GoGame(9)};
        // 并行根搜索用的是墙钟时间预算，机器快慢、线程调度都会改变某个根在 deadline 前搜到第几层，
        // 同局面两次调用未必同着法。这里关掉并行（ParallelRoots 本来就为此留了开关），
        // 只校验“给定同样搜索深度”的确定性。
        boolean prev = ParallelRoots.enabled;
        ParallelRoots.enabled = false;
        try {
            for (SquareGame g : games) {
                g.setDifficulty(1);
                SquareGame a = g.copy(), b = g.copy();
                tune(a, 5000, 3);
                tune(b, 5000, 3);
                int[] ma = a.ai();
                int[] mb = b.ai();
                assertNotNull(g.getClass().getSimpleName() + " ai", ma);
                assertArrayEquals(g.getClass().getSimpleName() + " 同局面应同着法", ma, mb);
            }
        } finally {
            ParallelRoots.enabled = prev;
        }
    }

    private static String signature(SquareGame g) {
        StringBuilder sb = new StringBuilder();
        sb.append(g.rows()).append('x').append(g.cols()).append('|').append(g.turn()).append('|').append(g.over()).append('|');
        for (int r = 0; r < g.rows(); r++)
            for (int c = 0; c < g.cols(); c++) sb.append(g.at(r, c)).append(',');
        return sb.toString();
    }

    @Test
    public void aiOnCopyDoesNotTouchOriginalBoard() {
        SquareGame[] games = {new ChessGame(), new JungleGame(), new CheckersGame(), new JunqiGame(), new GoGame(9)};
        for (SquareGame g : games) {
            g.setDifficulty(1);
            tune(g, 400, 2);
            String before = signature(g);
            SquareGame cp = g.copy();
            assertNotNull(g.getClass().getSimpleName() + " copy()", cp);
            int[] m = cp.ai();
            assertNotNull(m);
            assertTrue(cp.play(m[0], m[1], m[2], m[3]));
            assertEquals(g.getClass().getSimpleName() + " 原棋盘不应被 AI 思考修改", before, signature(g));
        }
    }

    @Test
    public void chessTakesHangingQueen() {
        ChessGame g = new ChessGame();
        int[][] b = new int[8][8];
        b[7][4] = 6;  // 白王 e1
        b[6][4] = 1;  // 白兵 e2
        b[5][3] = -5; // 黑后 d3 无保护
        b[0][7] = -6; // 黑王 h8
        g.restore(b, 1, false, 0);
        g.setDifficulty(1);
        tune(g, 350, 4);
        int[] m = g.ai();
        assertNotNull(m);
        assertArrayEquals("白兵应吃掉送出来的黑后", new int[]{6, 4, 5, 3}, m);
    }

    @Test
    public void jungleTakesEnemyDenImmediately() {
        JungleGame g = new JungleGame();
        int[][] b = new int[9][7];
        b[0][4] = 7;   // 红狮就在黑穴旁
        b[8][0] = -7;  // 黑方仍有子
        g.restore(b, 1, false, 0);
        g.setDifficulty(1);
        tune(g, 300, 3);
        int[] m = g.ai();
        assertNotNull(m);
        assertArrayEquals("应直接进穴获胜", new int[]{0, 4, 0, 3}, m);
    }

    @Test
    public void junqiCapturesFlagImmediately() {
        JunqiGame g = new JunqiGame();
        int[][] b = new int[12][5];
        b[5][2] = 1;   // 红司令
        b[4][2] = -11; // 黑军旗
        b[11][1] = 11; // 红军旗
        b[0][1] = -1;  // 黑司令
        g.restore(b, 1, false, 0);
        g.setDifficulty(1);
        tune(g, 300, 3);
        int[] m = g.ai();
        assertNotNull(m);
        assertArrayEquals("应直接吃军旗获胜", new int[]{5, 2, 4, 2}, m);
    }

    @Test
    public void goAnswersOpponentPassAndEndsGameWhenAhead() {
        GoGame g = new GoGame(9);
        g.setDifficulty(2);
        assertTrue(g.play(-1, -1, -1, -1)); // 黑方（玩家）停一手，轮到白方 AI
        int[] m = g.ai();
        assertNotNull(m);
        assertTrue("白方有贴目领先，应回应停一手结束对局", m[0] < 0);
        assertTrue(g.play(m[0], m[1], m[2], m[3]));
        assertTrue("双方连续停一手应终局", g.over());
    }

    @Test
    public void goNeverFillsOwnTrueEye() {
        GoGame g = new GoGame(9);
        int[][] b = new int[9][9];
        b[3][4] = 1; b[5][4] = 1; b[4][3] = 1; b[4][5] = 1; // 黑方在 (4,4) 的真眼
        b[0][0] = 1; b[0][8] = 1;
        b[8][0] = 2; b[8][8] = 2; b[0][4] = 2;
        g.restore(b, 1, false, 0);
        g.setDifficulty(2);
        tune(g, 400, 4);
        int[] m = g.ai();
        assertNotNull(m);
        assertFalse("AI 不应自填真眼", m[0] == 4 && m[1] == 4);
        assertTrue(g.play(m[0], m[1], m[2], m[3]));
    }

    @Test
    public void goRepeatedOpponentPassEndsEarlyInsteadOfFillingBoard() {
        GoGame g = new GoGame(9);
        g.setDifficulty(2);
        tune(g, 400, 4);
        int[] first = g.ai(); // AI 执黑先下一手
        assertNotNull(first);
        assertTrue(g.play(first[0], first[1], first[2], first[3]));
        int rounds = 0;
        while (!g.over() && rounds < 30) {
            rounds++;
            assertTrue("白方玩家停一手", g.play(-1, -1, -1, -1));
            if (g.over()) break;
            int[] m = g.ai();
            assertNotNull(m);
            assertTrue("AI 着法合法", g.play(m[0], m[1], m[2], m[3]));
        }
        assertTrue("玩家连续停一手时 AI 应适时停一手终局，而不是填满棋盘", g.over());
        int empty = 0, black = 0;
        for (int r = 0; r < 9; r++)
            for (int c = 0; c < 9; c++) {
                if (g.at(r, c) == 0) empty++;
                if (g.at(r, c) == 1) black++;
            }
        assertTrue("AI 棋子不应被填满后一锅端", black >= 1);
        assertTrue("终局时棋盘应仍留有大量空点，rounds=" + rounds + " empty=" + empty, empty > 40);
    }
}
