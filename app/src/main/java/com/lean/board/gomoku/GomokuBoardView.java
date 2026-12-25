package com.lean.board.gomoku;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import com.lean.board.BoardUi;

/** 五子棋棋盘：木纹底、渐变棋子、落子动画、最后一手与胜利连线标记。 */
public class GomokuBoardView extends View implements BoardUi {

    public interface OnMoveListener {
        void onMove(int r, int c);
    }

    private GomokuGame game;
    private OnMoveListener listener;
    private boolean locked;
    private boolean showLast = true;
    private boolean animEnabled = true;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float cell;
    private float pad;

    private int animR = -1, animC = -1;
    private float animT = 1f;
    private ValueAnimator animator;

    private static final char[] COLS =
            {'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M', 'N', 'O'};
    private static final int[][] STARS = {{3, 3}, {3, 11}, {7, 7}, {11, 3}, {11, 11}};

    public GomokuBoardView(Context ctx) {
        super(ctx);
    }

    public void setGame(GomokuGame g) {
        this.game = g;
    }

    public void setOnMoveListener(OnMoveListener l) {
        this.listener = l;
    }

    @Override
    public View view() {
        return this;
    }

    @Override
    public void setLocked(boolean lock) {
        locked = lock;
    }

    @Override
    public void clearSelection() {
    }

    @Override
    public void setPrefs(boolean hints, boolean lastMark, boolean anim) {
        showLast = lastMark;
        animEnabled = anim;
        invalidate();
    }

    @Override
    public void refresh() {
        invalidate();
    }

    @Override
    public void animateMove(int fr, int fc, int tr, int tc, int captured) {
        if (!animEnabled) {
            invalidate();
            return;
        }
        cancelAnim();
        animR = tr;
        animC = tc;
        animT = 0f;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(180);
        animator.setInterpolator(new OvershootInterpolator(1.4f));
        animator.addUpdateListener(a -> {
            animT = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                animR = -1;
                animC = -1;
                animT = 1f;
                invalidate();
            }
        });
        animator.start();
    }

    private void cancelAnim() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        animR = -1;
        animC = -1;
        animT = 1f;
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnim();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        int s = Math.min(w, h > 0 ? h : w);
        setMeasuredDimension(s, s);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int size = getWidth();
        pad = size * 0.075f;
        cell = (size - 2 * pad) / (GomokuGame.N - 1);
        boolean night = com.lean.board.Ui.night(getContext());

        // 木盘面板（圆角 + 投影），样式与围棋棋盘一致
        float edge = cell * .66f;
        RectF rect = new RectF(pad - edge, pad - edge, size - pad + edge, size - pad + edge);
        float rad = cell * .24f;
        // 投影
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setColor(0x40000000);
        RectF sh = new RectF(rect.left + 1, rect.top + dp5(), rect.right + 1, rect.bottom + dp6());
        canvas.drawRoundRect(sh, rad + 2, rad + 2, paint);

        // 实木渐变底
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(255);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                Color.parseColor(night ? "#D2A567" : "#F6D9A2"),
                Color.parseColor(night ? "#A97C42" : "#DDAF68"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, rad, rad, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);

        // 细波浪木纹（低对比，不再是一条条粗横条）
        int grain = night ? 0x1FFFE9C2 : 0x14A66F2A;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, cell * .022f));
        paint.setColor(grain);
        Path grainPath = new Path();
        float x0 = rect.left + rad;
        float span = rect.width() - 2 * rad;
        for (int i = 0; i < 14; i++) {
            float baseY = rect.top + rect.height() * (i + .55f) / 14.3f;
            grainPath.reset();
            grainPath.moveTo(x0, baseY);
            for (int k = 1; k <= 6; k++) {
                float xa = x0 + span * (k - 1) / 6f;
                float xb = x0 + span * k / 6f;
                float wob = (((i * 37 + k * 53) % 7) - 3) * cell * .045f;
                float wob2 = (((i * 17 + k * 29) % 5) - 2) * cell * .035f;
                grainPath.quadTo(xa, baseY + wob, xb, baseY + wob2);
            }
            canvas.drawPath(grainPath, paint);
        }

        // 内缘高光
        paint.setColor(night ? 0x30FFFFFF : 0x66FFFFFF);
        paint.setStrokeWidth(Math.max(1f, cell * .04f));
        RectF hi = new RectF(rect.left + cell * .07f, rect.top + cell * .07f,
                rect.right - cell * .07f, rect.bottom - cell * .07f);
        canvas.drawRoundRect(hi, rad, rad, paint);

        // 网格（外框加粗）
        int line = night ? 0xFF2C1C0C : 0xFF3F2A14;
        float ex = pad + (GomokuGame.N - 1) * cell;
        paint.setColor(line);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, cell * .03f));
        for (int i = 0; i < GomokuGame.N; i++) {
            float p = pad + i * cell;
            canvas.drawLine(pad, p, ex, p, paint);
            canvas.drawLine(p, pad, p, ex, paint);
        }
        paint.setStrokeWidth(Math.max(1.5f, cell * .055f));
        canvas.drawRect(pad, pad, ex, ex, paint);

        // 星位
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(line);
        for (int[] s : STARS) {
            canvas.drawCircle(pad + s[1] * cell, pad + s[0] * cell, Math.max(1.8f, cell * .075f), paint);
        }

        // 坐标（画在木盘边距里，随主题配色）
        paint.setColor(night ? 0xCCD9B27C : 0xCC5C4022);
        paint.setTextSize(cell * .30f);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < GomokuGame.N; i++) {
            canvas.drawText(String.valueOf(i + 1), rect.left + cell * .30f, pad + i * cell + cell * .105f, paint);
            canvas.drawText(String.valueOf(COLS[i]), pad + i * cell, pad - cell * .22f, paint);
        }

        if (game == null) return;

        for (int r = 0; r < GomokuGame.N; r++) {
            for (int c = 0; c < GomokuGame.N; c++) {
                int v = game.board[r][c];
                if (v == GomokuGame.EMPTY) continue;
                float scale = 1f;
                if (r == animR && c == animC) scale = 0.55f + 0.45f * Math.min(1f, animT);
                drawStone(canvas, pad + c * cell, pad + r * cell, cell * 0.42f * scale, v);
            }
        }

        if (showLast && !game.history.isEmpty()) {
            int[] last = game.history.get(game.history.size() - 1);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.parseColor("#FFFF5252"));
            paint.setStrokeWidth(Math.max(1.5f, cell * .055f));
            canvas.drawCircle(pad + last[1] * cell, pad + last[0] * cell, cell * .17f, paint);
        }

        if (!game.winLine.isEmpty()) {
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.parseColor("#E3170D"));
            paint.setStrokeWidth(Math.max(2f, cell * 0.08f));
            for (int[] w : game.winLine) {
                canvas.drawCircle(pad + w[1] * cell, pad + w[0] * cell, cell * 0.48f, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeWidth(1.5f);
        }
    }

    private float dp5() {
        return 5f * getResources().getDisplayMetrics().density;
    }

    private float dp6() {
        return 6f * getResources().getDisplayMetrics().density;
    }

    /** 立体棋子：径向渐变 + 高光 + 边缘反光（与围棋棋子同一套画法）。 */
    private void drawStone(Canvas canvas, float x, float y, float radius, int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setColor(0x4A000000);
        canvas.drawCircle(x + radius * .09f, y + radius * .14f, radius * 1.02f, paint);
        paint.setAlpha(255);
        if (color == GomokuGame.BLACK) {
            paint.setShader(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                    new int[]{0xFF7E7E7E, 0xFF2C2C2C, 0xFF060606},
                    new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, radius, paint);
            paint.setShader(null);
            // 高光
            paint.setColor(0x59FFFFFF);
            RectF hl = new RectF(x - radius * .56f, y - radius * .66f, x - radius * .06f, y - radius * .28f);
            canvas.drawOval(hl, paint);
            // 下缘环境反光
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0x26FFFFFF);
            paint.setStrokeWidth(Math.max(1f, radius * .09f));
            RectF arc = new RectF(x - radius * .84f, y - radius * .84f, x + radius * .84f, y + radius * .84f);
            canvas.drawArc(arc, 28, 124, false, paint);
        } else {
            paint.setShader(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                    new int[]{0xFFFFFFFF, 0xFFF7F3EA, 0xFFC6BFB0},
                    new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, radius, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0x38000000);
            paint.setStrokeWidth(Math.max(1f, radius * .05f));
            canvas.drawCircle(x, y, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xE6FFFFFF);
            RectF hl = new RectF(x - radius * .52f, y - radius * .60f, x - radius * .12f, y - radius * .28f);
            canvas.drawOval(hl, paint);
        }
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP && game != null && listener != null
                && !locked && !game.over && cell > 0) {
            int c = Math.round((e.getX() - pad) / cell);
            int r = Math.round((e.getY() - pad) / cell);
            if (game.inBoard(r, c)) listener.onMove(r, c);
        }
        return true;
    }
}