package com.lean.board.mini;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lean.board.BaseActivity;
import com.lean.board.GlassDialog;
import com.lean.board.R;
import com.lean.board.Ui;

import java.util.List;

/** 扫雷：点按翻开、长按标旗/取消、标旗模式、计时与历史最佳。 */
public class MinesweeperActivity extends BaseActivity {

    private Minesweeper game = new Minesweeper(9, 9, 10);
    private Board board;
    private boolean flagMode = false;
    private int level = 0; // 0 简单 9×9×10 / 1 困难 16×16×40（两个难度各自保存对局状态）
    private Button flagBtn, easyBtn, hardBtn;

    private TextView tvLeft, tvTime, tvBest, stateView;

    private long startAt = 0, elapsedMs = 0;
    private boolean timerRunning = false, recorded = false, paused = false;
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
        level = MiniStore.lastMsLevel(this);
        if (level != 1) level = 0;
        loadLevel(level);
        LinearLayout root = page();
        setContentView(root);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackground(Ui.glass(this, 24));
        head.setElevation(dp(3));
        head.setPadding(dp(14), dp(11), dp(14), dp(11));
        TextView t = new TextView(this);
        t.setText(getString(R.string.ms_title));
        t.setTextSize(21);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setTextColor(Ui.text(this));
        t.setGravity(Gravity.CENTER);
        head.addView(t);
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(6), 0, 0);
        tvLeft = statCol(stats, getString(R.string.ms_left));
        tvTime = statCol(stats, getString(R.string.time_label));
        tvBest = statCol(stats, getString(R.string.best_score));
        head.addView(stats);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(dp(12), dp(10), dp(12), 0);
        root.addView(head, hlp);

        stateView = new TextView(this);
        stateView.setGravity(Gravity.CENTER);
        stateView.setTextSize(13);
        stateView.setPadding(0, dp(5), 0, 0);
        stateView.setVisibility(View.GONE);
        root.addView(stateView);

        board = new Board();
        root.addView(board, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 难度切换：直接切换到该难度自己的对局（两个难度各自保存进度）
        LinearLayout levelBar = glassBar();
        easyBtn = barBtn(getString(R.string.ms_easy), v -> selectLevel(0));
        hardBtn = barBtn(getString(R.string.ms_hard), v -> selectLevel(1));
        levelBar.addView(easyBtn, wLp());
        levelBar.addView(hardBtn, wLp());
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(-1, -2);
        l1.setMargins(dp(12), dp(4), dp(12), 0);
        root.addView(levelBar, l1);

        LinearLayout bar = glassBar();
        flagBtn = barBtn(getString(R.string.flag_mode), v -> {
            flagMode = !flagMode;
            refresh();
        });
        bar.addView(flagBtn, wLp());
        bar.addView(barBtn(getString(R.string.ms_new), v -> {
            if (!game.over) {
                new GlassDialog(this)
                        .setDialogTitle(getString(R.string.quit_warn_title))
                        .setMessage(getString(R.string.quit_warn_msg))
                        .addButton(getString(R.string.cancel), false, null)
                        .addButton(getString(R.string.quit_discard), true, () -> newGame(level))
                        .show();
            } else {
                newGame(level);
            }
        }), wLp());
        bar.addView(barBtn(getString(R.string.history_label), v -> showHistory()), wLp());
        bar.addView(barBtn(getString(R.string.back), v -> finish()), wLp());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(dp(12), dp(6), dp(12), dp(22));
        root.addView(bar, blp);

        refresh();
    }

    /** 从草稿或全新棋盘载入指定难度的对局状态（不动计时器，由 refresh 里的 syncTimer 启动）。 */
    private void loadLevel(int lv) {
        level = lv == 1 ? 1 : 0;
        MiniStore.DraftMs draft = MiniStore.loadMsDraft(this, level);
        timerRunning = false;
        startAt = 0;
        if (draft != null) {
            game = new Minesweeper(draft.rows, draft.cols, draft.mines);
            game.mine = draft.mine;
            game.open = draft.open;
            game.flag = draft.flag;
            game.adj = draft.adj;
            game.started = draft.started == 1;
            game.over = draft.over == 1;
            game.win = draft.win == 1;
            game.opened = draft.opened;
            elapsedMs = draft.sec * 1000L;
            recorded = game.over;
        } else {
            game = level == 0 ? new Minesweeper(9, 9, 10) : new Minesweeper(16, 16, 40);
            elapsedMs = 0;
            recorded = false;
        }
    }

    /** 切换难度：先保存当前难度的进度并暂停计时，再载入目标难度的进度。 */
    private void selectLevel(int lv) {
        lv = lv == 1 ? 1 : 0;
        if (lv == level) return;
        if (timerRunning) {
            elapsedMs += System.currentTimeMillis() - startAt;
            timerRunning = false;
        }
        ticker.removeCallbacks(tick);
        if (game != null) {
            if (game.over) MiniStore.clearMsDraft(this, level);
            else persistDraft();
        }
        MiniStore.setLastMsLevel(this, lv);
        loadLevel(lv);
        board.reset();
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

    /** 重定按钮样式（保留紧凑内边距，避免竖排换行）。 */
    private void paintBtn(Button b, boolean primary) {
        Ui.styleButton(b, primary);
        b.setTextSize(13);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(dp(4), dp(10), dp(4), dp(10));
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

    private void newGame(int lv) {
        level = lv == 1 ? 1 : 0;
        MiniStore.setLastMsLevel(this, level);
        game = level == 0 ? new Minesweeper(9, 9, 10) : new Minesweeper(16, 16, 40);
        elapsedMs = 0;
        timerRunning = false;
        startAt = 0;
        recorded = false;
        MiniStore.clearMsDraft(this, level);
        ticker.removeCallbacks(tick);
        board.reset();
        refresh();
    }

    // ---------- 计时 ----------

    private long elapsedNow() {
        return elapsedMs + (timerRunning ? System.currentTimeMillis() - startAt : 0);
    }

    private void updateTime() {
        if (tvTime != null) tvTime.setText(MiniStore.clock((int) (elapsedNow() / 1000)));
    }

    private void syncTimer() {
        boolean should = game.started && !game.over && !paused;
        if (should && !timerRunning) {
            startAt = System.currentTimeMillis();
            timerRunning = true;
            ticker.removeCallbacks(tick);
            ticker.post(tick);
        } else if ((!should || paused) && timerRunning) {
            elapsedMs += System.currentTimeMillis() - startAt;
            timerRunning = false;
            ticker.removeCallbacks(tick);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
        syncTimer();
        if (game != null && !game.over) persistDraft();
        else if (game != null) MiniStore.clearMsDraft(this, level);
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        syncTimer();
        updateTime();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ticker.removeCallbacksAndMessages(null);
    }

    private void refresh() {
        syncTimer();
        if (game.over && !recorded) {
            recorded = true;
            syncTimer();
            MiniStore.addMs(this, level, (int) (elapsedNow() / 1000), game.win);
        }
        if (game.over) MiniStore.clearMsDraft(this, level);
        else persistDraft();
        tvLeft.setText(String.valueOf(Math.max(0, game.mines - game.flags())));
        int best = MiniStore.bestMs(this, level);
        tvBest.setText(best < 0 ? "--" : MiniStore.clock(best));
        updateTime();
        if (game.over) {
            stateView.setText(game.win ? getString(R.string.ms_win) : getString(R.string.ms_lose));
            stateView.setTextColor(game.win ? Ui.accent(this) : Ui.danger(this));
            stateView.setVisibility(View.VISIBLE);
        } else {
            stateView.setVisibility(View.GONE);
        }
        flagBtn.setText(getString(flagMode ? R.string.flag_short_on : R.string.flag_short));
        paintBtn(flagBtn, flagMode);
        paintBtn(easyBtn, level == 0);
        paintBtn(hardBtn, level == 1);
        board.invalidate();
    }

    private void persistDraft() {
        MiniStore.DraftMs d = new MiniStore.DraftMs();
        d.level = level;
        d.rows = game.rows;
        d.cols = game.cols;
        d.mines = game.mines;
        d.started = game.started ? 1 : 0;
        d.over = game.over ? 1 : 0;
        d.win = game.win ? 1 : 0;
        d.opened = game.opened;
        d.sec = (int) (elapsedNow() / 1000);
        d.mine = game.mine;
        d.open = game.open;
        d.flag = game.flag;
        d.adj = game.adj;
        MiniStore.saveMsDraft(this, d);
    }

    private void showHistory() {
        List<MiniStore.Rec> list = MiniStore.listMs(this);
        GlassDialog d = new GlassDialog(this).setDialogTitle(getString(R.string.history_ms_title));
        int b0 = MiniStore.bestMs(this, 0), b1 = MiniStore.bestMs(this, 1);
        if (b0 >= 0) d.addHint(getString(R.string.rec_ms_fmt, getString(R.string.ms_easy),
                getString(R.string.ms_best_fmt, MiniStore.clock(b0))));
        if (b1 >= 0) d.addHint(getString(R.string.rec_ms_fmt, getString(R.string.ms_hard),
                getString(R.string.ms_best_fmt, MiniStore.clock(b1))));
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
                no.setText(String.valueOf(rank));
                no.setTextSize(15);
                no.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                no.setTextColor(rank <= 3 ? Ui.accent(this) : Ui.sub(this));
                no.setGravity(Gravity.CENTER);
                row.addView(no, new LinearLayout.LayoutParams(dp(26), -2));
                LinearLayout mid = new LinearLayout(this);
                mid.setOrientation(LinearLayout.VERTICAL);
                TextView a = new TextView(this);
                String result = r.result == 1 ? getString(R.string.ms_result_win) : getString(R.string.ms_result_lose);
                a.setText(getString(R.string.rec_ms_fmt,
                        getString(r.score == 1 ? R.string.ms_hard : R.string.ms_easy) + " · " + result,
                        MiniStore.clock(r.sec)));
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

    // ==================== 棋盘 ====================

    private class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final RectF r2 = new RectF();
        private final Path path = new Path();
        private float cell, ox, oy;
        private int pressR = -1, pressC = -1;
        private boolean longFired = false;
        private float downX, downY;
        private final Handler h = new Handler();
        private final Runnable longRun = new Runnable() {
            @Override
            public void run() {
                if (pressR < 0 || game.over || longFired) return;
                longFired = true;
                int rr = pressR, cc = pressC;
                pressR = -1;
                pressC = -1;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                game.toggleFlag(rr, cc);
                invalidate();
                refresh();
            }
        };

        Board() {
            super(MinesweeperActivity.this);
            setFocusable(true);
        }

        void reset() {
            h.removeCallbacks(longRun);
            pressR = -1;
            pressC = -1;
            longFired = false;
            invalidate();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            h.removeCallbacksAndMessages(null);
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            boolean night = Ui.night(getContext());
            int w = getWidth(), hgt = getHeight();
            float margin = dp(10);
            cell = Math.min((w - 2 * margin) / (game.cols + 0.6f), (hgt - 2 * margin) / (game.rows + 0.6f));
            float gw = cell * game.cols, gh = cell * game.rows;
            ox = (w - gw) / 2f;
            oy = (hgt - gh) / 2f;
            float pad = cell * .30f;

            // 玻璃底座
            r.set(ox - pad, oy - pad, ox + gw + pad, oy + gh + pad);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);
            p.setColor(night ? 0x40000000 : 0x26000000);
            r2.set(r.left, r.top + dp(3), r.right, r.bottom + dp(4));
            c.drawRoundRect(r2, dp(18), dp(18), p);
            p.setColor(0xFFFFFFFF);
            p.setAlpha(255);
            p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                    Color.parseColor(night ? "#3B4863" : "#FDFEFF"),
                    Color.parseColor(night ? "#232C40" : "#E2EBF7"), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, dp(18), dp(18), p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(dp(1), Ui.dp(MinesweeperActivity.this, 1.2f)));
            p.setColor(night ? 0x33FFFFFF : 0xE6FFFFFF);
            c.drawRoundRect(r, dp(18), dp(18), p);

            float inset = Math.max(1f, cell * .05f);
            float rad = cell * .17f;
            for (int y = 0; y < game.rows; y++)
                for (int x = 0; x < game.cols; x++) {
                    float l = ox + x * cell + inset, t = oy + y * cell + inset;
                    r.set(l, t, l + cell - 2 * inset, t + cell - 2 * inset);
                    boolean open = game.open[y][x];
                    boolean pressed = pressR == y && pressC == x;
                    if (open) {
                        p.setShader(null);
                        p.setStyle(Paint.Style.FILL);
                        p.setAlpha(255);
                        p.setColor(night ? Color.parseColor("#182032") : Color.parseColor("#D8E3F1"));
                        c.drawRoundRect(r, rad, rad, p);
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(Math.max(1f, cell * .022f));
                        p.setColor(night ? 0x40000000 : 0x334A6382);
                        c.drawRoundRect(r, rad, rad, p);
                    } else {
                        // 投影 + 凸起瓷片
                        p.setShader(null);
                        p.setStyle(Paint.Style.FILL);
                        p.setAlpha(255);
                        p.setColor(night ? 0x55000000 : 0x335B7699);
                        r2.set(r.left, r.top + cell * .045f, r.right, r.bottom + cell * .045f);
                        c.drawRoundRect(r2, rad, rad, p);
                        int top, bot;
                        if (night) {
                            top = pressed ? 0xFF3E4C68 : 0xFF566687;
                            bot = pressed ? 0xFF2C364B : 0xFF3A4661;
                        } else {
                            top = pressed ? 0xFFDCE8F8 : 0xFFFFFFFF;
                            bot = pressed ? 0xFFC2D3EA : 0xFFD3DEEE;
                        }
                        p.setColor(0xFFFFFFFF);
                        p.setAlpha(255);
                        p.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom, top, bot, Shader.TileMode.CLAMP));
                        c.drawRoundRect(r, rad, rad, p);
                        p.setShader(null);
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(Math.max(1f, cell * .03f));
                        p.setColor(night ? 0x30FFFFFF : 0xE6FFFFFF);
                        c.drawRoundRect(r, rad, rad, p);
                    }
                    float tx = ox + (x + .5f) * cell, ty = oy + (y + .5f) * cell;
                    if (open) {
                        if (game.mine[y][x]) {
                            boolean hit = game.over && !game.win && !game.flag[y][x];
                            drawMine(c, tx, ty, cell * .30f, hit ? 0xFFE53935 : (night ? 0xFFE0E6F0 : 0xFF37474F));
                        } else if (game.adj[y][x] > 0) {
                            drawNumber(c, tx, ty, game.adj[y][x], night);
                        }
                    } else if (game.flag[y][x]) {
                        drawFlag(c, tx, ty, cell * .30f);
                        if (game.over && !game.win && !game.mine[y][x]) {
                            p.setShader(null);
                            p.setStyle(Paint.Style.STROKE);
                            p.setStrokeWidth(Math.max(Ui.dp(MinesweeperActivity.this, 1.5f), cell * .06f));
                            p.setColor(0xFFE53935);
                            c.drawLine(tx - cell * .16f, ty - cell * .16f, tx + cell * .16f, ty + cell * .16f, p);
                            c.drawLine(tx + cell * .16f, ty - cell * .16f, tx - cell * .16f, ty + cell * .16f, p);
                        }
                    } else if (game.over && !game.win && game.mine[y][x]) {
                        drawMine(c, tx, ty, cell * .28f, night ? 0xFFB0BEC5 : 0xFF78909C);
                    }
                }
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setAlpha(255);
        }

        private void drawMine(Canvas c, float x, float y, float rad, int color) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);
            p.setColor(color);
            c.drawCircle(x, y, rad * .60f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(Ui.dp(MinesweeperActivity.this, 1.1f), rad * .22f));
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 4 * i;
                float dx = (float) Math.cos(a) * rad * .92f, dy = (float) Math.sin(a) * rad * .92f;
                c.drawLine(x - dx, y - dy, x + dx, y + dy, p);
            }
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x99FFFFFF);
            c.drawCircle(x - rad * .24f, y - rad * .26f, rad * .16f, p);
        }

        private void drawFlag(Canvas c, float x, float y, float rad) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);
            p.setColor(0xFF6D4C41);
            r2.set(x - rad * .07f, y - rad * .98f, x + rad * .07f, y + rad * .74f);
            c.drawRoundRect(r2, rad * .07f, rad * .07f, p);
            r2.set(x - rad * .52f, y + rad * .62f, x + rad * .52f, y + rad * .86f);
            c.drawRoundRect(r2, rad * .12f, rad * .12f, p);
            p.setColor(0xFFF44336);
            path.reset();
            path.moveTo(x + rad * .06f, y - rad * .98f);
            path.lineTo(x + rad * .88f, y - rad * .56f);
            path.lineTo(x + rad * .06f, y - rad * .14f);
            path.close();
            c.drawPath(path, p);
            p.setColor(0x40FFFFFF);
            path.reset();
            path.moveTo(x + rad * .12f, y - rad * .88f);
            path.lineTo(x + rad * .62f, y - rad * .60f);
            path.lineTo(x + rad * .12f, y - rad * .40f);
            path.close();
            c.drawPath(path, p);
        }

        private void drawNumber(Canvas c, float x, float y, int n, boolean night) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);
            p.setColor(numColor(n, night));
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(cell * .58f);
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(String.valueOf(n), x, y - (fm.ascent + fm.descent) / 2f, p);
            p.setTypeface(Typeface.DEFAULT);
            p.setTextAlign(Paint.Align.LEFT);
        }

        private int numColor(int n, boolean night) {
            if (night) {
                switch (n) {
                    case 1: return 0xFF6FB6FF;
                    case 2: return 0xFF7FD691;
                    case 3: return 0xFFFF8A80;
                    case 4: return 0xFFD0A2F5;
                    case 5: return 0xFFFFB74D;
                    case 6: return 0xFF4DD0E1;
                    default: return 0xFFB0BEC5;
                }
            }
            switch (n) {
                case 1: return 0xFF1565C0;
                case 2: return 0xFF2E7D32;
                case 3: return 0xFFC62828;
                case 4: return 0xFF6A1B9A;
                case 5: return 0xFFE65100;
                case 6: return 0xFF00838F;
                default: return 0xFF455A64;
            }
        }

        private int[] locate(float x, float y) {
            if (cell <= 0) return null;
            int c = (int) Math.floor((x - ox) / cell), rr = (int) Math.floor((y - oy) / cell);
            if (rr < 0 || rr >= game.rows || c < 0 || c >= game.cols) return null;
            return new int[]{rr, c};
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    longFired = false;
                    int[] at = locate(e.getX(), e.getY());
                    pressR = at == null ? -1 : at[0];
                    pressC = at == null ? -1 : at[1];
                    downX = e.getX();
                    downY = e.getY();
                    h.removeCallbacks(longRun);
                    if (pressR >= 0 && !game.over) h.postDelayed(longRun, 380);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (pressR < 0 || longFired) return true;
                    if (Math.hypot(e.getX() - downX, e.getY() - downY) > cell * .62f) {
                        h.removeCallbacks(longRun);
                        int[] at = locate(e.getX(), e.getY());
                        pressR = at == null ? -1 : at[0];
                        pressC = at == null ? -1 : at[1];
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    h.removeCallbacks(longRun);
                    int rr = pressR, cc = pressC;
                    pressR = -1;
                    pressC = -1;
                    if (rr < 0 || longFired || game.over) {
                        invalidate();
                        return true;
                    }
                    int[] at = locate(e.getX(), e.getY());
                    if (at == null || at[0] != rr || at[1] != cc) {
                        invalidate();
                        return true;
                    }
                    if (flagMode) game.toggleFlag(rr, cc);
                    else game.reveal(rr, cc);
                    if (!game.over) haptic(this);
                    refresh();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    h.removeCallbacks(longRun);
                    pressR = -1;
                    pressC = -1;
                    invalidate();
                    return true;
                }
                default:
                    return true;
            }
        }
    }
}