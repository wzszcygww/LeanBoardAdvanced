package com.lean.board;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 所有页面共用：语言包装、主题、玻璃骨架。 */
public abstract class BaseActivity extends Activity {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.wrapLocale(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Ui.applyTheme(this);
        super.onCreate(savedInstanceState);
        applySystemBars();
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        applySystemBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applySystemBars();
    }

    /** 按「全屏显示」设置：全屏时真正隐藏状态栏且内容铺满到顶部（背景覆盖状态栏区域）；非全屏时状态栏透明、图标随主题深浅。 */
    protected void applySystemBars() {
        try {
            Window w = getWindow();
            if (w == null) return;
            boolean full = Settings.fullscreen(this);
            boolean dark = night();
            // 必须先拿 decor：PhoneWindow.getInsetsController() 在 decor 尚未安装时会直接 NPE。
            View decor = w.getDecorView();
            if (decor == null) return;
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(!full);
                WindowInsetsController c = decor.getWindowInsetsController();
                if (c == null) return;
                if (full) {
                    c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    c.hide(WindowInsets.Type.statusBars());
                    c.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
                } else {
                    c.show(WindowInsets.Type.statusBars());
                    c.setSystemBarsAppearance(dark ? 0 : WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
                }
            } else {
                int flags = decor.getSystemUiVisibility();
                if (full) {
                    flags |= View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_FULLSCREEN;
                } else {
                    flags &= ~(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
                }
                if (Build.VERSION.SDK_INT >= 23) {
                    if (dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                }
                decor.setSystemUiVisibility(flags);
            }
        } catch (Throwable ignored) {
            // 个别 ROM 的 WindowInsets 实现异常时静默降级，绝不因全屏设置影响启动
        }
    }

    /** 全屏模式下状态栏被隐藏，内容需让开顶部状态栏/刘海高度；背景壁纸仍铺满到屏幕顶端。 */
    protected int topInsetPad() {
        if (!Settings.fullscreen(this)) return 0;
        int res = 0;
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) res = getResources().getDimensionPixelSize(id);
        } catch (Throwable ignored) {
        }
        try {
            WindowInsets wi = getWindow().getDecorView().getRootWindowInsets();
            if (wi != null) {
                int cut;
                if (Build.VERSION.SDK_INT >= 30) cut = wi.getInsets(WindowInsets.Type.displayCutout()).top;
                else cut = wi.getSystemWindowInsetTop();
                if (cut > res) res = cut;
            }
        } catch (Throwable ignored) {
        }
        if (res <= 0) res = dp(28);
        return res;
    }

    protected int dp(int v) {
        return Ui.dp(this, v);
    }

    protected boolean night() {
        return Ui.night(this);
    }

    /** 竖直页面根布局，带玻璃壁纸背景；全屏模式下内容避开状态栏高度。 */
    protected LinearLayout page() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.wallpaper(this));
        int top = topInsetPad();
        if (top > 0) root.setPadding(0, top, 0, 0);
        return root;
    }

    /**
     * 把棋盘容器的高度锁定为「页面里剩下的真实高度」。
     * LinearLayout 在带 weight 的容器上测量时，会给子项一个比实际能显示更大的高度，
     * 导致自绘棋盘按这个虚高尺寸绘制，超出的部分被下面的按键/底栏盖住或裁掉。
     * 这里在布局完成后，用 root 的真实高度减掉其它子项的真实高度，反算出可用高度再固定下来。
     */
    protected void fitBoardBox(final LinearLayout root, final LinearLayout box) {
        if (root == null || box == null) return;
        root.post(new Runnable() {
            @Override
            public void run() {
                if (root.getHeight() <= 0) return;
                int used = root.getPaddingTop() + root.getPaddingBottom();
                for (int i = 0; i < root.getChildCount(); i++) {
                    View v = root.getChildAt(i);
                    if (v == null || v == box || v.getVisibility() == View.GONE) continue;
                    int m = 0;
                    LinearLayout.LayoutParams lp = null;
                    if (v.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                        lp = (LinearLayout.LayoutParams) v.getLayoutParams();
                        m = lp.topMargin + lp.bottomMargin;
                    }
                    used += v.getHeight() + m;
                }
                LinearLayout.LayoutParams blp = null;
                int bm = 0;
                if (box.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                    blp = (LinearLayout.LayoutParams) box.getLayoutParams();
                    bm = blp.topMargin + blp.bottomMargin;
                }
                int avail = root.getHeight() - used - bm;
                if (avail < dp(80)) return;
                if (blp == null) {
                    box.setLayoutParams(new LinearLayout.LayoutParams(-1, avail));
                } else if (blp.height != avail || blp.weight != 0f) {
                    blp.height = avail;
                    blp.weight = 0f;
                    box.setLayoutParams(blp);
                }
            }
        });
    }

    protected ScrollView scrollPage() {
        ScrollView s = new PageScrollView(this);
        s.setBackground(Ui.wallpaper(this));
        s.setFillViewport(true);
        s.setClipToPadding(false);
        return s;
    }

    protected LinearLayout menuColumn() {
        LinearLayout m = new LinearLayout(this);
        m.setOrientation(LinearLayout.VERTICAL);
        m.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(20);
        m.setPadding(pad, dp(16), pad, dp(28));
        return m;
    }

    protected TextView title(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(29);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setTextColor(Ui.text(this));
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(14), 0, dp(4));
        return t;
    }

    protected TextView subtitle(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(Ui.sub(this));
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, dp(14));
        return t;
    }

    protected Button btn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        Ui.styleButton(b, false);
        return b;
    }

    protected Button primaryBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        Ui.styleButton(b, true);
        return b;
    }

    protected LinearLayout.LayoutParams btnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(5), 0, dp(5));
        return lp;
    }

    protected TextView note(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(Ui.sub(this));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(20), dp(8), dp(8));
        return t;
    }

    /** 设置行之间的间距。 */
    protected LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(4), 0, dp(4));
        return lp;
    }

    /** 玻璃面板容器。 */
    protected LinearLayout glassPanel(float radiusDp) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(Ui.glass(this, radiusDp));
        int pad = dp(16);
        p.setPadding(pad, pad, pad, pad);
        p.setElevation(dp(2));
        return p;
    }

    /** 圆角小标签。 */
    protected TextView chip(String text, boolean active) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(active ? Ui.accent(this) : Ui.sub(this));
        t.setBackground(Ui.chip(this, active));
        t.setPadding(dp(10), dp(5), dp(10), dp(5));
        return t;
    }

    /** 首页/菜单卡：左侧字形徽标 + 标题与说明 + 右侧箭头。 */
    protected LinearLayout menuItem(String badge, String label, String desc, View.OnClickListener onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.glass(this, 20));
        card.setElevation(dp(2));
        int pad = dp(14);
        card.setPadding(pad, pad, pad, pad);

        TextView icon = new TextView(this);
        icon.setText(badge);
        icon.setTextSize(18);
        icon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        icon.setGravity(Gravity.CENTER);
        icon.setTextColor(Ui.accent(this));
        icon.setBackground(Ui.chip(this, true));
        card.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), 0, 0, 0);
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setTextColor(Ui.text(this));
        col.addView(t);
        if (desc != null && !desc.isEmpty()) {
            TextView d = new TextView(this);
            d.setText(desc);
            d.setTextSize(12);
            d.setTextColor(Ui.sub(this));
            d.setPadding(0, dp(2), 0, 0);
            col.addView(d);
        }
        card.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(22);
        arrow.setTextColor(Ui.sub(this));
        card.addView(arrow);
        if (onClick != null) {
            card.setOnClickListener(onClick);
            card.setClickable(true);
        } else {
            card.setAlpha(0.45f);
        }
        return card;
    }

    protected LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(4), 0, dp(4));
        return lp;
    }

    protected void haptic(View v) {
        if (Settings.haptic(this)) v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
    }

    protected void clickSound(View v) {
        if (Settings.sound(this)) v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
    }

    protected static final int TRANSPARENT = Color.TRANSPARENT;

    protected Drawable wallpaper() {
        return Ui.wallpaper(this);
    }
}
