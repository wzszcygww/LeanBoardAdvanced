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
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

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


    /** 把 v 的左上角换算成相对 ancestor 的坐标。 */
    private static int[] offsetIn(View v, View ancestor) {
        int x = 0, y = 0;
        View cur = v;
        while (cur != null && cur != ancestor) {
            x += cur.getLeft();
            y += cur.getTop();
            cur = cur.getParent() instanceof View ? (View) cur.getParent() : null;
        }
        return new int[]{x, y};
    }

    /**
     * 真实 PageScrollView 集成回归：在滚动页里按下滑条，横向拖动时手指同时上下漂移，
     * 页面不能抢走手势（滑条不能收到 CANCEL），后续横向移动仍继续改变进度；
     * 抬手后普通竖向滑动仍能正常滚动页面。
     */
    @Test
    public void sliderDragSurvivesVerticalDriftInsidePageScrollView() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Ui.SliderRow sr = Ui.slider(a, "AI 强度", 100, 50, "50%", "hint");
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(sr.view, new LinearLayout.LayoutParams(600, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(new View(a), new LinearLayout.LayoutParams(600, 1600));

        PageScrollView page = new PageScrollView(a);
        page.addView(content, new ScrollView.LayoutParams(600, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        page.layout(0, 0, 600, 400);
        int[] pos = offsetIn(sr.bar, page);
        int y0 = pos[1] + sr.bar.getHeight() / 2;
        int x0 = pos[0] + Math.round(sr.bar.getWidth() * 0.30f);

        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x0, y0, 0);
        page.dispatchTouchEvent(down);
        assertEquals("按下时页面不应滚动", 0, page.getScrollY());

        // 横向拖到 45%，手指同时向下漂移 140px（超过 touch slop 很多）
        int x1 = pos[0] + Math.round(sr.bar.getWidth() * 0.45f);
        int midProgress = -1;
        for (int i = 1; i <= 5; i++) {
            float fx = x0 + (x1 - x0) * i / 5f;
            float fy = y0 + 140f * i / 5f;
            MotionEvent mv = MotionEvent.obtain(t, t + i * 16L, MotionEvent.ACTION_MOVE, fx, fy, 0);
            page.dispatchTouchEvent(mv);
            mv.recycle();
        }
        midProgress = sr.bar.getProgress();
        assertEquals("滑条拖动期间页面不能滚动", 0, page.getScrollY());

        // 手指已经下偏 140px，继续横向拖到 75%：如果滑条被 CANCEL，这里进度不会再涨
        int x2 = pos[0] + Math.round(sr.bar.getWidth() * 0.75f);
        for (int i = 1; i <= 5; i++) {
            float fx = x1 + (x2 - x1) * i / 5f;
            float fy = y0 + 140f + 30f * i / 5f;
            MotionEvent mv = MotionEvent.obtain(t, t + 100L + i * 16L, MotionEvent.ACTION_MOVE, fx, fy, 0);
            page.dispatchTouchEvent(mv);
            mv.recycle();
        }
        int endProgress = sr.bar.getProgress();
        assertTrue("纵向漂移后滑条仍应继续响应横向拖动: mid=" + midProgress + " end=" + endProgress,
                endProgress > midProgress + 15);
        assertTrue("滑条进度应超过 60%: " + (endProgress + 1), endProgress + 1 > 60);
        assertEquals("整个拖动过程页面不能滚动", 0, page.getScrollY());

        MotionEvent up = MotionEvent.obtain(t, t + 200L, MotionEvent.ACTION_UP, x2, y0 + 170f, 0);
        page.dispatchTouchEvent(up);
        up.recycle();
        down.recycle();

        // 抬手后锁定必须释放：从空白区往上滑，页面照常滚动
        long t2 = t + 500L;
        MotionEvent d2 = MotionEvent.obtain(t2, t2, MotionEvent.ACTION_DOWN, 300, 320, 0);
        page.dispatchTouchEvent(d2);
        MotionEvent m2 = MotionEvent.obtain(t2, t2 + 20L, MotionEvent.ACTION_MOVE, 300, 160, 0);
        page.dispatchTouchEvent(m2);
        MotionEvent m2b = MotionEvent.obtain(t2, t2 + 40L, MotionEvent.ACTION_MOVE, 300, 100, 0);
        page.dispatchTouchEvent(m2b);
        MotionEvent u2 = MotionEvent.obtain(t2, t2 + 60L, MotionEvent.ACTION_UP, 300, 100, 0);
        page.dispatchTouchEvent(u2);
        d2.recycle(); m2.recycle(); m2b.recycle(); u2.recycle();
        assertTrue("滑条抬手后页面应恢复正常滚动", page.getScrollY() > 0);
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