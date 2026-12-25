package com.lean.board;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ScrollView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lean.board.board.SquareFactory;
import com.lean.board.mini.MiniStore;

import java.util.List;

/** 棋类对局历史列表：每条可进入演示回放。 */
public class HistoryActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout outer = page();
        setContentView(outer);
        ScrollView sc = scrollPage();
        outer.addView(sc, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int sidePad = dp(16);
        root.setPadding(sidePad, 0, sidePad, dp(18));
        sc.addView(root, new ScrollView.LayoutParams(-1, -2));

        root.addView(title(getString(R.string.history_games_title)));
        List<HistoryStore.Entry> list = HistoryStore.list(this);
        if (list.isEmpty()) {
            root.addView(subtitle(getString(R.string.history_no_records)));
        } else {
            for (int i = 0; i < list.size(); i++) {
                root.addView(card(list.get(i), i), cardLp());
            }
        }

        Button back = btn(getString(R.string.back));
        back.setOnClickListener(v -> finish());
        root.addView(back, btnLp());
    }

    private LinearLayout card(HistoryStore.Entry e, int index) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.glass(this, 20));
        row.setElevation(dp(2));
        int pad = dp(14);
        row.setPadding(pad, pad, pad, pad);

        TextView badge = new TextView(this);
        badge.setText(kindName(e.kind).substring(0, 1));
        badge.setTextSize(18);
        badge.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        badge.setGravity(android.view.Gravity.CENTER);
        badge.setTextColor(Ui.accent(this));
        badge.setBackground(Ui.chip(this, true));
        row.addView(badge, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), 0, dp(10), 0);
        TextView a = new TextView(this);
        a.setText(getString(R.string.history_entry_fmt, kindName(e.kind),
                modeName(e.mode), resultText(e)));
        a.setTextSize(16);
        a.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        a.setTextColor(Ui.text(this));
        col.addView(a);
        TextView sub = new TextView(this);
        sub.setText(getString(R.string.history_entry_time, MiniStore.date(e.at),
                MiniStore.clock(e.sec)) + " · " + getString(R.string.history_moves_fmt, e.moves.size()));
        sub.setTextSize(12);
        sub.setTextColor(Ui.sub(this));
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(sub);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        Button replay = btn(getString(R.string.replay_title));
        replay.setTextSize(13);
        replay.setOnClickListener(v -> {
            Intent it = new Intent(this, ReplayActivity.class);
            it.putExtra("index", index);
            startActivity(it);
        });
        row.addView(replay);
        return row;
    }

    private String kindName(String k) {
        switch (k == null ? "" : k) {
            case "gomoku": return getString(R.string.menu_gomoku);
            case "xiangqi": return getString(R.string.menu_xiangqi);
            default: return SquareFactory.title(this, k);
        }
    }

    private String modeName(int m) {
        return m == 1 ? getString(R.string.mode_pvp) : m == 2 ? getString(R.string.mode_lan) : getString(R.string.mode_ai);
    }

    private String resultText(HistoryStore.Entry e) {
        if (e.winner == 0 || e.winner == -1) return getString(R.string.history_result_draw);
        if (e.mode == 0 || e.mode == 2) return e.winner == e.side ? getString(R.string.history_result_win)
                : getString(R.string.history_result_lose);
        return e.winner == 1 ? getString(R.string.history_result_win) : getString(R.string.history_result_lose);
    }
}
