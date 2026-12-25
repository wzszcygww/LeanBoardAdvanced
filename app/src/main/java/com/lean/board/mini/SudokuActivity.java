package com.lean.board.mini;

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
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lean.board.BaseActivity;
import com.lean.board.GlassDialog;
import com.lean.board.R;
import com.lean.board.Ui;

import java.util.Random;

/** 数独：玻璃卡片 + 自绘九宫格 + 数字键盘 + 笔记/提示/撤销，自动存盘。 */
public class SudokuActivity extends BaseActivity {

    private static final String PREF = "mini_sudoku";

    private Sudoku s = new Sudoku();
    private Board board;
    private TextView tvFilled, tvTime, tvDiff;
    private Button bNote;

    private boolean noteMode = false;
    private long elapsedMs = 0, startAt = 0;
    private boolean timerRunning = false, recorded = false;
    private final Handler ticker = new Handler();
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!timerRunning) return;
            tvTime.setText(MiniStore.clock((int) (elapsedNow() / 1000)));
            ticker.postDelayed(this, 500);
        }
    };
    private final java.util.ArrayDeque<int[]> undo = new java.util.ArrayDeque<>();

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
        t.setText(getString(R.string.g_sudoku));
        t.setTextSize(20);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setTextColor(Ui.text(this));
        t.setGravity(Gravity.CENTER);
        head.addView(t);
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(6), 0, 0);
        tvFilled = statCol(stats, "");
        tvTime = statCol(stats, getString(R.string.time_label));
        tvDiff = statCol(stats, getString(R.string.difficulty));
        head.addView(stats);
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

        root.addView(buildKeys());
        root.addView(buildTools());

        LinearLayout bar = glassBar();
        bar.addView(barBtn(getString(R.string.new_game), v -> confirmNew()), wLp());
        bar.addView(barBtn(getString(R.string.history_label), v -> showHistory()), wLp());
        bar.addView(barBtn(getString(R.string.difficulty), v -> pickDifficulty()), wLp());
        bar.addView(barBtn(getString(R.string.back), v -> finish()), wLp());
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
        blp2.setMargins(dp(12), dp(2), dp(12), dp(18));
        root.addView(bar, blp2);
        fitBoardBox(root, boardBox);

        if (!restore()) fresh(1);
        startTimer(true);
        refreshStats();
    }

    // ---------------- 对局 ----------------

    private void fresh(int diff) {
        s = Sudoku.create(diff, new Random());
        recorded = false;
        undo.clear();
        board.sel = -1;
        board.invalidate();
        elapsedMs = 0;
        startTimer(true);
        refreshStats();
        save();
    }

    private void confirmNew() {
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.quit_warn_title))
                .setMessage(getString(R.string.quit_warn_msg))
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.quit_discard), true, () -> fresh(s.difficulty))
                .show();
    }

    private void pickDifficulty() {
        final String[] opts = {getString(R.string.g_easy), getString(R.string.g_normal), getString(R.string.g_hard)};
        Ui.popup(this, tvDiff, opts, s.difficulty, idx -> {
            if (idx != s.difficulty) fresh(idx);
        });
    }

    // ---------------- 操作 ----------------

    private void place(int v) {
        int idx = board.sel;
        if (idx < 0 || s.given[idx]) return;
        undo.push(new int[]{idx, s.cells[idx], s.notes[idx]});
        if (undo.size() > 80) undo.removeLast();
        if (v == 0) {
            s.cells[idx] = 0;
            s.notes[idx] = 0;
        } else if (noteMode) {
            if (s.cells[idx] != 0) return;
            s.notes[idx] ^= 1 << (v - 1);
        } else {
            s.cells[idx] = s.cells[idx] == v ? 0 : v;
            s.notes[idx] = 0;
        }
        board.invalidate();
        refreshStats();
        save();
        if (s.solved()) onSolved();
    }

    private void doUndo() {
        int[] u = undo.poll();
        if (u == null) return;
        s.cells[u[0]] = u[1];
        s.notes[u[0]] = u[2];
        board.sel = u[0];
        board.invalidate();
        refreshStats();
        save();
    }

    private void doHint() {
        int idx = s.revealHint();
        if (idx >= 0) {
            board.sel = idx;
            board.invalidate();
            refreshStats();
            save();
            if (s.solved()) onSolved();
        }
    }

    private void onSolved() {
        if (recorded) return;
        recorded = true;
        pauseTimer();
        clearDraft();
        MiniStore.addSudoku(this, s.difficulty, (int) (elapsedNow() / 1000));
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.g_sudoku_win, MiniStore.clock((int) (elapsedNow() / 1000))))
                .setMessage(getString(R.string.difficulty) + ": " + diffName(s.difficulty))
                .addButton(getString(R.string.back), false, this::finish)
                .addButton(getString(R.string.new_game), true, () -> fresh(s.difficulty))
                .solidPanel()
                        .blockOutside()
                .show();
    }

    private String diffName(int d) {
        return getString(d <= 0 ? R.string.g_easy : d == 1 ? R.string.g_normal : R.string.g_hard);
    }

    private void showHistory() {
        MiniHistory.show(this, getString(R.string.history_sudoku_title),
                MiniStore.listSudoku(this), r -> getString(R.string.rec_sudoku_fmt,
                        diffName(r.score), MiniStore.clock(r.sec)));
    }

    // ---------------- UI 组装 ----------------

    private LinearLayout buildKeys() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int rowI = 0; rowI < 2; rowI++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(2), 0, 0);
            int from = rowI == 0 ? 1 : 6;
            int to = rowI == 0 ? 5 : 9;
            for (int v = from; v <= to; v++) {
                final int val = v;
                Button b = new Button(this);
                b.setText(String.valueOf(v));
                b.setTextSize(18);
                b.setAllCaps(false);
                Ui.styleButton(b, false);
                b.setPadding(0, 0, 0, 0);
                b.setOnClickListener(x -> place(val));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
                lp.setMargins(dp(2), 0, dp(2), 0);
                row.addView(b, lp);
            }
            if (rowI == 1) {
                Button e = new Button(this);
                e.setText(getString(R.string.g_erase));
                e.setTextSize(13);
                e.setAllCaps(false);
                Ui.styleButton(e, false);
                e.setOnClickListener(x -> place(0));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
                lp.setMargins(dp(2), 0, dp(2), 0);
                row.addView(e, lp);
            }
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(10), 0, dp(10), 0);
        box.setLayoutParams(lp);
        return box;
    }

    private LinearLayout buildTools() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        bNote = new Button(this);
        bNote.setText(getString(R.string.g_notes));
        bNote.setTextSize(13);
        bNote.setAllCaps(false);
        Ui.styleButton(bNote, false);
        bNote.setOnClickListener(v -> {
            noteMode = !noteMode;
            bNote.setText(getString(R.string.g_notes) + (noteMode ? " · ON" : ""));
            Ui.styleButton(bNote, noteMode);
        });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lp1.setMargins(dp(2), dp(4), dp(2), 0);
        row.addView(bNote, lp1);

        Button hint = new Button(this);
        hint.setText(getString(R.string.g_hint));
        hint.setTextSize(13);
        hint.setAllCaps(false);
        Ui.styleButton(hint, false);
        hint.setOnClickListener(v -> doHint());
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lp2.setMargins(dp(2), dp(4), dp(2), 0);
        row.addView(hint, lp2);

        Button undoB = new Button(this);
        undoB.setText(getString(R.string.g_undo));
        undoB.setTextSize(13);
        undoB.setAllCaps(false);
        Ui.styleButton(undoB, false);
        undoB.setOnClickListener(v -> doUndo());
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lp3.setMargins(dp(2), dp(4), dp(2), 0);
        row.addView(undoB, lp3);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(10), dp(2), dp(10), 0);
        row.setLayoutParams(lp);
        return row;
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

    private void refreshStats() {
        if (tvFilled != null) tvFilled.setText(s.filledCount() + "/81");
        if (tvDiff != null) tvDiff.setText(diffName(s.difficulty));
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

    private void resumeTimer() {
        if (!timerRunning) startTimer(false);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREF, MODE_PRIVATE);
    }

    private void save() {
        StringBuilder cells = new StringBuilder(81), given = new StringBuilder(81), sol = new StringBuilder(81);
        for (int i = 0; i < 81; i++) {
            cells.append((char) ('0' + s.cells[i]));
            given.append(s.given[i] ? '1' : '0');
            sol.append((char) ('0' + s.solution[i]));
        }
        prefs().edit()
                .putString("cells", cells.toString())
                .putString("given", given.toString())
                .putString("noteBits", noteBits())
                .putString("sol", sol.toString())
                .putInt("diff", s.difficulty)
                .putInt("sec", (int) (elapsedNow() / 1000))
                .apply();
    }

    private String noteBits() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 81; i++) {
            if (i > 0) sb.append(',');
            sb.append(s.notes[i]);
        }
        return sb.toString();
    }

    private boolean restore() {
        SharedPreferences p = prefs();
        String cells = p.getString("cells", null);
        String sol = p.getString("sol", null);
        String gv = p.getString("given", null);
        String nb = p.getString("noteBits", null);
        if (cells == null || cells.length() != 81 || sol == null || sol.length() != 81) return false;
        s = new Sudoku();
        s.difficulty = p.getInt("diff", 1);
        for (int i = 0; i < 81; i++) {
            s.cells[i] = cells.charAt(i) - '0';
            s.solution[i] = sol.charAt(i) - '0';
            s.given[i] = gv != null && gv.length() == 81 ? gv.charAt(i) == '1'
                    : s.cells[i] != 0 && s.cells[i] == s.solution[i];
        }
        if (nb != null) {
            String[] parts = nb.split(",");
            for (int i = 0; i < 81 && i < parts.length; i++) {
                try {
                    s.notes[i] = Integer.parseInt(parts[i].trim());
                } catch (Exception ignore) {
                }
            }
        }
        elapsedMs = p.getInt("sec", 0) * 1000L;
        board.invalidate();
        return true;
    }

    private void clearDraft() {
        prefs().edit().clear().apply();
    }

    @Override
    protected void onPause() {
        super.onPause();
        pauseTimer();
        if (!s.solved()) save();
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

    // ---------------- 棋盘 ----------------

    private class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        int sel = -1;

        Board() {
            super(SudokuActivity.this);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            // 直接用父容器给出的尺寸：棋盘在 onDraw 里按 min(w/列, h/行) 自适应并居中，
            // 绝不能在这里返回比父容器更大的尺寸，否则会被父布局裁掉。
            setMeasuredDimension(MeasureSpec.getSize(wSpec), MeasureSpec.getSize(hSpec));
        }

        private float cell() {
            int size = Math.min(getWidth(), getHeight());
            return size / 9f;
        }

        private float left() {
            int size = Math.min(getWidth(), getHeight());
            return (getWidth() - size) / 2f;
        }

        private float top() {
            int size = Math.min(getWidth(), getHeight());
            return (getHeight() - size) / 2f;
        }

        @Override
        protected void onDraw(Canvas c) {
            int size = Math.min(getWidth(), getHeight());
            float cs = cell(), L = left(), T = top();
            boolean night = night();

            p.setStyle(Paint.Style.FILL);
            p.setColor(night ? 0xFF1C1F23 : 0xFFFFFFFF);
            r.set(L, T, L + size, T + size);
            c.drawRoundRect(r, dp(10), dp(10), p);

            int selR = sel >= 0 ? sel / 9 : -1, selC = sel >= 0 ? sel % 9 : -1;
            int selV = sel >= 0 ? s.cells[sel] : 0;
            for (int i = 0; i < 81; i++) {
                int rr = i / 9, cc = i % 9;
                float x = L + cc * cs, y = T + rr * cs;
                int color = 0;
                if (i == sel) {
                    color = 0x332F80ED;
                } else if (sel >= 0 && (rr == selR || cc == selC
                        || (rr / 3 == selR / 3 && cc / 3 == selC / 3))) {
                    color = 0x142F80ED;
                }
                if (selV != 0 && s.cells[i] == selV) color = 0x2E43A047;
                if (color != 0) {
                    p.setColor(color);
                    c.drawRect(x, y, x + cs, y + cs, p);
                }
            }

            // 数字
            for (int i = 0; i < 81; i++) {
                int v = s.cells[i];
                int rr = i / 9, cc = i % 9;
                float cx = L + cc * cs + cs / 2f, cy = T + rr * cs + cs / 2f;
                if (v != 0) {
                    boolean bad = s.isConflict(i);
                    p.setTypeface(Typeface.create(Typeface.DEFAULT, s.given[i] ? Typeface.BOLD : Typeface.NORMAL));
                    p.setTextSize(cs * 0.56f);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setColor(bad ? 0xFFD32F2F : s.given[i]
                            ? (night ? 0xFFECECEC : 0xFF1F2328) : 0xFF1A73E8);
                    c.drawText(String.valueOf(v), cx, cy + cs * 0.20f, p);
                } else if (s.notes[i] != 0) {
                    p.setTypeface(Typeface.DEFAULT);
                    p.setTextSize(cs * 0.22f);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setColor(night ? 0xFF9AA0A6 : 0xFF7B8794);
                    for (int k = 0; k < 9; k++) {
                        if ((s.notes[i] & (1 << k)) == 0) continue;
                        float nx = L + cc * cs + cs * (0.19f + (k % 3) * 0.31f);
                        float ny = T + rr * cs + cs * (0.30f + (k / 3) * 0.31f);
                        c.drawText(String.valueOf(k + 1), nx, ny, p);
                    }
                }
            }

            // 网格
            p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i <= 9; i++) {
                boolean thick = i % 3 == 0;
                p.setStrokeWidth(dp(thick ? 2 : 1));
                p.setColor(thick ? (night ? 0xFF6B7280 : 0xFF39404A)
                        : (night ? 0x55FFFFFF : 0x33607D8B));
                float x = L + i * cs;
                c.drawLine(x, T, x, T + size, p);
                float y = T + i * cs;
                c.drawLine(L, y, L + size, y, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            p.setColor(night ? 0x33FFFFFF : 0x22000000);
            c.drawRoundRect(r, dp(10), dp(10), p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
            float cs = cell(), L = left(), T = top();
            int cc = (int) ((e.getX() - L) / cs);
            int rr = (int) ((e.getY() - T) / cs);
            if (cc < 0 || cc > 8 || rr < 0 || rr > 8) return true;
            sel = rr * 9 + cc;
            invalidate();
            haptic(SudokuActivity.this.board);
            return true;
        }
    }
}
