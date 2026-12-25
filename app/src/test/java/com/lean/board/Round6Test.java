package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import com.lean.board.board.SquareBoardView;
import com.lean.board.gomoku.GomokuBoardView;
import com.lean.board.xiangqi.XiangqiBoardView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** r6 回归：卡片起手滚动、点击不误触、tab 重复点击不重建、设置页重建保持、回放使用真实棋盘。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w360dp-h600dp-xxhdpi")
public class Round6Test {

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void layout(Activity a, int w, int h) {
        View decor = a.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(bmp));
    }

    private static View findScroll(View v) {
        if (v instanceof PageScrollView) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findScroll(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    /** 在滚动容器里找到第一个可点击的大卡片。 */
    private static View findCard(View v, int[] origin, int[] out) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c.hasOnClickListeners() && c.getVisibility() == View.VISIBLE) {
                    out[0] = origin[0] + (c.getLeft() + c.getRight()) / 2;
                    out[1] = origin[1] + (c.getTop() + c.getBottom()) / 2;
                    return c;
                }
                int[] next = {origin[0] + c.getLeft() - (c.getScrollX()), origin[1] + c.getTop() - c.getScrollY()};
                View r = findCard(c, next, out);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static void send(View decor, long down, long t, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, t, action, x, y, 0);
        decor.dispatchTouchEvent(e);
        e.recycle();
    }

    @Test
    public void dragStartingOnCardScrollsPage() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        int w = 1080, h = 1800;
        layout(a, w, h);
        View decor = a.getWindow().getDecorView();
        View scroll = findScroll(decor);
        assertNotNull(scroll);
        int[] p = new int[2];
        View card = findCard(decor, new int[]{0, 0}, p);
        assertNotNull(card);

        // 从卡片中部起手向上拖 320px
        long down = SystemClock.uptimeMillis();
        send(decor, down, down, MotionEvent.ACTION_DOWN, p[0], p[1]);
        for (int i = 1; i <= 16; i++) {
            send(decor, down, down + i * 8, MotionEvent.ACTION_MOVE, p[0], p[1] - i * 20);
        }
        send(decor, down, down + 140, MotionEvent.ACTION_UP, p[0], p[1] - 320);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);

        int scrollY = ((android.widget.ScrollView) scroll).getScrollY();
        assertTrue("从卡片起手拖动应滚动页面，实际 scrollY=" + scrollY, scrollY > 50);
    }

    @Test
    public void tapOnCardStillOpensGame() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        int w = 1080, h = 1800;
        layout(a, w, h);
        View decor = a.getWindow().getDecorView();
        int[] p = new int[2];
        View card = findCard(decor, new int[]{0, 0}, p);
        assertNotNull(card);

        long down = SystemClock.uptimeMillis();
        send(decor, down, down, MotionEvent.ACTION_DOWN, p[0], p[1]);
        send(decor, down, down + 60, MotionEvent.ACTION_UP, p[0], p[1]);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS);
        // 点第一张卡片（五子棋）→ 进入模式页 PAGE_GAME = 1
        assertEquals(1, (int) field(a, "page"));
    }

    @Test
    public void repeatedSameTabClickDoesNotRebuildOrAnimate() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        layout(a, 1080, 2340);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        View current = (View) field(a, "currentPage");
        assertNotNull(current);
        current.setTranslationX(0f);
        Method switchTab = MainActivity.class.getDeclaredMethod("switchTab", int.class);
        switchTab.setAccessible(true);
        switchTab.invoke(a, 1);
        assertSame("重复点当前标签不应重建页面", current, field(a, "currentPage"));
        assertEquals("重复点当前标签不应重放平移进入动画", 0f, current.getTranslationX(), 0.001f);
    }

    @Test
    public void settingsStaysOnSettingsAfterRecreate() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctrl.get();
        layout(a, 1080, 2340);
        Method showSettings = MainActivity.class.getDeclaredMethod("showSettings");
        showSettings.setAccessible(true);
        showSettings.invoke(a);
        assertEquals(2, (int) field(a, "page"));

        ctrl.recreate();
        MainActivity b = ctrl.get();
        layout(b, 1080, 2340);
        assertEquals("主题/语言/材质/全屏切换重建后应仍在设置页", 2, (int) field(b, "page"));
    }

    @Test
    public void replayUsesRealBoardViews() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        HistoryStore.clear(app);
        String[] kinds = {"gomoku", "xiangqi", "go", "checkers", "chess", "jungle", "junqi"};
        for (String k : kinds) {
            HistoryStore.Entry e = new HistoryStore.Entry();
            e.kind = k;
            e.mode = 0;
            e.side = 1;
            e.winner = 1;
            e.size = 0;
            e.rule = 0;
            e.diff = 1;
            if ("gomoku".equals(k)) {
                e.moves.add(new int[]{7, 7});
                e.moves.add(new int[]{7, 8});
                e.moves.add(new int[]{8, 8});
            } else if ("xiangqi".equals(k)) {
                e.moves.add(new int[]{6, 0, 5, 0});
            } else {
                e.moves.add(new int[]{2, 2, 2, 2});
            }
            HistoryStore.add(app, e);
        }
        for (int i = 0; i < kinds.length; i++) {
            ReplayActivity ra = Robolectric.buildActivity(ReplayActivity.class,
                    new Intent(app, ReplayActivity.class).putExtra("index", i)).setup().get();
            layout(ra, 1080, 2340);
            HistoryStore.Entry e = HistoryStore.get(app, i);
            Method jump = ReplayActivity.class.getDeclaredMethod("jump", int.class);
            jump.setAccessible(true);
            jump.invoke(ra, e.moves.size());
            layout(ra, 1080, 2340);
            View board = (View) field(ra, "board");
            assertNotNull(kinds[i] + " 回放应有棋盘", board);
            if ("gomoku".equals(e.kind)) assertTrue(board instanceof GomokuBoardView);
            else if ("xiangqi".equals(e.kind)) assertTrue(board instanceof XiangqiBoardView);
            else assertTrue(e.kind + " 应使用 SquareBoardView", board instanceof SquareBoardView);
        }
    }
}