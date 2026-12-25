package com.lean.board.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** r11 回归：斗兽棋 AI 漏「两步杀」——进敌方陷阱格（下一步可进穴）的着法在排序里被压到最低，被根宽度截掉。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class Round11Test {

    static void tune(JungleGame x, long budget, int maxDepth) {
        x.easyBudgetMs = x.normalBudgetMs = x.hardBudgetMs = budget;
        x.easyMaxDepth = x.normalMaxDepth = x.hardMaxDepth = maxDepth;
    }

    static List<int[]> allMoves(JungleGame g) {
        List<int[]> all = new ArrayList<>();
        for (int r = 0; r < 9; r++)
            for (int c = 0; c < 7; c++) all.addAll(g.moves(r, c));
        return all;
    }

    static boolean isWin(JungleGame g, int side, int[] m) {
        JungleGame t = (JungleGame) g.copy();
        if (!t.play(m[0], m[1], m[2], m[3])) return false;
        return t.over() && t.winner() == side;
    }

    /** 该着法是否强制两步内取胜：对手任何应手后，己方都有一着直接取胜。 */
    static boolean forcedWinIn2(JungleGame g, int side, int[] m) {
        if (isWin(g, side, m)) return true;
        JungleGame t = (JungleGame) g.copy();
        if (!t.play(m[0], m[1], m[2], m[3]) || t.over()) return false;
        List<int[]> om = allMoves(t);
        if (om.isEmpty()) return true;
        for (int[] o : om) {
            if (isWin(t, t.turn(), o)) return false;
            JungleGame t2 = (JungleGame) t.copy();
            t2.play(o[0], o[1], o[2], o[3]);
            if (t2.over()) return false;
            boolean canWin = false;
            for (int[] r : allMoves(t2)) if (isWin(t2, side, r)) { canWin = true; break; }
            if (!canWin) return false;
        }
        return true;
    }

    static boolean anyForcedWinIn2(JungleGame g) {
        int side = g.turn();
        for (int[] m : allMoves(g)) if (forcedWinIn2(g, side, m)) return true;
        return false;
    }

    /** 真机历史对局（14:51:40，diff=2）走到第 23 手时：AI 有 (7,2)->(8,2) 或 (7,2)->(7,3) 两步杀，旧版 AI 连续 17 回合都没走。 */
    private static final int[][] RECORDED_GAME_5 = {
            {6, 6, 5, 6}, {2, 0, 2, 1}, {5, 6, 4, 6}, {2, 6, 2, 5}, {4, 6, 3, 6}, {0, 6, 1, 6},
            {7, 5, 6, 5}, {1, 6, 2, 6}, {3, 6, 4, 6}, {2, 6, 3, 6}, {4, 6, 5, 6}, {3, 6, 4, 6},
            {5, 6, 6, 6}, {4, 6, 5, 6}, {8, 6, 7, 6}, {5, 6, 5, 3}, {6, 0, 5, 0}, {5, 3, 6, 3},
            {8, 0, 7, 0}, {6, 3, 6, 2}, {7, 0, 6, 0}, {6, 2, 7, 2}, {7, 1, 6, 1},
            // ---- 以下为 AI（黑方）回合 ----
            {2, 1, 3, 1}, {6, 4, 6, 3}, {3, 1, 3, 0}, {6, 3, 5, 3}, {3, 0, 4, 0}, {5, 3, 4, 3},
            {2, 4, 2, 3}, {7, 6, 7, 5}, {4, 0, 5, 0}, {7, 5, 7, 4}, {2, 3, 3, 3}, {6, 0, 5, 0},
            {3, 3, 4, 3}, {7, 4, 6, 4}, {0, 0, 0, 1}, {6, 4, 2, 4}, {2, 5, 2, 4}, {6, 5, 6, 4},
            {0, 1, 0, 2}, {5, 0, 4, 0}, {4, 3, 5, 3}, {4, 0, 3, 0}, {5, 3, 6, 3}, {3, 0, 2, 0},
            {2, 2, 2, 3}, {2, 0, 1, 0}, {6, 3, 6, 4}, {1, 0, 1, 1}, {6, 4, 6, 5}, {1, 1, 2, 1},
            {6, 5, 6, 6}, {2, 1, 2, 2}, {7, 2, 8, 2}, {2, 2, 2, 3}, {8, 2, 8, 3}};

    @Test
    public void jungleRecordedGameFindsWinInTwo() {
        boolean old = ParallelRoots.enabled;
        ParallelRoots.enabled = true;
        try {
            // 重放前 23 手（第 24 手轮到黑方 AI）
            JungleGame g = new JungleGame();
            for (int i = 0; i < 23; i++) {
                int[] m = RECORDED_GAME_5[i];
                assertTrue("历史对局第 " + i + " 手应合法", g.play(m[0], m[1], m[2], m[3]));
            }
            assertEquals(2, g.turn());
            assertTrue("该局面应存在两步杀", anyForcedWinIn2(g));
            g.setDifficulty(2);
            tune(g, 600, 8);
            int[] m = g.ai();
            assertNotNull(m);
            assertTrue("AI 应走两步杀，实际走 " + Arrays.toString(m), forcedWinIn2(g, 2, m));
        } finally {
            ParallelRoots.enabled = old;
        }
    }

    /** 进敌方陷阱格、下一步可进穴的着法，三个难度都必须能走出来。 */
    @Test
    public void jungleTrapEntryWinInTwoAllDifficulties() {
        int[][] b = {
                {0, 0, 0, 0, 0, 0, 0},
                {2, 0, 0, 0, 0, 0, 3},
                {0, 0, -4, 0, -5, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {-1, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, -7, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0}};
        boolean old = ParallelRoots.enabled;
        ParallelRoots.enabled = true;
        try {
            for (int diff = 0; diff <= 2; diff++) {
                JungleGame g = new JungleGame();
                g.restore(b, 2, false, 0);
                g.setDifficulty(diff);
                tune(g, 500, 8);
                int[] m = g.ai();
                assertNotNull(m);
                assertTrue("难度 " + diff + " 应走经陷阱 (7,3) 的两步杀，实际 " + Arrays.toString(m),
                        forcedWinIn2(g, 2, m));
            }
        } finally {
            ParallelRoots.enabled = old;
        }
    }

    @Test
    public void jungleRandomPositionsFindWinInTwo() {
        Random rnd = new Random(777L);
        boolean old = ParallelRoots.enabled;
        ParallelRoots.enabled = true;
        try {
            int checked = 0;
            for (int i = 0; i < 4000 && checked < 20; i++) {
                int[][] b = new int[9][7];
                for (int s = 1; s <= 2; s++) {
                    List<Integer> types = new ArrayList<>();
                    for (int t = 1; t <= 8; t++) types.add(t);
                    java.util.Collections.shuffle(types, rnd);
                    int n = 3 + rnd.nextInt(4), placed = 0, guard = 0;
                    while (placed < n && guard++ < 200) {
                        int r = rnd.nextInt(9), c = rnd.nextInt(7);
                        if ((r == 0 && c == 3) || (r == 8 && c == 3) || b[r][c] != 0) continue;
                        b[r][c] = s == 1 ? types.get(placed) : -types.get(placed);
                        placed++;
                    }
                }
                JungleGame g = new JungleGame();
                g.restore(b, 1 + rnd.nextInt(2), false, 0);
                if (allMoves(g).isEmpty() || !anyForcedWinIn2(g)) continue;
                checked++;
                g.setDifficulty(2);
                tune(g, 600, 8);
                int[] m = g.ai();
                assertNotNull(m);
                assertTrue("存在两步杀时应走两步杀着法，实际 " + Arrays.toString(m), forcedWinIn2(g, g.turn(), m));
            }
            assertTrue("应抽到足够的两步杀局面", checked >= 10);
        } finally {
            ParallelRoots.enabled = old;
        }
    }

    private static boolean hasMove(JungleGame g, int fr, int fc, int tr, int tc) {
        for (int[] m : g.moves(fr, fc)) if (m[2] == tr && m[3] == tc) return true;
        return false;
    }

    /** 斗兽棋河道规则（官方）：陆上棋子（含狮虎）吃不到水中的鼠；水中的鼠不能上岸吃子；水鼠只能被水中的鼠吃。 */
    @Test
    public void jungleWaterRules() {
        // A. 岸上的狗/狼 不能吃水中的鼠
        int[][] a = new int[9][7];
        a[3][0] = -3;  // 黑狗在岸上
        a[2][1] = -4;  // 黑狼在岸上
        a[3][1] = 1;   // 白鼠在河里
        JungleGame ga = new JungleGame();
        ga.restore(a, 2, false, 0);
        assertTrue("狗在岸上不能吃水中的鼠", !hasMove(ga, 3, 0, 3, 1));
        assertTrue("狼在岸上不能吃水中的鼠", !hasMove(ga, 2, 1, 3, 1));

        // B. 水中的鼠不能吃岸上的象
        int[][] b = new int[9][7];
        b[2][1] = -8;  // 黑象在岸上
        b[3][1] = 1;   // 白鼠在河里
        b[3][0] = -2;  // 黑猫在岸上
        JungleGame gb = new JungleGame();
        gb.restore(b, 1, false, 0);
        assertTrue("水中鼠不能吃岸上的象", !hasMove(gb, 3, 1, 2, 1));
        assertTrue("水中鼠不能吃岸上的猫", !hasMove(gb, 3, 1, 3, 0));

        // C. 水中的鼠可以吃同在河里的对方鼠
        int[][] c = new int[9][7];
        c[3][1] = 1;
        c[3][2] = -1;
        JungleGame gc = new JungleGame();
        gc.restore(c, 1, false, 0);
        assertTrue("水中的鼠可以吃水中的鼠", hasMove(gc, 3, 1, 3, 2));

        // D. 岸上的鼠不能吃水中的鼠
        int[][] d = new int[9][7];
        d[3][0] = 1;
        d[3][1] = -1;
        JungleGame gd = new JungleGame();
        gd.restore(d, 1, false, 0);
        assertTrue("岸上的鼠不能吃水中的鼠", !hasMove(gd, 3, 0, 3, 1));

        // E. 陆地上的鼠仍可吃陆地上的象
        int[][] e = new int[9][7];
        e[5][0] = 1;
        e[4][0] = -8;
        JungleGame ge = new JungleGame();
        ge.restore(e, 1, false, 0);
        assertTrue("陆地上的鼠可以吃陆地上的象", hasMove(ge, 5, 0, 4, 0));
    }

    /** 斗兽棋困毙：轮到走棋的一方无子可走应判负（此前对局会卡住不结束）。 */
    @Test
    public void jungleStalemateLoses() {
        // 白方鼠在 (8,0)，被黑方猫 (7,0) 与狗 (8,1) 堵死；黑方先把虎从 (0,0) 走到 (0,1) 形成困毙
        int[][] b = {
                {-6, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0},
                {-2, 0, 0, 0, 0, 0, 0},
                {1, -3, 0, 0, 0, 0, 0}};
        JungleGame g = new JungleGame();
        g.restore(b, 2, false, 0);
        boolean ok = g.play(0, 0, 0, 1);
        assertTrue(ok);
        assertTrue("黑方走完后白方无子可走，应判黑胜", g.over());
        assertEquals(2, g.winner());
    }
}