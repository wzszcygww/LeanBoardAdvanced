package com.lean.board.ddz;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lean.board.GlassDialog;
import com.lean.board.R;
import com.lean.board.Ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 斗地主横屏牌桌：叫抢地主、出牌、托管、头像互动与聊天气泡。 */
public class DdzTableActivity extends Activity implements DdzNet.L {

    private static final String[] EMO_ICON = {"🍵", "🥚", "🍅", "🌸"};
    private static final int[] EMO_LABEL = {R.string.ddz_emo_tea, R.string.ddz_emo_egg,
            R.string.ddz_emo_tomato, R.string.ddz_emo_flower};

    private DdzNet net;
    private int mySeat;
    private final String[] names = {"", "", ""};
    private final boolean[] ready = new boolean[3];
    private List<Integer> hand = new ArrayList<>();
    private boolean[] sel = new boolean[0];
    private final int[] counts = new int[3];
    private int landlord = -1, turn = -1, bidTurn = -1, candSeat = -1, grabs = 0;
    private int[] last;
    private int lastSeat = -1;
    private final int[][] shown = new int[3][];
    private int[] bottomCards;
    private String phase = "wait"; // wait/bid/play/end
    private int mult = 1;

    private TableView tv;
    private TextView status;
    private Button bReady, bCall, bPassBid, bPlay, bPass, bHint;
    private LinearLayout emoPanel;
    private int emoTarget = -1;

    private LinearLayout chatPanel, logsList;
    private ScrollView logsScroll;
    private EditText chatInput;
    private final List<String> logs = new ArrayList<>();

    private boolean myAuto;
    private final String[] bubble = new String[3];
    private final long[] bubbleUntil = new long[3];

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Ui.applyTheme(this);
        try {
            getWindow().setStatusBarColor(Color.parseColor("#12371A"));
            getWindow().setNavigationBarColor(Color.parseColor("#0E2E15"));
        } catch (Throwable ignored) {
        }
        net = DdzNet.cur;
        if (net == null) {
            finish();
            return;
        }
        mySeat = net.mySeat;
        FrameLayout root = new FrameLayout(this);
        rootView = root;
        root.setBackgroundColor(Color.parseColor("#12371A"));
        tv = new TableView(this);
        root.addView(tv, new FrameLayout.LayoutParams(-1, -1));

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(14);
        status.setShadowLayer(Ui.dp(this, 3), 0, 0, 0xAA000000);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        slp.topMargin = dp(6);
        root.addView(status, slp);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        blp.bottomMargin = dp(104);
        root.addView(bar, blp);
        bReady = mk(bar, getString(R.string.ddz_ready));
        bCall = mk(bar, getString(R.string.ddz_call));
        bPassBid = mk(bar, getString(R.string.ddz_no_call));
        bPlay = mk(bar, getString(R.string.ddz_play));
        bPass = mk(bar, getString(R.string.ddz_pass));
        bHint = mk(bar, getString(R.string.ddz_hint));
        bReady.setOnClickListener(v -> net.ready());
        bCall.setOnClickListener(v -> net.bid(true));
        bPassBid.setOnClickListener(v -> net.bid(false));
        bPlay.setOnClickListener(v -> doPlay());
        bPass.setOnClickListener(v -> net.pass());
        bHint.setOnClickListener(v -> hint());

        root.addView(buildChatRow(), bottomRight(dp(8), dp(8)));
        chatPanel = buildChatPanel();
        root.addView(chatPanel, bottomRight(dp(8), dp(46)));
        emoPanel = buildEmoPanel();
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(-2, -2);
        emoPanel.setLayoutParams(elp);
        emoPanel.setVisibility(View.GONE);
        root.addView(emoPanel);

        setContentView(root);
        refreshBar();
        // 监听要在控件建好后再挂：setListener 会立刻回放一次 players
        net.setListener(this);

        bCall.post(() -> {
            status.setShadowLayer(Ui.dp(this, 4), 0, dp(1), 0xCC000000);
        });
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    private FrameLayout.LayoutParams bottomRight(int right, int bottom) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);
        p.rightMargin = right;
        p.bottomMargin = bottom;
        return p;
    }

    private Button mk(LinearLayout bar, String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(13);
        b.setAllCaps(false);
        Ui.styleButton(b, false);
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        b.setLayoutParams(lp);
        bar.addView(b);
        return b;
    }

    // ================= 聊天 =================
    private LinearLayout buildChatRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.glass(this, 18));
        row.setPadding(dp(10), dp(2), dp(3), dp(2));
        chatInput = new EditText(this);
        chatInput.setHint(R.string.ddz_chat_hint);
        chatInput.setTextSize(12);
        chatInput.setTextColor(Color.WHITE);
        chatInput.setHintTextColor(0xE6FFFFFF);
        chatInput.setBackground(null);
        chatInput.setSingleLine(true);
        chatInput.setInputType(InputType.TYPE_CLASS_TEXT);
        chatInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        chatInput.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendChat();
                return true;
            }
            return false;
        });
        row.addView(chatInput, new LinearLayout.LayoutParams(dp(96), dp(34)));
        row.addView(tiny(getString(R.string.ddz_chat_log), v -> toggleLogs()));
        row.addView(tiny(getString(R.string.ddz_send), v -> sendChat()));
        FrameLayout.LayoutParams lp = bottomRight(dp(8), dp(8));
        lp.width = dp(196);
        lp.height = dp(40);
        row.setLayoutParams(lp);
        return row;
    }

    private TextView tiny(String s, View.OnClickListener cb) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(6), 0, dp(6), 0);
        t.setOnClickListener(cb);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout buildChatPanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.glass(this, 18));
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(getString(R.string.ddz_chat_log));
        t.setTextSize(12);
        t.setTextColor(Color.WHITE);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(tiny("✕", v -> toggleLogs()));
        box.addView(head, new LinearLayout.LayoutParams(-1, -2));
        logsScroll = new ScrollView(this);
        logsList = new LinearLayout(this);
        logsList.setOrientation(LinearLayout.VERTICAL);
        logsScroll.addView(logsList, new LinearLayout.LayoutParams(-1, -2));
        box.addView(logsScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        FrameLayout.LayoutParams lp = bottomRight(dp(8), dp(54));
        lp.width = dp(250);
        lp.height = dp(176);
        box.setLayoutParams(lp);
        box.setVisibility(View.GONE);
        return box;
    }

    private void toggleLogs() {
        boolean show = chatPanel.getVisibility() != View.VISIBLE;
        chatPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            hideEmoPanel();
            renderLogs();
            logsScroll.post(() -> logsScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void addLog(String line) {
        logs.add(line);
        while (logs.size() > 60) logs.remove(0);
        if (chatPanel.getVisibility() == View.VISIBLE) renderLogs();
    }

    private void renderLogs() {
        logsList.removeAllViews();
        if (logs.isEmpty()) {
            TextView t = new TextView(this);
            t.setText(getString(R.string.ddz_chat_empty));
            t.setTextSize(11);
            t.setTextColor(0x88FFFFFF);
            logsList.addView(t);
            return;
        }
        for (String s : logs) {
            TextView t = new TextView(this);
            t.setText(s);
            t.setTextSize(11);
            t.setTextColor(Color.WHITE);
            t.setPadding(0, dp(2), 0, dp(2));
            logsList.addView(t);
        }
    }

    private void sendChat() {
        String s = chatInput.getText().toString().trim();
        if (s.isEmpty()) return;
        if (s.length() > 40) s = s.substring(0, 40);
        net.chat(s);
        chatInput.setText("");
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(chatInput.getWindowToken(), 0);
    }

    // ================= 互动 =================
    private LinearLayout buildEmoPanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(Ui.glass(this, 22));
        box.setPadding(dp(6), dp(4), dp(6), dp(4));
        for (int i = 0; i < 4; i++) {
            final int kind = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(6), dp(2), dp(6), dp(2));
            TextView icon = new TextView(this);
            icon.setText(EMO_ICON[i]);
            icon.setTextSize(22);
            icon.setGravity(Gravity.CENTER);
            TextView lb = new TextView(this);
            lb.setText(getString(EMO_LABEL[i]));
            lb.setTextSize(9);
            lb.setTextColor(Color.WHITE);
            lb.setGravity(Gravity.CENTER);
            item.addView(icon);
            item.addView(lb);
            item.setOnClickListener(v -> fireEmo(kind, emoTarget));
            box.addView(item);
        }
        TextView close = tiny("✕", v -> hideEmoPanel());
        box.addView(close);
        return box;
    }

    private void showEmoPanel(int seat) {
        emoTarget = seat;
        int w = tv.getWidth() > 0 ? tv.getWidth() : getResources().getDisplayMetrics().widthPixels;
        emoPanel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int pw = Math.max(dp(230), emoPanel.getMeasuredWidth());
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) emoPanel.getLayoutParams();
        float[] c = tv.avatarCenter(seat, w, tv.getHeight());
        boolean onRight = seat != mySeat && seat == (mySeat + 1) % 3;
        int left = onRight ? (int) (c[0] - pw - dp(34)) : (int) (c[0] + dp(34));
        if (left < dp(6)) left = dp(6);
        if (left + pw > w - dp(6)) left = w - pw - dp(6);
        int top = (int) (c[1] + dp(34));
        if (top + dp(60) > tv.getHeight() - dp(90)) top = (int) (c[1] - dp(70));
        lp.leftMargin = left;
        lp.topMargin = Math.max(dp(30), top);
        emoPanel.setLayoutParams(lp);
        emoPanel.setVisibility(View.VISIBLE);
        chatPanel.setVisibility(View.GONE);
    }

    private void hideEmoPanel() {
        if (emoPanel != null) emoPanel.setVisibility(View.GONE);
    }

    private void fireEmo(int kind, int to) {
        hideEmoPanel();
        if (to < 0 || to > 2) return;
        net.emo(kind, to);
    }

    private void showQuickPanel() {
        // 点自己头像：快捷语
        String[] quick = {getString(R.string.ddz_quick_1), getString(R.string.ddz_quick_2),
                getString(R.string.ddz_quick_3)};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.glass(this, 18));
        box.setPadding(dp(8), dp(6), dp(8), dp(6));
        TextView autoRow = new TextView(this);
        autoRow.setText(getString(myAuto ? R.string.ddz_auto_off : R.string.ddz_auto));
        autoRow.setTextSize(12);
        autoRow.setTextColor(Color.parseColor("#FFD54F"));
        autoRow.setPadding(dp(6), dp(6), dp(6), dp(6));
        autoRow.setOnClickListener(v -> {
            myAuto = !myAuto;
            net.setAuto(myAuto);
            box.setVisibility(View.GONE);
            refreshBar();
        });
        box.addView(autoRow);
        for (String q : quick) {
            TextView t = new TextView(this);
            t.setText(q);
            t.setTextSize(11);
            t.setTextColor(Color.WHITE);
            t.setPadding(dp(6), dp(6), dp(6), dp(6));
            t.setOnClickListener(v -> {
                net.chat(q);
                box.setVisibility(View.GONE);
            });
            box.addView(t);
        }
        int w = tv.getWidth() > 0 ? tv.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int hh = tv.getHeight() > 0 ? tv.getHeight() : getResources().getDisplayMetrics().heightPixels;
        float[] c = tv.avatarCenter(mySeat, w, hh);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(210), -2);
        lp.leftMargin = Math.max(dp(6), (int) c[0] - dp(30));
        lp.topMargin = Math.max(dp(30), (int) c[1] - dp(146));
        box.setLayoutParams(lp);
        if (quickPanel != null) rootView.removeView(quickPanel);
        quickPanel = box;
        rootView.addView(box);
    }

    private LinearLayout quickPanel;
    private FrameLayout rootView;

    // ================= 机位 =================
    private void refreshBar() {
        boolean wait = "wait".equals(phase);
        bReady.setVisibility(wait && !ready[mySeat] ? View.VISIBLE : View.GONE);
        boolean myBid = "bid".equals(phase) && bidTurn == mySeat;
        bCall.setVisibility(myBid ? View.VISIBLE : View.GONE);
        bPassBid.setVisibility(myBid ? View.VISIBLE : View.GONE);
        if (myBid) {
            boolean grabPhase = candSeat >= 0;
            bCall.setText(getString(grabPhase ? R.string.ddz_grab : R.string.ddz_call));
            bPassBid.setText(getString(grabPhase ? R.string.ddz_no_grab : R.string.ddz_no_call));
        }
        boolean myTurn = "play".equals(phase) && turn == mySeat;
        bPlay.setVisibility(myTurn ? View.VISIBLE : View.GONE);
        bPass.setVisibility(myTurn && last != null && lastSeat != mySeat ? View.VISIBLE : View.GONE);
        bHint.setVisibility(myTurn ? View.VISIBLE : View.GONE);

        String s;
        if (wait) {
            s = getString(R.string.ddz_wait_fmt, readyCount());
        } else if ("bid".equals(phase)) {
            if (candSeat >= 0) {
                s = getString(R.string.ddz_bidding_fmt, nm(candSeat)) + "  ×" + (1 << Math.min(6, grabs));
            } else {
                s = getString(R.string.ddz_thinking_fmt, bidTurn >= 0 ? nm(bidTurn) : "");
            }
        } else if ("play".equals(phase)) {
            s = turn == mySeat ? getString(R.string.ddz_my_turn) : getString(R.string.ddz_turn_fmt, nm(turn));
        } else {
            s = getString(R.string.ddz_round_over);
        }
        if (myAuto) s = s + " · " + getString(R.string.ddz_auto_on);
        status.setText(s);
        tv.invalidate();
    }

    private int readyCount() {
        int c = 0;
        for (boolean r : ready) if (r) c++;
        return c;
    }

    private String nm(int seat) {
        if (seat < 0 || seat > 2) return "";
        String n = names[seat];
        return n == null || n.isEmpty() ? "?" : n;
    }

    private void doPlay() {
        List<Integer> cards = new ArrayList<>();
        for (int i = 0; i < hand.size(); i++) if (sel[i]) cards.add(hand.get(i));
        if (cards.isEmpty()) return;
        int[] a = new int[cards.size()];
        for (int i = 0; i < a.length; i++) a[i] = cards.get(i);
        net.play(a);
    }

    private void hint() {
        if (hand.isEmpty()) return;
        int[] hv = new int[hand.size()];
        for (int i = 0; i < hv.length; i++) hv[i] = hand.get(i);
        int[] pick = DdzHint.pick(hv, last == null || lastSeat == mySeat ? null : last);
        Arrays.fill(sel, false);
        if (pick == null || pick.length == 0) {
            bubble(mySeat, getString(R.string.ddz_no_hint));
            tv.invalidate();
            return;
        }
        List<Integer> pool = new ArrayList<>(hand);
        for (int r : pick) {
            int idx = pool.indexOf(r);
            if (idx >= 0) {
                sel[idx] = true;
                pool.set(idx, -1);
            }
        }
        tv.invalidate();
    }

    private void bubble(int seat, String text) {
        if (seat < 0 || seat > 2) return;
        bubble[seat] = text;
        bubbleUntil[seat] = System.currentTimeMillis() + 3000;
        tv.invalidate();
        tv.postInvalidateDelayed(3100);
    }

    // ============ DdzNet.L ============
    @Override
    public void players(String[] n, boolean[] r, int seat) {
        if (n != null) for (int i = 0; i < 3 && i < n.length; i++) names[i] = n[i] == null ? "" : n[i];
        if (r != null) for (int i = 0; i < 3 && i < r.length; i++) ready[i] = r[i];
        if (seat >= 0 && seat < 3) mySeat = seat;
        if ("end".equals(phase)) phase = "wait";
        refreshBar();
    }

    @Override
    public void deal(int[] h) {
        hand = new ArrayList<>();
        for (int x : h) hand.add(x);
        java.util.Collections.sort(hand, (a, b) -> b - a);
        sel = new boolean[hand.size()];
        shown[0] = shown[1] = shown[2] = null;
        bottomCards = null;
        Arrays.fill(counts, 17);
        Arrays.fill(bubble, null);
        phase = "bid";
        landlord = -1;
        candSeat = -1;
        grabs = 0;
        mult = 1;
        refreshBar();
    }

    @Override
    public void bidTurn(int seat, int cand, int g) {
        bidTurn = seat;
        candSeat = cand;
        grabs = g;
        phase = "bid";
        refreshBar();
    }

    @Override
    public void bidInfo(int seat, boolean grab) {
        if (seat < 0 || seat > 2) return;
        addLog(getString(grab ? R.string.ddz_grabbed_fmt : R.string.ddz_called_fmt, nm(seat)));
        bubble(seat, grab ? getString(R.string.ddz_grab) : getString(R.string.ddz_call));
    }

    @Override
    public void landlord(int seat, int[] bottom) {
        landlord = seat;
        bottomCards = bottom;
        if (seat == mySeat) {
            for (int x : bottom) hand.add(x);
            java.util.Collections.sort(hand, (a, b) -> b - a);
            sel = new boolean[hand.size()];
        }
        counts[seat] += 3;
        mult = 1 << Math.min(6, grabs);
        phase = "play";
        candSeat = -1;
        refreshBar();
    }

    @Override
    public void played(int seat, int[] cards, int[] c, int t, int[] lst, int ls) {
        if (c != null) for (int i = 0; i < 3 && i < c.length; i++) counts[i] = c[i];
        if (cards == null) cards = new int[0];
        turn = t;
        last = lst;
        lastSeat = ls;
        if (seat >= 0 && seat < 3) {
            shown[seat] = cards.length == 0 ? null : cards;
            if (seat == mySeat && cards.length > 0) {
                for (int x : cards) hand.remove(Integer.valueOf(x));
                sel = new boolean[hand.size()];
            }
            if (cards.length > 0) {
                DdzEngine.Combo combo = DdzEngine.parse(toList(cards));
                if (combo != null && (combo.type == DdzEngine.T_BOMB || combo.type == DdzEngine.T_ROCKET)) {
                    boolean rocket = combo.type == DdzEngine.T_ROCKET;
                    addLog(nm(seat) + (rocket ? " 火箭 🚀" : " 炸弹 💥"));
                    bubble(seat, rocket ? "火箭 🚀" : "炸弹 💥");
                    mult *= 2;
                }
            } else {
                bubble(seat, getString(R.string.ddz_pass));
            }
        }
        phase = "play";
        refreshBar();
    }

    @Override
    public void end(int[] scores, int m, boolean lw, int ll) {
        phase = "end";
        landlord = ll;
        mult = m;
        refreshBar();
        StringBuilder sb = new StringBuilder();
        sb.append(getString(lw ? R.string.ddz_landlord_win : R.string.ddz_farmer_win))
                .append("　").append(getString(R.string.ddz_mult_fmt, m)).append("\n");
        for (int i = 0; i < 3; i++) {
            sb.append(nm(i)).append("：").append(scores[i] > 0 ? "+" : "").append(scores[i]).append("\n");
        }
        GlassDialog d = new GlassDialog(this);
        d.setDialogTitle(getString(R.string.ddz_result));
        d.setMessage(sb.toString().trim());
        d.addButton(getString(R.string.ddz_again), true, () -> {
            phase = "wait";
            net.ready();
            refreshBar();
        });
        d.addCancel(getString(R.string.ddz_leave));
        d.solidPanel().blockOutside().show();
    }

    @Override
    public void emo(int from, int kind, int to) {
        if (kind < 0 || kind >= EMO_ICON.length) return;
        String icon = EMO_ICON[kind];
        addLog(nm(from) + " " + icon + " " + nm(to));
        bubble(to, icon + " " + getString(EMO_LABEL[kind]));
        tv.startFly(icon, from, to);
    }

    @Override
    public void chat(int from, String text) {
        addLog(nm(from) + "：" + text);
        bubble(from, text);
    }

    @Override
    public void err(String msg) {
        if ("bye".equals(msg)) {
            new GlassDialog(this).setDialogTitle(getString(R.string.ddz_host_left))
                    .addButton(getString(R.string.ddz_ok), true, this::finish)
                    .solidPanel().blockOutside().show();
            return;
        }
        bubble(mySeat, msg);
    }

    private List<Integer> toList(int[] a) {
        List<Integer> l = new ArrayList<>();
        for (int x : a) l.add(x);
        return l;
    }

    @Override
    public void onBackPressed() {
        new GlassDialog(this).setDialogTitle(getString(R.string.ddz_leave))
                .setMessage(getString(R.string.ddz_leave_msg))
                .addButton(getString(R.string.ddz_leave), true, this::finish)
                .addCancel(getString(R.string.cancel))
                .solidPanel().show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isFinishing() && net != null) net.leave();
    }

    // ================= 牌桌绘制 =================
    private class TableView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmp = new RectF();
        private Shader tableShader;
        private int shaderH;

        private String flyIcon;
        private float flySX, flySY, flyTX, flyTY;
        private long flyStart;

        TableView(android.content.Context c) {
            super(c);
        }

        float[] avatarCenter(int seat, int w, int h) {
            if (seat == mySeat) return new float[]{dp(40), h - dp(70)};
            int rightSeat = (mySeat + 1) % 3;
            float y = h * 0.38f;
            if (seat == rightSeat) return new float[]{w - dp(56), y};
            return new float[]{dp(56), y};
        }

        void startFly(String icon, int from, int to) {
            flyIcon = icon;
            float[] a = avatarCenter(from, getWidth(), getHeight());
            float[] b = avatarCenter(to, getWidth(), getHeight());
            flySX = a[0];
            flySY = a[1];
            flyTX = b[0];
            flyTY = b[1];
            flyStart = System.currentTimeMillis();
            postInvalidateOnAnimation();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            tableShader = new LinearGradient(0, 0, 0, h,
                    Color.parseColor("#1E6B2C"), Color.parseColor("#0C2F14"), Shader.TileMode.CLAMP);
            shaderH = h;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL);
            p.setShader(shaderH == h ? tableShader : null);
            if (p.getShader() == null) p.setColor(Color.parseColor("#174F22"));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // 桌面中心光晕
            p.setColor(0x14FFFFFF);
            c.drawOval(new RectF(w * 0.18f, h * 0.20f, w * 0.82f, h * 0.95f), p);

            drawBottomCards(c, w);
            drawMult(c, w);
            int right = (mySeat + 1) % 3, left = (mySeat + 2) % 3;
            drawAvatar(c, left, avatarCenter(left, w, h));
            drawAvatar(c, right, avatarCenter(right, w, h));
            drawAvatar(c, mySeat, avatarCenter(mySeat, w, h));
            drawBubbles(c, w, h);

            drawPlayed(c, shown[left], w * 0.30f, h * 0.52f);
            drawPlayed(c, shown[right], w * 0.70f, h * 0.52f);
            drawPlayed(c, shown[mySeat], w * 0.5f, handTop(h) - dp(92));
            drawHand(c, w, h);
            drawFly(c);
        }

        private void drawBottomCards(Canvas c, int w) {
            if (bottomCards == null || landlord < 0) return;
            float cw = dp(20), ch = dp(28), gap = dp(4);
            float total = 3 * cw + 2 * gap;
            float x = w / 2f - total / 2f;
            float y = dp(26);
            p.setTextSize(dp(9));
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xAAFFFFFF);
            c.drawText(getString(R.string.ddz_bottom_cards), w / 2f, y - dp(3), p);
            for (int i = 0; i < 3 && i < bottomCards.length; i++) {
                drawCard(c, bottomCards[i], x, y, cw, ch, false, 8);
                x += cw + gap;
            }
        }

        private void drawAvatar(Canvas c, int seat, float[] pos) {
            float x = pos[0], y = pos[1];
            float r = dp(seat == mySeat ? 24 : 26);
            p.setStyle(Paint.Style.FILL);
            int base;
            if (seat == landlord) base = Color.parseColor("#D9A441");
            else if (seat == mySeat) base = Color.parseColor("#2E9E4F");
            else if (seat == (mySeat + 1) % 3) base = Color.parseColor("#3E7C6A");
            else base = Color.parseColor("#456D9C");
            p.setColor(base);
            c.drawCircle(x, y, r, p);
            p.setColor(0x22FFFFFF);
            c.drawCircle(x, y - r * 0.3f, r * 0.88f, p);
            // 首字
            p.setColor(Color.WHITE);
            p.setTextSize(dp(seat == mySeat ? 15 : 16));
            p.setTextAlign(Paint.Align.CENTER);
            String n = nm(seat);
            c.drawText(n.substring(0, 1), x, y + dp(6), p);
            // 昵称 + 剩牌
            p.setTextSize(dp(10));
            p.setColor(0xEEFFFFFF);
            float ty = y + r + dp(12);
            c.drawText(n, x, ty, p);
            if (landlord >= 0) {
                p.setTextSize(dp(9));
                p.setColor(0xCCFFFFFF);
                c.drawText(getString(R.string.ddz_left_fmt, counts[seat]), x, ty + dp(12), p);
            }
            // 地主 / 已准备 标记
            p.setTextSize(dp(10));
            p.setColor(Color.parseColor("#FFD54F"));
            if (seat == landlord) c.drawText("地主", x, y - r - dp(4), p);
            else if (ready[seat] && "wait".equals(phase)) {
                p.setColor(0xFFA5D6A7);
                c.drawText(getString(R.string.ddz_ready), x, y - r - dp(4), p);
            }
        }

        private void drawMult(Canvas c, int w) {
            p.setTextSize(dp(11));
            p.setTextAlign(Paint.Align.RIGHT);
            p.setColor(0xCCFFD54F);
            c.drawText(getString(R.string.ddz_mult_fmt, mult), w - dp(8), dp(18), p);
        }

        private void drawBubbles(Canvas c, int w, int h) {
            long now = System.currentTimeMillis();
            for (int s = 0; s < 3; s++) {
                if (bubble[s] == null || now > bubbleUntil[s]) continue;
                float[] pos = avatarCenter(s, w, h);
                boolean rightSide = s != mySeat && s == (mySeat + 1) % 3;
                boolean leftSide = s != mySeat && s == (mySeat + 2) % 3;
                p.setTextSize(dp(12));
                float tw = p.measureText(bubble[s]);
                float bw = Math.min(tw + dp(18), dp(150));
                float bh = dp(26);
                float bx, by;
                if (leftSide) {
                    bx = pos[0] + dp(32);
                    by = pos[1] - dp(4);
                } else if (rightSide) {
                    bx = pos[0] - dp(32) - bw;
                    by = pos[1] - dp(4);
                } else {
                    bx = pos[0] + dp(30);
                    by = pos[1] - dp(28);
                }
                tmp.set(bx, by - bh / 2, bx + bw, by + bh / 2);
                p.setColor(0xEEFFFFFF);
                c.drawRoundRect(tmp, bh / 2, bh / 2, p);
                p.setColor(0xFF1B1B1B);
                p.setTextAlign(Paint.Align.LEFT);
                String txt = bubble[s];
                if (tw > dp(132)) {
                    txt = txt.substring(0, Math.max(1, Math.min(txt.length(), 8))) + "…";
                }
                c.drawText(txt, bx + dp(9), by + dp(4), p);
            }
        }

        private void drawPlayed(Canvas c, int[] cards, float cx, float cy) {
            if (cards == null || cards.length == 0) return;
            float cw = dp(30), ch = dp(42);
            float gap = dp(16);
            float maxW = dp(320);
            if (gap * (cards.length - 1) + cw > maxW) {
                gap = (maxW - cw) / Math.max(1, cards.length - 1);
            }
            float total = gap * (cards.length - 1) + cw;
            float x = cx - total / 2;
            java.util.HashMap<Integer, Integer> seen = new java.util.HashMap<>();
            for (int r : cards) {
                Integer prevOrd = seen.get(r);
                int ord = prevOrd == null ? 0 : prevOrd;
                seen.put(r, ord + 1);
                drawCard(c, r, x, cy - ch / 2, cw, ch, false, 14, ord);
                x += gap;
            }
        }

        private float handTop(int h) {
            return h - dp(62) - dp(8);
        }

        private float handLeft() {
            return dp(76);
        }

        private float handRight(int w) {
            return w - dp(190);
        }

        private void drawHand(Canvas c, int w, int h) {
            if (hand.isEmpty()) return;
            float cw = dp(44), ch = dp(62);
            float left = handLeft(), right = handRight(w);
            int n = hand.size();
            float gap = n <= 1 ? cw : Math.min(dp(30), (right - left - cw) / (n - 1));
            float total = gap * (n - 1) + cw;
            float x = left + Math.max(0, (right - left - total) / 2);
            float y = handTop(h);
            java.util.HashMap<Integer, Integer> seen = new java.util.HashMap<>();
            for (int i = 0; i < n; i++) {
                boolean chosen = i < sel.length && sel[i];
                float yy = chosen ? y - dp(14) : y;
                int rank = hand.get(i);
                Integer prevOrd = seen.get(rank);
                int ord = prevOrd == null ? 0 : prevOrd;
                seen.put(rank, ord + 1);
                drawCard(c, rank, x, yy, cw, ch, chosen, 16, ord);
                x += gap;
            }
        }

        private final String[] SUITS = {"♠", "♥", "♣", "♦"};

        private void drawCard(Canvas c, int r, float x, float y, float w, float h, boolean selected, int textSize) {
            drawCard(c, r, x, y, w, h, selected, textSize, -1);
        }

        private void drawCard(Canvas c, int r, float x, float y, float w, float h, boolean selected, int textSize, int suitIdx) {
            tmp.set(x, y, x + w, y + h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(selected ? Color.parseColor("#FFF9C4") : Color.WHITE);
            c.drawRoundRect(tmp, dp(5), dp(5), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            p.setColor(selected ? Color.parseColor("#F9A825") : Color.parseColor("#9E9E9E"));
            c.drawRoundRect(tmp, dp(5), dp(5), p);
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(0);
            int si = suitIdx >= 0 ? suitIdx % 4 : Math.floorMod(r, 4);
            boolean red = r == 17 || (r < 16 && si % 2 == 1);
            p.setColor(r == 16 ? Color.parseColor("#1565C0")
                    : red ? Color.parseColor("#C62828") : Color.parseColor("#212121"));
            p.setTextSize(dp(textSize));
            p.setTextAlign(Paint.Align.LEFT);
            String face = r == 16 ? "小" : r == 17 ? "大" : DdzEngine.rankName(r);
            c.drawText(face, x + dp(4), y + dp(textSize + 2), p);
            p.setTextSize(dp(Math.max(9, textSize - 2)));
            String suit = r >= 16 ? "王" : SUITS[si];
            c.drawText(suit, x + dp(4), y + dp(textSize + 16), p);
        }

        private void drawFly(Canvas c) {
            if (flyIcon == null) return;
            long dt = System.currentTimeMillis() - flyStart;
            if (dt > 460) {
                flyIcon = null;
                return;
            }
            float t = Math.min(1f, dt / 460f);
            float ease = 1 - (1 - t) * (1 - t);
            float x = flySX + (flyTX - flySX) * ease;
            float y = flySY + (flyTY - flySY) * ease - (float) Math.sin(Math.PI * t) * dp(70);
            p.setTextSize(dp(28));
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(flyIcon, x, y, p);
            postInvalidateOnAnimation();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
            int w = getWidth(), h = getHeight();
            float ex = e.getX(), ey = e.getY();
            // 头像点击：互动面板
            for (int s = 0; s < 3; s++) {
                float[] pos = avatarCenter(s, w, h);
                float r = dp(30);
                if (Math.hypot(ex - pos[0], ey - pos[1]) <= r) {
                    if (chatPanel.getVisibility() == View.VISIBLE) chatPanel.setVisibility(View.GONE);
                    if (s == mySeat) showQuickPanel();
                    else showEmoPanel(s);
                    return true;
                }
            }
            hideEmoPanel();
            if (chatPanel.getVisibility() == View.VISIBLE) chatPanel.setVisibility(View.GONE);
            if (hand.isEmpty()) return true;
            float cw = dp(44), ch = dp(62);
            float left = handLeft(), right = handRight(w);
            int n = hand.size();
            float gap = n <= 1 ? cw : Math.min(dp(30), (right - left - cw) / (n - 1));
            float total = gap * (n - 1) + cw;
            float x0 = left + Math.max(0, (right - left - total) / 2);
            float y = handTop(h);
            if (ey < y - dp(16) || ey > y + ch) return true;
            for (int i = n - 1; i >= 0; i--) {
                float cx = x0 + gap * i;
                float yy = i < sel.length && sel[i] ? y - dp(14) : y;
                if (ex >= cx && ex <= cx + cw && ey >= yy && ey <= yy + ch) {
                    sel[i] = !sel[i];
                    invalidate();
                    return true;
                }
            }
            return true;
        }
    }
}
