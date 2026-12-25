package com.lean.board;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** r10 界面回归：关于页「数据保存位置 → 版本号」两行与存储路径弹窗；跳棋规则三选项。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class Round10UiTest {

    private static void pump(Activity a) {
        View decor = a.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, 1080, 2340);
        Bitmap bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(bmp));
    }

    private static void collectTexts(View v, List<String> out) {
        if (v instanceof TextView) {
            CharSequence cs = ((TextView) v).getText();
            if (cs != null && cs.length() > 0) out.add(cs.toString());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTexts(g.getChildAt(i), out);
        }
    }

    /** 找到包含指定文本、且自身或祖先可点击的行。 */
    private static View findClickableRow(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) {
            View cur = v;
            while (cur != null) {
                if (cur.isClickable()) return cur;
                cur = cur.getParent() instanceof View ? (View) cur.getParent() : null;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findClickableRow(g.getChildAt(i), text);
                if (r != null) return r;
            }
        }
        return null;
    }

    @Test
    public void aboutPageListsStorageFirstThenVersion() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Method showAbout = MainActivity.class.getDeclaredMethod("showAbout");
        showAbout.setAccessible(true);
        showAbout.invoke(a);
        pump(a);

        List<String> texts = new ArrayList<>();
        collectTexts(a.getWindow().getDecorView(), texts);
        String storage = a.getString(R.string.about_storage);
        int iStorage = texts.indexOf(storage);
        int iVersion = texts.indexOf(BuildConfig.VERSION_NAME);
        assertTrue("关于页应有「数据保存位置」行", iStorage >= 0);
        assertTrue("关于页应有版本号行", iVersion >= 0);
        assertTrue("数据保存位置应在版本号之前", iStorage < iVersion);
        assertEquals("数据保存位置行的值应为「查看」", a.getString(R.string.about_storage_view), texts.get(iStorage + 1));
        assertEquals("第二行应是版本号", a.getString(R.string.about_version_label), texts.get(iStorage + 3));
        assertEquals("第二行的值应是版本号", BuildConfig.VERSION_NAME, texts.get(iStorage + 4));
        // 旧版的“棋谱目录”提示已被数据保存位置弹窗取代
        String oldRec = a.getString(R.string.about_records_fmt,
                com.lean.board.gomoku.GameLog.dirLabel() + "\n" + com.lean.board.xiangqi.GameLog.dirLabel());
        assertTrue(!texts.contains(oldRec));

        View row = findClickableRow(a.getWindow().getDecorView(), storage);
        assertNotNull("数据保存位置行应可点击", row);
        row.performClick();
        Dialog dlg = ShadowDialog.getLatestDialog();
        assertNotNull(dlg);
        assertTrue(dlg.isShowing());
        List<String> dtexts = new ArrayList<>();
        collectTexts(dlg.getWindow().getDecorView(), dtexts);
        String all = join(dtexts);
        assertTrue(all.contains("board_save.xml"));
        assertTrue(all.contains("square_go") && all.contains("square_chess") && all.contains("square_jungle")
                && all.contains("square_checkers") && all.contains("square_junqi"));
        assertTrue(all.contains("junqi_layouts.xml"));
        assertTrue(all.contains("game_history.xml"));
        assertTrue(all.contains("mini_stats.xml"));
        assertTrue(all.contains("records/gomoku") && all.contains("records/xiangqi"));
        assertTrue(all.contains("shared_prefs/settings.xml"));
        dlg.dismiss();
    }

    @Test
    public void checkersRuleHasThreeOptions() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Method m = MainActivity.class.getDeclaredMethod("squareRuleNames", String.class);
        m.setAccessible(true);
        String[] names = (String[]) m.invoke(a, "checkers");
        assertEquals(3, names.length);
        assertEquals(a.getString(R.string.rule_chain), names[0]);
        assertEquals(a.getString(R.string.rule_single), names[1]);
        assertEquals(a.getString(R.string.rule_fly), names[2]);
    }

    @Test
    public void checkersRuleChipShowsFlyingLabel() throws Exception {
        Intent it = new Intent(org.robolectric.RuntimeEnvironment.getApplication(),
                com.lean.board.board.SquareActivity.class)
                .putExtra("key", "checkers").putExtra("mode", 1).putExtra("diff", 1)
                .putExtra("side", 1).putExtra("size", 0).putExtra("rule", 2);
        com.lean.board.board.SquareActivity a =
                Robolectric.buildActivity(com.lean.board.board.SquareActivity.class, it).setup().get();
        pump(a);
        List<String> texts = new ArrayList<>();
        collectTexts(a.getWindow().getDecorView(), texts);
        assertTrue("规则标签应显示隔空跳", texts.contains(a.getString(R.string.rule_fly)));
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) sb.append(s).append('\n');
        return sb.toString();
    }
}