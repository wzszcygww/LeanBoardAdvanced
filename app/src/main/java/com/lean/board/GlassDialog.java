package com.lean.board;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 圆角玻璃弹窗：替代系统白底 AlertDialog，保持全局 Liquid Glass 观感。 */
public class GlassDialog extends Dialog {

    private final LinearLayout panel;
    private final LinearLayout content;
    private final LinearLayout footer;
    private final TextView titleView;
    private final ScrollView scrollView;
    private boolean animated = false;

    public GlassDialog(Context c) {
        super(c);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.42f;
            w.setAttributes(lp);
        }
        int pad = Ui.dp(c, 22);
        LinearLayout outer = new LinearLayout(c);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.CENTER);
        outer.setPadding(pad, pad, pad, pad);

        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.glass(c, 26));
        panel.setElevation(Ui.dp(c, 14));
        int inner = Ui.dp(c, 20);
        panel.setPadding(inner, inner, inner, Ui.dp(c, 14));

        titleView = new TextView(c);
        titleView.setTextSize(20);
        titleView.setTextColor(Ui.text(c));
        titleView.setPadding(0, 0, 0, Ui.dp(c, 10));
        titleView.setVisibility(View.GONE);
        panel.addView(titleView);

        ScrollView scroll = new MaxHeightScrollView(c);
        scroll.setFillViewport(false);
        scrollView = scroll;
        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new LinearLayout.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        footer = new LinearLayout(c);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setPadding(0, Ui.dp(c, 14), 0, 0);
        panel.addView(footer);

        outer.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        setContentView(outer);
    }

    /** 弹窗内容滚动区（自管拖动、限高、触底不回弹），供测试与滚动状态查询。 */
    public ScrollView scrollView() {
        return scrollView;
    }

    private static final class MaxHeightScrollView extends PageScrollView {
        MaxHeightScrollView(Context c) {
            super(c);
            setFillViewport(false);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int size = MeasureSpec.getSize(heightMeasureSpec);
            int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
            int cap = Math.max(dp(240), maxH);
            if (mode == MeasureSpec.EXACTLY && size <= cap) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            } else {
                int bounded = mode == MeasureSpec.EXACTLY ? Math.min(size, cap) : cap;
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(bounded, MeasureSpec.AT_MOST));
            }
        }

        private int dp(int v) {
            return Ui.dp(getContext(), v);
        }
    }

    /** 内容密集的弹窗：换成更实的玻璃底，避免背景文字透过来影响阅读。 */
    public GlassDialog solidPanel() {
        panel.setBackground(Ui.glassSolid(getContext(), 26));
        return this;
    }

    /** 结算类弹窗：禁止点击外部/返回键关闭，避免玩家误触后停在无提示的结束画面。 */
    public GlassDialog blockOutside() {
        setCanceledOnTouchOutside(false);
        setCancelable(false);
        return this;
    }

    public GlassDialog setDialogTitle(String s) {
        titleView.setText(s);
        titleView.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
        return this;
    }

    public GlassDialog setMessage(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(15);
        t.setTextColor(Ui.sub(getContext()));
        t.setLineSpacing(Ui.dp(getContext(), 3), 1f);
        content.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return this;
    }

    public GlassDialog setBody(View v) {
        content.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return this;
    }

    public GlassDialog addRow(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, Ui.dp(getContext(), 5), 0, Ui.dp(getContext(), 5));
        content.addView(v, lp);
        return this;
    }

    public GlassDialog addHint(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(Ui.sub(getContext()));
        t.setLineSpacing(Ui.dp(getContext(), 2), 1f);
        content.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return this;
    }

    /** 底部按钮；primary 为主题色胶囊。 */
    public GlassDialog addButton(String text, boolean primary, final Runnable action) {
        android.widget.Button b = new android.widget.Button(getContext());
        b.setText(text);
        b.setTextSize(15);
        Ui.styleButton(b, primary);
        b.setOnClickListener(v -> {
            dismiss();
            if (action != null) action.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        int gap = Ui.dp(getContext(), 5);
        lp.setMargins(gap, 0, gap, 0);
        footer.addView(b, lp);
        return this;
    }

    public GlassDialog addCancel(String text) {
        return addButton(text, false, null);
    }

    @Override
    public void show() {
        super.show();
        Window w = getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        if (!animated) {
            animated = true;
            panel.setAlpha(0f);
            panel.setScaleX(0.94f);
            panel.setScaleY(0.94f);
            panel.setTranslationY(Ui.dp(getContext(), 12));
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
        }
    }
}
