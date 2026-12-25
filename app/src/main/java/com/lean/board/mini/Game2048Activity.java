package com.lean.board.mini;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lean.board.BaseActivity;
import com.lean.board.GlassDialog;
import com.lean.board.R;
import com.lean.board.Ui;

import java.util.List;
import java.util.Locale;

/** 2048：经典配色、滑动手势、滑动/出现/合并回弹动画、计时与历史成绩。 */
public class Game2048Activity extends BaseActivity {

    private Game2048 game = new Game2048();
    private Board board;
    private int best;
    private TextView tvScore, tvBest, tvTime, stateView;

    private long startAt = 0, elapsedMs = 0;
    private boolean timerRunning = false, recorded = false, resumed = false;
    private final Handler ticker = new Handler();
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!timerRunning) return;
            updateTime();
            ticker.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        best = Math.max(prefs().getInt("best", 0), bestFromHistory());
        MiniStore.Draft2048 d = MiniStore.load2048Draft(this);
        if (d != null) {
            game.g = d.board;
            game.score = d.score;
            game.won = d.won == 1;
            game.over = false;
            elapsedMs = d.sec * 1000L;
            resumed = true;
        }
        LinearLayout root = page();
        setContentView(root);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackground(Ui.glass(this, 24));
        head.setElevation(dp(3));
        head.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView t = new TextView(this);
        t.setText("2048");
        t.setTextSize(22);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setTextColor(Ui.text(this));
        t.setGravity(Gravity.CENTER);
        head.addView(t);
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(6), 0, 0);
        tvScore = statCol(stats, getString(R.string.score));
        tvBest = statCol(stats, getString(R.string.best_score));
        tvTime = statCol(stats, getString(R.string.time_label));
        head.addView(stats);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(dp(12), dp(10), dp(12), 0);
        root.addView(head, hlp);

        stateView = new TextView(this);
        stateView.setGravity(Gravity.CENTER);
        stateView.setTextSize(13);
        stateView.setTextColor(Ui.accent(this));
        stateView.setPadding(0, dp(5), 0, 0);
        stateView.setVisibility(View.GONE);
        root.addView(stateView);

        board = new Board();
        root.addView(board, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bar = glassBar();
        bar.addView(barBtn(getString(R.string.new_game), v -> {
            if (!game.over) {
                new GlassDialog(this)
                        .setDialogTitle(getString(R.string.quit_warn_title))
                        .setMessage(getString(R.string.quit_warn_msg))
                        .addButton(getString(R.string.cancel), false, null)
                        .addButton(getString(R.string.quit_discard), true, this::freshGame)
                        .show();
            } else {
                freshGame();
            }
        }), wLp());
        bar.addView(barBtn(getString(R.string.history_label), v -> showHistory()), wLp());
        bar.addView(barBtn(getString(R.string.back), v -> finish()), wLp());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(dp(12), dp(6), dp(12), dp(24));
        root.addView(bar, blp);

        refresh();
    }

    private void freshGame() {
        board.cancelAnimation();
        game = new Game2048();
        recorded = false;
        resumed = false;
        MiniStore.clear2048Draft(this);
        stateView.setVisibility(View.GONE);
        startTimer();
        refresh();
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
        v.setTextSize(19);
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

    private SharedPreferences prefs() {
        return getSharedPreferences("mini2048", MODE_PRIVATE);
    }

    private int bestFromHistory() {
        int m = 0;
        for (MiniStore.Rec r : MiniStore.list2048(this)) m = Math.max(m, r.score);
        return m;
    }

    // ---------- 计时 ----------

    private long elapsedNow() {
        return elapsedMs + (timerRunning ? System.currentTimeMillis() - startAt : 0);
    }

    private void startTimer() {
        elapsedMs = 0;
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

    private void resumeTimer() {
        if (!timerRunning && !game.over) {
            startAt = System.currentTimeMillis();
            timerRunning = true;
            ticker.removeCallbacks(tick);
            ticker.post(tick);
        }
    }

    private void updateTime() {
        if (tvTime != null) tvTime.setText(MiniStore.clock((int) (elapsedNow() / 1000)));
    }

    @Override
    protected void onPause() {
        super.onPause();
        pauseTimer();
        if (game != null && !game.over) {
            MiniStore.save2048Draft(this, game.g, game.score, maxTile(),
                    game.won ? 1 : 0, (int) (elapsedNow() / 1000));
        } else {
            MiniStore.clear2048Draft(this);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumeTimer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ticker.removeCallbacksAndMessages(null);
    }

    private int maxTile() {
        int m = 0;
        for (int[] row : game.g) for (int v : row) m = Math.max(m, v);
        return m;
    }

    private void refresh() {
        if (game.score > best) {
            best = game.score;
            prefs().edit().putInt("best", best).apply();
        }
        if (game.over && !recorded) {
            recorded = true;
            pauseTimer();
            MiniStore.add2048(this, game.score, maxTile(), (int) (elapsedNow() / 1000));
        }
        if (game.over) MiniStore.clear2048Draft(this);
        else MiniStore.save2048Draft(this, game.g, game.score, maxTile(),
                game.won ? 1 : 0, (int) (elapsedNow() / 1000));
        tvScore.setText(String.valueOf(game.score));
        tvBest.setText(String.valueOf(best));
        updateTime();
        String st = game.over ? (game.won ? getString(R.string.win_2048) : getString(R.string.game_over))
                : (game.won ? getString(R.string.win_2048) : "");
        stateView.setText(st);
        stateView.setVisibility(st.isEmpty() ? View.GONE : View.VISIBLE);
        board.invalidate();
    }

    private void showHistory() {
        List<MiniStore.Rec> list = MiniStore.list2048(this);
        GlassDialog d = new GlassDialog(this).setDialogTitle(getString(R.string.history_2048_title));
        if (list.isEmpty()) {
            d.setMessage(getString(R.string.no_records));
        } else {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            int rank = 1;
            for (MiniStore.Rec r : list) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(7), 0, dp(7));
                TextView no = new TextView(this);
                no.setText(String.format(Locale.US, "%d", rank));
                no.setTextSize(15);
                no.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                no.setTextColor(rank <= 3 ? Ui.accent(this) : Ui.sub(this));
                no.setGravity(Gravity.CENTER);
                row.addView(no, new LinearLayout.LayoutParams(dp(26), -2));
                LinearLayout mid = new LinearLayout(this);
                mid.setOrientation(LinearLayout.VERTICAL);
                TextView a = new TextView(this);
                a.setText(getString(R.string.rec_2048_fmt, r.score, r.tile, MiniStore.clock(r.sec)));
                a.setTextSize(14);
                a.setTextColor(Ui.text(this));
                mid.addView(a);
                TextView sub = new TextView(this);
                sub.setText(MiniStore.date(r.at));
                sub.setTextSize(11);
                sub.setTextColor(Ui.sub(this));
                mid.addView(sub);
                row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
                col.addView(row);
                rank++;
            }
            d.setBody(col);
        }
        d.addButton(getString(R.string.ok_btn), true, null);
        d.show();
    }

    private class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float downX, downY;
        private float boardX, boardY, boardSize, step, tileSize, gap;
        private boolean animating;
        private float progress;
        private int queuedDir = -1;
        private ValueAnimator animator;

        Board() {
            super(Game2048Activity.this);
            setFocusable(true);
        }

        void cancelAnimation() {
            queuedDir = -1;
            animating = false;
            if (animator != null) {
                animator.removeAllListeners();
                animator.cancel();
                animator = null;
            }
        }

        void move(int dir) {
            if (animating) {
                queuedDir = dir;
                return;
            }
            if (!game.move(dir)) return;
            haptic(this);
            refresh();
            animating = true;
            progress = 0;
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(240);
            animator.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    animating = false;
                    invalidate();
                    if (queuedDir >= 0) {
                        int next = queuedDir;
                        queuedDir = -1;
                        move(next);
                    }
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    animating = false;
                }
            });
            animator.start();
        }

        private void geometry() {
            float margin = dp(12);
            boardSize = Math.min(getWidth() - 2 * margin, getHeight() - 2 * margin);
            boardX = (getWidth() - boardSize) / 2f;
            boardY = (getHeight() - boardSize) / 2f;
            gap = boardSize * .025f;
            step = (boardSize - gap * 5) / 4f + gap;
            tileSize = step - gap;
        }

        private float centerX(int col) {
            return boardX + gap + col * step + tileSize / 2f;
        }

        private float centerY(int row) {
            return boardY + gap + row * step + tileSize / 2f;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            geometry();
            p.setShader(null);
            p.setAlpha(255);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#BBADA0"));
            rect.set(boardX, boardY, boardX + boardSize, boardY + boardSize);
            canvas.drawRoundRect(rect, dp(10), dp(10), p);
            for (int r = 0; r < 4; r++)
                for (int col = 0; col < 4; col++)
                    drawTile(canvas, 0, centerX(col), centerY(r), 1f);

            if (animating && progress < .46f) {
                float t = progress / .46f;
                t = 1f - (1f - t) * (1f - t);
                for (Game2048.Motion m : game.lastMotions) {
                    float x = centerX(m.fc) + (centerX(m.tc) - centerX(m.fc)) * t;
                    float y = centerY(m.fr) + (centerY(m.tr) - centerY(m.fr)) * t;
                    drawTile(canvas, m.value, x, y, 1f);
                }
            } else {
                float pop = animating ? Math.max(0f, (progress - .46f) / .54f) : 1f;
                for (int r = 0; r < 4; r++)
                    for (int col = 0; col < 4; col++) {
                        int value = game.g[r][col];
                        if (value == 0) continue;
                        float scale = 1f;
                        if (animating && r == game.lastSpawnR && col == game.lastSpawnC)
                            scale = Math.min(1f, pop * 1.35f);
                        else if (animating && isMerged(r, col))
                            scale = .78f + .22f * pop + .20f * (float) Math.sin(Math.PI * pop);
                        drawTile(canvas, value, centerX(col), centerY(r), scale);
                    }
            }
            if (game.over && !animating) {
                p.setColor(Color.parseColor("#88EEE4DA"));
                rect.set(boardX, boardY, boardX + boardSize, boardY + boardSize);
                canvas.drawRoundRect(rect, dp(10), dp(10), p);
                p.setColor(Color.parseColor("#776E65"));
                p.setTextAlign(Paint.Align.CENTER);
                p.setFakeBoldText(true);
                p.setTextSize(boardSize * .10f);
                Paint.FontMetrics fm = p.getFontMetrics();
                canvas.drawText(getString(R.string.game_over), getWidth() / 2f,
                        boardY + boardSize / 2f - (fm.ascent + fm.descent) / 2, p);
                p.setFakeBoldText(false);
            }
        }

        private boolean isMerged(int r, int c) {
            for (int[] m : game.lastMerges) if (m[0] == r && m[1] == c) return true;
            return false;
        }

        private void drawTile(Canvas c, int value, float cx, float cy, float scale) {
            c.save();
            c.scale(scale, scale, cx, cy);
            float half = tileSize / 2f;
            rect.set(cx - half, cy - half, cx + half, cy + half);
            p.setShader(null);
            p.setAlpha(255);
            p.setStyle(Paint.Style.FILL);
            p.setColor(tileColor(value));
            c.drawRoundRect(rect, dp(6), dp(6), p);
            if (value != 0) {
                p.setColor(value <= 4 ? Color.parseColor("#776E65") : Color.parseColor("#F9F6F2"));
                p.setTextAlign(Paint.Align.CENTER);
                p.setFakeBoldText(true);
                p.setTextSize(tileSize * (value < 100 ? .43f : value < 1000 ? .34f : value < 10000 ? .27f : .22f));
                Paint.FontMetrics fm = p.getFontMetrics();
                c.drawText(String.valueOf(value), cx, cy - (fm.ascent + fm.descent) / 2, p);
                p.setFakeBoldText(false);
            }
            c.restore();
        }

        private int tileColor(int v) {
            switch (v) {
                case 0: return Color.parseColor("#CDC1B4");
                case 2: return Color.parseColor("#EEE4DA");
                case 4: return Color.parseColor("#EDE0C8");
                case 8: return Color.parseColor("#F2B179");
                case 16: return Color.parseColor("#F59563");
                case 32: return Color.parseColor("#F67C5F");
                case 64: return Color.parseColor("#F65E3B");
                case 128: return Color.parseColor("#EDCF72");
                case 256: return Color.parseColor("#EDCC61");
                case 512: return Color.parseColor("#EDC850");
                case 1024: return Color.parseColor("#EDC53F");
                case 2048: return Color.parseColor("#EDC22E");
                default: return Color.parseColor("#3C3A32");
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    return true;
                case MotionEvent.ACTION_UP:
                    float dx = e.getX() - downX, dy = e.getY() - downY;
                    float threshold = ViewConfiguration.get(getContext()).getScaledTouchSlop() * 2f;
                    if (Math.max(Math.abs(dx), Math.abs(dy)) < threshold) return true;
                    int dir = Math.abs(dx) > Math.abs(dy) ? dx > 0 ? 1 : 0 : dy > 0 ? 3 : 2;
                    move(dir);
                    return true;
                default:
                    return true;
            }
        }
    }
}