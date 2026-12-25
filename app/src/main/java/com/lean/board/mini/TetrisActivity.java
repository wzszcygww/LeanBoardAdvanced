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
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lean.board.BaseActivity;
import com.lean.board.GlassDialog;
import com.lean.board.R;
import com.lean.board.Ui;

import java.util.Random;

/** 俄罗斯方块：7-bag、ghost 落点、软降/硬降、等级加速、暂停与存盘。 */
public class TetrisActivity extends BaseActivity {

    private static final String PREF = "mini_tetris";

    private static final int[] COLORS = {
            0xFF1F2833,
            0xFF22D3EE, 0xFFFACC15, 0xFFA855F7, 0xFF22C55E, 0xFFEF4444, 0xFF3B82F6, 0xFFF97316
    };

    private Tetro game = new Tetro(new Random());
    private Board board;
    private NextView nextView;
    private TextView tvScore, tvLines, tvLevel;
    private boolean paused = false, dead = false;
    private long startedAt = System.currentTimeMillis();

    private final Handler ticker = new Handler();
    /** 长按连发（左移/右移/软降）：按下先动一次，停 240ms 后每 90ms 连发。 */
    private final Handler repeat = new Handler();
    private final Runnable gravity = new Runnable() {
        @Override
        public void run() {
            if (dead || paused) return;
            game.step();
            board.invalidate();
            nextView.invalidate();
            refresh();
            if (game.over) {
                onOver();
                return;
            }
            ticker.postDelayed(this, game.dropInterval());
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = page();
        setContentView(root);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackground(Ui.glass(this, 24));
        head.setElevation(dp(3));
        head.setPadding(dp(12), dp(8), dp(12), dp(8));

        TextView title = new TextView(this);
        title.setText(getString(R.string.g_tetris));
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(Ui.text(this));
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        tvScore = statInline(head, getString(R.string.score), 1);
        tvLines = statInline(head, getString(R.string.g_lines), 1);
        tvLevel = statInline(head, getString(R.string.g_level), 1);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(dp(12), dp(10), dp(12), 0);
        root.addView(head, hlp);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, 0, 1f);
        mlp.setMargins(dp(10), dp(8), dp(10), dp(4));
        root.addView(mid, mlp);

        board = new Board();
        mid.addView(board, new LinearLayout.LayoutParams(0, -1, 1f));

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        side.setPadding(dp(4), dp(6), 0, 0);
        mid.addView(side, new LinearLayout.LayoutParams(-2, -1));

        TextView nl = new TextView(this);
        nl.setText(getString(R.string.g_next));
        nl.setTextSize(11);
        nl.setTextColor(Ui.sub(this));
        nl.setGravity(Gravity.CENTER);
        side.addView(nl);
        nextView = new NextView();
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(dp(56), dp(56));
        nlp.setMargins(0, dp(4), 0, 0);
        side.addView(nextView, nlp);

        root.addView(buildKeys());

        LinearLayout bar = glassBar();
        bar.addView(barBtn(getString(R.string.new_game), v -> confirmNew()), wLp());
        bar.addView(barBtn(getString(R.string.history_label), v -> showHistory()), wLp());
        bar.addView(barBtn(getString(R.string.g_pause), v -> togglePause()), wLp());
        bar.addView(barBtn(getString(R.string.back), v -> finish()), wLp());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(dp(12), dp(4), dp(12), dp(18));
        root.addView(bar, blp);
        fitBoardBox(root, mid);

        if (!restore()) fresh();
        refresh();
        ticker.postDelayed(gravity, game.dropInterval());
    }

    private void fresh() {
        game = new Tetro(new Random());
        dead = false;
        paused = false;
        startedAt = System.currentTimeMillis();
        board.invalidate();
        nextView.invalidate();
        refresh();
        ticker.removeCallbacks(gravity);
        repeat.removeCallbacksAndMessages(null);
        ticker.postDelayed(gravity, game.dropInterval());
        save();
    }

    private void togglePause() {
        if (dead) return;
        paused = !paused;
        repeat.removeCallbacksAndMessages(null);
        ticker.removeCallbacks(gravity);
        if (!paused) ticker.postDelayed(gravity, game.dropInterval());
        board.invalidate();
    }

    private void onOver() {
        dead = true;
        ticker.removeCallbacks(gravity);
        repeat.removeCallbacksAndMessages(null);
        int sec = (int) Math.max(0, (System.currentTimeMillis() - startedAt) / 1000);
        MiniStore.addTetris(this, game.score, game.lines, game.level, sec);
        int best = Math.max(game.score, prefs().getInt("best", 0));
        prefs().edit().putInt("best", best).putBoolean("draft", false).apply();
        clearDraft();
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.g_tetris_over, game.score))
                .setMessage(getString(R.string.g_best, best) + " · " + getString(R.string.g_lines) + " " + game.lines)
                .addButton(getString(R.string.back), false, this::finish)
                .addButton(getString(R.string.new_game), true, this::fresh)
                .solidPanel()
                        .blockOutside()
                .show();
    }

    private void refresh() {
        tvScore.setText(String.valueOf(game.score));
        tvLines.setText(String.valueOf(game.lines));
        tvLevel.setText(String.valueOf(game.level));
    }

    private void act(int what) {
        if (dead || paused) return;
        switch (what) {
            case 0:
                game.move(-1, 0);
                break;
            case 1:
                game.rotate();
                break;
            case 2:
                game.move(1, 0);
                break;
            case 3:
                if (game.step()) {
                    refresh();
                    if (game.over) {
                        onOver();
                        return;
                    }
                }
                break;
            case 4:
                game.hardDrop();
                break;
        }
        board.invalidate();
        nextView.invalidate();
        refresh();
        if (game.over && !dead) onOver();
    }

    // ---------------- UI ----------------

    private LinearLayout buildKeys() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.addView(key(getString(R.string.g_left), 0), kW(1f));
        r1.addView(key(getString(R.string.g_rotate), 1), kW(1.3f));
        r1.addView(key(getString(R.string.g_right), 2), kW(1f));
        box.addView(r1);
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.addView(key(getString(R.string.g_down), 3), kW(1f));
        r2.addView(key(getString(R.string.g_drop), 4), kW(1.3f));
        box.addView(r2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(10), 0, dp(10), 0);
        box.setLayoutParams(lp);
        return box;
    }

    private LinearLayout.LayoutParams kW(float w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), w);
        lp.setMargins(dp(3), dp(3), dp(3), 0);
        return lp;
    }

    private Button key(String text, final int what) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(14);
        b.setAllCaps(false);
        Ui.styleButton(b, what == 4);
        if (what == 0 || what == 2 || what == 3) {
            // 左移 / 右移 / 软降：按住连续触发
            bindRepeat(b, what);
        } else {
            b.setOnClickListener(v -> {
                haptic(b);
                act(what);
            });
        }
        return b;
    }

    private void bindRepeat(final Button b, final int what) {
        final int firstDelay = what == 3 ? 190 : 240;
        final int period = what == 3 ? 55 : 90;
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.setPressed(true);
                        haptic(v);
                        act(what);
                        repeat.removeCallbacksAndMessages(null);
                        repeat.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                act(what);
                                if (dead || paused) return;
                                repeat.postDelayed(this, period);
                            }
                        }, firstDelay);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        repeat.removeCallbacksAndMessages(null);
                        return true;
                    default:
                        return true;
                }
            }
        });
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

    private TextView statInline(LinearLayout parent, String label, float weight) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        TextView v = new TextView(this);
        v.setTextSize(16);
        v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setTextColor(Ui.text(this));
        v.setGravity(Gravity.CENTER);
        col.addView(v);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(10);
        l.setTextColor(Ui.sub(this));
        l.setGravity(Gravity.CENTER);
        col.addView(l);
        parent.addView(col, new LinearLayout.LayoutParams(0, -2, weight));
        return v;
    }

    private void confirmNew() {
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.quit_warn_title))
                .setMessage(getString(R.string.quit_warn_msg))
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.quit_discard), true, this::fresh)
                .show();
    }

    private void showHistory() {
        MiniHistory.show(this, getString(R.string.history_tetris_title),
                MiniStore.listTetris(this), r -> getString(R.string.rec_tetris_fmt,
                        r.score, r.tile, r.result, MiniStore.clock(r.sec)));
    }

    // ---------------- 存档 ----------------

    private SharedPreferences prefs() {
        return getSharedPreferences(PREF, MODE_PRIVATE);
    }

    private void save() {
        StringBuilder sb = new StringBuilder();
        for (int y = 0; y < Tetro.H; y++)
            for (int x = 0; x < Tetro.W; x++) sb.append((char) ('0' + game.field[y][x]));
        prefs().edit()
                .putString("field", sb.toString())
                .putInt("px", game.px).putInt("py", game.py)
                .putInt("rot", game.rot).putInt("type", game.type)
                .putInt("next", game.nextType)
                .putInt("score", game.score).putInt("lines", game.lines)
                .putInt("level", game.level)
                .putInt("sec", (int) ((System.currentTimeMillis() - startedAt) / 1000))
                .putBoolean("draft", true)
                .apply();
    }

    private boolean restore() {
        SharedPreferences p = prefs();
        String f = p.getString("field", null);
        if (f == null || f.length() != Tetro.W * Tetro.H || !p.getBoolean("draft", false)) return false;
        game = new Tetro(new Random());
        for (int y = 0; y < Tetro.H; y++)
            for (int x = 0; x < Tetro.W; x++)
                game.field[y][x] = f.charAt(y * Tetro.W + x) - '0';
        game.px = p.getInt("px", 3);
        game.py = p.getInt("py", 0);
        game.rot = p.getInt("rot", 0);
        game.type = p.getInt("type", 0);
        game.nextType = p.getInt("next", 1);
        game.score = p.getInt("score", 0);
        game.lines = p.getInt("lines", 0);
        game.level = p.getInt("level", 1);
        startedAt = System.currentTimeMillis() - p.getInt("sec", 0) * 1000L;
        return true;
    }

    private void clearDraft() {
        prefs().edit().remove("draft").remove("field").apply();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ticker.removeCallbacks(gravity);
        if (!dead) save();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!dead && !paused) {
            ticker.removeCallbacks(gravity);
            ticker.postDelayed(gravity, 260);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ticker.removeCallbacksAndMessages(null);
        repeat.removeCallbacksAndMessages(null);
    }

    // ---------------- 视图 ----------------

    private class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Board() {
            super(TetrisActivity.this);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            // 直接用父容器给出的尺寸：棋盘在 onDraw 里按 min(w/列, h/行) 自适应并居中，
            // 绝不能在这里返回比父容器更大的尺寸，否则会被父布局裁掉。
            setMeasuredDimension(MeasureSpec.getSize(wSpec), MeasureSpec.getSize(hSpec));
        }

        @Override
        protected void onDraw(Canvas c) {
            float cw = Math.min(getWidth() / (float) Tetro.W, getHeight() / (float) Tetro.H);
            float bw = cw * Tetro.W, bh = cw * Tetro.H;
            float ox = (getWidth() - bw) / 2f, oy = (getHeight() - bh) / 2f;

            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF0E1319);
            r.set(ox, oy, ox + bw, oy + bh);
            c.drawRoundRect(r, dp(10), dp(10), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            p.setColor(0x14FFFFFF);
            for (int i = 1; i < Tetro.W; i++) {
                float x = ox + i * cw;
                c.drawLine(x, oy + dp(4), x, oy + bh - dp(4), p);
            }
            for (int i = 1; i < Tetro.H; i++) {
                float y = oy + i * cw;
                c.drawLine(ox + dp(4), y, ox + bw - dp(4), y, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(0x33FFFFFF);
            c.drawRoundRect(r, dp(10), dp(10), p);
            p.setStyle(Paint.Style.FILL);

            for (int y = 0; y < Tetro.H; y++) {
                for (int x = 0; x < Tetro.W; x++) {
                    int v = game.field[y][x];
                    if (v != 0) block(c, ox + x * cw, oy + y * cw, cw, COLORS[v], 255);
                }
            }
            if (!dead && !paused) {
                int gy = game.ghostY();
                int[][] cur = game.currentCells();
                for (int[] cc : cur) {
                    float x = ox + (game.px + cc[0]) * cw, y = oy + (gy + cc[1]) * cw;
                    r.set(x + cw * 0.10f, y + cw * 0.10f, x + cw * 0.90f, y + cw * 0.90f);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(dp(2));
                    p.setColor(0x55FFFFFF);
                    c.drawRoundRect(r, cw * 0.18f, cw * 0.18f, p);
                    p.setStyle(Paint.Style.FILL);
                }
                for (int[] cc : cur) {
                    int v = game.type + 1;
                    float x = ox + (game.px + cc[0]) * cw, y = oy + (game.py + cc[1]) * cw;
                    if (game.py + cc[1] >= 0) block(c, x, y, cw, COLORS[v], 255);
                }
            }

            if (paused) {
                r.set(ox, oy, ox + bw, oy + bh);
                p.setColor(0xB3000000);
                c.drawRoundRect(r, dp(10), dp(10), p);
                p.setColor(Color.WHITE);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(dp(20));
                c.drawText(getString(R.string.g_paused), r.centerX(), r.centerY(), p);
            }
        }

        private void block(Canvas c, float x, float y, float cell, int color, int alpha) {
            float s = cell * 0.10f;
            r.set(x + s, y + s, x + cell - s, y + cell - s);
            float rad = cell * 0.20f;
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    lighten(color, 1.25f), color, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            p.setColor(0x55FFFFFF);
            c.drawRoundRect(r, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private static int lighten(int color, float f) {
        int r = Math.min(255, (int) (Color.red(color) * f));
        int g = Math.min(255, (int) (Color.green(color) * f));
        int b = Math.min(255, (int) (Color.blue(color) * f));
        return Color.rgb(r, g, b);
    }

    private class NextView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        NextView() {
            super(TetrisActivity.this);
            setBackground(Ui.glass(TetrisActivity.this, 14));
        }

        @Override
        protected void onDraw(Canvas c) {
            int[][] cs = game.cellsOf(game.nextType, 0);
            int minX = 9, maxX = -9, minY = 9, maxY = -9;
            for (int[] q : cs) {
                minX = Math.min(minX, q[0]);
                maxX = Math.max(maxX, q[0]);
                minY = Math.min(minY, q[1]);
                maxY = Math.max(maxY, q[1]);
            }
            float cell = Math.min(getWidth() / 5.2f, getHeight() / 4.2f);
            float w = (maxX - minX + 1) * cell, h = (maxY - minY + 1) * cell;
            float ox = (getWidth() - w) / 2f, oy = (getHeight() - h) / 2f;
            for (int[] q : cs) {
                float x = ox + (q[0] - minX) * cell, y = oy + (q[1] - minY) * cell;
                r.set(x + cell * 0.1f, y + cell * 0.1f, x + cell * 0.9f, y + cell * 0.9f);
                p.setColor(COLORS[game.nextType + 1]);
                c.drawRoundRect(r, cell * 0.2f, cell * 0.2f, p);
            }
        }
    }
}
