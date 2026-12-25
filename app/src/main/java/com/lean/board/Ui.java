package com.lean.board;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.LocaleList;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListPopupWindow;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

/** 主题 / 语言 / 通用 UI 小工具（Liquid Glass 风格）。 */
public final class Ui {

    public interface Pick {
        void pick(int index);
    }

    private Ui() {
    }

    // ---------- 语言 ----------

    /** 按设置包装 Context，使 getString 拿到对应语言。 */
    public static Context wrapLocale(Context base) {
        int lang = Settings.lang(base);
        if (lang == Settings.LANG_SYSTEM) return base;
        Locale loc = lang == Settings.LANG_ZH ? Locale.SIMPLIFIED_CHINESE : Locale.ENGLISH;
        Configuration c = new Configuration(base.getResources().getConfiguration());
        if (Build.VERSION.SDK_INT >= 24) {
            c.setLocales(new LocaleList(loc));
        } else {
            c.setLocale(loc);
        }
        return base.createConfigurationContext(c);
    }

    // ---------- 主题 ----------

    public static boolean night(Context c) {
        int t = Settings.theme(c);
        if (t == Settings.THEME_DARK) return true;
        if (t == Settings.THEME_LIGHT) return false;
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    public static void applyTheme(Activity a) {
        a.setTheme(night(a) ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        android.view.Window w = a.getWindow();
        w.setBackgroundDrawable(wallpaper(a));
        // 状态栏/导航栏透明，让壁纸延伸到系统栏下方，不再出现一条黑色横条
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                w.setStatusBarColor(Color.TRANSPARENT);
                w.setNavigationBarColor(Color.TRANSPARENT);
            }
        } catch (Throwable ignored) {
        }
    }

    public static int bg(Context c) {
        return night(c) ? Color.parseColor("#0C0F16") : Color.parseColor("#F4F7FD");
    }

    public static int card(Context c) {
        return night(c) ? Color.parseColor("#1B2130") : Color.parseColor("#FFFFFF");
    }

    public static int text(Context c) {
        return night(c) ? Color.parseColor("#EDF2FB") : Color.parseColor("#16202E");
    }

    public static int sub(Context c) {
        return night(c) ? Color.parseColor("#9AA7BD") : Color.parseColor("#63718A");
    }

    public static int accent(Context c) {
        return night(c) ? Color.parseColor("#7FB4FF") : Color.parseColor("#2F6BE6");
    }

    public static int accentSoft(Context c) {
        return night(c) ? Color.parseColor("#33FFFFFF") : Color.parseColor("#1A2F6BE6");
    }

    public static int onAccent(Context c) {
        return Color.WHITE;
    }

    public static int danger(Context c) {
        return night(c) ? Color.parseColor("#FF9A9A") : Color.parseColor("#C62828");
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** 旧的纯色圆角，保留给需要不透明底的地方。 */
    public static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    // ---------- Liquid Glass 基础绘制 ----------

    /** 带柔和极光色斑的壁纸，像素级绘制，不依赖模糊 API。 */
    public static Drawable wallpaper(Context c) {
        boolean night = night(c);
        Drawable[] layers = new Drawable[4];
        layers[0] = new GradientDrawable(GradientDrawable.Orientation.TL_BR, night
                ? new int[]{Color.parseColor("#0A0D13"), Color.parseColor("#121722"), Color.parseColor("#0C1017")}
                : new int[]{Color.parseColor("#F7FAFF"), Color.parseColor("#F1F5FC"), Color.parseColor("#FAF7FF")});
        layers[1] = blob(c, night ? 0x554F7DFF : 0x66A9C7FF, 0.06f, -0.02f, 460);
        layers[2] = blob(c, night ? 0x448F5BE8 : 0x55D8B7FF, 0.98f, 0.46f, 500);
        layers[3] = blob(c, night ? 0x2E38C6B8 : 0x4A9CEEDD, 0.10f, 1.02f, 420);
        return new LayerDrawable(layers);
    }

    private static GradientDrawable blob(Context c, int color, float cx, float cy, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        d.setGradientRadius(dp(c, radiusDp));
        d.setGradientCenter(cx, cy);
        d.setColors(new int[]{color, color & 0x00FFFFFF});
        return d;
    }

    /** 半透明玻璃卡片：细高光描边 + 轻微渐变。 */
    public static Drawable glass(Context c, float radiusDp) {
        boolean night = night(c);
        int material = Settings.material(c);
        int[] colors;
        int stroke;
        if (material == Settings.MATERIAL_SOLID) {
            colors = night ? new int[]{0xFF232A3A, 0xFF1A2030}
                    : new int[]{0xFFFFFFFF, 0xFFF1F5FB};
            stroke = night ? 0xFF3A4358 : 0xFFDAE3F0;
        } else {
            colors = night ? new int[]{Color.parseColor("#D6262E45"), Color.parseColor("#B31A2132"), Color.parseColor("#99121726")}
                    : new int[]{Color.parseColor("#F7FFFFFF"), Color.parseColor("#E0F1F7FF"), Color.parseColor("#CCE3EFFD")};
            stroke = night ? Color.parseColor("#33FFFFFF") : Color.parseColor("#CCFFFFFF");
        }
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors);
        d.setCornerRadius(dp(c, radiusDp));
        d.setStroke(Math.max(1, dp(c, 1)), stroke);
        return d;
    }

    /** 更实的玻璃底：内容密集的弹窗（列表/表单）用它，避免背景文字透过来。 */
    public static Drawable glassSolid(Context c, float radiusDp) {
        boolean night = night(c);
        int[] colors = night ? new int[]{0xFF2A3242, 0xFF1E2532}
                : new int[]{0xFFFFFFFF, 0xFFF4F8FF};
        int stroke = night ? 0xFF3A4358 : 0xFFDCE4F2;
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors);
        d.setCornerRadius(dp(c, radiusDp));
        d.setStroke(Math.max(1, dp(c, 1)), stroke);
        return d;
    }

    /** 带主题色薄雾的玻璃卡片。 */
    public static Drawable glassTinted(Context c, float radiusDp, boolean primary) {
        boolean night = night(c);
        int top = primary
                ? (night ? Color.parseColor("#D93A63B8") : Color.parseColor("#F0D7E6FF"))
                : (night ? Color.parseColor("#CC242B3D") : Color.parseColor("#F0FFFFFF"));
        int bottom = primary
                ? (night ? Color.parseColor("#B32A4A8F") : Color.parseColor("#D9BED8FF"))
                : (night ? Color.parseColor("#99161B28") : Color.parseColor("#CCFFFFFF"));
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        d.setCornerRadius(dp(c, radiusDp));
        d.setStroke(Math.max(1, dp(c, 1)), night ? Color.parseColor("#33FFFFFF") : Color.parseColor("#A6FFFFFF"));
        return d;
    }

    /** 玻璃胶囊按钮背景（含按压水波）。 */
    public static Drawable pill(Context c, boolean primary) {
        boolean night = night(c);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, primary
                ? (night ? new int[]{Color.parseColor("#FF7DB2FF"), Color.parseColor("#FF4079EC"), Color.parseColor("#FF2F5FD8")}
                : new int[]{Color.parseColor("#FF6AA3FF"), Color.parseColor("#FF3B78EE"), Color.parseColor("#FF2A5EDB")})
                : (night ? new int[]{Color.parseColor("#D9333C52"), Color.parseColor("#B3273045"), Color.parseColor("#9920273A")}
                : new int[]{Color.parseColor("#F7FFFFFF"), Color.parseColor("#E0FFFFFF"), Color.parseColor("#C7FFFFFF")}));
        d.setCornerRadius(dp(c, 22));
        d.setStroke(Math.max(1, dp(c, 1)), primary
                ? Color.parseColor("#4DFFFFFF")
                : (night ? Color.parseColor("#33FFFFFF") : Color.parseColor("#A6FFFFFF")));
        int ripple = primary ? Color.parseColor("#40FFFFFF")
                : (night ? Color.parseColor("#33FFFFFF") : Color.parseColor("#332F6BE6"));
        return new RippleDrawable(ColorStateList.valueOf(ripple), d, null);
    }

    /** 小圆角标签（用于状态、模式）。 */
    public static Drawable chip(Context c, boolean active) {
        boolean night = night(c);
        GradientDrawable d = new GradientDrawable();
        d.setColor(active
                ? (night ? Color.parseColor("#404F8DFF") : Color.parseColor("#222F6BE6"))
                : (night ? Color.parseColor("#22FFFFFF") : Color.parseColor("#33FFFFFF")));
        d.setCornerRadius(dp(c, 999));
        d.setStroke(Math.max(1, dp(c, 1)), active
                ? (night ? Color.parseColor("#667FB4FF") : Color.parseColor("#552F6BE6"))
                : (night ? Color.parseColor("#1FFFFFFF") : Color.parseColor("#80FFFFFF")));
        return d;
    }

    /** 统一按钮外观：玻璃胶囊 + 圆角，去掉系统按钮的方角与全大写。 */
    public static void styleButton(Button b, boolean primary) {
        Context c = b.getContext();
        b.setAllCaps(false);
        b.setBackground(pill(c, primary));
        b.setTextColor(primary ? onAccent(c) : text(c));
        b.setStateListAnimator(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        int px = dp(c, 18), py = dp(c, 12);
        b.setPadding(px, py, px, py);
        b.setShadowLayer(0, 0, 0, Color.TRANSPARENT);
    }

    // ---------- 行 + 下拉弹窗（点整行弹出选项小窗） ----------

    /** 一行「标题 …… 当前值 ▾」，点整行触发 onClick。 */
    public static LinearLayout row(Activity a, String label, String value, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackground(glass(a, 18));
        int padH = dp(a, 18), padV = dp(a, 15);
        row.setPadding(padH, padV, padH, padV);
        TextView l = new TextView(a);
        l.setText(label);
        l.setTextSize(16);
        l.setTextColor(text(a));
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = new TextView(a);
        v.setText(value);
        v.setTextSize(15);
        v.setTextColor(accent(a));
        row.addView(v);
        TextView arrow = new TextView(a);
        arrow.setText("›");
        arrow.setTextSize(18);
        arrow.setTextColor(sub(a));
        arrow.setPadding(dp(a, 10), 0, 0, 0);
        row.addView(arrow);
        if (onClick != null) {
            row.setOnClickListener(onClick);
            row.setClickable(true);
        }
        return row;
    }

    /**
     * 百分比滑条专用 SeekBar：从按下开始就禁止父容器（ScrollView / GlassDialog 滚动区）拦截触摸，
     * 这样横向拖动时手指稍微上下偏移也不会被滚动抢走、滑条不会“断”。
     */
    public static final class TouchSeekBar extends SeekBar {
        public TouchSeekBar(Context c) {
            super(c);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            }
            return super.onTouchEvent(event);
        }
    }

    /** 百分比强度滑动条的行容器（1–maxValue）。 */
    public static final class SliderRow {
        public final LinearLayout view;
        public final SeekBar bar;
        public final TextView value;
        public final TextView hint;

        SliderRow(LinearLayout v, SeekBar b, TextView val, TextView h) {
            view = v;
            bar = b;
            value = val;
            hint = h;
        }
    }

    /**
     * 玻璃风滑动条行：标题 + 右侧当前值 + SeekBar + 底部说明。
     * 范围固定为 1..maxValue（SeekBar 内部 0..maxValue-1）。
     */
    public static SliderRow slider(Activity a, String label, int maxValue, int value, String valueText, String hint) {
        int maxV = Math.max(2, maxValue);
        int cur = Math.max(1, Math.min(maxV, value));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(glass(a, 18));
        int padH = dp(a, 18), padV = dp(a, 11);
        box.setPadding(padH, padV, padH, padV);

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = new TextView(a);
        l.setText(label);
        l.setTextSize(16);
        l.setTextColor(text(a));
        top.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = new TextView(a);
        v.setText(valueText);
        v.setTextSize(15);
        v.setTextColor(accent(a));
        top.addView(v);
        box.addView(top, new LinearLayout.LayoutParams(-1, -2));

        SeekBar bar = new TouchSeekBar(a);
        bar.setMax(maxV - 1);
        bar.setProgress(cur - 1);
        bar.setSplitTrack(false);
        bar.setPadding(0, dp(a, 7), 0, dp(a, 1));
        bar.setProgressTintList(ColorStateList.valueOf(accent(a)));
        bar.setThumbTintList(ColorStateList.valueOf(accent(a)));
        int track = (sub(a) & 0x00FFFFFF) | 0x55000000;
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(track));
        box.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        TextView h = new TextView(a);
        h.setText(hint);
        h.setTextSize(12);
        h.setTextColor(sub(a));
        h.setLineSpacing(dp(a, 1), 1f);
        if (hint != null && hint.length() > 0) box.addView(h, new LinearLayout.LayoutParams(-1, -2));
        return new SliderRow(box, bar, v, h);
    }

    /** 更新滑动条范围与当前值（不主动触发外部监听时的辅助）。 */
    public static void setSlider(SliderRow sr, int maxValue, int value) {
        int maxV = Math.max(2, maxValue);
        int cur = Math.max(1, Math.min(maxV, value));
        sr.bar.setMax(maxV - 1);
        sr.bar.setProgress(cur - 1);
    }

    /** 锚定在行下方的小选项窗，选中项右侧打 ✓。 */
    /**
     * 单选弹窗。以前用 ListPopupWindow 锚在窄文字上，在部分机型上算不出位置直接不显示，
     * 现在统一走 GlassDialog 列表，既可靠又和全应用弹窗风格一致。
     */
    public static void popup(final Activity a, final View anchor, final String[] opts,
                             final int selected, final Pick cb) {
        popup(a, anchor, labelOf(anchor), opts, selected, cb);
    }

    /** 带显式标题的单选列表弹窗。 */
    public static void popup(final Activity a, final View anchor, final String title,
                             final String[] opts, final int selected, final Pick cb) {
        final GlassDialog d = new GlassDialog(a);
        if (title != null && title.length() > 0) d.setDialogTitle(title);
        d.solidPanel();
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        int gap = dp(a, 6);
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            final boolean on = i == selected;
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(a, 14), dp(a, 14), dp(a, 14), dp(a, 14));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(a, 14));
            bg.setColor(on ? accentSoft(a) : Color.TRANSPARENT);
            if (on) bg.setStroke(Math.max(1, dp(a, 1)), accentSoft(a));
            row.setBackground(bg);
            TextView t = new TextView(a);
            t.setText(opts[i]);
            t.setTextSize(16);
            t.setTextColor(on ? accent(a) : text(a));
            if (on) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            if (on) {
                TextView check = new TextView(a);
                check.setText("✓");
                check.setTextSize(16);
                check.setTypeface(check.getTypeface(), android.graphics.Typeface.BOLD);
                check.setTextColor(accent(a));
                row.addView(check);
            }
            row.setOnClickListener(v -> {
                d.dismiss();
                cb.pick(idx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, gap / 2, 0, gap / 2);
            col.addView(row, lp);
        }
        d.setBody(col);
        d.addButton(a.getString(R.string.cancel), false, null);
        d.show();
    }

    /** 取同行里的说明文字作为弹窗标题（值是 anchor 自己）。 */
    private static String labelOf(View anchor) {
        if (!(anchor instanceof TextView)) return null;
        if (!(anchor.getParent() instanceof android.view.ViewGroup)) {
            CharSequence t = ((TextView) anchor).getText();
            return t == null ? null : t.toString();
        }
        android.view.ViewGroup p = (android.view.ViewGroup) anchor.getParent();
        for (int i = 0; i < p.getChildCount(); i++) {
            View ch = p.getChildAt(i);
            if (ch == anchor || !(ch instanceof TextView)) continue;
            CharSequence t = ((TextView) ch).getText();
            if (t != null && t.length() > 0) return t.toString();
        }
        CharSequence t = ((TextView) anchor).getText();
        return t == null ? null : t.toString();
    }

    /** 更新行右侧的当前值文本（row 的第二个子 View）。 */
    public static void setRowValue(LinearLayout row, String value) {
        ((TextView) row.getChildAt(1)).setText(value);
    }
}
