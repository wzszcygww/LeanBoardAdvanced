package com.lean.board.mini;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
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

/** 贪吃蛇：经典像素蛇 + 十字键（也支持滑动手势），越吃越快，自动存盘。 */
public class SnakeActivity extends BaseActivity {

    private static final String PREF = "mini_snake";

    private Snake game = new Snake(new Random());
    private Board board;
    private TextView tvScore, tvBest;
    private boolean paused = false, dead = false, started = false;
    private long startedAt = 0;

    private final Handler ticker = new Handler();
    private final Runnable move = new Runnable() {
        @Override
        public void run() {
            if (dead || paused || !started) return;
            int r = game.step();
            board.invalidate();
            tvScore.setText(String.valueOf(game.score));
            if (r < 0) {
                onDead();
                return;
            }
            ticker.postDelayed(this, game.tickMs());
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
        t.setText(getString(R.string.g_snake));
        t.setTextSize(20);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setTextColor(Ui.text(this));
        t.setGravity(Gravity.CENTER);
        head.addView(t);
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(6), 0, 0);
        tvScore = statCol(stats, getString(R.string.score));
        tvBest = statCol(stats, getString(R.string.best_score));
        head.addView(stats);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(dp(12), dp(10), dp(12), 0);
        root.addView(head, hlp);

        board = new Board();
        LinearLayout boardBox = new LinearLayout(this);
        boardBox.setGravity(Gravity.CENTER);
        boardBox.addView(board, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, 0, 1f);
        blp.setMargins(dp(12), dp(8), dp(12), dp(6));
        root.addView(boardBox, blp);

        root.addView(buildPad());

        LinearLayout bar = glassBar();
        bar.addView(barBtn(getString(R.string.new_game), v -> confirmNew()), wLp());
        bar.addView(barBtn(getString(R.string.history_label), v -> showHistory()), wLp());
        bar.addView(barBtn(getString(R.string.g_pause), v -> togglePause()), wLp());
        bar.addView(barBtn(getString(R.string.back), v -> finish()), wLp());
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
        blp2.setMargins(dp(12), dp(4), dp(12), dp(18));
        root.addView(bar, blp2);
        fitBoardBox(root, boardBox);

        if (!restore()) fresh();
        tvScore.setText(String.valueOf(game.score));
        tvBest.setText(String.valueOf(prefs().getInt("best", 0)));
    }

    private void fresh() {
        game = new Snake(new Random());
        dead = false;
        paused = false;
        started = false;
        startedAt = 0;
        board.invalidate();
        tvScore.setText("0");
        ticker.removeCallbacks(move);
        save();
    }

    /** 玩家第一次操作才真正开跑，避免一进场地就撞墙。 */
    private void begin() {
        if (started || dead) return;
        started = true;
        startedAt = System.currentTimeMillis();
        paused = false;
        ticker.removeCallbacks(move);
        ticker.postDelayed(move, game.tickMs());
        board.invalidate();
    }

    private void togglePause() {
        if (dead) return;
        if (!started) {
            begin();
            return;
        }
        paused = !paused;
        ticker.removeCallbacks(move);
        if (!paused) ticker.postDelayed(move, game.tickMs());
        board.invalidate();
    }

    private void onDead() {
        dead = true;
        ticker.removeCallbacks(move);
        int sec = startedAt > 0 ? (int) Math.max(0, (System.currentTimeMillis() - startedAt) / 1000) : 0;
        MiniStore.addSnake(this, game.score, game.body.size(), sec);
        int best = Math.max(game.score, prefs().getInt("best", 0));
        prefs().edit().putInt("best", best).remove("draft").apply();
        tvBest.setText(String.valueOf(best));
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.g_snake_over, game.score))
                .setMessage(getString(R.string.g_best, best))
                .addButton(getString(R.string.back), false, this::finish)
                .addButton(getString(R.string.new_game), true, this::fresh)
                .solidPanel()
                        .blockOutside()
                .show();
    }

    private void turn(int d) {
        if (dead || paused) return;
        if (!started) begin();
        game.turn(d);
        board.invalidate();
    }

    // ---------------- UI ----------------

    private LinearLayout buildPad() {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setGravity(Gravity.CENTER);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER);
        top.addView(spacer(dp(72)), new LinearLayout.LayoutParams(dp(72), dp(52)));
        top.addView(dirKey("\u2191", 0), new LinearLayout.LayoutParams(dp(72), dp(52)));
        top.addView(spacer(dp(72)), new LinearLayout.LayoutParams(dp(72), dp(52)));
        grid.addView(top);

        LinearLayout mid = new LinearLayout(this);
        mid.setGravity(Gravity.CENTER);
        mid.addView(dirKey("\u2190", 3), new LinearLayout.LayoutParams(dp(72), dp(52)));
        View pad = new View(this);
        pad.setBackground(Ui.glass(this, 14));
        mid.addView(pad, new LinearLayout.LayoutParams(dp(72), dp(52)));
        mid.addView(dirKey("\u2192", 1), new LinearLayout.LayoutParams(dp(72), dp(52)));
        grid.addView(mid);

        LinearLayout bot = new LinearLayout(this);
        bot.setGravity(Gravity.CENTER);
        bot.addView(spacer(dp(72)), new LinearLayout.LayoutParams(dp(72), dp(52)));
        bot.addView(dirKey("\u2193", 2), new LinearLayout.LayoutParams(dp(72), dp(52)));
        bot.addView(spacer(dp(72)), new LinearLayout.LayoutParams(dp(72), dp(52)));
        grid.addView(bot);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setGravity(Gravity.CENTER);
        wrap.addView(grid, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(2));
        wrap.setLayoutParams(lp);
        return wrap;
    }

    private View spacer(int size) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return v;
    }

    private Button dirKey(String text, final int d) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(20);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        Ui.styleButton(b, false);
        b.setOnClickListener(v -> {
            haptic(b);
            turn(d);
        });
        return b;
    }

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

    private void confirmNew() {
        if (!started && game.score == 0) {
            fresh();
            return;
        }
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.quit_warn_title))
                .setMessage(getString(R.string.quit_warn_msg))
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.quit_discard), true, this::fresh)
                .show();
    }

    private void showHistory() {
        MiniHistory.show(this, getString(R.string.history_snake_title),
                MiniStore.listSnake(this), r -> getString(R.string.rec_snake_fmt,
                        r.score, r.tile, MiniStore.clock(r.sec)));
    }

    // ---------------- 存档 ----------------

    private SharedPreferences prefs() {
        return getSharedPreferences(PREF, MODE_PRIVATE);
    }

    private void save() {
        prefs().edit().putString("snake", game.encode()).putBoolean("draft", true).apply();
    }

    private boolean restore() {
        SharedPreferences p = prefs();
        if (!p.getBoolean("draft", false)) return false;
        game = new Snake(new Random());
        return game.decode(p.getString("snake", null));
    }

    @Override
    protected void onPause() {
        super.onPause();
        ticker.removeCallbacks(move);
        if (!dead) save();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!dead && !paused && started) {
            ticker.removeCallbacks(move);
            ticker.postDelayed(move, game.tickMs());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ticker.removeCallbacksAndMessages(null);
    }

    // ---------------- 棋盘 ----------------

    private class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float downX, downY;
        private long downAt;

        Board() {
            super(SnakeActivity.this);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            // 直接用父容器给出的尺寸：棋盘在 onDraw 里按 min(w/列, h/行) 自适应并居中，
            // 绝不能在这里返回比父容器更大的尺寸，否则会被父布局裁掉。
            setMeasuredDimension(MeasureSpec.getSize(wSpec), MeasureSpec.getSize(hSpec));
        }

        private float cellOf() {
            return Math.min((getWidth() - dp(4)) / (float) Snake.W, (getHeight() - dp(4)) / (float) Snake.H);
        }

        @Override
        protected void onDraw(Canvas c) {
            float cell = cellOf();
            float ox = (getWidth() - cell * Snake.W) / 2f, oy = (getHeight() - cell * Snake.H) / 2f;
            boolean night = night();

            p.setStyle(Paint.Style.FILL);
            r.set(ox - dp(4), oy - dp(4), ox + cell * Snake.W + dp(4), oy + cell * Snake.H + dp(4));
            p.setColor(night ? 0xFF14181D : 0xFFF2F7F0);
            c.drawRoundRect(r, dp(12), dp(12), p);

            // 棋盘格
            for (int y = 0; y < Snake.H; y++) {
                for (int x = 0; x < Snake.W; x++) {
                    if (((x + y) & 1) == 0) continue;
                    p.setColor(night ? 0x0CFFFFFF : 0x0A1B5E20);
                    c.drawRect(ox + x * cell, oy + y * cell, ox + (x + 1) * cell, oy + (y + 1) * cell, p);
                }
            }

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(night ? 0x33FFFFFF : 0x22000000);
            c.drawRoundRect(r, dp(12), dp(12), p);
            p.setStyle(Paint.Style.FILL);

            // 食物：苹果
            float fx = ox + (game.fx + 0.5f) * cell, fy = oy + (game.fy + 0.5f) * cell;
            float fr = cell * 0.38f;
            p.setShader(new RadialGradient(fx - fr * 0.32f, fy - fr * 0.36f, fr * 1.5f,
                    new int[]{0xFFFF7B72, 0xFFE53935, 0xFFB71C1C}, new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawCircle(fx, fy, fr, p);
            p.setShader(null);
            p.setColor(0x66FFFFFF);
            c.drawCircle(fx - fr * 0.34f, fy - fr * 0.38f, fr * 0.24f, p);
            p.setStrokeWidth(dp(2));
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xFF2E7D32);
            c.drawLine(fx, fy - fr * 0.9f, fx + fr * 0.4f, fy - fr * 1.5f, p);
            p.setStyle(Paint.Style.FILL);

            // 蛇：身体渐变绿，头带眼睛
            int idx = 0, total = game.body.size();
            for (int[] seg : game.body) {
                float x = ox + seg[0] * cell, y = oy + seg[1] * cell;
                float inset = cell * (idx == 0 ? 0.06f : 0.10f);
                r.set(x + inset, y + inset, x + cell - inset, y + cell - inset);
                float t = total <= 1 ? 0 : idx / (float) (total - 1);
                int col = blend(0xFF2ECC71, 0xFF0E7A43, t);
                p.setColor(col);
                c.drawRoundRect(r, cell * 0.30f, cell * 0.30f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(1));
                p.setColor(0x33000000);
                c.drawRoundRect(r, cell * 0.30f, cell * 0.30f, p);
                p.setStyle(Paint.Style.FILL);
                if (idx == 0) {
                    p.setColor(0xFFF6FFF8);
                    float er = cell * 0.11f;
                    float ex1 = x + cell * 0.36f, ex2 = x + cell * 0.64f;
                    float ey = y + cell * 0.40f;
                    if (game.dir == 2) ey = y + cell * 0.60f;
                    if (game.dir == 1) {
                        ex1 = x + cell * 0.60f;
                        ex2 = x + cell * 0.60f;
                        ey = y + cell * 0.34f;
                    }
                    if (game.dir == 3) {
                        ex1 = x + cell * 0.40f;
                        ex2 = x + cell * 0.40f;
                        ey = y + cell * 0.34f;
                    }
                    if (game.dir == 1 || game.dir == 3) {
                        c.drawCircle(ex1, ey, er, p);
                        c.drawCircle(ex2, ey + cell * 0.30f, er, p);
                    } else {
                        c.drawCircle(ex1, ey, er, p);
                        c.drawCircle(ex2, ey, er, p);
                    }
                    p.setColor(0xFF14301F);
                    c.drawCircle(ex1, ey, er * 0.5f, p);
                    c.drawCircle(ex2, ey, er * 0.5f, p);
                }
                idx++;
            }

            if (!started || paused || dead) {
                // 用整块棋盘的矩形做遮罩（不能用画蛇时复用的 r，否则会缩到蛇身上）
                r.set(ox - dp(4), oy - dp(4), ox + cell * Snake.W + dp(4), oy + cell * Snake.H + dp(4));
                p.setColor(dead ? 0xAA000000 : 0x77000000);
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(r, dp(12), dp(12), p);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(dp(19));
                p.setColor(0xFFFFFFFF);
                int title = paused ? R.string.g_paused
                        : dead ? R.string.g_snake_over_short : R.string.g_tap_start;
                float ty = started || paused || dead ? r.centerY() : r.top + r.height() * 0.30f;
                c.drawText(getString(title), r.centerX(), ty, p);
                if (!started && !dead && !paused) {
                    p.setTypeface(Typeface.DEFAULT);
                    p.setTextSize(dp(12));
                    p.setColor(0xCCFFFFFF);
                    c.drawText(getString(R.string.g_tap_start_sub), r.centerX(), ty + dp(26), p);
                }
            }
        }

        private int blend(int a, int b, float t) {
            int r = (int) (android.graphics.Color.red(a) * (1 - t) + android.graphics.Color.red(b) * t);
            int g = (int) (android.graphics.Color.green(a) * (1 - t) + android.graphics.Color.green(b) * t);
            int bl = (int) (android.graphics.Color.blue(a) * (1 - t) + android.graphics.Color.blue(b) * t);
            return android.graphics.Color.rgb(r, g, bl);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    downAt = System.currentTimeMillis();
                    return true;
                case MotionEvent.ACTION_UP:
                    float dx = e.getX() - downX, dy = e.getY() - downY;
                    if (Math.abs(dx) < dp(18) && Math.abs(dy) < dp(18)) {
                        if (!started) begin();
                        return true;
                    }
                    if (Math.abs(dx) > Math.abs(dy)) turn(dx > 0 ? 1 : 3);
                    else turn(dy > 0 ? 2 : 0);
                    return true;
                default:
                    return true;
            }
        }
    }
}
