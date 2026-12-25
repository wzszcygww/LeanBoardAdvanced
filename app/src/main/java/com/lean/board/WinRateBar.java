package com.lean.board;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** 棋盘上方的双色 AI 胜率预测条：左侧胜率高则左色更长，数值实时更新。 */
public class WinRateBar extends View {

    private float leftProb = 0.5f;
    private float shown = 0.5f;
    private ValueAnimator anim;

    private int leftColor = 0xFF202124;
    private int rightColor = 0xFFF5F5F5;
    private String leftLabel = "黑";
    private String rightLabel = "白";

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();

    public WinRateBar(Context c) {
        super(c);
        init();
    }

    public WinRateBar(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    private void init() {
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextAlign(Paint.Align.LEFT);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(getContext().getString(R.string.winrate_eval_label));
        setAlpha(0.98f);
    }

    public void setLabels(String left, String right) {
        leftLabel = left == null ? "" : left;
        rightLabel = right == null ? "" : right;
        updateDescription();
        invalidate();
    }

    public void setColors(int left, int right) {
        leftColor = left;
        rightColor = right;
        invalidate();
    }

    /** 设置左方（黑/红）胜率 0..1；animate 时平滑过渡。 */
    public void setLeftWin(float p, boolean animate) {
        if (Float.isNaN(p)) return;
        p = Math.max(0f, Math.min(1f, p));
        leftProb = p;
        updateDescription();
        if (!animate || !isAttachedToWindow()) {
            if (anim != null) anim.cancel();
            shown = p;
            invalidate();
            return;
        }
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(shown, p);
        anim.setDuration(380);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    public void setLeftWin(float p) {
        setLeftWin(p, true);
    }

    public float getLeftProb() {
        return leftProb;
    }

    private void updateDescription() {
        int lp = Math.round(leftProb * 100);
        setContentDescription(getContext().getString(R.string.winrate_label_fmt, leftLabel, lp)
                + " / " + getContext().getString(R.string.winrate_label_fmt, rightLabel, 100 - lp));
    }

    private static boolean isLight(int color) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        return (0.299 * r + 0.587 * g + 0.114 * b) > 160;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = h / 2f;
        rect.set(0, 0, w, h);

        // 右方整条底色
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(rightColor);
        canvas.drawRoundRect(rect, r, r, paint);

        // 左方按比例覆盖（左端圆角，右端竖直分割）
        float lp = Math.max(0.015f, Math.min(0.985f, shown));
        float leftW = w * lp;
        clip.reset();
        clip.addRoundRect(rect, r, r, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        paint.setColor(leftColor);
        canvas.drawRect(0, 0, leftW, h, paint);

        // 中间细分割线，双色接近时也能看清边界
        paint.setColor(0x66FFFFFF);
        paint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density));
        canvas.drawLine(leftW, 0, leftW, h, paint);
        canvas.restore();

        // 外框
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density));
        paint.setColor(0x33000000);
        canvas.drawRoundRect(rect, r, r, paint);
        paint.setStyle(Paint.Style.FILL);

        int lpPct = Math.round(leftProb * 100);
        int rpPct = 100 - lpPct;
        float d = getResources().getDisplayMetrics().density;
        float pad = d * 10f;
        float ts = Math.max(d * 11.5f, h * 0.46f);
        textPaint.setTextSize(ts);
        textPaint.setShadowLayer(1f, 0f, 1f, 0x55000000);

        String lt = getContext().getString(R.string.winrate_label_fmt, leftLabel, lpPct);
        String rt = getContext().getString(R.string.winrate_label_fmt, rightLabel, rpPct);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = h / 2f - (fm.ascent + fm.descent) / 2f;

        // 左侧文字：左色块放得下就贴左放在左色块内；极窄（<约 8%）时移到分割线右侧、按右色块取对比色
        float lw = textPaint.measureText(lt);
        int lbg = leftColor;
        float lx = pad;
        if (leftW < lw + pad) {
            lx = Math.min(w - pad - lw, leftW + pad);
            lbg = rightColor;
        }
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(isLight(lbg) ? 0xE6000000 : 0xFFFFFFFF);
        canvas.drawText(lt, Math.max(0f, lx), baseline, textPaint);

        // 右侧文字：右色块放得下就贴右放在右色块内；极窄（>约 92%）时移到分割线左侧、按左色块取对比色
        float rw = textPaint.measureText(rt);
        int rbg = rightColor;
        float rx = w - pad;
        if (w - leftW < rw + pad) {
            rx = Math.max(pad + rw, leftW - pad);
            rbg = leftColor;
        }
        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setColor(isLight(rbg) ? 0xE6000000 : 0xFFFFFFFF);
        canvas.drawText(rt, Math.min((float) w, rx), baseline, textPaint);
        textPaint.clearShadowLayer();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }
}