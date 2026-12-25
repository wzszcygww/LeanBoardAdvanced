package com.lean.board.board;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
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
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.lean.board.Ui;

/**
 * 演示回放用的方形棋盘：与对局页 {@code SquareActivity.Board} 完全同一套皮肤
 * （围棋木盘/跳棋六角星/国际象棋/斗兽棋/军棋），只读展示，不处理触摸。
 */
public class SquareBoardView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF tmp = new RectF();
    private final Path path = new Path();
    private float cell, ox, oy;
    private boolean points;
    private final float[][] hx = new float[17][17];
    private final float[][] hy = new float[17][17];

    private SquareGame g;
    private String key = "go";
    private boolean flipped;
    private int[] lastMove;
    private boolean animEnabled = true;

    // 回放走子动画（与对局页一致的插值移动 + 被吃子淡出）
    private int[] anim;
    private float animT = 1f;
    private int animCap;
    private ValueAnimator animator;

    private final int[] CAMP_COLORS = {
            0xFFEF5350, 0xFFFFA726, 0xFFFFEE58, 0xFF42A5F5, 0xFF66BB6A, 0xFFAB47BC
    };

    public SquareBoardView(Context context) {
        super(context);
        setFocusable(false);
    }

    public void setBoard(String key, SquareGame g, boolean flipped, int[] lastMove) {
        cancelAnim();
        this.key = key == null ? "go" : key;
        this.g = g;
        this.flipped = flipped;
        this.lastMove = lastMove;
        invalidate();
    }

    /** 演示回放走子动画：m = {fr,fc,tr,tc}，captured 为被吃子编码（可 0）。 */
    public void setAnimEnabled(boolean enabled) {
        animEnabled = enabled;
        if (!enabled) cancelAnim();
    }

    public void animateMove(int[] m, int captured) {
        if (!animEnabled || g == null || m == null || m[0] < 0) {
            invalidate();
            return;
        }
        cancelAnim();
        anim = m.clone();
        animCap = captured;
        animT = 0f;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(180);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            animT = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                anim = null;
                animT = 1f;
                invalidate();
            }
        });
        animator.start();
        invalidate();
    }

    public boolean isAnimating() {
        return animator != null && animator.isRunning();
    }

    private void cancelAnim() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        anim = null;
        animT = 1f;
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnim();
        super.onDetachedFromWindow();
    }

    private int sideOf(int v) {
        return g.sideByValue() ? v : v > 0 ? 1 : 2;
    }

    private float dpf(float v) {
        return Ui.dp(getContext(), v);
    }

    // ---------- 画笔工具 ----------

    private void reset() {
        p.setShader(null);
        p.setAlpha(255);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(1f);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setFakeBoldText(false);
        p.setTextAlign(Paint.Align.LEFT);
        p.clearShadowLayer();
    }

    private void fill(int color) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private void stroke(int color, float width) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(color);
        p.setStrokeWidth(width);
    }

    private void gradFill(Shader shader) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setAlpha(255);
        p.setShader(shader);
    }

    // ---------- 几何 ----------

    private void layout() {
        if ("checkers".equals(key)) {
            layoutCheckers();
            return;
        }
        int cols = g.cols(), rows = g.rows();
        float pad = dpf(16);
        boolean flat = g.isPlacement() || "junqi".equals(key);
        points = flat;
        if (flat) {
            float bottomExtra = "go".equals(key) ? dpf(14) : dpf(4);
            float edge = "junqi".equals(key) ? .84f : 0f;
            if ("junqi".equals(key)) {
                float trayCells = 0.72f * CapturedTray.maxColumn(CapturedTray.JUNQI);
                cell = Math.min((getWidth() - 2 * pad - dpf(24)) / (cols - 1f + edge),
                        (getHeight() - 2 * pad - bottomExtra) / (rows - 1f + edge + trayCells + .35f));
                ox = (getWidth() - cell * (cols - 1)) / 2f;
                float boardH = cell * (rows - 1f + edge);
                float free = getHeight() - bottomExtra - boardH;
                float band = CapturedTray.maxColumn(CapturedTray.JUNQI) * .34f * cell + dpf(4);
                float topGap = Math.max(dpf(4), (free - 2 * band) / 2f) + band;
                oy = topGap + cell * .42f;
            } else {
                cell = Math.min((getWidth() - 2 * pad - dpf(24)) / (cols - 1f + edge),
                        (getHeight() - 2 * pad - bottomExtra) / (rows - 1f + edge));
                ox = (getWidth() - cell * (cols - 1)) / 2f;
                oy = (getHeight() - cell * (rows - 1) - bottomExtra) / 2f + ("go".equals(key) ? dpf(2) : 0);
            }
        } else {
            float tall = rows + ("chess".equals(key) || "jungle".equals(key)
                    ? 0.68f * CapturedTray.maxColumn(key) : 0f);
            cell = Math.min((getWidth() - 2 * pad - dpf(18)) / cols,
                    (getHeight() - 2 * pad - dpf(18)) / tall);
            ox = (getWidth() - cell * cols) / 2f;
            oy = (getHeight() - cell * rows) / 2f;
        }
    }

    private void layoutCheckers() {
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int r = 0; r < 17; r++)
            for (int col = 0; col < 17; col++)
                if (g.valid(r, col)) {
                    int q = col - 8, rr = r - 8;
                    float x = q + rr * .5f, y = rr * .8660254f;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
        float pad = dpf(10);
        float edge = .38f;
        cell = Math.min((getWidth() - 2 * pad) / (maxX - minX + 2 * edge),
                (getHeight() - 2 * pad) / (maxY - minY + 2 * edge));
        float midX = (minX + maxX) / 2f, midY = (minY + maxY) / 2f;
        for (int r = 0; r < 17; r++)
            for (int col = 0; col < 17; col++)
                if (g.valid(r, col)) {
                    int q = col - 8, rr = r - 8;
                    float x = q + rr * .5f, y = rr * .8660254f;
                    hx[r][col] = getWidth() / 2f + (x - midX) * cell;
                    hy[r][col] = getHeight() / 2f + (y - midY) * cell;
                }
    }

    private float px(int r, int c) {
        if ("checkers".equals(key)) return flipped ? getWidth() - hx[r][c] : hx[r][c];
        int col = flipped ? g.cols() - 1 - c : c;
        return points ? ox + col * cell : ox + (col + .5f) * cell;
    }

    private float py(int r, int c) {
        if ("checkers".equals(key)) return flipped ? getHeight() - hy[r][c] : hy[r][c];
        int row = flipped ? g.rows() - 1 - r : r;
        return points ? oy + row * cell : oy + (row + .5f) * cell;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (g == null) return;
        reset();
        layout();
        if ("go".equals(key)) drawGo(canvas);
        else if ("chess".equals(key)) drawChess(canvas);
        else if ("jungle".equals(key)) drawJungle(canvas);
        else if ("checkers".equals(key)) drawCheckers(canvas);
        else if ("junqi".equals(key)) drawJunqi(canvas);
        if ("chess".equals(key) || "jungle".equals(key) || "junqi".equals(key)) drawCapturedTrays(canvas);
        reset();
    }

    private void drawCapturedTrays(Canvas c) {
        String kind = key;
        int maxType = CapturedTray.initial(kind).length - 1;
        int[] pres1 = new int[maxType + 1], pres2 = new int[maxType + 1];
        int rows = g.rows(), cols = g.cols();
        for (int r = 0; r < rows; r++)
            for (int col = 0; col < cols; col++) {
                int v = g.at(r, col);
                if (v == 0) continue;
                int sd = sideOf(v), t = Math.abs(v);
                if (t < 1 || t > maxType) continue;
                if (sd == 1) pres1[t]++; else pres2[t]++;
            }
        int bottomSide = flipped ? 2 : 1;
        int[] bottomPresent = bottomSide == 1 ? pres2 : pres1;
        int[] topPresent = bottomSide == 1 ? pres1 : pres2;
        int[] bottomMissing = CapturedTray.missing(kind, bottomPresent);
        int[] topMissing = CapturedTray.missing(kind, topPresent);
        int[] order = CapturedTray.order(kind);
        float rad = cell * .17f;
        float stepX = rad * 2.35f;
        float stepY = rad * 2.04f;
        float left = Math.max(rad * 1.1f, ox - 3.2f * rad);
        if (left < rad) left = rad;
        float topStart = rad + dpf(2);
        float bottomStart = getHeight() - rad - dpf(2);
        int col = 0;
        for (int t : order) {
            int cnt = topMissing[t];
            if (cnt <= 0) continue;
            float x = left + col * stepX;
            for (int k = 0; k < cnt; k++) drawTrayPiece(c, kind, x, topStart + k * stepY, rad, t, bottomSide);
            col++;
        }
        col = 0;
        for (int t : order) {
            int cnt = bottomMissing[t];
            if (cnt <= 0) continue;
            float x = left + col * stepX;
            for (int k = 0; k < cnt; k++) drawTrayPiece(c, kind, x, bottomStart - k * stepY, rad, t, 3 - bottomSide);
            col++;
        }
        reset();
    }

    private void drawTrayPiece(Canvas c, String kind, float x, float y, float rad, int type, int side) {
        if (CapturedTray.JUNGLE.equals(kind)) {
            String[] animal = {"", "鼠", "猫", "狗", "狼", "豹", "虎", "狮", "象"};
            drawDisc(c, x, y, rad * 1.1f, side, animal[type], String.valueOf(type));
            return;
        }
        if (CapturedTray.JUNQI.equals(kind)) {
            float w = rad * 2f;
            rect.set(x - w / 2, y - w / 2, x + w / 2, y + w / 2);
            fill(0x33000000);
            c.drawRoundRect(rect, rad * .3f, rad * .3f, p);
            gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    side == 1 ? Color.parseColor("#D25B49") : Color.parseColor("#566378"),
                    side == 1 ? Color.parseColor("#8E2F24") : Color.parseColor("#2B333E"), Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, rad * .28f, rad * .28f, p);
            reset();
            fill(Color.parseColor("#FFF3D4"));
            p.setFakeBoldText(true);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(rad * 1.25f);
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(g.label(type, side), x, y - (fm.ascent + fm.descent) / 2, p);
            p.setFakeBoldText(false);
            reset();
            return;
        }
        String[] glyph = {"", "♟", "♞", "♝", "♜", "♛", "♚"};
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(rad * 2.35f);
        p.setFakeBoldText(false);
        Paint.FontMetrics fm = p.getFontMetrics();
        float baseline = y - (fm.ascent + fm.descent) / 2f;
        fill(0x33000000);
        c.drawText(glyph[type], x + rad * .12f, baseline + rad * .18f, p);
        stroke(side == 1 ? Color.parseColor("#4E342E") : Color.parseColor("#D7DEE8"), Math.max(1f, rad * .14f));
        c.drawText(glyph[type], x, baseline, p);
        fill(side == 1 ? Color.parseColor("#FCFAF4") : Color.parseColor("#1D232C"));
        c.drawText(glyph[type], x, baseline, p);
        reset();
    }

    // ---------- 通用：高亮与最后一手 ----------

    private void highlightCell(Canvas c, int r, int col, int color, boolean ring) {
        float x = px(r, col), y = py(r, col);
        if (ring) {
            stroke(color, Math.max(dpf(2), cell * .055f));
            c.drawCircle(x, y, cell * .47f, p);
        } else if (points) {
            fill(color);
            c.drawCircle(x, y, cell * .46f, p);
        } else {
            fill(color);
            float h = cell * .5f;
            tmp.set(x - h, y - h, x + h, y + h);
            c.drawRect(tmp, p);
        }
    }

    /** 只画最后一手标记（与对局页 drawMarks 中 lastMove 的样式一致）。 */
    private void drawMarks(Canvas c, boolean checkers) {
        if (lastMove == null) return;
        int r = lastMove[2], col = lastMove[3];
        if (r < 0 || col < 0 || r >= 17 || col >= 17) return;
        if (g.at(r, col) == 0) return;
        float x = px(r, col), y = py(r, col);
        if ("go".equals(key)) {
            stroke(Color.parseColor("#FFFF5252"), Math.max(dpf(1.5f), cell * .055f));
            c.drawCircle(x, y, cell * .17f, p);
        } else if (checkers) {
            stroke(Color.parseColor("#FFFFC94D"), cell * .055f);
            c.drawCircle(x, y, cell * .40f, p);
        } else {
            highlightCell(c, r, col, Color.parseColor("#59FFC94D"), false);
            highlightCell(c, r, col, Color.parseColor("#E6FFB300"), true);
        }
        reset();
    }

    // ---------- 围棋 ----------

    private void drawGo(Canvas c) {
        boolean night = Ui.night(getContext());
        int n = g.rows();
        float pad = cell * .62f;
        rect.set(ox - pad, oy - pad, ox + (n - 1) * cell + pad, oy + (n - 1) * cell + pad);
        float rad = cell * .22f;

        fill(0x40000000);
        tmp.set(rect.left + dpf(1), rect.top + dpf(5), rect.right + dpf(1), rect.bottom + dpf(6));
        c.drawRoundRect(tmp, rad + dpf(2), rad + dpf(2), p);

        gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                Color.parseColor(night ? "#D2A567" : "#F6D9A2"),
                Color.parseColor(night ? "#A97C42" : "#DDAF68"), Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, rad, rad, p);
        reset();

        int grain = night ? 0x1FFFE9C2 : 0x14A66F2A;
        for (int i = 0; i < 14; i++) {
            float baseY = rect.top + rect.height() * (i + .55f) / 14.3f;
            path.reset();
            float x0 = rect.left + rad;
            path.moveTo(x0, baseY);
            float span = rect.width() - 2 * rad;
            for (int k = 1; k <= 6; k++) {
                float xa = x0 + span * (k - 1) / 6f;
                float xb = x0 + span * k / 6f;
                float wob = (((i * 37 + k * 53) % 7) - 3) * cell * .045f;
                float wob2 = (((i * 17 + k * 29) % 5) - 2) * cell * .035f;
                path.quadTo(xa, baseY + wob, xb, baseY + wob2);
            }
            stroke(grain, Math.max(1f, cell * .022f));
            c.drawPath(path, p);
        }

        stroke(night ? 0x30FFFFFF : 0x66FFFFFF, Math.max(1f, cell * .04f));
        tmp.set(rect.left + cell * .07f, rect.top + cell * .07f, rect.right - cell * .07f, rect.bottom - cell * .07f);
        c.drawRoundRect(tmp, rad, rad, p);

        int line = night ? 0xFF2C1C0C : 0xFF3F2A14;
        float ex = ox + (n - 1) * cell, ey = oy + (n - 1) * cell;
        stroke(line, Math.max(dpf(1f), cell * .03f));
        for (int i = 0; i < n; i++) {
            c.drawLine(ox, oy + i * cell, ex, oy + i * cell, p);
            c.drawLine(ox + i * cell, oy, ox + i * cell, ey, p);
        }
        stroke(line, Math.max(dpf(1.5f), cell * .055f));
        c.drawRect(ox, oy, ex, ey, p);

        fill(line);
        int[][] stars = n == 19
                ? new int[][]{{3, 3}, {3, 9}, {3, 15}, {9, 3}, {9, 9}, {15, 3}, {15, 9}, {15, 15}, {9, 15}}
                : n == 13
                ? new int[][]{{3, 3}, {3, 9}, {6, 6}, {9, 3}, {9, 9}}
                : new int[][]{{2, 2}, {2, 6}, {4, 4}, {6, 2}, {6, 6}};
        for (int[] st : stars)
            c.drawCircle(px(st[0], st[1]), py(st[0], st[1]), Math.max(dpf(1.8f), cell * .075f), p);

        fill(night ? 0xCCD9B27C : 0xCC5C4022);
        p.setTextSize(cell * .30f);
        p.setTextAlign(Paint.Align.CENTER);
        String letters = "ABCDEFGHJKLMNOPQRST";
        for (int i = 0; i < n; i++) {
            char ch = letters.charAt(flipped ? n - 1 - i : i);
            c.drawText(String.valueOf(ch), ox + i * cell, rect.bottom - cell * .19f, p);
            c.drawText(String.valueOf(flipped ? i + 1 : n - i), rect.left + cell * .27f, oy + i * cell + cell * .105f, p);
        }

        float sr = cell * .468f;
        boolean animGo = anim != null && animT < 1f && anim[0] >= 0;
        boolean animateMove = animGo && !g.isPlacement();
        for (int r = 0; r < n; r++)
            for (int col = 0; col < n; col++) {
                int v = g.at(r, col);
                if (v == 0) continue;
                if (animGo && r == anim[2] && col == anim[3]) continue;
                drawGoStone(c, px(r, col), py(r, col), sr, sideOf(v));
            }
        if (animGo) {
            int v = g.at(anim[2], anim[3]);
            if (v != 0) {
                float t = 1f - (1f - animT) * (1f - animT);
                float scale = g.isPlacement() ? (.72f + .28f * t) : (.86f + .14f * t);
                drawGoStone(c, px(anim[2], anim[3]), py(anim[2], anim[3]), sr * scale, sideOf(v));
            }
        }
        drawMarks(c, false);
        reset();
    }

    private void drawGoStone(Canvas c, float x, float y, float radius, int side) {
        fill(0x4A000000);
        c.drawCircle(x + radius * .09f, y + radius * .14f, radius * 1.02f, p);
        tmp.set(x - radius, y - radius, x + radius, y + radius);
        if (side == 1) {
            gradFill(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                    new int[]{0xFF7E7E7E, 0xFF2C2C2C, 0xFF060606},
                    new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, radius, p);
            fill(0x59FFFFFF);
            tmp.set(x - radius * .56f, y - radius * .66f, x - radius * .06f, y - radius * .28f);
            c.drawOval(tmp, p);
            stroke(0x26FFFFFF, Math.max(1f, radius * .09f));
            tmp.set(x - radius * .84f, y - radius * .84f, x + radius * .84f, y + radius * .84f);
            c.drawArc(tmp, 28, 124, false, p);
        } else {
            gradFill(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                    new int[]{0xFFFFFFFF, 0xFFF7F3EA, 0xFFC6BFB0},
                    new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, radius, p);
            stroke(0x38000000, Math.max(1f, radius * .05f));
            c.drawCircle(x, y, radius, p);
            fill(0xE6FFFFFF);
            tmp.set(x - radius * .52f, y - radius * .60f, x - radius * .12f, y - radius * .28f);
            c.drawOval(tmp, p);
        }
        reset();
    }

    // ---------- 国际象棋 ----------

    private void drawChess(Canvas c) {
        float frame = cell * .22f;
        rect.set(ox - frame, oy - frame, ox + 8 * cell + frame, oy + 8 * cell + frame);
        fill(0x33000000);
        tmp.set(rect.left + dpf(1), rect.top + dpf(4), rect.right + dpf(1), rect.bottom + dpf(5));
        c.drawRoundRect(tmp, dpf(12), dpf(12), p);
        gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                Color.parseColor("#4A3221"), Color.parseColor("#241610"), Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, dpf(10), dpf(10), p);
        reset();
        for (int r = 0; r < 8; r++)
            for (int col = 0; col < 8; col++) {
                fill((r + col) % 2 == 0 ? Color.parseColor("#F0DFBE") : Color.parseColor("#A87E56"));
                c.drawRect(ox + col * cell, oy + r * cell, ox + (col + 1) * cell, oy + (r + 1) * cell, p);
            }
        drawMarks(c, false);
        String[] glyph = {"", "♟", "♞", "♝", "♜", "♛", "♚"};
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(cell * .78f);
        p.setFakeBoldText(false);
        boolean animChess = anim != null && animT < 1f && anim[0] >= 0;
        for (int r = 0; r < 8; r++)
            for (int col = 0; col < 8; col++) {
                int v = g.at(r, col);
                if (v == 0) continue;
                if (animChess && r == anim[2] && col == anim[3]) continue;
                drawChessGlyph(c, px(r, col), py(r, col), Math.abs(v), sideOf(v), glyph, cell * .78f);
            }
        if (animChess) {
            int v = g.at(anim[2], anim[3]);
            if (v != 0) {
                float t = 1f - (1f - animT) * (1f - animT);
                float x = px(anim[0], anim[1]) + (px(anim[2], anim[3]) - px(anim[0], anim[1])) * t;
                float y = py(anim[0], anim[1]) + (py(anim[2], anim[3]) - py(anim[0], anim[1])) * t;
                drawChessGlyph(c, x, y, Math.abs(v), sideOf(v), glyph, cell * .78f * (1f + .05f * (float) Math.sin(Math.PI * t)));
            }
        }
        p.setTextSize(cell * .20f);
        p.setTextAlign(Paint.Align.CENTER);
        fill(0xFFD8C7A8);
        for (int col = 0; col < 8; col++) {
            char ch = (char) (flipped ? 'h' - col : 'a' + col);
            c.drawText(String.valueOf(ch), ox + (col + .5f) * cell, oy + 8 * cell + cell * .16f, p);
        }
        p.setTextAlign(Paint.Align.RIGHT);
        for (int r = 0; r < 8; r++)
            c.drawText(String.valueOf(flipped ? r + 1 : 8 - r), ox - cell * .06f, oy + (r + .5f) * cell + cell * .08f, p);
        p.setTextAlign(Paint.Align.LEFT);
        reset();
    }

    private void drawChessGlyph(Canvas c, float x, float y, int type, int side, String[] glyph, float textSize) {
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(textSize);
        p.setFakeBoldText(false);
        Paint.FontMetrics fm = p.getFontMetrics();
        float baseline = y - (fm.ascent + fm.descent) / 2;
        fill(0x33000000);
        c.drawText(glyph[type], x + cell * .02f, baseline + cell * .03f, p);
        stroke(side == 1 ? Color.parseColor("#4E342E") : Color.parseColor("#D7DEE8"), cell * .04f);
        c.drawText(glyph[type], x, baseline, p);
        fill(side == 1 ? Color.parseColor("#FCFAF4") : Color.parseColor("#1D232C"));
        c.drawText(glyph[type], x, baseline, p);
        reset();
    }

    // ---------- 斗兽棋 ----------

    private boolean river(int r, int c) {
        return r >= 3 && r <= 5 && (c == 1 || c == 2 || c == 4 || c == 5);
    }

    private boolean trap(int r, int c) {
        return (r == 0 || r == 8) && (c == 2 || c == 4) || (r == 1 || r == 7) && c == 3;
    }

    private boolean den(int r, int c) {
        return (r == 0 || r == 8) && c == 3;
    }

    private void drawJungle(Canvas c) {
        float frame = cell * .14f;
        rect.set(ox - frame, oy - frame, ox + 7 * cell + frame, oy + 9 * cell + frame);
        fill(0x33000000);
        tmp.set(rect.left + dpf(1), rect.top + dpf(4), rect.right + dpf(1), rect.bottom + dpf(5));
        c.drawRoundRect(tmp, dpf(12), dpf(12), p);
        gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                Color.parseColor("#EAD9A9"), Color.parseColor("#D8C086"), Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, dpf(12), dpf(12), p);
        reset();
        for (int r = 0; r < 9; r++)
            for (int col = 0; col < 7; col++) {
                float x = ox + col * cell, y = oy + r * cell;
                if (river(r, col)) {
                    gradFill(new LinearGradient(x, y, x, y + cell,
                            Color.parseColor("#7CC6E4"), Color.parseColor("#4EA6CF"), Shader.TileMode.CLAMP));
                    c.drawRect(x, y, x + cell, y + cell, p);
                    stroke(0x66FFFFFF, cell * .022f);
                    c.drawArc(new RectF(x + cell * .10f, y + cell * .30f, x + cell * .60f, y + cell * .54f), 10, 160, false, p);
                    c.drawArc(new RectF(x + cell * .46f, y + cell * .50f, x + cell * .92f, y + cell * .74f), 10, 160, false, p);
                } else {
                    fill((r + col) % 2 == 0 ? Color.parseColor("#F0E2BC") : Color.parseColor("#E3D0A2"));
                    c.drawRect(x, y, x + cell, y + cell, p);
                }
                stroke(Color.parseColor("#B79A6B"), Math.max(1f, cell * .016f));
                c.drawRect(x, y, x + cell, y + cell, p);
                if (trap(r, col)) {
                    stroke(Color.parseColor("#B0714A"), cell * .03f);
                    c.drawLine(x + cell * .28f, y + cell * .28f, x + cell * .72f, y + cell * .72f, p);
                    c.drawLine(x + cell * .72f, y + cell * .28f, x + cell * .28f, y + cell * .72f, p);
                } else if (den(r, col)) {
                    fill(Color.parseColor("#6E4B2A"));
                    c.drawCircle(x + cell * .5f, y + cell * .5f, cell * .30f, p);
                    fill(Color.parseColor("#F7E4B0"));
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(cell * .26f);
                    Paint.FontMetrics fm = p.getFontMetrics();
                    c.drawText("穴", x + cell * .5f, y + cell * .5f - (fm.ascent + fm.descent) / 2, p);
                }
            }
        drawMarks(c, false);
        String[] animal = {"", "鼠", "猫", "狗", "狼", "豹", "虎", "狮", "象"};
        p.setTextAlign(Paint.Align.CENTER);
        boolean animJungle = anim != null && animT < 1f && anim[0] >= 0;
        for (int r = 0; r < 9; r++)
            for (int col = 0; col < 7; col++) {
                int v = g.at(r, col);
                if (v == 0) continue;
                if (animJungle && r == anim[2] && col == anim[3]) continue;
                drawDisc(c, px(r, col), py(r, col), cell * .40f, sideOf(v), animal[Math.abs(v)], String.valueOf(Math.abs(v)));
            }
        if (animJungle) {
            int v = g.at(anim[2], anim[3]);
            if (v != 0) {
                float t = 1f - (1f - animT) * (1f - animT);
                float x = px(anim[0], anim[1]) + (px(anim[2], anim[3]) - px(anim[0], anim[1])) * t;
                float y = py(anim[0], anim[1]) + (py(anim[2], anim[3]) - py(anim[0], anim[1])) * t;
                drawDisc(c, x, y, cell * .40f * (1f + .05f * (float) Math.sin(Math.PI * t)), sideOf(v),
                        animal[Math.abs(v)], String.valueOf(Math.abs(v)));
            }
        }
        reset();
    }

    private void drawDisc(Canvas c, float x, float y, float radius, int side, String label, String rank) {
        fill(0x40000000);
        c.drawCircle(x + radius * .08f, y + radius * .12f, radius * 1.02f, p);
        gradFill(new RadialGradient(x - radius * .3f, y - radius * .35f, radius * 1.5f,
                side == 1 ? Color.parseColor("#F07A63") : Color.parseColor("#5AA3D6"),
                side == 1 ? Color.parseColor("#9E2F22") : Color.parseColor("#22597F"), Shader.TileMode.CLAMP));
        c.drawCircle(x, y, radius, p);
        stroke(Color.parseColor("#F6E3B8"), radius * .10f);
        c.drawCircle(x, y, radius, p);
        fill(Color.WHITE);
        p.setFakeBoldText(true);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(radius * 1.0f);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(label, x, y - (fm.ascent + fm.descent) / 2 + radius * .10f, p);
        p.setTextSize(radius * .48f);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(rank, x + radius * .78f, y - radius * .42f, p);
        p.setFakeBoldText(false);
        reset();
    }

    // ---------- 跳棋（六角星，浅/深两套配色） ----------

    private void drawCheckers(Canvas c) {
        boolean night = Ui.night(getContext());
        float m = dpf(4);
        rect.set(m, m, getWidth() - m, getHeight() - m);
        fill(night ? 0x66000000 : 0x33000000);
        tmp.set(rect.left + dpf(1), rect.top + dpf(5), rect.right + dpf(1), rect.bottom + dpf(6));
        c.drawRoundRect(tmp, dpf(26), dpf(26), p);
        gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                Color.parseColor(night ? "#37455F" : "#FDF8EE"),
                Color.parseColor(night ? "#202A3D" : "#E9DEC8"), Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, dpf(24), dpf(24), p);
        reset();
        stroke(night ? 0x2EFFFFFF : 0x99FFFFFF, Math.max(dpf(1.2f), dpf(1.5f)));
        tmp.set(rect.left + dpf(2.5f), rect.top + dpf(2.5f), rect.right - dpf(2.5f), rect.bottom - dpf(2.5f));
        c.drawRoundRect(tmp, dpf(21), dpf(21), p);

        CheckersGame cg = g instanceof CheckersGame ? (CheckersGame) g : null;
        int tint = night ? 0x52 : 0x3B;
        if (cg != null)
            for (int r = 0; r < 17; r++)
                for (int col = 0; col < 17; col++)
                    if (g.valid(r, col)) {
                        int k = cg.campOf(r, col);
                        if (k >= 0) {
                            fill((CAMP_COLORS[k] & 0x00FFFFFF) | (tint << 24));
                            c.drawCircle(px(r, col), py(r, col), cell * .36f, p);
                        }
                    }
        stroke(night ? 0x24FFFFFF : 0x246B5A3E, Math.max(1f, cell * .04f));
        int[][] dirs = {{0, 1}, {1, 0}, {-1, 1}};
        for (int r = 0; r < 17; r++)
            for (int col = 0; col < 17; col++)
                if (g.valid(r, col))
                    for (int[] d : dirs) {
                        int nr = r + d[0], nc = col + d[1];
                        if (nr >= 0 && nr < 17 && nc >= 0 && nc < 17 && g.valid(nr, nc))
                            c.drawLine(px(r, col), py(r, col), px(nr, nc), py(nr, nc), p);
                    }
        int holeRim = night ? Color.parseColor("#4D5C7C") : Color.parseColor("#C9B994");
        int holeIn = night ? Color.parseColor("#121926") : Color.parseColor("#F3EAD6");
        int holeArc = night ? 0x59FFFFFF : 0xAAFFFFFF;
        for (int r = 0; r < 17; r++)
            for (int col = 0; col < 17; col++)
                if (g.valid(r, col)) {
                    float x = px(r, col), y = py(r, col);
                    fill(holeRim);
                    c.drawCircle(x, y, cell * .27f, p);
                    fill(holeIn);
                    c.drawCircle(x, y + cell * .012f, cell * .215f, p);
                    stroke(holeArc, Math.max(1f, cell * .035f));
                    tmp.set(x - cell * .27f, y - cell * .27f, x + cell * .27f, y + cell * .27f);
                    c.drawArc(tmp, 25, 130, false, p);
                }
        drawMarks(c, true);
        boolean animCheckers = anim != null && animT < 1f && anim[0] >= 0;
        for (int r = 0; r < 17; r++)
            for (int col = 0; col < 17; col++) {
                int v = g.at(r, col);
                if (v == 0) continue;
                if (animCheckers && r == anim[2] && col == anim[3]) continue;
                drawMarble(c, px(r, col), py(r, col), cell * .235f, sideOf(v));
            }
        if (animCheckers) {
            int v = g.at(anim[2], anim[3]);
            if (v != 0) {
                float t = 1f - (1f - animT) * (1f - animT);
                float x = px(anim[0], anim[1]) + (px(anim[2], anim[3]) - px(anim[0], anim[1])) * t;
                float y = py(anim[0], anim[1]) + (py(anim[2], anim[3]) - py(anim[0], anim[1])) * t;
                drawMarble(c, x, y, cell * .235f * (1f + .06f * (float) Math.sin(Math.PI * t)), sideOf(v));
            }
        }
        reset();
    }

    private void drawMarble(Canvas c, float x, float y, float radius, int side) {
        fill(0x4D000000);
        c.drawCircle(x + radius * .07f, y + radius * .14f, radius * 1.04f, p);
        if (side == 1) {
            gradFill(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                    new int[]{0xFFFFC7BE, 0xFFFF4438, 0xFFA51209},
                    new float[]{0f, .42f, 1f}, Shader.TileMode.CLAMP));
        } else {
            gradFill(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                    new int[]{0xFFD2F0FF, 0xFF2E9BFF, 0xFF0A4C9E},
                    new float[]{0f, .42f, 1f}, Shader.TileMode.CLAMP));
        }
        c.drawCircle(x, y, radius, p);
        stroke(0xF2FFFFFF, Math.max(dpf(1.4f), radius * .13f));
        c.drawCircle(x, y, radius, p);
        fill(0xB8FFFFFF);
        tmp.set(x - radius * .52f, y - radius * .60f, x - radius * .08f, y - radius * .26f);
        c.drawOval(tmp, p);
        fill(0x38FFFFFF);
        tmp.set(x - radius * .34f, y + radius * .44f, x + radius * .34f, y + radius * .66f);
        c.drawOval(tmp, p);
        reset();
    }

    // ---------- 军棋 ----------

    private boolean camp(int r, int col) {
        return JunqiGame.isCamp(r, col);
    }

    private void drawJunqi(Canvas c) {
        int rows = 12, cols = 5;
        float frame = cell * .42f;
        rect.set(ox - frame, oy - frame, ox + (cols - 1) * cell + frame, oy + (rows - 1) * cell + frame);
        fill(0x33000000);
        tmp.set(rect.left + dpf(1), rect.top + dpf(4), rect.right + dpf(1), rect.bottom + dpf(5));
        c.drawRoundRect(tmp, dpf(12), dpf(12), p);
        gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                Color.parseColor("#F4E6C3"), Color.parseColor("#DCC79E"), Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, dpf(12), dpf(12), p);
        reset();
        stroke(Color.parseColor("#9C7B52"), Math.max(1f, cell * .035f));
        for (int r = 0; r < rows; r++)
            for (int col = 0; col < cols; col++) {
                if (col < cols - 1) c.drawLine(ox + col * cell, oy + r * cell, ox + (col + 1) * cell, oy + r * cell, p);
                if (r < rows - 1 && !(r == 5 && (col == 1 || col == 3)))
                    c.drawLine(ox + col * cell, oy + r * cell, ox + col * cell, oy + (r + 1) * cell, p);
                if (r < rows - 1)
                    for (int dc : new int[]{-1, 1}) {
                        int nc = col + dc;
                        if (nc >= 0 && nc < cols && (camp(r, col) || camp(r + 1, nc)))
                            c.drawLine(ox + col * cell, oy + r * cell, ox + nc * cell, oy + (r + 1) * cell, p);
                    }
            }
        stroke(Color.parseColor("#7E332B"), cell * .13f);
        for (int r : new int[]{1, 5, 6, 10}) c.drawLine(ox, oy + r * cell, ox + (cols - 1) * cell, oy + r * cell, p);
        for (int col : new int[]{0, cols - 1}) c.drawLine(ox + col * cell, oy + cell, ox + col * cell, oy + 10 * cell, p);
        c.drawLine(ox + 2 * cell, oy + 5 * cell, ox + 2 * cell, oy + 6 * cell, p);
        stroke(Color.parseColor("#E8C9B4"), cell * .028f);
        for (int r : new int[]{1, 5, 6, 10}) c.drawLine(ox, oy + r * cell, ox + (cols - 1) * cell, oy + r * cell, p);
        for (int col : new int[]{0, cols - 1}) c.drawLine(ox + col * cell, oy + cell, ox + col * cell, oy + 10 * cell, p);
        for (int r = 0; r < rows; r++)
            for (int col = 0; col < cols; col++) {
                float x = ox + col * cell, y = oy + r * cell;
                if (camp(r, col)) {
                    stroke(Color.parseColor("#9C4A3E"), cell * .05f);
                    c.drawCircle(x, y, cell * .30f, p);
                } else if (JunqiGame.isHeadquarters(r, col)) {
                    stroke(Color.parseColor("#9C4A3E"), cell * .05f);
                    c.drawRect(x - cell * .30f, y - cell * .26f, x + cell * .30f, y + cell * .26f, p);
                } else {
                    fill(Color.parseColor("#A7835A"));
                    c.drawCircle(x, y, cell * .05f, p);
                }
            }
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(cell * .20f);
        fill(Color.parseColor("#9C4A3E"));
        for (int col : new int[]{1, 3}) c.drawText("山界", ox + col * cell, oy + 5.5f * cell + cell * .07f, p);
        drawMarks(c, false);
        // 回放时已终局，双方棋子全部亮明
        boolean animJunqi = anim != null && animT < 1f && anim[0] >= 0;
        for (int r = 0; r < rows; r++)
            for (int col = 0; col < cols; col++) {
                int v = g.at(r, col);
                if (v == 0) continue;
                if (animJunqi && r == anim[2] && col == anim[3]) continue;
                drawJunqiTile(c, px(r, col), py(r, col), sideOf(v), g.label(Math.abs(v), sideOf(v)), false);
            }
        if (animJunqi) {
            int v = g.at(anim[2], anim[3]);
            if (v != 0) {
                float t = 1f - (1f - animT) * (1f - animT);
                float x = px(anim[0], anim[1]) + (px(anim[2], anim[3]) - px(anim[0], anim[1])) * t;
                float y = py(anim[0], anim[1]) + (py(anim[2], anim[3]) - py(anim[0], anim[1])) * t;
                drawJunqiTile(c, x, y, sideOf(v), g.label(Math.abs(v), sideOf(v)), false);
            }
        }
        reset();
    }

    private void drawJunqiTile(Canvas c, float x, float y, int side, String text, boolean mask) {
        float w = cell * .70f, h = cell * .70f;
        rect.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
        fill(0x40000000);
        tmp.set(rect.left + cell * .02f, rect.top + cell * .04f, rect.right + cell * .02f, rect.bottom + cell * .04f);
        c.drawRoundRect(tmp, cell * .12f, cell * .12f, p);
        if (mask) {
            gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    Color.parseColor("#6E5A47"), Color.parseColor("#43342A"), Shader.TileMode.CLAMP));
        } else {
            gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    side == 1 ? Color.parseColor("#D25B49") : Color.parseColor("#566378"),
                    side == 1 ? Color.parseColor("#8E2F24") : Color.parseColor("#2B333E"), Shader.TileMode.CLAMP));
        }
        c.drawRoundRect(rect, cell * .10f, cell * .10f, p);
        stroke(mask ? Color.parseColor("#66F3D59B") : Color.parseColor("#B3F3D59B"), cell * .025f);
        c.drawRoundRect(rect, cell * .10f, cell * .10f, p);
        fill(Color.parseColor("#FFF3D4"));
        p.setFakeBoldText(true);
        p.setTextSize(cell * .36f);
        p.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(text, x, y - (fm.ascent + fm.descent) / 2, p);
        p.setFakeBoldText(false);
        reset();
    }
}