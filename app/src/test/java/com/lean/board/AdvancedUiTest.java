package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.lean.board.board.SquareActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;

import org.json.JSONObject;

/** Advanced：百分比滑条需要真的存在 100 档；双人/联机胜率条默认一半且显示在棋盘上方。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class AdvancedUiTest {

    @Test
    public void sliderHasHundredStepsAndGoCaps() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Ui.SliderRow sr = Ui.slider(a, "AI 强度", 100, 65, "65% · 高级", "hint");
        assertEquals(99, sr.bar.getMax());      // 1..100 共 100 档
        assertEquals(64, sr.bar.getProgress());
        assertEquals("65% · 高级", sr.value.getText().toString());
        Ui.setSlider(sr, 10, 25);               // 19 路：25 被压到 10
        assertEquals(9, sr.bar.getMax());
        assertEquals(9, sr.bar.getProgress());
        sr.bar.setProgress(0);
        assertEquals(1, sr.bar.getProgress() + 1);

        WinRateBar bar = new WinRateBar(a);
        bar.setLabels("黑", "白");
        bar.setLeftWin(0.73f, false);
        assertEquals(0.73f, bar.getLeftProb(), 0.0001f);
        bar.layout(0, 0, 320, 56);
        Bitmap bmp = Bitmap.createBitmap(320, 56, Bitmap.Config.ARGB_8888);
        bar.draw(new Canvas(bmp));
    }

    @Test
    public void sliderBlockParentInterceptWhileDragging() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Ui.SliderRow sr = Ui.slider(a, "AI 强度", 100, 50, "50% · 中级", "hint");
        assertEquals(Ui.TouchSeekBar.class, sr.bar.getClass());
        final boolean[] last = {false};
        FrameLayout parent = new FrameLayout(a) {
            @Override
            public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
                last[0] = disallowIntercept;
                super.requestDisallowInterceptTouchEvent(disallowIntercept);
            }
        };
        if (sr.bar.getParent() instanceof android.view.ViewGroup)
            ((android.view.ViewGroup) sr.bar.getParent()).removeView(sr.bar);
        parent.addView(sr.bar, new FrameLayout.LayoutParams(600, 120));
        parent.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
        parent.layout(0, 0, 600, 120);
        sr.bar.layout(0, 0, 600, 120);
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 300, 60, 0);
        sr.bar.dispatchTouchEvent(down);
        assertTrue("按下滑条后应禁止父容器拦截", last[0]);
        // 手指上下漂移很大，仍要保持禁止拦截（父容器无法抢走手势）
        MotionEvent move = MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_MOVE, 340, 260, 0);
        sr.bar.dispatchTouchEvent(move);
        assertTrue("纵向漂移时仍禁止父容器拦截", last[0]);
        MotionEvent up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, 360, 320, 0);
        sr.bar.dispatchTouchEvent(up);
        assertFalse("抬手后恢复父容器滚动", last[0]);
        down.recycle();
        move.recycle();
        up.recycle();
    }

    @Test
    public void chessPvpShowsWhiteBlackWinRateBar() throws Exception {
        Intent it = new Intent(RuntimeEnvironment.getApplication(), SquareActivity.class);
        it.putExtra("key", "chess").putExtra("mode", 1).putExtra("diff", 1)
                .putExtra("side", 1).putExtra("size", 0).putExtra("rule", 0);
        SquareActivity act = Robolectric.buildActivity(SquareActivity.class, it).setup().get();
        Field f = SquareActivity.class.getDeclaredField("winRateBar");
        f.setAccessible(true);
        WinRateBar bar = (WinRateBar) f.get(act);
        assertEquals(View.VISIBLE, bar.getVisibility());
        assertEquals(0.5f, bar.getLeftProb(), 0.0001f);
        String desc = String.valueOf(bar.getContentDescription());
        assertTrue("国际象棋左侧应为白方：" + desc, desc.contains("White 50%") && desc.contains("Black 50%"));
    }

    @Test
    public void chessLegacySaveMigratesToPercent() throws Exception {
        android.content.Context app = RuntimeEnvironment.getApplication();
        JSONObject snap = new JSONObject();
        snap.put("key", "chess");
        snap.put("size", 0);
        snap.put("rule", 0);
        snap.put("diff", 3); // 旧版“地狱”
        snap.put("side", 1);
        snap.put("mode", 1); // 双人，避免触发 AI
        snap.put("moves", 0);
        snap.put("turn", 1);
        snap.put("over", false);
        snap.put("winner", 0);
        org.json.JSONArray rows = new org.json.JSONArray();
        for (int r = 0; r < 8; r++) {
            org.json.JSONArray row = new org.json.JSONArray();
            for (int c = 0; c < 8; c++) row.put(0);
            rows.put(row);
        }
        snap.put("board", rows);
        SquareSaveAdapter.save(app, snap);
        Intent it = new Intent(app, SquareActivity.class).putExtra("key", "chess").putExtra("resume", true);
        SquareActivity act = Robolectric.buildActivity(SquareActivity.class, it).setup().get();
        Field f = SquareActivity.class.getDeclaredField("diff");
        f.setAccessible(true);
        assertEquals(100, f.getInt(act));
    }

    /** 写一份没有 pct 字段的旧存档（模拟 1.0.0 旧版国际象棋存档）。 */
    private static final class SquareSaveAdapter {
        static void save(android.content.Context c, JSONObject o) {
            c.getSharedPreferences("board_save", android.content.Context.MODE_PRIVATE)
                    .edit().putString("square_chess", o.toString()).commit();
        }
    }

    @Test
    public void gomokuPvpShowsWinRateBarHalf() throws Exception {
        Intent it = new Intent(RuntimeEnvironment.getApplication(), PlayActivity.class);
        it.putExtra("game", 0).putExtra("mode", PlayActivity.MODE_PVP)
                .putExtra("diff", 1).putExtra("side", 1).putExtra("renju", false);
        PlayActivity act = Robolectric.buildActivity(PlayActivity.class, it).setup().get();
        Field f = PlayActivity.class.getDeclaredField("winRateBar");
        f.setAccessible(true);
        WinRateBar bar = (WinRateBar) f.get(act);
        assertEquals(View.VISIBLE, bar.getVisibility());
        assertEquals(0.5f, bar.getLeftProb(), 0.0001f);
    }

    @Test
    public void goPvpShowsWinRateBarHalf() throws Exception {
        Intent it = new Intent(RuntimeEnvironment.getApplication(), SquareActivity.class);
        it.putExtra("key", "go").putExtra("mode", 1).putExtra("diff", 1)
                .putExtra("side", 1).putExtra("size", 0).putExtra("rule", 0);
        SquareActivity act = Robolectric.buildActivity(SquareActivity.class, it).setup().get();
        Field f = SquareActivity.class.getDeclaredField("winRateBar");
        f.setAccessible(true);
        WinRateBar bar = (WinRateBar) f.get(act);
        assertEquals(View.VISIBLE, bar.getVisibility());
        assertEquals(0.5f, bar.getLeftProb(), 0.0001f);
    }
}