package com.lean.board.ddz;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.lean.board.net.Net;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** 斗地主三人局域网：房主权威。UDP 发现 + TCP 行协议(JSON)。 */
public final class DdzNet {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String PROBE = "LEANDDZ1";
    /**
     * 与棋类联机共用同一个端口：两个联机页不会同时存在（进入斗地主大厅时会 stopNearby 释放监听），
     * 共用端口可以让「同一台设备开一个房间、再连另一台设备」的流程保持一致。
     */
    public static final int PORT = 28633;

    public interface L {
        void players(String[] names, boolean[] ready, int mySeat);

        void deal(int[] hand);

        void bidTurn(int seat, int candSeat, int grabs);

        void bidInfo(int seat, boolean grab);

        void landlord(int seat, int[] bottom);

        void played(int seat, int[] cards, int[] counts, int turn, int[] last, int lastSeat);

        void end(int[] scores, int mult, boolean landlordWin, int landlord);

        void emo(int from, int kind, int to);

        void chat(int from, String text);

        void err(String msg);
    }

    public static DdzNet cur;

    public int mySeat;
    public boolean isHost;
    private L l;
    private final String[] names = new String[3];
    private final boolean[] ready = new boolean[3];
    private String code = "";
    private int port = PORT;
    private Context app;
    // host state
    private final int[][] hands = new int[3][];
    /** 是否正在一局中（发牌→结算）；局间新玩家可以进房。 */
    private boolean inRound;
    private int[] bottom;
    private int landlord = -1, turn = 0, bidTurn = 0, passCount = 0, bombCount = 0, landlordPlays = 0;
    /** 叫/抢地主：candidate=当前叫或抢到的人，grabs=被抢次数（每抢一次倍数翻倍）。 */
    private int candidate = -1, grabs = 0, grabCount = 0;
    private final boolean[] acted = new boolean[3];
    private int[] last;
    private int lastSeat = -1;
    private final boolean[] playedOnce = new boolean[3];
    private ServerSocket ss;
    private DatagramSocket udp;
    private volatile boolean hosting;
    private final PrintWriter[] out = new PrintWriter[3];
    private Socket clientSock;
    private PrintWriter clientOut;

    public static JSONArray arr(int[] a) {
        JSONArray j = new JSONArray();
        if (a != null) for (int x : a) j.put(x);
        return j;
    }

    public static int[] ints(JSONArray j) {
        if (j == null) return new int[0];
        int[] a = new int[j.length()];
        for (int i = 0; i < a.length; i++) a[i] = j.optInt(i);
        return a;
    }

    private void send(int seat, JSONObject o) {
        if (isHost) {
            if (seat == 0) {
                dispatch(o);
            } else if (out[seat] != null) {
                Net.writeLine(out[seat], o.toString());
            }
        } else if (clientOut != null) {
            Net.writeLine(clientOut, o.toString());
        }
    }

    private void broadcast(JSONObject o) {
        if (isHost) {
            dispatch(o);
            for (int i = 1; i < 3; i++) if (out[i] != null) Net.writeLine(out[i], o.toString());
        }
    }

    /** 客户端/房主本地 收到服务端消息。 */
    private void dispatch(JSONObject o) {
        String t = o.optString("t");
        MAIN.post(() -> {
            if (l == null) return;
            try {
            switch (t) {
                case "bye": {
                    if (l != null) l.err("bye");
                    break;
                }
                case "players": {
                    JSONArray n = o.optJSONArray("names");
                    JSONArray r = o.optJSONArray("ready");
                    for (int i = 0; i < 3; i++) {
                        names[i] = n == null ? "" : n.optString(i, "");
                        ready[i] = r != null && r.optBoolean(i);
                    }
                    l.players(names.clone(), ready.clone(), mySeat);
                    break;
                }
                case "deal":
                    l.deal(ints(o.optJSONArray("hand")));
                    break;
                case "bidturn":
                    l.bidTurn(o.optInt("seat"), o.optInt("cand", -1), o.optInt("grabs", 0));
                    break;
                case "bidinfo":
                    l.bidInfo(o.optInt("seat"), o.optBoolean("grab"));
                    break;
                case "landlord":
                    l.landlord(o.optInt("seat"), ints(o.optJSONArray("bottom")));
                    break;
                case "played":
                    l.played(o.optInt("seat"), ints(o.optJSONArray("cards")), ints(o.optJSONArray("counts")),
                            o.optInt("turn"), o.optJSONArray("last") == null ? null : ints(o.optJSONArray("last")),
                            o.optInt("lastSeat", -1));
                    break;
                case "end":
                    l.end(ints(o.optJSONArray("scores")), o.optInt("mult"), o.optBoolean("lw"), o.optInt("landlord"));
                    break;
                case "emo":
                    l.emo(o.optInt("from"), o.optInt("kind"), o.optInt("to"));
                    break;
                case "chat":
                    l.chat(o.optInt("from"), o.optString("text"));
                    break;
                case "err":
                    l.err(o.optString("msg"));
                    break;
            }
            } catch (Throwable ignored) {
                // 单条消息解析/回调异常不应导致整个牌桌崩溃
            }
        });
    }

    private JSONObject m(String t) {
        JSONObject o = new JSONObject();
        try {
            o.put("t", t);
        } catch (Exception ignored) {
        }
        return o;
    }

    private void bc(String t, Object... kv) {
        JSONObject o = m(t);
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        } catch (Exception ignored) {
        }
        broadcast(o);
    }

    // ================= host =================
    public void hostRoom(Context ctx, String name, String code, L l) {
        hostRoom(ctx, name, code, PORT, l);
    }

    /** 指定监听端口建房（默认 PORT；跨 NAT 时用宿主映射进来的端口即可）。 */
    public void hostRoom(Context ctx, String name, String code, int port, L l) {
        app = ctx == null ? null : ctx.getApplicationContext();
        cur = this;
        this.l = l;
        isHost = true;
        mySeat = 0;
        this.code = code == null ? "" : code;
        this.port = port > 0 && port < 65536 ? port : PORT;
        names[0] = name;
        if (app != null) {
            try {
                autoName = app.getString(com.lean.board.R.string.ddz_auto);
            } catch (Throwable ignored) {
            }
        }
        try {
            ServerSocket s0 = new ServerSocket();
            s0.setReuseAddress(true);
            s0.bind(new java.net.InetSocketAddress(this.port));
            ss = s0;
        } catch (Exception e) {
            MAIN.post(() -> l.err(String.valueOf(e.getMessage())));
            return;
        }
        hosting = true;
        try {
            DatagramSocket u0 = new DatagramSocket(null);
            u0.setReuseAddress(true);
            u0.bind(new java.net.InetSocketAddress(this.port));
            udp = u0;
            Thread ut = new Thread(() -> {
                byte[] buf = new byte[256];
                while (hosting && !udp.isClosed()) {
                    try {
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        udp.receive(p);
                        String s = new String(p.getData(), 0, p.getLength(), UTF8).trim();
                        if (!s.startsWith(PROBE)) continue;
                        JSONObject room = m("ddzroom");
                        room.put("name", names[0]);
                        room.put("port", this.port);
                        room.put("locked", !this.code.isEmpty());
                        room.put("players", countPlayers());
                        byte[] d = room.toString().getBytes(UTF8);
                        udp.send(new DatagramPacket(d, d.length, p.getAddress(), p.getPort()));
                    } catch (Exception e) {
                        if (!hosting) break;
                    }
                }
            });
            ut.setDaemon(true);
            ut.start();
        } catch (Exception ignored) {
        }
        Thread at = new Thread(() -> {
            while (hosting) {
                try {
                    Socket s = ss.accept();
                    s.setTcpNoDelay(true);
                    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF8));
                    PrintWriter o = new PrintWriter(s.getOutputStream(), true);
                    String line = in.readLine();
                    JSONObject hello = new JSONObject(line == null ? "{}" : line);
                    if (!"hello".equals(hello.optString("t"))) {
                        s.close();
                        continue;
                    }
                    if (!this.code.isEmpty() && !this.code.equals(hello.optString("code"))) {
                        JSONObject e = m("err");
                        e.put("msg", "code");
                        Net.writeLine(o, e.toString());
                        s.close();
                        continue;
                    }
                    if (inRound) {
                        JSONObject e = m("err");
                        e.put("msg", "busy");
                        Net.writeLine(o, e.toString());
                        s.close();
                        continue;
                    }
                    int seat = freeSeat();
                    if (seat < 0) {
                        s.close();
                        continue;
                    }
                    auto[seat] = false;
                    ready[seat] = false;
                    names[seat] = hello.optString("name", "player");
                    out[seat] = o;
                    JSONObject w = m("welcome");
                    w.put("seat", seat);
                    Net.writeLine(o, w.toString());
                    broadcastPlayers();
                    final int fs = seat;
                    Thread rt = new Thread(() -> readHost(fs, in));
                    rt.setDaemon(true);
                    rt.start();
                } catch (Exception e) {
                    if (!hosting) break;
                }
            }
        });
        at.setDaemon(true);
        at.start();
        MAIN.post(() -> l.players(names, ready, 0));
    }

    private int countPlayers() {
        int c = 1;
        for (int i = 1; i < 3; i++) if (out[i] != null) c++;
        return c;
    }

    private int freeSeat() {
        for (int i = 1; i < 3; i++) if (out[i] == null) return i;
        return -1;
    }

    private void readHost(int seat, BufferedReader in) {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                JSONObject o = new JSONObject(line);
                String t = o.optString("t");
                if ("ready".equals(t)) applyReady(seat);
                else if ("sync".equals(t)) broadcastPlayers();
                else if ("bid".equals(t)) applyBid(seat, o.optBoolean("call"));
                else if ("play".equals(t)) applyPlay(seat, ints(o.optJSONArray("cards")));
                else if ("pass".equals(t)) applyPass(seat);
                else if ("emo".equals(t)) bc("emo", "from", seat, "kind", o.optInt("kind"), "to", o.optInt("to"));
                else if ("chat".equals(t)) bc("chat", "from", seat, "text", o.optString("text"));
                else if ("auto".equals(t)) {
                    auto[seat] = o.optBoolean("on");
                    maybeAutoAct();
                }
                else if ("bye".equals(t)) break;
            }
        } catch (Exception ignored) {
        } finally {
            seatLeft(seat);
        }
    }

    private void broadcastPlayers() {
        JSONObject o = m("players");
        JSONArray n = new JSONArray();
        JSONArray r = new JSONArray();
        for (int i = 0; i < 3; i++) {
            n.put(names[i] == null ? "" : names[i]);
            r.put(ready[i]);
        }
        try {
            o.put("names", n);
            o.put("ready", r);
        } catch (Exception ignored) {
        }
        broadcast(o);
    }

    // ================= actions =================
    public void setListener(L l) {
        this.l = l;
        if (isHost) broadcastPlayers();
        else send(0, m("sync"));
    }

    public void ready() {
        if (isHost) applyReady(0);
        else send(0, m("ready"));
    }

    public void bid(boolean call) {
        if (isHost) applyBid(0, call);
        else {
            try {
                send(0, m("bid").put("call", call));
            } catch (Exception ignored) {
            }
        }
    }

    public void play(int[] cards) {
        if (isHost) applyPlay(0, cards);
        else {
            try {
                send(0, m("play").put("cards", arr(cards)));
            } catch (Exception ignored) {
            }
        }
    }

    /** 离开牌桌：客户端通知房主（房主会把该座位转托管），房主离开则直接散房。 */
    public void leave() {
        if (isHost) {
            broadcast(m("bye"));
            close();
        } else {
            send(0, m("bye"));
            try {
                if (clientSock != null) clientSock.close();
            } catch (Throwable ignored) {
            }
            if (cur == this) cur = null;
        }
    }

    public void pass() {
        if (isHost) applyPass(0);
        else send(0, m("pass"));
    }

    /** 本人开启/关闭托管（托管只按最简规则代打，不含 AI）。 */
    public void setAuto(boolean on) {
        if (isHost) {
            auto[0] = on;
            if (on) maybeAutoAct();
            broadcastPlayers();
        } else {
            try {
                send(0, m("auto").put("on", on));
            } catch (Exception ignored) {
            }
        }
    }

    public void emo(int kind, int to) {
        if (isHost) bc("emo", "from", 0, "kind", kind, "to", to);
        else {
            try {
                send(0, m("emo").put("kind", kind).put("to", to));
            } catch (Exception ignored) {
            }
        }
    }

    public void chat(String text) {
        if (isHost) bc("chat", "from", 0, "text", text);
        else {
            try {
                send(0, m("chat").put("text", text));
            } catch (Exception ignored) {
            }
        }
    }

    // ================= host game logic =================
    // ================= 托管：不写 AI，只在无人/掉线时代打最简一手 =================
    private final boolean[] auto = new boolean[3];
    private String autoName = "Auto";

    /** 空座位不自动补位：正常三人到齐、都点准备后才开局。 */
    private void seatLeft(int seat) {
        if (!hosting || seat < 0 || seat > 2) return;
        out[seat] = null;
        if (inRound) {
            // 对局中掉线 / 离开：这个座位转托管，剩下的人还能把这一局打完
            auto[seat] = true;
            ready[seat] = true;
            names[seat] = autoName;
            broadcastPlayers();
            maybeAutoAct();
        } else {
            // 还没开局就离开：释放座位，后面的人可以坐进来
            auto[seat] = false;
            ready[seat] = false;
            names[seat] = "";
            broadcastPlayers();
        }
    }

    private static List<Integer> toList(int[] a) {
        List<Integer> l = new ArrayList<>();
        if (a != null) for (int x : a) l.add(x);
        return l;
    }

    private static int[] take(List<Integer> h, int rank, int n) {
        int[] a = new int[n];
        int got = 0;
        for (int x : h) {
            if (x == rank && got < n) a[got++] = x;
            if (got == n) break;
        }
        return got == n ? a : null;
    }

    /** 托管调度：轮到托管座位就叫地主 / 代打一手。 */
    private void maybeAutoAct() {
        if (!isHost || !hosting) return;
        if (landlord < 0) {
            final int s = bidTurn;
            if (s >= 0 && s < 3 && auto[s]) {
                MAIN.postDelayed(() -> {
                    // 托管：没人叫就叫地主，已经有人叫就不抢（保证有人当地主，不会无限重发）
                    if (landlord < 0 && bidTurn == s) applyBid(s, candidate < 0);
                }, 800);
            }
            return;
        }
        final int t = turn;
        if (t < 0 || t > 2 || !auto[t]) return;
        MAIN.postDelayed(() -> {
            if (landlord < 0 || turn != t) return;
            int[] cards = autoChoose(t);
            if (cards == null || cards.length == 0) applyPass(t);
            else applyPlay(t, cards);
        }, 700);
    }

    /**
     * 托管出牌规则（只做最简单判断，不做牌型规划）：
     * 1. 手上这一手能一次出完（含只剩一张）就直接出完；
     * 2. 轮到自己先出，就出最小的单张；
     * 3. 跟别人的牌只跟同牌型里最小能压的一档（单/对/三），跟不了就不出。
     */
    private int[] autoChoose(int seat) {
        int[] hand = hands[seat];
        if (hand == null || hand.length == 0) return null;
        List<Integer> h = toList(hand);
        boolean lead = last == null || lastSeat == seat;
        DdzEngine.Combo whole = DdzEngine.parse(h);
        DdzEngine.Combo lc = lead ? null : DdzEngine.parse(toList(last));
        if (whole != null && (lead || (lc != null && whole.beats(lc)))) return hand.clone();
        Map<Integer, Integer> m = DdzEngine.counts(h);
        List<Integer> ks = new ArrayList<>(m.keySet());
        Collections.sort(ks);
        if (lead) {
            for (int k : ks) if (m.get(k) == 1 && k < 16) return take(h, k, 1);
            for (int k : ks) if (k < 16) return take(h, k, 1);
            return take(h, ks.get(0), 1);
        }
        if (lc == null) return null;
        int need = lc.type == DdzEngine.T_SINGLE ? 1
                : lc.type == DdzEngine.T_PAIR ? 2
                : lc.type == DdzEngine.T_TRIPLE ? 3 : 0;
        if (need > 0) {
            for (int k : ks) if (k > lc.rank && m.get(k) >= need) return take(h, k, need);
        }
        return null;
    }

    private void applyReady(int seat) {
        if (inRound) return;
        if (seat > 0 && out[seat] == null) return;
        ready[seat] = true;
        broadcastPlayers();
        // 三人都在座且都点了准备才开局
        if (out[1] != null && out[2] != null && ready[0] && ready[1] && ready[2]) {
            auto[0] = auto[1] = auto[2] = false;
            startRound();
        }
    }

    private void startRound() {
        inRound = true;
        List<Integer> deck = DdzEngine.newDeck();
        Collections.shuffle(deck);
        for (int p = 0; p < 3; p++) {
            int[] h = new int[17];
            for (int i = 0; i < 17; i++) h[i] = deck.get(p * 17 + i);
            java.util.Arrays.sort(h);
            hands[p] = h;
        }
        bottom = new int[]{deck.get(51), deck.get(52), deck.get(53)};
        landlord = -1;
        last = null;
        lastSeat = -1;
        passCount = 0;
        bombCount = 0;
        landlordPlays = 0;
        for (int i = 0; i < 3; i++) playedOnce[i] = false;
        bidTurn = 0;
        candidate = -1;
        grabs = 0;
        grabCount = 0;
        for (int i = 0; i < 3; i++) acted[i] = false;
        for (int p = 0; p < 3; p++) {
            JSONObject d = m("deal");
            try {
                d.put("hand", arr(hands[p]));
            } catch (Exception ignored) {
            }
            if (p == 0) dispatch(d);
            else if (out[p] != null) Net.writeLine(out[p], d.toString());
        }
        bcBidTurn();
        maybeAutoAct();
    }

    private void bcBidTurn() {
        bc("bidturn", "seat", bidTurn, "cand", candidate, "grabs", grabs);
    }

    /** 下一个还没表态的座位；都表态过就返回 -1。 */
    private int nextBidder(int from) {
        for (int i = 1; i <= 2; i++) {
            int s = (from + i) % 3;
            if (!acted[s]) return s;
        }
        return -1;
    }

    /**
     * 叫地主 / 抢地主。第一轮叫到的人是候选地主，之后每家有一次「抢」的机会，
     * 每抢一次倍数 ×2，最后抢到的人当地主；三家都不叫则重新发牌。
     */
    private void applyBid(int seat, boolean call) {
        if (seat != bidTurn || landlord >= 0) return;
        acted[seat] = true;
        if (call) {
            if (candidate < 0) {
                candidate = seat;
                grabs = 0;
                bc("bidinfo", "seat", seat, "grab", false);
            } else {
                grabs = Math.min(6, grabs + 1);
                candidate = seat;
                bc("bidinfo", "seat", seat, "grab", true);
            }
        }
        int next = nextBidder(seat);
        if (next < 0) {
            if (candidate < 0) {
                startRound();
            } else {
                settleLandlord();
            }
            return;
        }
        bidTurn = next;
        bcBidTurn();
        maybeAutoAct();
    }

    private void settleLandlord() {
        int seat = candidate;
        landlord = seat;
        grabCount = grabs;
        int[] h = new int[20];
        System.arraycopy(hands[seat], 0, h, 0, 17);
        System.arraycopy(bottom, 0, h, 17, 3);
        java.util.Arrays.sort(h);
        hands[seat] = h;
        bc("landlord", "seat", seat, "bottom", arr(bottom));
        turn = seat;
        last = null;
        lastSeat = -1;
        passCount = 0;
        candidate = -1;
        grabs = 0;
        for (int i = 0; i < 3; i++) acted[i] = false;
        broadcastPlayed(-1, new int[0]);
    }

    private int[] counts() {
        return new int[]{hands[0].length, hands[1].length, hands[2].length};
    }

    private void broadcastPlayed(int seat, int[] cards) {
        JSONObject o = m("played");
        try {
            o.put("seat", seat);
            o.put("cards", arr(cards));
            o.put("counts", arr(counts()));
            o.put("turn", turn);
            o.put("last", last == null ? org.json.JSONObject.NULL : arr(last));
            o.put("lastSeat", lastSeat);
        } catch (Exception ignored) {
        }
        broadcast(o);
        maybeAutoAct();
    }

    private void applyPlay(int seat, int[] cards) {
        if (seat != turn || landlord < 0 || cards.length == 0) return;
        List<Integer> cl = new ArrayList<>();
        for (int c : cards) cl.add(c);
        DdzEngine.Combo combo = DdzEngine.parse(cl);
        if (combo == null) return;
        if (last != null && lastSeat != seat) {
            List<Integer> ll = new ArrayList<>();
            for (int c : last) ll.add(c);
            if (!combo.beats(DdzEngine.parse(ll))) return;
        }
        // remove from hand
        List<Integer> hand = new ArrayList<>();
        for (int c : hands[seat]) hand.add(c);
        for (int c : cards) hand.remove(Integer.valueOf(c));
        int[] nh = new int[hand.size()];
        for (int i = 0; i < nh.length; i++) nh[i] = hand.get(i);
        hands[seat] = nh;
        if (combo.type == DdzEngine.T_BOMB || combo.type == DdzEngine.T_ROCKET) bombCount++;
        playedOnce[seat] = true;
        if (seat == landlord) landlordPlays++;
        last = cards;
        lastSeat = seat;
        passCount = 0;
        if (nh.length == 0) {
            finishRound(seat);
            return;
        }
        turn = (seat + 1) % 3;
        broadcastPlayed(seat, cards);
    }

    private void applyPass(int seat) {
        if (seat != turn || landlord < 0 || lastSeat == seat || last == null) return;
        passCount++;
        if (passCount >= 2) {
            turn = lastSeat;
            last = null;
            lastSeat = -1;
            passCount = 0;
        } else {
            turn = (seat + 1) % 3;
        }
        broadcastPlayed(seat, new int[0]);
    }

    private void finishRound(int winnerSeat) {
        boolean lw = winnerSeat == landlord;
        int mult = 1 << Math.min(10, grabCount + bombCount);
        if (lw && !playedOnce[(landlord + 1) % 3] && !playedOnce[(landlord + 2) % 3]) mult *= 2;
        if (!lw && landlordPlays == 1) mult *= 2;
        int[] scores = DdzEngine.score(landlord, lw, 1, mult);
        JSONObject o = m("end");
        try {
            o.put("scores", arr(scores));
            o.put("mult", mult);
            o.put("lw", lw);
            o.put("landlord", landlord);
        } catch (Exception ignored) {
        }
        inRound = false;
        broadcast(o);
        for (int i = 0; i < 3; i++) ready[i] = false;
        // 掉线后由托管顶上的空座位，局末释放出来给新玩家
        for (int i = 1; i < 3; i++) {
            if (out[i] == null) {
                auto[i] = false;
                names[i] = "";
            }
        }
        broadcastPlayers();
    }

    // ================= join =================
    public void joinRoom(String addr, int port, String name, String code, L l) {
        cur = this;
        this.l = l;
        isHost = false;
        Thread t = new Thread(() -> {
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(addr, port), 5000);
                s.setTcpNoDelay(true);
                clientSock = s;
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF8));
                clientOut = new PrintWriter(s.getOutputStream(), true);
                JSONObject hello = m("hello");
                hello.put("name", name);
                hello.put("code", code == null ? "" : code);
                Net.writeLine(clientOut, hello.toString());
                String line = in.readLine();
                JSONObject w = new JSONObject(line == null ? "{}" : line);
                if ("err".equals(w.optString("t"))) {
                    final String msg = w.optString("msg", "code");
                    MAIN.post(() -> l.err(msg));
                    return;
                }
                mySeat = w.optInt("seat", 1);
                String ln;
                while ((ln = in.readLine()) != null) dispatch(new JSONObject(ln));
            } catch (Exception e) {
                MAIN.post(() -> l.err(String.valueOf(e.getMessage())));
            }
        });
        t.setDaemon(true);
        t.start();
    }

    // ================= discover =================
    public interface DiscoverCb {
        void room(String name, String ip, int port, boolean locked, int players);

        void done();
    }

    public static void discover(Context ctx, DiscoverCb cb) {
        Thread t = new Thread(() -> {
            DatagramSocket sock = null;
            try {
                sock = new DatagramSocket();
                sock.setBroadcast(true);
                sock.setSoTimeout(250);
                byte[] probe = PROBE.getBytes(UTF8);
                List<InetAddress> targets = new ArrayList<>();
                targets.add(InetAddress.getByName("255.255.255.255"));
                long end = System.currentTimeMillis() + 1800;
                for (InetAddress a : targets) {
                    try {
                        sock.send(new DatagramPacket(probe, probe.length, a, PORT));
                    } catch (Exception ignored) {
                    }
                }
                List<String> seen = new ArrayList<>();
                byte[] buf = new byte[1024];
                while (System.currentTimeMillis() < end) {
                    try {
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        sock.receive(p);
                        JSONObject o = new JSONObject(new String(p.getData(), 0, p.getLength(), UTF8));
                        if (!"ddzroom".equals(o.optString("t"))) continue;
                        String ip = p.getAddress().getHostAddress();
                        String key = ip + ":" + o.optInt("port", PORT);
                        if (seen.contains(key)) continue;
                        seen.add(key);
                        final String nm = o.optString("name", ip);
                        final int pt = o.optInt("port", PORT);
                        final boolean lk = o.optBoolean("locked");
                        final int pl = o.optInt("players", 1);
                        MAIN.post(() -> cb.room(nm, ip, pt, lk, pl));
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (sock != null) sock.close();
                MAIN.post(cb::done);
            }
        });
        t.setDaemon(true);
        t.start();
    }

    public void close() {
        hosting = false;
        final ServerSocket s0 = ss;
        final DatagramSocket u0 = udp;
        final Socket c0 = clientSock;
        ss = null;
        udp = null;
        clientSock = null;
        if (cur == this) cur = null;
        Thread t = new Thread(() -> {
            try {
                if (s0 != null) s0.close();
            } catch (Throwable ignored) {
            }
            try {
                if (u0 != null) u0.close();
            } catch (Throwable ignored) {
            }
            try {
                if (c0 != null) c0.close();
            } catch (Throwable ignored) {
            }
        }, "ddz-close");
        t.setDaemon(true);
        t.start();
    }
}