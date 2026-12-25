package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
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
import android.widget.TextView;

import com.lean.board.board.SquareActivity;
import com.lean.board.board.SquareFactory;
import com.lean.board.board.SquareGame;
import com.lean.board.board.SquareSave;
import com.lean.board.mini.Game2048Activity;
import com.lean.board.mini.Minesweeper;
import com.lean.board.mini.MinesweeperActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

/** Robolectric 界面冒烟：真实启动各 Activity、布局并执行 onDraw，防止启动期崩溃回归。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class UiSmokeTest {

    private static final String[] SQUARE_KEYS = {"go", "chess", "jungle", "checkers", "junqi"};

    private static void pump(Activity a) {
        View decor = a.getWindow().getDecorView();
        int w = 1080, h = 2340;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(bmp));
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

    private static boolean containsText(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++)
                if (containsText(g.getChildAt(i), text)) return true;
        }
        return false;
    }

    private static Intent sqIntent(String key, int mode, int side) {
        return new Intent(RuntimeEnvironment.getApplication(), SquareActivity.class)
                .putExtra("key", key).putExtra("mode", mode).putExtra("diff", 1)
                .putExtra("side", side).putExtra("size", 0).putExtra("rule", 0);
    }

    @Test
    public void mainTabsAndPages() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        pump(a);
        Method switchTab = MainActivity.class.getDeclaredMethod("switchTab", int.class);
        switchTab.setAccessible(true);
        for (int i = 0; i < 4; i++) {
            switchTab.invoke(a, i);
            pump(a);
        }
        switchTab.invoke(a, 1);
        Method showGame = MainActivity.class.getDeclaredMethod("showGame", int.class);
        showGame.setAccessible(true);
        for (String k : SQUARE_KEYS) {
            setField(a, "curKey", k);
            showGame.invoke(a, 2);
            pump(a);
        }
        showGame.invoke(a, 0);
        pump(a);
        showGame.invoke(a, 1);
        pump(a);
        Method showSettings = MainActivity.class.getDeclaredMethod("showSettings");
        showSettings.setAccessible(true);
        showSettings.invoke(a);
        pump(a);
        Method showAbout = MainActivity.class.getDeclaredMethod("showAbout");
        showAbout.setAccessible(true);
        showAbout.invoke(a);
        pump(a);
        a.onBackPressed();
        assertEquals(0, (int) field(a, "page"));
    }

    @Test
    public void squareFreshAllKeysAndFlip() throws Exception {
        for (String k : SQUARE_KEYS) {
            for (int mode : new int[]{0, 1}) {
                for (int side : new int[]{1, 2}) {
                    if (mode == 1 && side == 2) continue;
                    SquareActivity a = Robolectric.buildActivity(SquareActivity.class, sqIntent(k, mode, side)).setup().get();
                    pump(a);
                    boolean flipped = (boolean) field(a, "flipped");
                    assertEquals(k + " mode=" + mode + " side=" + side, mode != 1 && side == 2, flipped);
                    assertNotNull(field(a, "g"));
                }
            }
        }
    }

    @Test
    public void squareResumeAllKeys() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        for (String k : SQUARE_KEYS) {
            SquareGame g = SquareFactory.create(k, 0, 0);
            int rows = g.rows(), cols = g.cols();
            int[][] bd = new int[rows][cols];
            for (int r = 0; r < rows; r++)
                for (int c = 0; c < cols; c++) bd[r][c] = g.at(r, c);
            SquareSave.save(app, k, SquareSave.make(k, 0, 0, 1, 2, 0, 1, 2, false, 0, bd));
            assertTrue(k, SquareSave.has(app, k));
            Intent it = new Intent(app, SquareActivity.class).putExtra("key", k).putExtra("resume", true);
            SquareActivity a = Robolectric.buildActivity(SquareActivity.class, it).setup().get();
            pump(a);
            assertEquals(k, 1, (int) field(a, "moveCount"));
            assertTrue(k + " flipped on resume", (boolean) field(a, "flipped"));
        }
    }

    @Test
    public void playActivitySmoke() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        // 五子棋：人机执黑先手、双人；象棋：人机执红先手、双人
        int[][] cases = {{0, 0, 1}, {0, 1, 1}, {1, 0, 0}, {1, 1, 0}};
        for (int[] cs : cases) {
            Intent it = new Intent(app, PlayActivity.class).putExtra("game", cs[0])
                    .putExtra("mode", cs[1]).putExtra("side", cs[2]).putExtra("diff", 1);
            PlayActivity a = Robolectric.buildActivity(PlayActivity.class, it).setup().get();
            pump(a);
            assertNotNull(a);
        }
    }

    @Test
    public void miniGamesAndMinesweeperLongPress() throws Exception {
        Game2048Activity g = Robolectric.buildActivity(Game2048Activity.class).setup().get();
        pump(g);

        MinesweeperActivity m = Robolectric.buildActivity(MinesweeperActivity.class).setup().get();
        pump(m);
        View board = (View) field(m, "board");
        float cell = (float) field(board, "cell");
        float ox = (float) field(board, "ox");
        float oy = (float) field(board, "oy");
        assertTrue("board laid out cell=" + cell, cell > 10f);
        Minesweeper game = (Minesweeper) field(m, "game");
        float x = ox + cell * 0.5f, y = oy + cell * 0.5f;

        // 长按 380ms → 标旗，抬手不翻开
        long t0 = SystemClock.uptimeMillis();
        board.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, x, y, 0));
        ShadowLooper.idleMainLooper(450, TimeUnit.MILLISECONDS);
        board.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 460, MotionEvent.ACTION_UP, x, y, 0));
        assertTrue("long press flags", game.flag[0][0]);
        assertTrue("long press does not reveal", !game.open[0][0]);

        // 再次长按 → 取消标记
        long t1 = SystemClock.uptimeMillis();
        board.dispatchTouchEvent(MotionEvent.obtain(t1, t1, MotionEvent.ACTION_DOWN, x, y, 0));
        ShadowLooper.idleMainLooper(450, TimeUnit.MILLISECONDS);
        board.dispatchTouchEvent(MotionEvent.obtain(t1, t1 + 460, MotionEvent.ACTION_UP, x, y, 0));
        assertTrue("second long press clears flag", !game.flag[0][0]);

        // 短按 → 翻开
        long t2 = SystemClock.uptimeMillis();
        board.dispatchTouchEvent(MotionEvent.obtain(t2, t2, MotionEvent.ACTION_DOWN, x, y, 0));
        ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS);
        board.dispatchTouchEvent(MotionEvent.obtain(t2, t2 + 60, MotionEvent.ACTION_UP, x, y, 0));
        assertTrue("tap reveals", game.open[0][0]);
        pump(m);

        // 难度切到 16×16 再绘制
        View hard = (View) field(m, "hardBtn");
        if (hard != null) hard.performClick();
        pump(m);
    }

    @Test
    public void darkModeAndMaterialVariants() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Settings.setTheme(app, Settings.THEME_DARK);
        for (int mat = 0; mat < 3; mat++) {
            Settings.setMaterial(app, mat);
            MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
            pump(a);
        }
        for (String k : new String[]{"go", "checkers", "chess", "jungle", "junqi"}) {
            SquareActivity a = Robolectric.buildActivity(SquareActivity.class, sqIntent(k, 0, 1)).setup().get();
            pump(a);
        }
        MinesweeperActivity m = Robolectric.buildActivity(MinesweeperActivity.class).setup().get();
        pump(m);
        Game2048Activity g = Robolectric.buildActivity(Game2048Activity.class).setup().get();
        pump(g);
        Settings.setTheme(app, Settings.THEME_SYSTEM);
        Settings.setMaterial(app, Settings.MATERIAL_LIQUID);
    }

    @Test
    public void continueEntryShownAndRefreshedOnResume() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        SquareGame g = SquareFactory.create("go", 0, 0);
        int rows = g.rows(), cols = g.cols();
        int[][] bd = new int[rows][cols];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) bd[r][c] = g.at(r, c);
        SquareSave.save(app, "go", SquareSave.make("go", 0, 0, 1, 1, 0, 1, 1, false, 0, bd));
        assertTrue(SquareSave.has(app, "go"));

        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Method showGame = MainActivity.class.getDeclaredMethod("showGame", int.class);
        showGame.setAccessible(true);
        setField(a, "curKey", "go");
        showGame.invoke(a, 2);
        pump(a);
        String cont = a.getString(R.string.continue_game);
        View decor = a.getWindow().getDecorView();
        assertTrue("continue entry on square game page", containsText(decor, cont));
        // 从对局页返回时 onResume 触发刷新，仍能立即看到「继续上次对局」
        a.onResume();
        pump(a);
        assertEquals(1, (int) field(a, "page"));
        assertTrue("continue entry after onResume", containsText(decor, cont));
    }

    @Test
    public void ddzLobbySmoke() throws Exception {
        com.lean.board.ddz.DdzLobbyActivity a = Robolectric.buildActivity(com.lean.board.ddz.DdzLobbyActivity.class).setup().get();
        pump(a);
        assertNotNull(a);
    }
}
