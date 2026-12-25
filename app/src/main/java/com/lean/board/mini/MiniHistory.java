package com.lean.board.mini;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lean.board.GlassDialog;
import com.lean.board.R;
import com.lean.board.Ui;

import java.util.List;
import java.util.Locale;

/** 小游戏历史成绩弹窗，沿用 2048 / 扫雷历史弹窗的排版与玻璃样式。 */
public final class MiniHistory {

    public interface Fmt {
        String line(MiniStore.Rec r);
    }

    private MiniHistory() {
    }

    public static void show(Activity a, String title, List<MiniStore.Rec> list, Fmt fmt) {
        GlassDialog d = new GlassDialog(a).setDialogTitle(title);
        if (list.isEmpty()) {
            d.setMessage(a.getString(R.string.no_records));
        } else {
            int dp26 = Ui.dp(a, 26), dp7 = Ui.dp(a, 7);
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            int rank = 1;
            for (MiniStore.Rec r : list) {
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp7, 0, dp7);
                TextView no = new TextView(a);
                no.setText(String.format(Locale.US, "%d", rank));
                no.setTextSize(15);
                no.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                no.setTextColor(rank <= 3 ? Ui.accent(a) : Ui.sub(a));
                no.setGravity(Gravity.CENTER);
                row.addView(no, new LinearLayout.LayoutParams(dp26, -2));
                LinearLayout mid = new LinearLayout(a);
                mid.setOrientation(LinearLayout.VERTICAL);
                TextView main = new TextView(a);
                main.setText(fmt.line(r));
                main.setTextSize(14);
                main.setTextColor(Ui.text(a));
                mid.addView(main);
                String when = MiniStore.date(r.at);
                if (!when.isEmpty()) {
                    TextView sub = new TextView(a);
                    sub.setText(when);
                    sub.setTextSize(11);
                    sub.setTextColor(Ui.sub(a));
                    mid.addView(sub);
                }
                row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
                col.addView(row);
                rank++;
            }
            d.setBody(col);
        }
        d.addButton(a.getString(R.string.ok_btn), true, null);
        d.solidPanel().show();
    }
}
