package com.lean.board;

import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lean.board.board.SquareBoardView;
import com.lean.board.board.SquareFactory;
import com.lean.board.board.SquareGame;
import com.lean.board.gomoku.GomokuBoardView;
import com.lean.board.gomoku.GomokuGame;
import com.lean.board.xiangqi.XiangqiBoardView;
import com.lean.board.xiangqi.XiangqiGame;

/** 棋类对局演示回放：复用对局时的真实棋盘皮肤，可上一步/下一步、自动播放并调整速度倍数。 */
public class ReplayActivity extends BaseActivity {

    private HistoryStore.Entry entry;
    private GomokuGame gg;
    private XiangqiGame xg;
    private SquareGame g;
    private GomokuBoardView gomokuView;
    private XiangqiBoardView xqView;
    private SquareBoardView sqView;
    private View board;

    private int step = 0;
    private boolean playing = false;
    private double speed = 1.0;
    private final Handler handler = new Handler();
    private TextView status;
    private Button playBtn;
    private LinearLayout speedRow;

    private final Runnable auto = new Runnable() {
        @Override
        public void run() {
            if (!playing) return;
            if (step >= entry.moves.size()) {
                setPlaying(false);
                return;
            }
            step++;
            render();
            handler.postDelayed(this, Math.round(900 / speed));
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int index = getIntent().getIntExtra("index", -1);
        entry = HistoryStore.get(this, index);

        LinearLayout root = page();
        setContentView(root);

        if (entry == null || entry.moves.isEmpty()) {
            root.addView(title(getString(R.string.replay_title)));
            root.addView(subtitle(getString(R.string.replay_no_moves)));
            Button back = btn(getString(R.string.back));
            back.setOnClickListener(v -> finish());
            root.addView(back, btnLp());
            return;
        }

        root.addView(title(kindName()));
        status = new TextView(this);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(Ui.sub(this));
        status.setPadding(0, dp(4), 0, dp(8));
        root.addView(status);

        // 与对局页同一套棋盘视图
        FrameLayout box = new FrameLayout(this);
        if ("gomoku".equals(entry.kind)) {
            GomokuBoardView v = new GomokuBoardView(this);
            v.setLocked(true);
            v.setPrefs(false, true, Settings.anim(this));
            // 与 PlayActivity 一致：五子棋棋盘稍下移
            box.setPadding(0, dp(22), 0, dp(2));
            box.addView(v, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            gomokuView = v;
            board = v;
        } else if ("xiangqi".equals(entry.kind)) {
            XiangqiBoardView v = new XiangqiBoardView(this);
            v.setLocked(true);
            v.setPrefs(false, true, Settings.anim(this));
            v.setFlipped(entry.mode != 1 && entry.side == XiangqiGame.BLACK);
            box.addView(v, new FrameLayout.LayoutParams(-1, -1));
            xqView = v;
            board = v;
        } else {
            SquareBoardView v = new SquareBoardView(this);
            v.setAnimEnabled(Settings.anim(this));
            box.addView(v, new FrameLayout.LayoutParams(-1, -1));
            sqView = v;
            board = v;
        }
        root.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 播放控制
        LinearLayout bar = glassPanel(22);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int bp = dp(7);
        bar.setPadding(bp, bp, bp, bp);
        bar.addView(ctl(getString(R.string.replay_first), v -> jump(0)), wLp());
        bar.addView(ctl(getString(R.string.replay_prev), v -> stepTo(step - 1)), wLp());
        playBtn = ctl(getString(R.string.replay_play), v -> togglePlay());
        bar.addView(playBtn, wLp());
        bar.addView(ctl(getString(R.string.replay_next), v -> stepTo(step + 1)), wLp());
        bar.addView(ctl(getString(R.string.replay_last), v -> jump(entry.moves.size())), wLp());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(dp(12), dp(6), dp(12), dp(6));
        root.addView(bar, blp);

        // 速度倍数
        speedRow = new LinearLayout(this);
        speedRow.setOrientation(LinearLayout.HORIZONTAL);
        speedRow.setGravity(Gravity.CENTER);
        double[] speeds = {0.5, 1, 2, 4};
        for (double sp : speeds) {
            Button chip = btn(sp + "×");
            chip.setTextSize(12);
            chip.setOnClickListener(v -> {
                speed = sp;
                refreshSpeed();
            });
            speedRow.addView(chip, wLp());
        }
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(dp(12), 0, dp(12), dp(16));
        root.addView(speedRow, slp);

        rebuild();
        step = 0;
        render();
        refreshSpeed();
    }

    private LinearLayout.LayoutParams wLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private Button ctl(String text, View.OnClickListener l) {
        Button b = btn(text);
        b.setTextSize(13);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(dp(4), dp(10), dp(4), dp(10));
        b.setOnClickListener(l);
        return b;
    }

    private void togglePlay() {
        if (playing) {
            setPlaying(false);
        } else {
            if (step >= entry.moves.size()) step = 0;
            setPlaying(true);
            render();
            handler.postDelayed(auto, Math.round(900 / speed));
        }
    }

    private void setPlaying(boolean p) {
        playing = p;
        if (!p) handler.removeCallbacks(auto);
        playBtn.setText(getString(p ? R.string.replay_pause : R.string.replay_play));
    }

    private void stepTo(int n) {
        setPlaying(false);
        jump(n);
    }

    private void jump(int n) {
        step = Math.max(0, Math.min(entry.moves.size(), n));
        render();
    }

    private void refreshSpeed() {
        for (int i = 0; i < speedRow.getChildCount(); i++) {
            Button b = (Button) speedRow.getChildAt(i);
            double sp = new double[]{0.5, 1, 2, 4}[i];
            Ui.styleButton(b, Math.abs(sp - speed) < 1e-6);
            b.setText(sp + "×");
        }
    }

    private void rebuild() {
        switch (entry.kind) {
            case "gomoku":
                gg = new GomokuGame();
                break;
            case "xiangqi":
                xg = new XiangqiGame();
                break;
            default:
                g = SquareFactory.create(entry.kind, entry.size, entry.rule);
                break;
        }
    }

    private void render() {
        rebuild();
        int lastCap = 0;
        int[] lastPlayed = null;
        for (int i = 0; i < step && i < entry.moves.size(); i++) {
            int[] m = entry.moves.get(i);
            if (i == step - 1) {
                lastPlayed = m;
                if ("xiangqi".equals(entry.kind)) {
                    lastCap = xg.board[m[2] * 9 + m[3]];
                } else if (!"gomoku".equals(entry.kind)) {
                    lastCap = g.at(m[2], m[3]);
                }
            }
            if ("gomoku".equals(entry.kind)) gg.play(m[0], m[1]);
            else if ("xiangqi".equals(entry.kind)) xg.play(m[0], m[1], m[2], m[3]);
            else g.play(m[0], m[1], m[2], m[3]);
        }
        if (status != null) {
            status.setText(getString(R.string.replay_step_fmt, step, entry.moves.size())
                    + " · " + resultText());
        }
        if (gomokuView != null) {
            gomokuView.setGame(gg);
            gomokuView.refresh();
            if (lastPlayed != null) gomokuView.animateMove(0, 0, lastPlayed[0], lastPlayed[1], 0);
        } else if (xqView != null) {
            xqView.setGame(xg);
            xqView.refresh();
            if (lastPlayed != null) xqView.animateMove(lastPlayed[0], lastPlayed[1], lastPlayed[2], lastPlayed[3], lastCap);
        } else if (sqView != null) {
            int[] last = step > 0 && step <= entry.moves.size() ? entry.moves.get(step - 1) : null;
            sqView.setBoard(entry.kind, g, entry.mode != 1 && entry.side == 2, last);
            if (last != null) sqView.animateMove(last, lastCap);
        }
    }

    private String resultText() {
        if (entry.winner == 0 || entry.winner == -1) return getString(R.string.history_result_draw);
        if (entry.mode == 0) return entry.winner == entry.side
                ? getString(R.string.history_result_win) : getString(R.string.history_result_lose);
        return entry.winner == 1 ? getString(R.string.history_result_win)
                : getString(R.string.history_result_lose);
    }

    private String kindName() {
        switch (entry.kind) {
            case "gomoku": return getString(R.string.menu_gomoku);
            case "xiangqi": return getString(R.string.menu_xiangqi);
            default: return SquareFactory.title(this, entry.kind);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}