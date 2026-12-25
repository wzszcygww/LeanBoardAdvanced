package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.lean.board.board.JunqiGame;
import com.lean.board.board.JunqiLayoutStore;
import com.lean.board.board.JunqiSetup;
import com.lean.board.board.SquareActivity;
import com.lean.board.board.SquareBoardView;
import com.lean.board.board.SquareGame;
import com.lean.board.board.SquareSave;
import com.lean.board.board.ChessGame;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** r9 界面回归：军棋摆棋/同屏分步/布局弹窗、历史列表滚动、回放动画、国象将军提示。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class Round9UiTest {

    private static void pump(Activity a) {
        pump(a, 1080, 2340);
    }

    private static void pump(Activity a, int w, int h) {
        View decor = a.getWindow().getDecorView();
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

    private static Object call(Object o, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(o, args);
    }

    private static void tap(View v, float x, float y) {
        long t = SystemClock.uptimeMillis();
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x, y, 0));
    }

    private static void drag(View v, float x0, float y0, float x1, float y1) {
        long t = SystemClock.uptimeMillis();
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x0, y0, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 16, MotionEvent.ACTION_MOVE,
                (x0 + x1) / 2, (y0 + y1) / 2, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 32, MotionEvent.ACTION_MOVE, x1, y1, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 48, MotionEvent.ACTION_UP, x1, y1, 0));
    }

    private static void swipeUp(View v, float x, float y0, float y1) {
        long t = SystemClock.uptimeMillis();
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y0, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 16, MotionEvent.ACTION_MOVE, x, (y0 + y1) / 2f, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 32, MotionEvent.ACTION_MOVE, x, y1, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 48, MotionEvent.ACTION_UP, x, y1, 0));
    }

    private static Intent sqIntent(String key, int mode, int side) {
        return new Intent(RuntimeEnvironment.getApplication(), SquareActivity.class)
                .putExtra("key", key).putExtra("mode", mode).putExtra("diff", 1)
                .putExtra("side", side).putExtra("size", 0).putExtra("rule", 0);
    }

    private static View findTagged(View v, String tag, List<View> out) {
        if (tag.equals(v.getTag())) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) findTagged(g.getChildAt(i), tag, out);
        }
        return v;
    }

    private static Button findButton(View v, String text) {
        if (v instanceof Button && text.contentEquals(((Button) v).getText())) return (Button) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                Button b = findButton(g.getChildAt(i), text);
                if (b != null) return b;
            }
        }
        return null;
    }

    private static EditText findEdit(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText e = findEdit(g.getChildAt(i));
                if (e != null) return e;
            }
        }
        return null;
    }

    @Test
    public void junqiSetupTapDragAndStartWithAiLayout() throws Exception {
        SquareActivity a = Robolectric.buildActivity(SquareActivity.class, sqIntent("junqi", 0, 1)).setup().get();
        pump(a);
        assertTrue((boolean) field(a, "junqiSetupActive"));
        View board = (View) field(a, "board");
        float cell = (float) field(board, "cell");
        float ox = (float) field(board, "ox");
        float oy = (float) field(board, "oy");
        float margin = Ui.dp(a, 8);
        float step = (board.getWidth() - 2 * margin) / 6f;
        float ts = Math.min(cell * .72f, step * .80f);
        float trayTop = oy + 11 * cell + .42f * cell + .18f * cell;
        float cy = trayTop + ts * .78f;

        // 点选托盘第一枚（司令）再点棋盘 (6,2) 放置
        tap(board, margin + step * .5f, cy);
        assertEquals(1, (int) field(a, "traySelType"));
        tap(board, ox + 2 * cell, oy + 6 * cell);
        int[][] sb = (int[][]) field(a, "setupBoard");
        assertEquals(1, sb[6][2]);

        // 拖动托盘当前第一枚（司令已摆完，军长前移到第一格）到 (6,3)
        drag(board, margin + step * .5f, cy, ox + 3 * cell, oy + 6 * cell);
        assertEquals(2, sb[6][3]);

        // 轻点已摆棋子收回托盘
        tap(board, ox + 3 * cell, oy + 6 * cell);
        assertEquals(0, sb[6][3]);

        // 直接套用默认阵型并开始
        setField(a, "setupBoard", JunqiSetup.canonicalLayout());
        call(a, "refresh", new Class<?>[0]);
        Button next = (Button) field(a, "setupNextBtn");
        assertEquals(a.getString(R.string.junqi_start), next.getText().toString());
        next.performClick();
        assertFalse((boolean) field(a, "junqiSetupActive"));
        SquareGame g = (SquareGame) field(a, "g");
        int pos = 0, neg = 0;
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++) {
                int v = g.at(r, c);
                if (v > 0) pos++;
                else if (v < 0) neg++;
            }
        assertEquals("双方应各 25 子", 25, pos);
        assertEquals(25, neg);
        assertTrue("AI 军旗应在大本营（1.0.4 起阵型随机）", g.at(0, 1) == -11 || g.at(0, 3) == -11);
        assertEquals(View.VISIBLE, ((View) field(a, "btnUndo")).getVisibility());
        assertEquals(View.GONE, next.getVisibility());
    }

    @Test
    public void junqiPvpTwoStageSetupHasNoStepBack() throws Exception {
        SquareActivity a = Robolectric.buildActivity(SquareActivity.class, sqIntent("junqi", 1, 1)).setup().get();
        pump(a);
        int[][] canon = JunqiSetup.canonicalLayout();
        setField(a, "setupBoard", canon);
        call(a, "refresh", new Class<?>[0]);
        Button next = (Button) field(a, "setupNextBtn");
        assertEquals(a.getString(R.string.junqi_next), next.getText().toString());
        next.performClick();
        assertTrue((boolean) field(a, "junqiSetupActive"));
        assertEquals(2, (int) field(a, "setupSide"));
        assertEquals(View.GONE, ((View) field(a, "btnUndo")).getVisibility());
        assertEquals(a.getString(R.string.junqi_start), next.getText().toString());

        int[][] sb = (int[][]) field(a, "setupBoard");
        int[][] side2 = JunqiSetup.layoutForSide(canon, 2);
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++)
                if (side2[r][c] != 0) sb[r][c] = side2[r][c];
        call(a, "refresh", new Class<?>[0]);
        next.performClick();
        assertFalse((boolean) field(a, "junqiSetupActive"));
        SquareGame g = (SquareGame) field(a, "g");
        int pos = 0, neg = 0;
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++) {
                int v = g.at(r, c);
                if (v > 0) pos++;
                else if (v < 0) neg++;
            }
        assertEquals(25, pos);
        assertEquals(25, neg);
        assertFalse((boolean) field(a, "flipped"));
        assertEquals("红方（先手）先走", 1, g.turn());
        assertEquals(View.VISIBLE, ((View) field(a, "btnUndo")).getVisibility());
    }

    @Test
    public void junqiLayoutDialogPreviewApplyAndSave() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("junqi_layouts", Context.MODE_PRIVATE).edit().clear().commit();
        SquareActivity a = Robolectric.buildActivity(SquareActivity.class, sqIntent("junqi", 0, 1)).setup().get();
        pump(a);
        call(a, "showJunqiLayoutDialog", new Class<?>[0]);
        Dialog d = ShadowDialog.getLatestDialog();
        assertNotNull(d);
        assertTrue(d.isShowing());
        List<View> previews = new ArrayList<>();
        findTagged(d.getWindow().getDecorView(), "junqi_preview", previews);
        assertTrue("布局列表应带可预览小棋盘（预设至少 2 个）", previews.size() >= 2);

        // 应用第一个预设
        Button apply = null;
        for (View v : allChildren(d.getWindow().getDecorView())) {
            if (v instanceof Button && a.getString(R.string.junqi_apply).contentEquals(((Button) v).getText())) {
                apply = (Button) v;
                break;
            }
        }
        assertNotNull(apply);
        apply.performClick();
        assertEquals(25, JunqiSetup.placedCount((int[][]) field(a, "setupBoard"), 1));

        // 保存当前布局并命名
        call(a, "showSaveLayoutDialog", new Class<?>[0]);
        Dialog sd = ShadowDialog.getLatestDialog();
        EditText et = findEdit(sd.getWindow().getDecorView());
        assertNotNull(et);
        et.setText("我的测试阵型");
        Button save = findButton(sd.getWindow().getDecorView(), a.getString(R.string.save));
        assertNotNull(save);
        save.performClick();
        List<JunqiLayoutStore.Layout> users = JunqiLayoutStore.userLayouts(app);
        assertEquals(1, users.size());
        assertEquals("我的测试阵型", users.get(0).name);
        JunqiLayoutStore.delete(app, 0);
    }

    private static List<View> allChildren(View v) {
        List<View> out = new ArrayList<>();
        out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(allChildren(g.getChildAt(i)));
        }
        return out;
    }

    @Test
    public void historyListScrolls() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        HistoryStore.clear(app);
        for (int i = 0; i < 24; i++) {
            HistoryStore.Entry e = new HistoryStore.Entry();
            e.kind = "go";
            e.mode = 1;
            e.side = 1;
            e.winner = 1;
            e.at = 1700000000000L + i;
            e.moves.add(new int[]{3, 3, 3, 3});
            HistoryStore.add(app, e);
        }
        HistoryActivity a = Robolectric.buildActivity(HistoryActivity.class).setup().get();
        pump(a);
        List<View> pages = new ArrayList<>();
        findPageScroll(a.getWindow().getDecorView(), pages);
        assertFalse("历史页应有可滚动容器", pages.isEmpty());
        PageScrollView pv = (PageScrollView) pages.get(0);
        assertTrue(pv.getChildAt(0).getHeight() > pv.getHeight());
        swipeUp(pv, pv.getWidth() / 2f, pv.getHeight() * .8f, pv.getHeight() * .15f);
        assertTrue("棋类历史应能上下滑动", pv.getScrollY() > 0);
    }

    private static void findPageScroll(View v, List<View> out) {
        if (v instanceof PageScrollView) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) findPageScroll(g.getChildAt(i), out);
        }
    }

    @Test
    public void replayPlaysMoveAnimation() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("anim", true).commit();
        HistoryStore.clear(app);
        HistoryStore.Entry e = new HistoryStore.Entry();
        e.kind = "go";
        e.mode = 1;
        e.side = 1;
        e.winner = 1;
        e.moves.add(new int[]{2, 2, 2, 2});
        e.moves.add(new int[]{3, 3, 3, 3});
        HistoryStore.add(app, e);
        ReplayActivity ra = Robolectric.buildActivity(ReplayActivity.class,
                new Intent(app, ReplayActivity.class).putExtra("index", 0)).setup().get();
        pump(ra);
        Method jump = ReplayActivity.class.getDeclaredMethod("jump", int.class);
        jump.setAccessible(true);
        jump.invoke(ra, 1);
        SquareBoardView sv = (SquareBoardView) field(ra, "sqView");
        assertNotNull(sv);
        assertTrue("回放跳到第 1 步应播放走子动画", sv.isAnimating());
    }

    @Test
    public void chessCheckShowsBannerAndSealFlash() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        int[][] b = new int[8][8];
        b[7][4] = 6;  // 白王 e1
        b[0][4] = -6; // 黑王 e8
        b[1][4] = -4; // 黑车 e7 将军
        SquareSave.save(app, "chess", SquareSave.make("chess", 0, 0, 1, 1, 1, 0, 1, false, 0, b));
        Intent it = new Intent(app, SquareActivity.class).putExtra("key", "chess").putExtra("resume", true);
        SquareActivity a = Robolectric.buildActivity(SquareActivity.class, it).setup().get();
        pump(a);
        TextView status = (TextView) field(a, "statusView");
        assertTrue("顶部状态应显示将军", status.getText().toString().contains(a.getString(R.string.check)));
        assertEquals(0xFFE53935, status.getCurrentTextColor());
        assertEquals("刷新应记录已触发将军印章的步数", 0, (int) field(a, "checkShownMove"));
        View board = (View) field(a, "board");
        setField(a, "checkShownMove", -1);
        call(a, "refresh", new Class<?>[0]);
        Method showing = board.getClass().getDeclaredMethod("isCheckFlashShowing");
        showing.setAccessible(true);
        assertTrue("棋盘中央应触发将军印章动画", (boolean) showing.invoke(board));
    }
}
