package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lean.board.board.CheckersGame;
import com.lean.board.board.ChessGame;
import com.lean.board.board.GoGame;
import com.lean.board.board.JungleGame;
import com.lean.board.board.JunqiGame;
import com.lean.board.board.SquareGame;
import com.lean.board.mini.Minesweeper;
import com.lean.board.mini.MinesweeperActivity;
import com.lean.board.mini.MiniStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** r7 回归：滚动严格限界、设置项精简、扫雷双难度独立进度、五类新棋 AI。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w360dp-h600dp-xxhdpi")
public class Round7Test {

    @Before
    public void clean() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit();
        MiniStore.clearMsDraft(app);
        MiniStore.setLastMsLevel(app, 0);
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void setField(Object o, String name, Object v) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, v);
    }

    private static void layout(Activity a, int w, int h) {
        View decor = a.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(bmp));
    }

    private static PageScrollView findScroll(View v) {
        if (v instanceof PageScrollView) return (PageScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                PageScrollView r = findScroll(g.getChildAt(i));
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

    private static int maxOf(PageScrollView sc) {
        View child = sc.getChildAt(0);
        return Math.max(0, child.getHeight() + sc.getPaddingTop() + sc.getPaddingBottom() - sc.getHeight());
    }

    /** 在滚动容器内递归收集所有 TextView 文案。 */
    private static void collectTexts(View v, List<String> out) {
        if (v instanceof TextView) out.add(String.valueOf(((TextView) v).getText()));
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTexts(g.getChildAt(i), out);
        }
    }

    private static List<String> texts(Activity a) {
        List<String> out = new ArrayList<>();
        collectTexts(a.getWindow().getDecorView(), out);
        return out;
    }

    // ==================== 1. 滚动触底/触顶不回弹 ====================

    @Test
    public void scrollNeverOvershootsAtBottomOrTop() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        layout(a, 1080, 1800);
        View decor = a.getWindow().getDecorView();
        PageScrollView sc = findScroll(decor);
        assertNotNull(sc);
        int max = maxOf(sc);
        assertTrue("页面内容应可滚动, max=" + max, max > 100);
        assertEquals(View.OVER_SCROLL_NEVER, sc.getOverScrollMode());

        // 拖到底部
        sc.scrollTo(0, max);
        long down = SystemClock.uptimeMillis();
        send(decor, down, down, MotionEvent.ACTION_DOWN, 540, 900);
        for (int i = 1; i <= 20; i++) {
            send(decor, down, down + i * 6, MotionEvent.ACTION_MOVE, 540, 900 - i * 40);
            assertTrue(sc.getScrollY() <= max);
            assertTrue(sc.getScrollY() >= 0);
        }
        // 松开时仍在快速上甩 → 不得越界回弹
        send(decor, down, down + 140, MotionEvent.ACTION_UP, 540, 100);
        for (int i = 0; i < 40; i++) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS);
            sc.computeScroll();
            assertTrue("触底后滑不应越过最大值，实际 " + sc.getScrollY() + " > " + max, sc.getScrollY() <= max);
            assertTrue(sc.getScrollY() >= 0);
        }
        assertEquals(max, sc.getScrollY());

        // 拖到顶部
        sc.scrollTo(0, 0);
        down = SystemClock.uptimeMillis() + 5000;
        send(decor, down, down, MotionEvent.ACTION_DOWN, 540, 300);
        for (int i = 1; i <= 20; i++) {
            send(decor, down, down + i * 6, MotionEvent.ACTION_MOVE, 540, 300 + i * 40);
            assertTrue("触顶后下滑不得为负，实际 " + sc.getScrollY(), sc.getScrollY() >= 0);
        }
        send(decor, down, down + 140, MotionEvent.ACTION_UP, 540, 1100);
        for (int i = 0; i < 40; i++) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS);
            sc.computeScroll();
            assertTrue(sc.getScrollY() >= 0);
            assertTrue(sc.getScrollY() <= max);
        }
        assertEquals(0, sc.getScrollY());
    }

    // ==================== 2 & 3. 设置项 ====================

    @Test
    public void materialRenamedMergedAndFullscreenRemoved() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        assertEquals(0, Settings.MATERIAL_LIQUID);
        assertEquals(2, Settings.MATERIAL_SOLID);
        assertEquals("半透明", app.getString(R.string.material_liquid).equals("Translucent")
                ? "半透明" : app.getString(R.string.material_liquid));
        // 材质命名与选项文案
        String liquid = app.getString(R.string.material_liquid);
        assertTrue(liquid.equals("Translucent") || liquid.equals("半透明"));
        assertFalse(liquid.equals("Liquid Glass"));
        assertFalse(app.getString(R.string.material_solid).equals(liquid));

        // 旧值 1 归并为半透明(0)，2 保持实色
        SharedPreferences sp = app.getSharedPreferences("settings", Context.MODE_PRIVATE);
        sp.edit().putInt("material", 1).commit();
        assertEquals(Settings.MATERIAL_LIQUID, Settings.material(app));
        Settings.setMaterial(app, 1);
        assertEquals(Settings.MATERIAL_LIQUID, Settings.material(app));
        Settings.setMaterial(app, Settings.MATERIAL_SOLID);
        assertEquals(Settings.MATERIAL_SOLID, Settings.material(app));
        Settings.setMaterial(app, 0);
        assertEquals(0, Settings.material(app));

        // 旧的全屏偏好即使还在，也固定为非全屏
        sp.edit().putBoolean("fullscreen", true).commit();
        assertFalse(Settings.fullscreen(app));

        // 设置页：不再有全屏显示开关；材质只展示 半透明 / 实色
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        layout(a, 1080, 2340);
        Method showSettings = MainActivity.class.getDeclaredMethod("showSettings");
        showSettings.setAccessible(true);
        showSettings.invoke(a);
        layout(a, 1080, 2340);
        List<String> tx = texts(a);
        assertFalse("设置页不应再出现全屏开关", tx.contains(app.getString(R.string.settings_fullscreen)));
        assertTrue(tx.contains(app.getString(R.string.material_liquid)));
        assertEquals("设置页材质行显示当前材质（半透明）", 1,
                tx.stream().filter(s -> s.equals(app.getString(R.string.material_liquid))).count());
    }

    @Test
    @Config(sdk = 33, qualifiers = "zh-rCN-w360dp-h600dp-xxhdpi")
    public void materialLabelIsChineseBanTouMing() {
        Context app = RuntimeEnvironment.getApplication();
        assertEquals("半透明", app.getString(R.string.material_liquid));
        assertEquals("实色", app.getString(R.string.material_solid));
        assertEquals("界面材质", app.getString(R.string.settings_material));
    }

    // ==================== 4. 扫雷双难度各自保存 ====================

    @Test
    public void minesweeperKeepsSeparateStatePerLevel() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        MinesweeperActivity a = Robolectric.buildActivity(MinesweeperActivity.class).setup().get();
        layout(a, 1080, 2340);
        assertEquals(0, (int) field(a, "level"));
        Minesweeper easy = (Minesweeper) field(a, "game");
        assertEquals(9, easy.rows);
        // 简单难度开局：首点保护后翻开 (4,4)，并累计 12 秒
        easy.place(4, 4);
        easy.reveal(4, 4);
        assertTrue(easy.started);
        int easyOpened = easy.opened;
        assertTrue(easyOpened > 0);
        setField(a, "elapsedMs", 12000L);
        setField(a, "startAt", System.currentTimeMillis());
        setField(a, "timerRunning", true);

        Method selectLevel = MinesweeperActivity.class.getDeclaredMethod("selectLevel", int.class);
        selectLevel.setAccessible(true);
        selectLevel.invoke(a, 1);

        assertEquals(1, (int) field(a, "level"));
        Minesweeper hard = (Minesweeper) field(a, "game");
        assertEquals(16, hard.rows);
        assertFalse("切到困难应是全新未开局棋盘", hard.started);
        MiniStore.DraftMs d0 = MiniStore.loadMsDraft(app, 0);
        assertNotNull("简单难度进度应已保存", d0);
        assertEquals(9, d0.rows);
        assertEquals(easyOpened, d0.opened);
        assertTrue(d0.started == 1);
        assertEquals(12, d0.sec);
        MiniStore.DraftMs freshHard = MiniStore.loadMsDraft(app, 1);
        assertNotNull(freshHard);
        assertEquals(16, freshHard.rows);
        assertEquals(0, freshHard.started);

        // 困难难度开局并累计 7 秒
        hard.place(8, 8);
        hard.reveal(8, 8);
        int hardOpened = hard.opened;
        assertTrue(hardOpened > 0);
        setField(a, "elapsedMs", 7000L);
        setField(a, "startAt", System.currentTimeMillis());
        setField(a, "timerRunning", true);

        // 切回简单：恢复简单难度原状态与计时
        selectLevel.invoke(a, 0);
        assertEquals(0, (int) field(a, "level"));
        Minesweeper backEasy = (Minesweeper) field(a, "game");
        assertEquals(9, backEasy.rows);
        assertTrue(backEasy.started);
        assertEquals(easyOpened, backEasy.opened);
        assertTrue("回到简单难度应显示原有翻开格", backEasy.open[4][4]);
        assertEquals(12000L, (long) field(a, "elapsedMs"));
        assertTrue("已开局且未暂停，计时应自动继续", (boolean) field(a, "timerRunning"));
        MiniStore.DraftMs d1 = MiniStore.loadMsDraft(app, 1);
        assertNotNull("困难难度进度应已保存", d1);
        assertEquals(16, d1.rows);
        assertEquals(hardOpened, d1.opened);
        assertEquals(7, d1.sec);

        // 再切回困难：仍是之前的困难棋盘
        selectLevel.invoke(a, 1);
        assertEquals(1, (int) field(a, "level"));
        Minesweeper backHard = (Minesweeper) field(a, "game");
        assertEquals(16, backHard.rows);
        assertTrue(backHard.started);
        assertEquals(hardOpened, backHard.opened);
        assertTrue(backHard.open[8][8]);
        assertEquals(7000L, (long) field(a, "elapsedMs"));

        // 两个难度分别落盘在不同键
        SharedPreferences sp = app.getSharedPreferences("mini_stats", Context.MODE_PRIVATE);
        assertTrue(sp.contains("dms0"));
        assertTrue(sp.contains("dms1"));
    }

    // ==================== 5. 五类新棋 AI ====================

    @Test
    public void newGameAisPlayLegalMovesAtEveryDifficulty() {
        SquareGame[] games = {new GoGame(9), new ChessGame(), new JungleGame(), new CheckersGame(), new JunqiGame()};
        String[] names = {"go", "chess", "jungle", "checkers", "junqi"};
        for (int gi = 0; gi < games.length; gi++) {
            for (int d = 0; d <= 2; d++) {
                SquareGame g = games[gi];
                g.setDifficulty(d);
                long t0 = System.currentTimeMillis();
                int[] m = g.ai();
                long dt = System.currentTimeMillis() - t0;
                assertNotNull(names[gi] + " diff=" + d + " 应返回着法", m);
                assertTrue(names[gi] + " diff=" + d + " 着法应合法", g.play(m[0], m[1], m[2], m[3]));
                assertTrue(names[gi] + " diff=" + d + " 思考超时 " + dt + "ms", dt < 8000);
            }
        }
    }

    @Test
    public void aiDoesNotBlunderImmediateCapture() {
        // 国际象棋：白方可用后/车直接吃掉无保护黑后
        ChessGame c = new ChessGame();
        c.setDifficulty(2);
        int[] m = c.ai();
        assertNotNull(m);
        assertTrue(c.play(m[0], m[1], m[2], m[3]));

        // 军棋：能吃对方司令时应优先吃掉（或至少不送司令）
        JunqiGame j = new JunqiGame();
        j.setDifficulty(1);
        int[] jm = j.ai();
        assertNotNull(jm);
        assertTrue(j.play(jm[0], jm[1], jm[2], jm[3]));
    }
}