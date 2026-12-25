package com.lean.board.xiangqi;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.lean.board.BoardUi;
import com.lean.board.R;
import com.lean.board.board.CapturedTray;

import java.util.ArrayList;
import java.util.List;

/** 中国象棋棋盘：仿木质棋子、走子动画、吃子淡出、合法点提示。 */
public class XiangqiBoardView extends View implements BoardUi {

    public interface OnMoveListener {
        void onMove(int fr, int fc, int tr, int tc);
    }

    private XiangqiGame game;
    private OnMoveListener listener;
    private boolean locked;
    private boolean showHints = true;
    private boolean showLast = true;
    private boolean animEnabled = true;

    private boolean flipped;
    private int selR = -1, selC = -1;
    private List<int[]> targets = new ArrayList<>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private float cell = 1, ox = 0, oy = 0;

    // 走子动画状态
    private int aFr = -1, aFc = -1, aTr = -1, aTc = -1, aPiece = 0, aCap = 0;
    private float aT = 1f;
    private ValueAnimator animator;

    // 将军提示：棋盘中央约 1 秒的风格化印章字（斜体衬线 + 半透明笔触）
    private ValueAnimator checkAnim;
    private float checkT = 1f;
    private boolean checkAnimating = false;
    private Runnable illegalListener;
    private float band = 0;

    // 被吃子托盘：放在棋盘上/下边缘之外的留白带里，左列与棋盘左缘对齐，绝不压到棋盘
    private static final float TRAY_R = 0.30f;       // 托盘棋子半径（× cell）
    private static final float TRAY_STEP_X = 2.30f;  // 列间距（× 托盘半径）
    private static final float TRAY_STEP_Y = 2.06f;  // 列内行间距（× 托盘半径）
    private static final float TRAY_GAP = 0.30f;     // 托盘与棋盘边框的距离（× cell）

    private static final String[] RED_CHAR = {"", "帅", "仕", "相", "马", "车", "炮", "兵"};
    private static final String[] BLACK_CHAR = {"", "将", "士", "象", "马", "车", "炮", "卒"};

    private static final int COLOR_BOARD = Color.parseColor("#E8C98F");
    private static final int COLOR_LINE = Color.parseColor("#7A5A2B");
    private static final int COLOR_RED = Color.parseColor("#9E1B12");
    private static final int COLOR_BLACK = Color.parseColor("#2B2B2B");
    private static final int COLOR_SELECT = Color.parseColor("#1565C0");
    private static final int COLOR_TARGET = Color.parseColor("#2E7D32");
    private static final int COLOR_LAST = Color.parseColor("#802196F3");

    public XiangqiBoardView(Context ctx) {
        super(ctx);
    }

    /** 执黑（后手）时翻转棋盘，让黑方在下方。 */
    public void setFlipped(boolean f) {
        flipped = f;
        invalidate();
    }

    public void setGame(XiangqiGame g) {
        this.game = g;
        clearSelection();
    }

    public void setOnMoveListener(OnMoveListener l) {
        this.listener = l;
    }

    /** 被将军时走出送将错棋的回调（界面用于弹 toast 提示）。 */
    public void setOnIllegalCheckListener(Runnable l) {
        this.illegalListener = l;
    }

    /** 触发约 1 秒的棋盘中央「将」提示动画。 */
    public void flashCheck() {
        cancelCheckFlash();
        checkAnimating = true;
        checkT = 0f;
        checkAnim = ValueAnimator.ofFloat(0f, 1f);
        checkAnim.setDuration(1000);
        checkAnim.addUpdateListener(a -> {
            checkT = (float) a.getAnimatedValue();
            invalidate();
        });
        checkAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                checkAnimating = false;
                checkT = 1f;
                invalidate();
            }
        });
        checkAnim.start();
        invalidate();
    }

    /** 测试与状态查询：将军提示动画是否正在显示。 */
    public boolean isCheckFlashShowing() {
        return checkAnimating;
    }

    private void cancelCheckFlash() {
        if (checkAnim != null) {
            checkAnim.cancel();
            checkAnim = null;
        }
        checkAnimating = false;
        checkT = 1f;
    }

    @Override
    public View view() {
        return this;
    }

    @Override
    public void setLocked(boolean lock) {
        if (lock != locked) {
            locked = lock;
            if (lock) clearSelection();
        }
    }

    @Override
    public void clearSelection() {
        selR = -1;
        selC = -1;
        targets = new ArrayList<>();
    }

    @Override
    public void setPrefs(boolean hints, boolean lastMark, boolean anim) {
        showHints = hints;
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
        aFr = fr;
        aFc = fc;
        aTr = tr;
        aTc = tc;
        aPiece = game.board[tr * 9 + tc];
        aCap = captured;
        aT = 0f;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(220);
        animator.setInterpolator(new DecelerateInterpolator(1.6f));
        animator.addUpdateListener(a -> {
            aT = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                aFr = -1;
                aT = 1f;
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
        aFr = -1;
        aT = 1f;
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnim();
        cancelCheckFlash();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        if (h == 0) h = w;
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        paint.setShader(null);
        paint.setColor(COLOR_BOARD);
        canvas.drawRect(0, 0, w, h, paint);

        float pad = Math.min(w, h) * 0.05f;
        // 上下各预留被吃棋子托盘带（宽度受限时棋盘尺寸不变；屏幕偏方时略缩保证托盘不叠放）
        int maxCol = CapturedTray.maxColumn(CapturedTray.XIANGQI);
        float trayNeed = 2f * TRAY_R + (maxCol - 1) * TRAY_R * TRAY_STEP_Y + TRAY_GAP;
        float natural = Math.min((w - 2 * pad) / 8f, (h - 2 * pad) / 9f);
        float trayFit = (h - pad * 0.6f) / (9f + 2f * trayNeed);
        cell = Math.max(1f, Math.min(natural, trayFit));
        ox = (w - 8 * cell) / 2f;
        oy = (h - 9 * cell) / 2f;
        band = Math.max(0f, oy - pad * 0.3f);

        // 淡木纹
        paint.setColor(Color.parseColor("#0C8A6A3B"));
        paint.setStrokeWidth(cell * 0.12f);
        for (int i = 0; i < 16; i++) {
            float y = h * (i + 0.5f) / 16f;
            canvas.drawLine(0, y + (float) Math.sin(i * 1.3) * cell * 0.15f,
                    w, y + (float) Math.cos(i * 2.1) * cell * 0.15f, paint);
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(COLOR_LINE);
        paint.setStrokeWidth(cell * 0.07f);
        canvas.drawRect(ox - cell * 0.16f, oy - cell * 0.16f,
                ox + 8 * cell + cell * 0.16f, oy + 9 * cell + cell * 0.16f, paint);
        paint.setStrokeWidth(Math.max(1.2f, cell * 0.035f));

        for (int r = 0; r < 10; r++) {
            float y = oy + r * cell;
            canvas.drawLine(ox, y, ox + 8 * cell, y, paint);
        }
        for (int c = 0; c < 9; c++) {
            float x = ox + c * cell;
            if (c == 0 || c == 8) {
                canvas.drawLine(x, oy, x, oy + 9 * cell, paint);
            } else {
                canvas.drawLine(x, oy, x, oy + 4 * cell, paint);
                canvas.drawLine(x, oy + 5 * cell, x, oy + 9 * cell, paint);
            }
        }
        canvas.drawLine(ox + 3 * cell, oy, ox + 5 * cell, oy + 2 * cell, paint);
        canvas.drawLine(ox + 5 * cell, oy, ox + 3 * cell, oy + 2 * cell, paint);
        canvas.drawLine(ox + 3 * cell, oy + 7 * cell, ox + 5 * cell, oy + 9 * cell, paint);
        canvas.drawLine(ox + 5 * cell, oy + 7 * cell, ox + 3 * cell, oy + 9 * cell, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#8A6A3B"));
        paint.setTextSize(cell * 0.50f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("楚 河", ox + 2.0f * cell, oy + 4.50f * cell, paint);
        canvas.drawText("汉 界", ox + 6.0f * cell, oy + 4.50f * cell, paint);

        if (game == null) return;

        if (showLast && !game.history.isEmpty()) {
            int[] last = game.history.get(game.history.size() - 1);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(COLOR_LAST);
            paint.setStrokeWidth(Math.max(2f, cell * 0.05f));
            drawSquare(canvas, last[0], last[1], 0.46f);
            drawSquare(canvas, last[2], last[3], 0.46f);
        }

        boolean animating = aFr >= 0 && aT < 1f;
        // 被吃掉的子：整层淡出缩小
        if (animating && aCap != 0) {
            float x = sx(aTc), y = sy(aTr);
            int layer = canvas.saveLayerAlpha(null, Math.round(255 * (1f - aT)));
            drawPiece(canvas, x, y, aCap, 1f - 0.25f * aT, (aTr * 9 + aTc));
            canvas.restoreToCount(layer);
        }
        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 9; c++) {
                int p = game.board[r * 9 + c];
                if (p == 0) continue;
                if (animating && r == aTr && c == aTc) continue; // 移动中的子单独画
                drawPiece(canvas, sx(c), sy(r), p, 1f, r * 9 + c);
            }
        }
        if (animating) {
            float x = sx(aFc) + (sx(aTc) - sx(aFc)) * aT;
            float y = sy(aFr) + (sy(aTr) - sy(aFr)) * aT;
            float scale = 1f + 0.07f * (float) Math.sin(Math.PI * aT);
            drawPiece(canvas, x, y, aPiece, scale, aFr * 9 + aFc);
        }

        if (showHints) {
            paint.setStyle(Paint.Style.FILL);
            for (int[] t : targets) {
                float x = sx(t[1]), y = sy(t[0]);
                if (game.board[t[0] * 9 + t[1]] != 0) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(COLOR_TARGET);
                    paint.setStrokeWidth(Math.max(2f, cell * 0.06f));
                    canvas.drawCircle(x, y, cell * 0.47f, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {
                    paint.setColor(COLOR_TARGET);
                    canvas.drawCircle(x, y, cell * 0.11f, paint);
                }
            }
        }

        if (selR >= 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(COLOR_SELECT);
            paint.setStrokeWidth(Math.max(2.5f, cell * 0.07f));
            drawSquare(canvas, selR, selC, 0.44f);
        }
        drawCapturedTrays(canvas, w, h);
        drawCheckSeal(canvas, ox + 4 * cell, oy + 4.5f * cell);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setFakeBoldText(false);
        paint.clearShadowLayer();
    }

    /** 上下角落的被吃棋子托盘：每类棋固定一列，列内从外边缘向棋盘方向不叠放排列。 */
    private void drawCapturedTrays(Canvas canvas, int w, int h) {
        if (game == null) return;
        if (band < cell * 0.2f) return;
        int[] presRed = new int[8], presBlack = new int[8];
        for (int i = 0; i < 90; i++) {
            int p = game.board[i];
            if (p == 0) continue;
            int t = p & 7;
            if (t < 1 || t > 7) continue;
            if (XiangqiGame.colorOf(p) == XiangqiGame.RED) presRed[t]++;
            else presBlack[t]++;
        }
        // 执下方方视角：翻转时底部是黑方
        boolean bottomRed = !flipped;
        int[] bottomPresent = bottomRed ? presBlack : presRed; // 下方玩家吃掉的敌方子
        int[] topPresent = bottomRed ? presRed : presBlack;      // 下方玩家自己被吃的子
        int[] bottomMissing = CapturedTray.missing(CapturedTray.XIANGQI, bottomPresent);
        int[] topMissing = CapturedTray.missing(CapturedTray.XIANGQI, topPresent);
        int[] order = CapturedTray.order(CapturedTray.XIANGQI);
        float r = cell * TRAY_R;
        float stepX = r * TRAY_STEP_X;
        float stepY = r * TRAY_STEP_Y;
        // 托盘整体位于棋盘外：左列圆心与棋盘左列对齐，上下贴棋盘边缘向屏幕外侧排
        float left = ox + r;
        if (left + 6 * stepX + r > w) left = Math.max(r, w - r - 6 * stepX - r);
        float gap = cell * TRAY_GAP;
        float topBase = oy - gap - r;               // 上方托盘最靠棋盘的一枚
        float bottomBase = oy + 9 * cell + gap + r; // 下方托盘最靠棋盘的一枚
        int col = 0;
        for (int t : order) {
            int cnt = topMissing[t];
            if (cnt > 0) {
                float x = left + col * stepX;
                boolean redVictim = bottomRed; // 上方托盘是下方玩家的己方子
                for (int k = 0; k < cnt; k++) {
                    drawTrayPiece(canvas, x, topBase - k * stepY, r, t, redVictim ? XiangqiGame.RED : XiangqiGame.BLACK);
                }
                col++;
            }
        }
        col = 0;
        for (int t : order) {
            int cnt = bottomMissing[t];
            if (cnt > 0) {
                float x = left + col * stepX;
                boolean redVictim = !bottomRed; // 下方托盘是敌方子
                for (int k = 0; k < cnt; k++) {
                    drawTrayPiece(canvas, x, bottomBase + k * stepY, r, t, redVictim ? XiangqiGame.RED : XiangqiGame.BLACK);
                }
                col++;
            }
        }
    }

    private float pad(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    private void drawTrayPiece(Canvas canvas, float x, float y, float r, int type, int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setColor(Math.round(0x33000000));
        canvas.drawCircle(x + r * 0.12f, y + r * 0.16f, r, paint);
        paint.setColor(color == XiangqiGame.RED ? 0xFFF3E0B8 : 0xFFE9D2A2);
        canvas.drawCircle(x, y, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, r * 0.16f));
        paint.setColor(color == XiangqiGame.RED ? 0xFF9E1B12 : 0xFF3A332A);
        canvas.drawCircle(x, y, r * 0.88f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color == XiangqiGame.RED ? COLOR_RED : COLOR_BLACK);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(r * 1.28f);
        paint.setFakeBoldText(true);
        String ch = color == XiangqiGame.RED ? RED_CHAR[type] : BLACK_CHAR[type];
        Paint.FontMetrics fm = paint.getFontMetrics();
        canvas.drawText(ch, x, y - (fm.ascent + fm.descent) / 2f, paint);
        paint.setFakeBoldText(false);
        paint.setAlpha(255);
    }

    /** 中央「将」印章提示：粗斜体衬线、半透明朱砂墨晕、略倾斜旋转，约 1 秒消散。 */
    private void drawCheckSeal(Canvas canvas, float cx, float cy) {
        if (!checkAnimating) return;
        float t = Math.max(0f, Math.min(1f, checkT));
        float in = Math.min(1f, t / 0.14f);
        float out = t <= 0.55f ? 1f : Math.max(0f, 1f - (t - 0.55f) / 0.45f);
        float alpha = 235f * in * out;
        if (alpha <= 1f) return;
        float scale = 0.72f + 0.38f * (1f - (1f - Math.min(1f, t / 0.28f)) * (1f - Math.min(1f, t / 0.28f)));
        float maxSpan = Math.min(getWidth(), getHeight()) * 0.18f;
        float size = Math.min(cell * 2.15f, maxSpan * 2f);
        String glyph = getResources().getString(R.string.check_glyph);
        if (glyph.length() > 1) size = Math.min(cell * 1.45f, maxSpan * 1.85f);

        int layer = canvas.saveLayerAlpha(null, Math.round(255 * Math.min(1f, in * out)));
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(-8f);
        canvas.scale(scale, scale);

        // 半透明朱砂圆晕 + 粗笔触外圈，避免像标准印刷体
        paint.setShader(new RadialGradient(0, 0, size * 0.95f,
                new int[]{0x55C62828, 0x22C62828, 0x00C62828}, new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        canvas.drawCircle(0, 0, size * 0.95f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, size * 0.055f));
        paint.setColor(0x66B71C1C);
        canvas.drawArc(new android.graphics.RectF(-size * 0.82f, -size * 0.82f, size * 0.82f, size * 0.82f),
                -52f, 312f, false, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC));
        paint.setFakeBoldText(true);
        paint.setStrokeWidth(Math.max(2f, size * 0.055f));
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(size);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseline = -(fm.ascent + fm.descent) / 2f;
        // 暗红外描边 + 半透明渐变填色（朱砂→暖金）
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xAA7F1010);
        canvas.drawText(glyph, 0, baseline, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(-size * 0.6f, -size * 0.6f, size * 0.6f, size * 0.6f,
                new int[]{0xFFD84315, 0xFFB71C1C, 0xFF7F0000}, null, Shader.TileMode.CLAMP));
        paint.setAlpha(Math.round(alpha));
        canvas.drawText(glyph, 0, baseline, paint);
        canvas.restore();
        canvas.restoreToCount(layer);

        paint.setShader(null);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setFakeBoldText(false);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setStrokeWidth(1f);
    }

    /** 屏幕 x：棋盘列 c 经过翻转映射后的位置。 */
    private float sx(int c) {
        return ox + (flipped ? 8 - c : c) * cell;
    }

    /** 屏幕 y：棋盘行 r 经过翻转映射后的位置。 */
    private float sy(int r) {
        return oy + (flipped ? 9 - r : r) * cell;
    }

    private void drawSquare(Canvas canvas, int r, int c, float half) {
        float x = sx(c), y = sy(r);
        float d = cell * half;
        canvas.drawRect(x - d, y - d, x + d, y + d, paint);
    }

    /** 仿木质棋子：侧面渐变 + 面径向渐变 + 木纹 + 雕刻字。 */
    private void drawPiece(Canvas canvas, float x, float y, int p, float scale, int seed) {
        float radius = cell * 0.44f * scale;
        boolean red = XiangqiGame.colorOf(p) == XiangqiGame.RED;
        int ink = red ? COLOR_RED : COLOR_BLACK;
        int type = p & 7;

        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setColor(Color.parseColor("#30000000"));
        canvas.drawCircle(x + cell * 0.03f, y + cell * 0.05f, radius, paint);
        paint.setAlpha(255); // 阴影低 alpha 后恢复不透明，再画木质渐变

        // 侧面（厚木边）
        paint.setShader(new LinearGradient(x - radius, y - radius, x + radius, y + radius,
                new int[]{Color.parseColor("#9A6B33"), Color.parseColor("#6B451C")},
                null, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);

        // 面
        float fr = radius * 0.92f;
        paint.setShader(new RadialGradient(x - fr * 0.3f, y - fr * 0.35f, fr * 1.6f,
                new int[]{Color.parseColor("#FFF6DC"), Color.parseColor("#F0DCA8"), Color.parseColor("#D8B478")},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, fr, paint);
        paint.setShader(null);

        // 木纹（裁剪在面内，按格子确定，避免闪烁）
        clip.reset();
        clip.addCircle(x, y, fr, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.parseColor("#167A4A1F"));
        paint.setStrokeWidth(Math.max(1f, fr * 0.05f));
        for (int k = 0; k < 4; k++) {
            float rr = fr * (0.30f + 0.18f * k + ((seed * 7 + k * 13) % 10) / 45f);
            float cx = x + (((seed + k) % 5) - 2) * fr * 0.07f;
            float cy = y + (((seed * 3 + k) % 5) - 2) * fr * 0.07f;
            canvas.drawCircle(cx, cy, rr, paint);
        }
        canvas.restore();

        // 内圈刻线 + 高光
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.parseColor("#55FFFFFF"));
        paint.setStrokeWidth(Math.max(1f, fr * 0.045f));
        canvas.drawCircle(x, y + fr * 0.02f, fr * 0.76f, paint);
        paint.setColor(red ? Color.parseColor("#889E1B12") : Color.parseColor("#882B2B2B"));
        canvas.drawCircle(x, y, fr * 0.76f, paint);

        // 雕刻字：先浅高光再主色
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(cell * 0.56f * scale);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        String ch = red ? RED_CHAR[type] : BLACK_CHAR[type];
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseline = y - (fm.ascent + fm.descent) / 2f;
        paint.setColor(Color.parseColor("#70FFFBE6"));
        canvas.drawText(ch, x, baseline + fr * 0.035f, paint);
        paint.setColor(ink);
        canvas.drawText(ch, x, baseline, paint);
        paint.setFakeBoldText(false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        if (game == null || locked || listener == null || game.over) return true;
        if (cell <= 0) return true;
        int sc = Math.round((e.getX() - ox) / cell);
        int sr = Math.round((e.getY() - oy) / cell);
        int c = flipped ? 8 - sc : sc;
        int r = flipped ? 9 - sr : sr;
        if (!game.inBoard(r, c)) return true;
        float dx = e.getX() - sx(c), dy = e.getY() - sy(r);
        if (dx * dx + dy * dy > cell * cell * 0.50f) return true;

        if (selR >= 0) {
            for (int[] t : targets) {
                if (t[0] == r && t[1] == c) {
                    int fr = selR, fc = selC;
                    clearSelection();
                    listener.onMove(fr, fc, r, c);
                    return true;
                }
            }
        }
        int p = game.board[r * 9 + c];
        if (p != 0 && XiangqiGame.colorOf(p) == game.side) {
            selR = r;
            selC = c;
            targets = game.legalMovesFrom(r, c);
            invalidate();
        } else {
            if (selR >= 0 && game.wouldSelfCheck(selR, selC, r, c) && illegalListener != null) {
                illegalListener.run();
            }
            clearSelection();
            invalidate();
        }
        return true;
    }
}