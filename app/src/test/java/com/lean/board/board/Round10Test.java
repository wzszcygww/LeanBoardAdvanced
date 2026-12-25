package com.lean.board.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** r10 回归：五类棋并行根搜索必须真正生效（修斗兽棋 AI 变蠢）；跳棋新增「隔空跳」规则。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class Round10Test {

    static void tune(SquareGame g, long budget, int maxDepth) {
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

    /** r9 的并行 worker 漏了 ensureTt()，异常被吞掉后 AI 直接返回排序首着（表现为“变蠢”）。 */
    @Test
    public void parallelRootSearchCompletesDepthInAllFiveSquareGames() {
        boolean old = ParallelRoots.enabled;
        ParallelRoots.enabled = true;
        try {
            assertTrue("需要多核环境才能覆盖并行分支", ParallelRoots.workerCount() > 1);
            SquareGame[] games = {new ChessGame(), new JungleGame(), new CheckersGame(), new JunqiGame(), new GoGame(9)};
            for (SquareGame g : games) {
                String name = g.getClass().getSimpleName();
                g.setDifficulty(1);
                tune(g, 500, 4);
                int[] m = g.ai();
                assertNotNull(name + " 应返回着法", m);
                assertTrue(name + " 并行搜索应至少完成第 1 层（reachedDepth=" + g.reachedDepth()
                        + "，nodes=" + g.lastNodes() + "）", g.reachedDepth() >= 1);
                assertTrue(name + " 应统计到搜索节点", g.lastNodes() > 0);
                assertTrue(name + " 着法应合法", g.play(m[0], m[1], m[2], m[3]));
            }
        } finally {
            ParallelRoots.enabled = old;
        }
    }

    @Test
    public void jungleAiTakesImmediateDenWinWithParallelEnabled() {
        boolean old = ParallelRoots.enabled;
        ParallelRoots.enabled = true;
        try {
            JungleGame g = new JungleGame();
            int[][] b = new int[9][7];
            b[1][3] = 7;    // 己方狮已在对方陷阱位，一步进穴即胜
            b[8][0] = -1;   // 给对方留一只远处的鼠
            g.restore(b, 1, false, 0);
            g.setDifficulty(1);
            tune(g, 400, 3);
            int[] m = g.ai();
            assertNotNull(m);
            assertEquals("应直接进穴取胜", 0, m[2]);
            assertEquals(3, m[3]);
        } finally {
            ParallelRoots.enabled = old;
        }
    }

    /** 中间没有棋子阻挡时，能越过 2 格外的支点落到对称位。 */
    @Test
    public void checkersFlyingJumpSymmetricLanding() {
        CheckersGame g = new CheckersGame();
        g.setRule(2);
        int[][] b = new int[17][17];
        b[8][8] = 1;   // 己方子
        b[8][10] = 2;  // 支点（相隔 1 个空位，距离 2）
        g.restore(b, 1, false, 0);
        List<int[]> ms = g.moves(8, 8);
        assertTrue("应能隔空跳到对称位 (8,12)", has(ms, 8, 8, 8, 12));
        assertFalse("对称位不可越界/越子", has(ms, 8, 8, 8, 14));
        assertTrue("单步仍可走", has(ms, 8, 8, 8, 9));
    }

    /** 紧挨着的支点（距离 1）同样可以跳，落点在另一侧距离 1 处。 */
    @Test
    public void checkersFlyingJumpAlsoCoversAdjacentPivot() {
        CheckersGame g = new CheckersGame();
        g.setRule(2);
        int[][] b = new int[17][17];
        b[8][8] = 1;
        b[8][9] = 2;
        g.restore(b, 1, false, 0);
        assertTrue(has(g.moves(8, 8), 8, 8, 8, 10));
    }

    /** 支点另一侧有棋子阻挡时不能起跳。 */
    @Test
    public void checkersFlyingJumpBlockedBeyondPivot() {
        CheckersGame g = new CheckersGame();
        g.setRule(2);
        int[][] b = new int[17][17];
        b[8][8] = 1;
        b[8][10] = 2;
        b[8][11] = 1; // 支点与落点之间有子
        g.restore(b, 1, false, 0);
        assertFalse(has(g.moves(8, 8), 8, 8, 8, 12));
    }

    /** 隔空跳可以连跳：落到对称位后继续起跳。 */
    @Test
    public void checkersFlyingJumpChains() {
        CheckersGame g = new CheckersGame();
        g.setRule(2);
        int[][] b = new int[17][17];
        b[8][6] = 1;
        b[8][8] = 2;    // 第一跳支点：距离 2 → 落到 (8,10)
        b[9][10] = 1;   // 第二跳支点：距离 1 → 落到 (10,10)
        g.restore(b, 1, false, 0);
        List<int[]> ms = g.moves(8, 6);
        assertTrue("第一跳落点 (8,10)", has(ms, 8, 6, 8, 10));
        assertTrue("连跳终点 (10,10)", has(ms, 8, 6, 10, 10));
    }

    /** 标准规则（0）仍要求支点紧挨着，不能隔空跳；仅单步规则（1）没有任何跳跃。 */
    @Test
    public void checkersOldRulesUnchanged() {
        int[][] b = new int[17][17];
        b[8][8] = 1;
        b[8][10] = 2;
        CheckersGame standard = new CheckersGame();
        standard.setRule(0);
        standard.restore(b, 1, false, 0);
        assertFalse("标准连跳不能隔空", has(standard.moves(8, 8), 8, 8, 8, 12));

        int[][] b2 = new int[17][17];
        b2[8][8] = 1;
        b2[8][9] = 2;
        CheckersGame single = new CheckersGame();
        single.setRule(1);
        single.restore(b2, 1, false, 0);
        List<int[]> ms = single.moves(8, 8);
        assertFalse("仅单步不应有跳跃", has(ms, 8, 8, 8, 10));
        assertTrue(has(ms, 8, 8, 8, 7));
    }

    /** 隔空跳规则下 AI 仍能正常搜索并给出合法着法。 */
    @Test
    public void checkersAiWorksWithFlyingRule() {
        boolean old = ParallelRoots.enabled;
        ParallelRoots.enabled = true;
        try {
            CheckersGame g = new CheckersGame();
            g.setRule(2);
            g.setDifficulty(1);
            tune(g, 400, 3);
            int[] m = g.ai();
            assertNotNull(m);
            assertTrue(g.reachedDepth() >= 1);
            assertTrue(g.play(m[0], m[1], m[2], m[3]));
        } finally {
            ParallelRoots.enabled = old;
        }
    }

    private static boolean has(List<int[]> ms, int fr, int fc, int tr, int tc) {
        for (int[] m : ms)
            if (m[0] == fr && m[1] == fc && m[2] == tr && m[3] == tc) return true;
        return false;
    }
}