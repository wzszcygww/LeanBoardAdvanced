package com.lean.board.ddz;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.lean.board.BaseActivity;
import com.lean.board.GlassDialog;
import com.lean.board.Profile;
import com.lean.board.Settings;
import com.lean.board.R;
import com.lean.board.Ui;
import com.lean.board.net.Net;

import java.util.Locale;
import java.util.Random;

/** 斗地主大厅：搜索房间 / 创建(可加密) / 手动加入。 */
public class DdzLobbyActivity extends BaseActivity {

    private LinearLayout list;
    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // 斗地主与棋类联机共用同一端口，进入大厅先释放棋类那边的监听
        Net.stopNearby();
        LinearLayout root = page();
        setContentView(root);
        ScrollView sc = scrollPage();
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.menu_doudizhu)));
        m.addView(subtitle(getString(R.string.ddz_desc)));

        Button create = btn(getString(R.string.ddz_create));
        create.setTextSize(18);
        create.setOnClickListener(v -> createDialog());
        m.addView(create, btnLp());

        status = subtitle(getString(R.string.lan_scanning));
        m.addView(status);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        m.addView(list, new LinearLayout.LayoutParams(-1, -2));
        Button rescan = btn(getString(R.string.lan_scan));
        rescan.setOnClickListener(v -> scan());
        m.addView(rescan, btnLp());

        TextView manual = new TextView(this);
        manual.setText(getString(R.string.lan_manual_try));
        manual.setTextSize(15);
        manual.setTextColor(Ui.text(this));
        manual.setPadding(0, dp(16), 0, dp(4));
        m.addView(manual);
        TextView hold = subtitle(getString(R.string.ddz_hold_hint));
        m.addView(hold);
        final EditText addr = new EditText(this);
        addr.setHint(R.string.lan_ip_hint);
        addr.setTextColor(Ui.text(this));
        String last = Settings.manualAddr(this);
        if (!last.isEmpty()) addr.setText(last);
        m.addView(addr, new LinearLayout.LayoutParams(-1, -2));
        final EditText codeIn = new EditText(this);
        codeIn.setHint(R.string.ddz_code_hint);
        codeIn.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeIn.setTextColor(Ui.text(this));
        m.addView(codeIn, new LinearLayout.LayoutParams(-1, -2));
        Button join = btn(getString(R.string.lan_connect));
        join.setOnClickListener(v -> {
            String a = addr.getText().toString().trim();
            if (a.isEmpty()) return;
            // 支持「主机:端口」写法
            Object[] hp = Net.parseAddr(a);
            String host = (String) hp[0];
            int port = (Integer) hp[1];
            Settings.setManualAddr(this, a);
            doJoin(host, port, codeIn.getText().toString().trim());
        });
        m.addView(join, btnLp());

        Button back = btn(getString(R.string.back));
        back.setOnClickListener(v -> finish());
        m.addView(back, btnLp());
        sc.addView(m, new ScrollView.LayoutParams(-1, -2));
        root.addView(sc, new LinearLayout.LayoutParams(-1, -1));
        scan();
    }

    private void scan() {
        list.removeAllViews();
        status.setText(getString(R.string.lan_scanning));
        DdzNet.discover(this, new DdzNet.DiscoverCb() {
            @Override
            public void room(String name, String ip, int port, boolean locked, int players) {
                Button b = btn(name + " · " + ip + " · " + players + "/3" + (locked ? " 🔒" : ""));
                b.setTextSize(14);
                b.setOnClickListener(v -> {
                    if (locked) askCode(ip, port);
                    else doJoin(ip, port, "");
                });
                list.addView(b, btnLp());
                status.setText(getString(R.string.lan_found));
            }

            @Override
            public void done() {
                if (list.getChildCount() == 0) status.setText(getString(R.string.lan_none));
            }
        });
    }

    private void askCode(String ip, int port) {
        final EditText et = input(R.string.ddz_code_hint, true);
        new GlassDialog(this).setDialogTitle(getString(R.string.ddz_code_title))
                .setBody(et)
                .addButton(getString(R.string.lan_connect), true,
                        () -> doJoin(ip, port, et.getText().toString().trim()))
                .addCancel(getString(R.string.cancel))
                .show();
    }

    private EditText input(int hint, boolean number) {
        EditText et = new EditText(this);
        if (number) et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setHint(hint);
        et.setTextSize(15);
        et.setTextColor(Ui.text(this));
        et.setHintTextColor(Ui.sub(this));
        int pad = dp(8);
        et.setPadding(pad, pad, pad, pad);
        return et;
    }

    private void createDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(12), pad, 0);
        final android.widget.CheckBox enc = new android.widget.CheckBox(this);
        enc.setText(getString(R.string.ddz_encrypt));
        enc.setTextColor(Ui.text(this));
        box.addView(enc);
        new GlassDialog(this).setDialogTitle(getString(R.string.ddz_create))
                .setBody(box)
                .addButton(getString(R.string.start), true, () -> {
                    String code = "";
                    if (enc.isChecked()) code = String.format(Locale.US, "%06d", new Random().nextInt(1000000));
                    final String fc = code;
                    DdzNet net = new DdzNet();
                    net.hostRoom(this, Profile.nick(this), code, DdzNet.PORT, new DdzNet.L() {
                        @Override
                        public void players(String[] n, boolean[] r, int seat) {
                        }

                        @Override
                        public void deal(int[] hand) {
                        }

                        @Override
                        public void bidTurn(int seat, int cand, int grabs) {
                    }

                    @Override
                    public void bidInfo(int seat, boolean grab) {
                    }

                        @Override
                        public void landlord(int seat, int[] bottom) {
                        }

                        @Override
                        public void played(int seat, int[] cards, int[] counts, int turn, int[] last, int lastSeat) {
                        }

                        @Override
                        public void end(int[] scores, int mult, boolean lw, int ll) {
                        }

                        @Override
                        public void emo(int from, int kind, int to) {
                        }

                        @Override
                        public void chat(int from, String text) {
                        }

                        @Override
                        public void err(String msg) {
                            Toast.makeText(DdzLobbyActivity.this, msg, Toast.LENGTH_SHORT).show();
                        }
                    });
                    if (!fc.isEmpty()) {
                        GlassDialog gd = new GlassDialog(DdzLobbyActivity.this);
                        gd.setCancelable(false);
                        gd.setDialogTitle(getString(R.string.ddz_code_title))
                                .setMessage(getString(R.string.ddz_code_fmt, fc) + "\n\n"
                                        + getString(R.string.ddz_room_hint, addrHint(), DdzNet.PORT))
                                .addButton(getString(R.string.ddz_enter_table), true, this::enterTable);
                        gd.show();
                    } else {
                        enterTable();
                    }
                })
                .addCancel(getString(R.string.cancel))
                .show();
    }

    private void doJoin(String ip, int port, String code) {
        status.setText(getString(R.string.lan_connecting));
        DdzNet net = new DdzNet();
        net.joinRoom(ip, port, Profile.nick(this), code, new DdzNet.L() {
            @Override
            public void players(String[] n, boolean[] r, int seat) {
                enterTable();
            }

            @Override
            public void deal(int[] hand) {
            }

            @Override
            public void bidTurn(int seat, int cand, int grabs) {
                    }

                    @Override
                    public void bidInfo(int seat, boolean grab) {
                    }

            @Override
            public void landlord(int seat, int[] bottom) {
            }

            @Override
            public void played(int seat, int[] cards, int[] counts, int turn, int[] last, int lastSeat) {
            }

            @Override
            public void end(int[] scores, int mult, boolean lw, int ll) {
            }

            @Override
            public void emo(int from, int kind, int to) {
            }

            @Override
            public void chat(int from, String text) {
            }

            @Override
            public void err(String msg) {
                String text = "code".equals(msg) ? getString(R.string.ddz_code_wrong)
                        : "busy".equals(msg) ? getString(R.string.ddz_busy) : msg;
                Toast.makeText(DdzLobbyActivity.this, text, Toast.LENGTH_LONG).show();
                status.setText(getString(R.string.lan_none));
            }
        });
    }

    /** 提示对方该填的本机地址。 */
    private String addrHint() {
        String ip = Net.localIPv4();
        return ip == null || ip.isEmpty() ? "?" : ip;
    }

    private boolean tableOpened;

    private void enterTable() {
        if (tableOpened) return;
        if (DdzNet.cur == null) return;
        tableOpened = true;
        startActivity(new Intent(this, DdzTableActivity.class));
    }

    @Override
    protected void onResume() {
        super.onResume();
        tableOpened = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isFinishing() && DdzNet.cur != null) DdzNet.cur.close();
    }
}