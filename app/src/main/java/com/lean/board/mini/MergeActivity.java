package com.lean.board.mini;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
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

/** 合成大西瓜：拖动瞄准、松手落下，圆刚体物理 + 同级合并，11 级水果。 */
public class MergeActivity extends BaseActivity {

    private static final String PREF = "mini_merge";

    private static final int[] COLOR = {
            0xFF8E44AD, 0xFFC0392B, 0xFFF39C12, 0xFFF1C40F, 0xFF7CB342, 0xFFE53935,
            0xFFFF8A65, 0xFFF9A825, 0xFF8D6E63, 0xFFEF5350, 0xFF2E7D32
    };
    static final String[] NAMES = {
            "葡萄", "樱桃", "橘子", "柠檬", "猕猴桃", "番茄", "桃", "菠萝", "椰子", "半西瓜", "西瓜"
    };

    private MergeGame game = new MergeGame(new Random());
    private Board board;
    private TextView tvScore, tvBest;
    private boolean dead = false, running = false;
    private long lastFrame = 0, startedAt = 0;

    private final Handler loop = new Handler();
    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            long now = System.currentTimeMillis();
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
            lastFrame = now;
            game.update(dt);
            board.invalidate();
            tvScore.setText(String.valueOf(game.score));
            if (game.over && !dead) {
                onOver();
                return;
            }
            loop.postDelayed(this, 16);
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
        head.setPadding(dp(12), dp(8), dp(12), dp(10));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(getString(R.string.g_merge));
        t.setTextSize(19);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setTextColor(Ui.text(this));
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        tvScore = new TextView(this);
        tvScore.setTextSize(22);
        tvScore.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tvScore.setTextColor(Ui.accent(this));
        row.addView(tvScore);
        head.addView(row);
        LinearLayout sub = new LinearLayout(this);
        sub.setOrientation(LinearLayout.HORIZONTAL);
        sub.setPadding(0, dp(2), 0, 0);
        tvBest = new TextView(this);
        tvBest.setTextSize(11);
        tvBest.setTextColor(Ui.sub(this));
        sub.addView(tvBest, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView hint = new TextView(this);
        hint.setText(getString(R.string.g_drop_hint));
        hint.setTextSize(11);
        hint.setTextColor(Ui.sub(this));
        sub.addView(hint);
        head.addView(sub);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(dp(12), dp(10), dp(12), 0);
        root.addView(head, hlp);

        board = new Board();
        LinearLayout boardBox = new LinearLayout(this);
        boardBox.setGravity(Gravity.CENTER);
        boardBox.addView(board, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, 0, 1f);
        blp.setMargins(dp(10), dp(8), dp(10), dp(6));
        root.addView(boardBox, blp);

        LinearLayout bar = glassBar();
        bar.addView(barBtn(getString(R.string.new_game), v -> confirmNew()), wLp());
        bar.addView(barBtn(getString(R.string.history_label), v -> showHistory()), wLp());
        bar.addView(barBtn(getString(R.string.back), v -> finish()), wLp());
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
        blp2.setMargins(dp(12), 0, dp(12), dp(18));
        root.addView(bar, blp2);
        fitBoardBox(root, boardBox);

        if (!restore()) fresh();
        tvBest.setText(getString(R.string.g_best, best()));
        tvScore.setText(String.valueOf(game.score));
    }

    private void fresh() {
        game = new MergeGame(new Random());
        dead = false;
        startedAt = System.currentTimeMillis();
        board.invalidate();
        tvScore.setText("0");
        start();
    }

    private int best() {
        return Math.max(game.score, prefs().getInt("best", 0));
    }

    private void start() {
        if (running) return;
        running = true;
        lastFrame = 0;
        loop.post(frame);
    }

    private void stop() {
        running = false;
        loop.removeCallbacks(frame);
    }

    private void onOver() {
        dead = true;
        stop();
        long st = startedAt > 0 ? startedAt : System.currentTimeMillis();
        int sec = (int) Math.max(0, (System.currentTimeMillis() - st) / 1000);
        MiniStore.addMerge(this, game.score, game.bestLv, sec);
        int best = Math.max(game.score, prefs().getInt("best", 0));
        prefs().edit().putInt("best", best).remove("draft").apply();
        tvBest.setText(getString(R.string.g_best, best));
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.g_merge_over, game.score))
                .setMessage(getString(R.string.g_merge_best, fruitName(game.bestLv)))
                .addButton(getString(R.string.back), false, this::finish)
                .addButton(getString(R.string.new_game), true, this::fresh)
                .solidPanel()
                        .blockOutside()
                .show();
    }

    private String fruitName(int lv) {
        String n = NAMES[Math.max(0, Math.min(NAMES.length - 1, lv))];
        return getString(R.string.g_merge_rank, lv + 1) + " " + n;
    }

    private void showHistory() {
        MiniHistory.show(this, getString(R.string.history_merge_title),
                MiniStore.listMerge(this), r -> getString(R.string.rec_merge_fmt,
                        r.score, fruitName(r.tile), MiniStore.clock(r.sec)));
    }

    // ---------------- 存档 ----------------

    private SharedPreferences prefs() {
        return getSharedPreferences(PREF, MODE_PRIVATE);
    }

    private void save() {
        prefs().edit().putString("state", game.encode()).putBoolean("draft", true).apply();
    }

    private boolean restore() {
        SharedPreferences p = prefs();
        if (!p.getBoolean("draft", false)) return false;
        game = new MergeGame(new Random());
        if (!game.decode(p.getString("state", null))) return false;
        startedAt = System.currentTimeMillis();
        return true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        stop();
        if (!dead) save();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!dead) start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stop();
    }

    // ---------------- 辅助 ----------------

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

    private void confirmNew() {
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.quit_warn_title))
                .setMessage(getString(R.string.quit_warn_msg))
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.quit_discard), true, this::fresh)
                .show();
    }

    // ---------------- 画布 ----------------

    private class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path path = new Path();
        private Shader bgGrad;

        Board() {
            super(MergeActivity.this);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            // 直接用父容器给出的尺寸：棋盘在 onDraw 里按 min(w/列, h/行) 自适应并居中，
            // 绝不能在这里返回比父容器更大的尺寸，否则会被父布局裁掉。
            setMeasuredDimension(MeasureSpec.getSize(wSpec), MeasureSpec.getSize(hSpec));
        }

        private float scale() {
            return Math.min((getWidth() - dp(6)) / MergeGame.CW, (getHeight() - dp(6)) / MergeGame.CH);
        }

        private float ox() {
            return (getWidth() - MergeGame.CW * scale()) / 2f;
        }

        private float oy() {
            return (getHeight() - MergeGame.CH * scale()) / 2f;
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = scale(), ox = ox(), oy = oy();
            float w = MergeGame.CW * s, h = MergeGame.CH * s;
            boolean night = night();

            if (bgGrad == null) {
                bgGrad = new LinearGradient(0, oy, 0, oy + h,
                        night ? 0xFF2A2016 : 0xFFFFF3D6,
                        night ? 0xFF14100B : 0xFFFFE0B2, Shader.TileMode.CLAMP);
            }
            p.setStyle(Paint.Style.FILL);
            p.setShader(bgGrad);
            r.set(ox, oy, ox + w, oy + h);
            c.drawRoundRect(r, dp(16), dp(16), p);
            p.setShader(null);

            // 警戒线
            float ly = oy + game.lineY() * s;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(0x66E53935);
            path.reset();
            for (float x = ox + dp(6); x < ox + w - dp(6); x += dp(12)) {
                path.moveTo(x, ly);
                path.lineTo(Math.min(x + dp(7), ox + w - dp(6)), ly);
            }
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);

            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            for (MergeGame.Ball b : game.balls) fruit(c, b.x, b.y, b.r(), b.lv);
            if (!game.over && !dead) {
                float hy = MergeGame.R[game.holdLv] + 16;
                p.setAlpha(190);
                fruit(c, game.holdX, hy, MergeGame.R[game.holdLv], game.holdLv);
                p.setAlpha(255);
            }
            c.restore();

            // 边框
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(night ? 0x33FFFFFF : 0x22000000);
            c.drawRoundRect(r, dp(16), dp(16), p);
            p.setStyle(Paint.Style.FILL);
        }

        /** 水果：径向渐变 + 高光 + 表情，西瓜带条纹。 */
        private void fruit(Canvas c, float cx, float cy, float rad, int lv) {
            int base = COLOR[Math.min(COLOR.length - 1, lv)];
            int light = lighten(base, 1.35f);
            p.setShader(new RadialGradient(cx - rad * 0.34f, cy - rad * 0.38f, rad * 1.7f,
                    new int[]{light, base, darken(base, 0.72f)},
                    new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rad, p);
            p.setShader(null);

            if (lv >= 9) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(rad * 0.13f);
                p.setColor(0x552E7D32);
                for (int i = 0; i < 4; i++) {
                    float off = -0.55f + i * 0.36f;
                    c.drawArc(new RectF(cx - rad, cy - rad, cx + rad, cy + rad),
                            -70 + off * 110, 60, false, p);
                }
                p.setStyle(Paint.Style.FILL);
            }
            if (lv == 6) {
                p.setColor(0x33FF5252);
                c.drawCircle(cx, cy + rad * 0.18f, rad * 0.62f, p);
            }

            // 高光
            p.setColor(0x40FFFFFF);
            c.drawCircle(cx - rad * 0.34f, cy - rad * 0.40f, rad * 0.20f, p);

            // 表情
            float ey = cy - rad * 0.10f;
            float er = Math.max(1.6f, rad * 0.075f);
            p.setColor(0xCC2B1B12);
            c.drawCircle(cx - rad * 0.26f, ey, er, p);
            c.drawCircle(cx + rad * 0.26f, ey, er, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.4f, rad * 0.055f));
            p.setColor(0x992B1B12);
            RectF mouth = new RectF(cx - rad * 0.26f, ey + rad * 0.10f, cx + rad * 0.26f, ey + rad * 0.44f);
            c.drawArc(mouth, 20, 140, false, p);
            p.setStyle(Paint.Style.FILL);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (dead || game.over) return true;
            float s = scale(), ox = ox(), oy = oy();
            float wx = (e.getX() - ox) / s;
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    game.moveHold(wx);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    game.moveHold(wx);
                    game.drop();
                    haptic(Board.this);
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }
    }

    private static int lighten(int color, float f) {
        return Color.rgb(Math.min(255, (int) (Color.red(color) * f)),
                Math.min(255, (int) (Color.green(color) * f)),
                Math.min(255, (int) (Color.blue(color) * f)));
    }

    private static int darken(int color, float f) {
        return Color.rgb((int) (Color.red(color) * f), (int) (Color.green(color) * f),
                (int) (Color.blue(color) * f));
    }
}
