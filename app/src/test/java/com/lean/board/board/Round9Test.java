package com.lean.board.board;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;

import com.lean.board.GlassDialog;
import com.lean.board.PageScrollView;
import com.lean.board.R;
import com.lean.board.Ui;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;

/** r9 回归：并行根、军棋摆棋/布局、被吃子托盘、象棋与国象将军/送将检测、弹窗滚动。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class Round9Test {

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

    @Test
    public void parallelRootsRunsTasksAndKeepsOrder() throws Exception {
        assertTrue(ParallelRoots.workerCount() >= 1 && ParallelRoots.workerCount() <= ParallelRoots.MAX_WORKERS);
        boolean old = ParallelRoots.enabled;
        try {
            ParallelRoots.enabled = true;
            List<Callable<int[]>> tasks = Arrays.asList(
                    () -> new int[]{11, 0, 1},
                    () -> new int[]{22, 0, 1},
                    () -> new int[]{33, 0, 1});
            List<java.util.concurrent.Future<int[]>> fs = ParallelRoots.submitAll(tasks);
            assertEquals(3, fs.size());
            assertEquals(11, fs.get(0).get()[0]);
            assertEquals(22, fs.get(1).get()[0]);
            assertEquals(33, fs.get(2).get()[0]);
            ParallelRoots.enabled = false;
            assertFalse(ParallelRoots.canParallel(4));
        } finally {
            ParallelRoots.enabled = old;
        }
    }

    @Test
    public void allSquareAisStillPlayableWhenParallelEnabled() {
        boolean old = ParallelRoots.enabled;
        ParallelRoots.enabled = true;
        try {
            SquareGame[] games = {new ChessGame(), new JungleGame(), new CheckersGame(), new JunqiGame(), new GoGame(9)};
            for (SquareGame g : games) {
                g.setDifficulty(1);
                tune(g, 180, 2);
                int[] m = g.ai();
                assertNotNull(g.getClass().getSimpleName() + " 应返回着法", m);
                assertTrue(g.getClass().getSimpleName() + " 着法应合法", g.play(m[0], m[1], m[2], m[3]));
            }
        } finally {
            ParallelRoots.enabled = old;
        }
    }

    @Test
    public void junqiSetupRulesAndLayouts() {
        assertEquals(25, JunqiSetup.totalPieces());
        int[][] canon = JunqiSetup.canonicalLayout();
        assertTrue("默认阵型应满足全部摆棋约束", JunqiSetup.isValidLayout(canon));
        assertTrue("镜像阵型应满足全部摆棋约束", JunqiSetup.isValidLayout(JunqiSetup.mirroredLayout()));

        // 军旗只能大本营
        assertTrue(JunqiSetup.canPlace(1, 11, 1, 11));
        assertFalse(JunqiSetup.canPlace(1, 10, 0, 11));
        assertFalse(JunqiSetup.canPlace(1, 9, 0, 12)); // 地雷只能后两排
        assertTrue(JunqiSetup.canPlace(1, 10, 0, 12));
        assertTrue(JunqiSetup.canPlace(1, 11, 0, 12));
        assertFalse(JunqiSetup.canPlace(1, 6, 0, 10)); // 炸弹不在第一排
        assertTrue(JunqiSetup.canPlace(1, 7, 0, 10));
        assertFalse(JunqiSetup.ownSlot(1, 8, 2)); // 行营不能摆子
        assertFalse(JunqiSetup.canPlace(1, 8, 2, 1));
        assertFalse(JunqiSetup.ownSlot(1, 5, 0));
        assertFalse(JunqiSetup.canPlace(2, 6, 0, 1));
        assertTrue(JunqiSetup.canPlace(2, 0, 1, 11));

        int[][] a1 = JunqiSetup.aiLayout(1);
        int[][] a2 = JunqiSetup.aiLayout(2);
        assertTrue("AI 阵型(正手)应满足全部摆棋约束", JunqiSetup.isValidLayout(JunqiSetup.normalize(a1, 1)));
        assertTrue("AI 阵型(反手)应满足全部摆棋约束", JunqiSetup.isValidLayout(JunqiSetup.normalize(a2, 2)));
        int p1 = 0, p2 = 0;
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++) {
                if (a1[r][c] > 0) p1++;
                if (a2[r][c] < 0) p2++;
            }
        assertEquals(25, p1);
        assertEquals(25, p2);
        assertEquals(0, JunqiSetup.remaining(a2, 2, 11));
        assertEquals(3, JunqiSetup.remaining(new int[12][5], 2, 12));
        assertEquals(25, JunqiSetup.placedCount(a1, 1));
        // 1.0.4：AI 阵型不再固定，多次生成应有变化
        java.util.HashSet<String> sigs = new java.util.HashSet<>();
        for (int i = 0; i < 8; i++)
            sigs.add(java.util.Arrays.deepToString(JunqiSetup.randomLayout()));
        assertTrue("AI 阵型应随机变化", sigs.size() > 1);
    }

    @Test
    public void junqiLayoutStoreCrud() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("junqi_layouts", Context.MODE_PRIVATE).edit().clear().commit();
        assertEquals(2, JunqiLayoutStore.presets(app).size());
        assertEquals(0, JunqiLayoutStore.userLayouts(app).size());
        JunqiLayoutStore.save(app, "布局A", JunqiSetup.canonicalLayout());
        JunqiLayoutStore.save(app, "布局B", JunqiSetup.mirroredLayout());
        List<JunqiLayoutStore.Layout> list = JunqiLayoutStore.userLayouts(app);
        assertEquals(2, list.size());
        assertEquals("布局B", list.get(0).name); // 新布局在前
        assertEquals("布局A", list.get(1).name);
        JunqiLayoutStore.rename(app, 0, "改名为C");
        assertEquals("改名为C", JunqiLayoutStore.userLayouts(app).get(0).name);
        JunqiLayoutStore.delete(app, 0);
        list = JunqiLayoutStore.userLayouts(app);
        assertEquals(1, list.size());
        assertEquals("布局A", list.get(0).name);
        assertTrue(JunqiSetup.isValidLayout(list.get(0).board));
    }

    @Test
    public void capturedTrayCounts() {
        int[] init = CapturedTray.initial(CapturedTray.CHESS);
        assertEquals(8, init[1]);
        assertEquals(1, init[6]);
        int[] present = init.clone();
        present[1] = 6;
        int[] miss = CapturedTray.missing(CapturedTray.CHESS, present);
        assertEquals(2, miss[1]);
        assertEquals(0, miss[2]);
        assertEquals(8, CapturedTray.maxColumn(CapturedTray.CHESS));
        assertEquals(5, CapturedTray.maxColumn(CapturedTray.XIANGQI));
        assertEquals(3, CapturedTray.maxColumn(CapturedTray.JUNQI));
        assertEquals(8, CapturedTray.order(CapturedTray.JUNGLE)[0]);
        assertEquals(7, CapturedTray.order(CapturedTray.XIANGQI)[0]);
        assertEquals(25, CapturedTray.initial(CapturedTray.JUNQI)[1] + CapturedTray.initial(CapturedTray.JUNQI)[2]
                + CapturedTray.initial(CapturedTray.JUNQI)[3] + CapturedTray.initial(CapturedTray.JUNQI)[4]
                + CapturedTray.initial(CapturedTray.JUNQI)[5] + CapturedTray.initial(CapturedTray.JUNQI)[6]
                + CapturedTray.initial(CapturedTray.JUNQI)[7] + CapturedTray.initial(CapturedTray.JUNQI)[8]
                + CapturedTray.initial(CapturedTray.JUNQI)[9] + CapturedTray.initial(CapturedTray.JUNQI)[10]
                + CapturedTray.initial(CapturedTray.JUNQI)[11] + CapturedTray.initial(CapturedTray.JUNQI)[12]);
    }

    @Test
    public void chessCheckAndWouldSelfCheck() {
        ChessGame g = new ChessGame();
        int[][] b = new int[8][8];
        b[7][4] = 6;  // 白王 e1
        b[0][4] = -6; // 黑王 e8
        b[1][4] = -4; // 黑车 e7 直线将军
        g.restore(b, 1, false, 0);
        assertTrue(g.inCheck(1));
        assertFalse(g.inCheck(2));

        // 白车放在 e2 挡住；移离 e 线会暴露己王被将军
        b[6][4] = 4;
        g.restore(b, 1, false, 0);
        assertFalse(g.inCheck(1));
        assertTrue("离开 e 线会送将", g.wouldSelfCheck(6, 4, 6, 3));
        assertFalse("沿 e 线走仍挡将", g.wouldSelfCheck(6, 4, 5, 4));

        // 非牵制子随意走不算送将（移除黑车，无将军）
        b[6][4] = 0;
        b[1][4] = 0;
        b[6][0] = 1;
        g.restore(b, 1, false, 0);
        assertFalse(g.inCheck(1));
        assertFalse(g.wouldSelfCheck(6, 0, 5, 0));
    }

    @Test
    public void dialogScrollViewIsCappedAndSelfManaged() {
        Context app = RuntimeEnvironment.getApplication();
        GlassDialog d = new GlassDialog(app).setDialogTitle("历史记录");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 40; i++) sb.append("记录 ").append(i).append(" · 2026-12-22\n");
        d.setMessage(sb.toString());
        d.show();
        assertNotNull(d.scrollView());
        assertTrue("弹窗内容区应使用无回弹 PageScrollView", d.scrollView() instanceof PageScrollView);
        int w = 1080;
        d.scrollView().measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int screenH = app.getResources().getDisplayMetrics().heightPixels;
        int cap = Math.max(Ui.dp(app, 240), (int) (screenH * 0.55f));
        assertTrue("长内容高度应受屏幕比例上限约束", d.scrollView().getMeasuredHeight() <= cap);
        assertTrue("内容应超出可视高度才可滚动", d.scrollView().getChildAt(0).getMeasuredHeight()
                > d.scrollView().getMeasuredHeight());
        d.scrollView().layout(0, 0, w, d.scrollView().getMeasuredHeight());
        int h = d.scrollView().getMeasuredHeight();
        long t = android.os.SystemClock.uptimeMillis();
        d.scrollView().dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, w / 2f, h * .8f, 0));
        d.scrollView().dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 16, android.view.MotionEvent.ACTION_MOVE, w / 2f, h * .5f, 0));
        d.scrollView().dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 32, android.view.MotionEvent.ACTION_MOVE, w / 2f, h * .15f, 0));
        d.scrollView().dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 48, android.view.MotionEvent.ACTION_UP, w / 2f, h * .15f, 0));
        assertTrue("拖动后应发生滚动", d.scrollView().getScrollY() > 0);
        d.dismiss();
    }

    @Test
    public void junqiAiStartsWithDeterministicSetupLayout() {
        JunqiGame g = new JunqiGame();
        int p1 = 0, p2 = 0;
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++) {
                int v = g.at(r, c);
                if (v > 0) p1++;
                else if (v < 0) p2++;
            }
        assertEquals(25, p1);
        assertEquals(25, p2);
        // 1.0.4：AI 阵型随机 —— 军旗随机在任一大本营，但每套阵型都必须合法
        assertTrue("正手军旗应在大本营", g.at(11, 1) == 11 || g.at(11, 3) == 11);
        assertTrue("反手军旗应在大本营", g.at(0, 1) == -11 || g.at(0, 3) == -11);
        int[][] canon1 = JunqiSetup.normalize(boardOf(g), 1);
        assertTrue(JunqiSetup.isValidLayout(canon1));
        assertTrue(JunqiSetup.isValidLayout(JunqiSetup.normalize(boardOf(g), 2)));
        // 两局开局阵型不应完全相同
        boolean anyDiff = false;
        for (int k = 0; k < 5 && !anyDiff; k++) {
            JunqiGame g2 = new JunqiGame();
            for (int r = 0; r < 12 && !anyDiff; r++)
                for (int c = 0; c < 5; c++)
                    if (g2.at(r, c) != g.at(r, c)) {
                        anyDiff = true;
                        break;
                    }
        }
        assertTrue("军棋 AI 阵型每次开局应有变化", anyDiff);
    }

    private static int[][] boardOf(SquareGame g) {
        int[][] b = new int[g.rows()][g.cols()];
        for (int r = 0; r < g.rows(); r++)
            for (int c = 0; c < g.cols(); c++) b[r][c] = g.at(r, c);
        return b;
    }
}
