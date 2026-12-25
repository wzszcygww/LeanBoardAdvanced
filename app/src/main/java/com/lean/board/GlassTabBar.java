package com.lean.board;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** 悬浮圆角玻璃拟态底栏：自绘矢量图标、选中胶囊与滑动动画，避免 emoji 导致偏移。 */
public final class GlassTabBar extends View {

    public interface OnTabListener {
        void onTab(int index);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private String[] labels = new String[]{"小游戏", "棋类", "牌类", "我的"};
    private int selected = 1;
    private float selectedPos = 1f;
    private int pressed = -1;
    private OnTabListener listener;
    private ValueAnimator animator;

    public GlassTabBar(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        shadow.setShadowLayer(dp(9), 0, dp(3), Color.parseColor("#33000000"));
        setClickable(true);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }

    public void setLabels(String[] labels) {
        if (labels != null && labels.length == 4) this.labels = labels;
        invalidate();
    }

    public void setOnTabListener(OnTabListener listener) {
        this.listener = listener;
    }

    public void setSelected(int index) {
        if (index < 0 || index > 3) return;
        if (selected == index) return;
        selected = index;
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(selectedPos, index);
        animator.setDuration(180);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            selectedPos = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = dp(14), right = getWidth() - dp(14);
        float top = dp(8), bottom = getHeight() - dp(10);
        bar.set(left, top, right, bottom);
        float radius = (bottom - top) / 2f;
        boolean night = Ui.night(getContext());
        shadow.setColor(night ? Color.parseColor("#80222B3E") : Color.parseColor("#AAFFFFFF"));
        canvas.drawRoundRect(bar, radius, radius, shadow);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(left, top, right, bottom,
                night ? Color.parseColor("#992E3852") : Color.parseColor("#B3FFFFFF"),
                night ? Color.parseColor("#731A2132") : Color.parseColor("#8CF4F4F4"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bar, radius, radius, p);
        p.setShader(null);
        // 圆角玻璃描边（细而柔和，不再画顶部高光横条）
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1));
        p.setColor(night ? 0x33FFFFFF : 0x99FFFFFF);
        canvas.drawRoundRect(new RectF(bar.left + dp(.6f), bar.top + dp(.6f), bar.right - dp(.6f), bar.bottom - dp(.6f)), radius, radius, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);

        float segment = bar.width() / 4f;
        float pillPad = dp(5);
        float pillLeft = bar.left + selectedPos * segment + pillPad;
        RectF pill = new RectF(pillLeft, bar.top + pillPad, pillLeft + segment - 2 * pillPad, bar.bottom - pillPad);
        p.setColor(night ? Color.parseColor("#4D64B5F6") : Color.parseColor("#332F6BE6"));
        canvas.drawRoundRect(pill, dp(22), dp(22), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(.7f));
        p.setColor(night ? Color.parseColor("#6690CAF9") : Color.parseColor("#552F6BE6"));
        canvas.drawRoundRect(pill, dp(22), dp(22), p);
        p.setStyle(Paint.Style.FILL);

        for (int i = 0; i < 4; i++) {
            float cx = bar.left + segment * (i + .5f);
            float iconY = bar.top + dp(20);
            boolean active = i == selected;
            int color = active ? Ui.accent(getContext()) : Ui.sub(getContext());
            if (i == pressed) color = withAlpha(color, 150);
            drawIcon(canvas, i, cx, iconY, dp(10), color);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(sp(11));
            p.setFakeBoldText(active);
            p.setColor(color);
            Paint.FontMetrics fm = p.getFontMetrics();
            float textCenter = bar.top + dp(43);
            canvas.drawText(labels[i], cx, textCenter - (fm.ascent + fm.descent) / 2, p);
        }
        p.setFakeBoldText(false);
    }

    private int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private void drawIcon(Canvas c, int index, float cx, float cy, float r, int color) {
        p.setShader(null);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.7f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        if (index == 0) {
            // 游戏手柄
            RectF body = new RectF(cx - r * 1.15f, cy - r * .72f, cx + r * 1.15f, cy + r * .72f);
            c.drawRoundRect(body, r * .48f, r * .48f, p);
            c.drawLine(cx - r * .68f, cy, cx - r * .20f, cy, p);
            c.drawLine(cx - r * .44f, cy - r * .24f, cx - r * .44f, cy + r * .24f, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(cx + r * .48f, cy - r * .14f, dp(1.5f), p);
            c.drawCircle(cx + r * .76f, cy + r * .14f, dp(1.5f), p);
        } else if (index == 1) {
            // 棋子
            c.drawCircle(cx, cy - r * .52f, r * .31f, p);
            path.moveTo(cx - r * .50f, cy + r * .48f);
            path.quadTo(cx - r * .30f, cy - r * .02f, cx, cy - r * .10f);
            path.quadTo(cx + r * .30f, cy - r * .02f, cx + r * .50f, cy + r * .48f);
            path.close();
            c.drawPath(path, p);
            c.drawLine(cx - r * .70f, cy + r * .72f, cx + r * .70f, cy + r * .72f, p);
            c.drawLine(cx - r * .50f, cy + r * .48f, cx + r * .50f, cy + r * .48f, p);
        } else if (index == 2) {
            // 两张扑克
            c.save();
            c.rotate(-10, cx - r * .15f, cy);
            c.drawRoundRect(new RectF(cx - r * .85f, cy - r * .75f, cx + r * .15f, cy + r * .70f), r * .15f, r * .15f, p);
            c.restore();
            c.save();
            c.rotate(10, cx + r * .25f, cy);
            c.drawRoundRect(new RectF(cx - r * .12f, cy - r * .72f, cx + r * .88f, cy + r * .74f), r * .15f, r * .15f, p);
            c.restore();
            path.moveTo(cx + r * .38f, cy - r * .30f);
            path.lineTo(cx + r * .54f, cy - r * .06f);
            path.lineTo(cx + r * .38f, cy + r * .18f);
            path.lineTo(cx + r * .22f, cy - r * .06f);
            path.close();
            c.drawPath(path, p);
        } else {
            c.drawCircle(cx, cy - r * .36f, r * .36f, p);
            c.drawArc(new RectF(cx - r * .85f, cy + r * .08f, cx + r * .85f, cy + r * 1.45f), 190, 160, false, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float segment = bar.width() / 4f;
        int index = segment <= 0 ? -1 : (int) ((event.getX() - bar.left) / segment);
        if (index < 0 || index > 3) index = -1;
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                pressed = index;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                int target = index;
                pressed = -1;
                invalidate();
                if (target >= 0 && listener != null) listener.onTab(target);
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }
}