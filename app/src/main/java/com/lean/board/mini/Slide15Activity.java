package com.lean.board.mini;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lean.board.BaseActivity;
import com.lean.board.GlassDialog;
import com.lean.board.R;
import com.lean.board.Ui;

import java.util.Random;

/** 数字华容道：木框木牌、滑动动画、3×3 / 4×4、步数与计时，自动存盘。 */
public class Slide15Activity extends BaseActivity {

    private static final String PREF = "mini_slide15";

    private Slide15 game = new Slide15(3);
    private Board board;
    private TextView tvSteps, tvTime, tvSize;
    private int moves = 0;
    private long elapsedMs = 0, startAt = 0;
    private boolean timerRunning = false, finished = false;

    private final Handler ticker = new Handler();
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!timerRunning) return;
            tvTime.setText(MiniStore.clock((int) (elapsedNow() / 1000)));
            ticker.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = page();
        setContentView(root);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackground(Ui.glass(this, 24));
        head.setElevation(dp(3));
        head.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView t = new TextView(this);
        t.setText(getString(R.string.g_puzzle));
        t.setTextSize(20);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setTextColor(Ui.text(this));
        t.setGravity(Gravity.CENTER);
        head.addView(t);
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(6), 0, 0);
        tvSteps = statCol(stats, getString(R.string.g_steps));
        tvTime = statCol(stats, getString(R.string.time_label));
        tvSize = statCol(stats, getString(R.string.g_size));
        head.addView(stats);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(dp(12), dp(10), dp(12), 0);
        root.addView(head, hlp);

        board = new Board();
        LinearLayout boardBox = new LinearLayout(this);
        boardBox.setGravity(Gravity.CENTER);
        boardBox.addView(board, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, 0, 1f);
        blp.setMargins(dp(14), dp(10), dp(14), dp(8));
        root.addView(boardBox, blp);

        LinearLayout bar = glassBar();
        bar.addView(barBtn(getString(R.string.new_game), v -> confirmNew()), wLp());
        bar.addView(barBtn(getString(R.string.history_label), v -> showHistory()), wLp());
        bar.addView(barBtn(getString(R.string.g_size), v -> pickSize()), wLp());
        bar.addView(barBtn(getString(R.string.back), v -> finish()), wLp());
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
        blp2.setMargins(dp(12), dp(6), dp(12), dp(20));
        root.addView(bar, blp2);
        fitBoardBox(root, boardBox);

        if (!restore()) fresh(3);
        board.invalidate();
        startTimer(true);
        refresh();
    }

    private void fresh(int size) {
        game = new Slide15(size);
        int steps = size == 3 ? 40 : 120;
        game.shuffle(rng(), steps);
        moves = 0;
        finished = false;
        elapsedMs = 0;
        startTimer(true);
        board.invalidate();
        refresh();
        save();
    }

    private Random rng() {
        return new Random(System.nanoTime());
    }

    private void confirmNew() {
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.quit_warn_title))
                .setMessage(getString(R.string.quit_warn_msg))
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.quit_discard), true, () -> fresh(game.n))
                .show();
    }

    private void pickSize() {
        String[] opts = {getString(R.string.g_small) + " 3×3", getString(R.string.g_large) + " 4×4"};
        Ui.popup(this, tvSize, opts, game.n == 3 ? 0 : 1, idx -> {
            int size = idx == 0 ? 3 : 4;
            if (size != game.n) fresh(size);
        });
    }

    private void onMoved(int idx) {
        if (finished) return;
        if (!game.move(idx)) return;
        moves++;
        refresh();
        if (game.solved()) {
            finished = true;
            pauseTimer();
            clearDraft();
            int sec = (int) (elapsedNow() / 1000);
            MiniStore.addSlide(this, game.n, moves, sec);
            new GlassDialog(this)
                    .setDialogTitle(getString(R.string.g_puzzle_win, moves,
                            MiniStore.clock(sec)))
                    .addButton(getString(R.string.back), false, this::finish)
                    .addButton(getString(R.string.new_game), true, () -> fresh(game.n))
                    .solidPanel()
                        .blockOutside()
                    .show();
        } else {
            save();
        }
    }

    private void showHistory() {
        MiniHistory.show(this, getString(R.string.history_slide_title),
                MiniStore.listSlide(this), r -> getString(R.string.rec_slide_fmt,
                        r.score, r.tile, MiniStore.clock(r.sec)));
    }

    private void refresh() {
        tvSteps.setText(String.valueOf(moves));
        tvSize.setText(game.n + "×" + game.n);
        tvTime.setText(MiniStore.clock((int) (elapsedNow() / 1000)));
    }

    // ---------------- 计时与存档 ----------------

    private long elapsedNow() {
        return elapsedMs + (timerRunning ? System.currentTimeMillis() - startAt : 0);
    }

    private void startTimer(boolean reset) {
        if (reset) elapsedMs = 0;
        startAt = System.currentTimeMillis();
        timerRunning = true;
        ticker.removeCallbacks(tick);
        ticker.post(tick);
    }

    private void pauseTimer() {
        if (timerRunning) {
            elapsedMs += System.currentTimeMillis() - startAt;
            timerRunning = false;
        }
        ticker.removeCallbacks(tick);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREF, MODE_PRIVATE);
    }

    private void save() {
        prefs().edit()
                .putString("grid", game.encode())
                .putInt("n", game.n)
                .putInt("moves", moves)
                .putInt("sec", (int) (elapsedNow() / 1000))
                .apply();
    }

    private boolean restore() {
        SharedPreferences p = prefs();
        int n = p.getInt("n", 3);
        String g = p.getString("grid", null);
        if (g == null) return false;
        game = new Slide15(n);
        if (!game.decode(g, n)) return false;
        moves = p.getInt("moves", 0);
        elapsedMs = p.getInt("sec", 0) * 1000L;
        return true;
    }

    private void clearDraft() {
        prefs().edit().clear().apply();
    }

    @Override
    protected void onPause() {
        super.onPause();
        pauseTimer();
        if (!finished) save();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!timerRunning && !finished) {
            startAt = System.currentTimeMillis();
            timerRunning = true;
            ticker.removeCallbacks(tick);
            ticker.post(tick);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ticker.removeCallbacksAndMessages(null);
    }

    // ---------------- 视图辅助 ----------------

    private LinearLayout glassBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.glass(this, 24));
        bar.setElevation(dp(3));
        int bp = dp(7);
        bar.setPadding(bp, bp, bp, bp);
        return bar;
    }

    private LinearLayout.LayoutParams wLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private Button barBtn(String text, View.OnClickListener l) {
        Button b = btn(text);
        b.setTextSize(13);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(dp(4), dp(10), dp(4), dp(10));
        b.setOnClickListener(l);
        return b;
    }

    private TextView statCol(LinearLayout parent, String label) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        TextView v = new TextView(this);
        v.setTextSize(17);
        v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setTextColor(Ui.text(this));
        v.setGravity(Gravity.CENTER);
        col.addView(v);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(11);
        l.setTextColor(Ui.sub(this));
        l.setGravity(Gravity.CENTER);
        col.addView(l);
        parent.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        return v;
    }

    // ---------------- 木板 ----------------

    private class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private Shader sideGrad;
        private float sideH;

        Board() {
            super(Slide15Activity.this);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            // 直接用父容器给出的尺寸：棋盘在 onDraw 里按 min(w/列, h/行) 自适应并居中，
            // 绝不能在这里返回比父容器更大的尺寸，否则会被父布局裁掉。
            setMeasuredDimension(MeasureSpec.getSize(wSpec), MeasureSpec.getSize(hSpec));
        }

        private float side() {
            return Math.min(getWidth(), getHeight()) - dp(8);
        }

        private float originX() {
            return (getWidth() - side()) / 2f;
        }

        private float originY() {
            return (getHeight() - side()) / 2f;
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = side(), ox = originX(), oy = originY();
            float cell = s / game.n;
            if (sideGrad == null || sideH != s) {
                sideGrad = new LinearGradient(0, oy, 0, oy + s,
                        0xFF6B4423, 0xFF432812, Shader.TileMode.CLAMP);
                sideH = s;
            }
            // 木框
            p.setStyle(Paint.Style.FILL);
            p.setShader(sideGrad);
            r.set(ox - dp(6), oy - dp(6), ox + s + dp(6), oy + s + dp(6));
            c.drawRoundRect(r, dp(16), dp(16), p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(0xFF2E1B0C);
            c.drawRoundRect(r, dp(16), dp(16), p);
            p.setStyle(Paint.Style.FILL);
            // 内凹槽
            p.setColor(0xFF2B1A0D);
            r.set(ox, oy, ox + s, oy + s);
            c.drawRoundRect(r, dp(8), dp(8), p);

            for (int i = 0; i < game.n * game.n; i++) {
                int v = game.cells[i];
                float x = ox + (i % game.n) * cell;
                float y = oy + (i / game.n) * cell;
                if (v == 0) {
                    drawHole(c, x, y, cell);
                } else {
                    drawTile(c, x, y, cell, v);
                }
            }
        }

        private void drawHole(Canvas c, float x, float y, float cell) {
            float pad = cell * 0.05f;
            r.set(x + pad, y + pad, x + cell - pad, y + cell - pad);
            p.setColor(0xFF1F1108);
            c.drawRoundRect(r, cell * 0.12f, cell * 0.12f, p);
            p.setColor(0x33FFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            c.drawRoundRect(r, cell * 0.12f, cell * 0.12f, p);
            p.setStyle(Paint.Style.FILL);
        }

        private void drawTile(Canvas c, float x, float y, float cell, int v) {
            float pad = cell * 0.05f;
            r.set(x + pad, y + pad, x + cell - pad, y + cell - pad);
            float rad = cell * 0.13f;
            // 下沿阴影
            RectF shadow = new RectF(r);
            shadow.offset(0, cell * 0.018f);
            p.setColor(0x55000000);
            c.drawRoundRect(shadow, rad, rad, p);
            // 牌面渐变
            LinearGradient lg = new LinearGradient(0, r.top, 0, r.bottom,
                    new int[]{0xFFD3A06A, 0xFFB37A45, 0xFF8E5C2E}, new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP);
            p.setShader(lg);
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            // 顶部高光
            RectF hl = new RectF(r.left + rad * 0.3f, r.top + rad * 0.25f,
                    r.right - rad * 0.3f, r.top + (r.height()) * 0.34f);
            p.setShader(new LinearGradient(0, hl.top, 0, hl.bottom,
                    0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(hl, rad * 0.6f, rad * 0.6f, p);
            p.setShader(null);
            // 边框
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            p.setColor(0xFF7A4A21);
            c.drawRoundRect(r, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
            // 数字
            p.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
            p.setTextSize(cell * (v >= 10 ? 0.36f : 0.42f));
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0x33000000);
            c.drawText(String.valueOf(v), r.centerX(), r.centerY() + cell * 0.145f + cell * 0.012f, p);
            p.setColor(0xFFFFF6E3);
            c.drawText(String.valueOf(v), r.centerX(), r.centerY() + cell * 0.145f, p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
            float s = side(), ox = originX(), oy = originY();
            float cell = s / game.n;
            int cc = (int) ((e.getX() - ox) / cell);
            int rr = (int) ((e.getY() - oy) / cell);
            if (cc < 0 || cc >= game.n || rr < 0 || rr >= game.n) return true;
            int idx = rr * game.n + cc;
            if (game.canMove(idx)) {
                haptic(Board.this);
                onMoved(idx);
                invalidate();
            }
            return true;
        }
    }
}
