package com.lean.board.net;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 棋类局域网联机（1.0.4 起，附近玩家模型）。
 *
 * 不再有“建房 / 加入房间”：打开联机页面的设备都在 UDP 28633 上互相应答（类似 LocalSend 的附近设备发现），
 * 列表里直接显示「在线 / 游戏中」；点「邀请」走 TCP 28633 发邀请，对方接受后这条连接就是对局会话。
 * 对局中每一手都带步序号与局面指纹，接收方按规则重演并比对指纹，不符即判定“数据异常”。
 * 所有 socket 的关闭都放到后台线程（主线程 close 在 Android 上会抛 NetworkOnMainThreadException 导致关不掉）。
 */
public final class Net {

    public static final int PORT = 28633;
    public static final int GAME_GOMOKU = 0, GAME_XIANGQI = 1, GAME_SQUARE = 2;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object LOCK = new Object();

    private Net() {
    }

    // ==================== 会话 ====================

    public static final class Session {
        public Socket socket;
        public BufferedReader in;
        public PrintWriter out;
        /** 0 五子棋 1 象棋 2 通用棋类 */
        public int game;
        /** 通用棋类的棋种 key（go/chess/jungle/checkers/junqi） */
        public String key = "";
        public int rule, size;
        public boolean renju;
        /** 1 = 先手（发起邀请的一方），2 = 后手（接受邀请的一方） */
        public int mySide;
        public String peer = "";
        /** 当前这条 socket 是否已关闭（断线时为 true，但仍然可以重连）。 */
        public volatile boolean closed;
        /** 会话是否已经彻底结束（对方离开 / 主动退出），结束后不能再重连。 */
        public volatile boolean ended;

        // ===== 断线重连 =====
        /** 会话 ID，双方一致；重连时用来确认“还是这一局”。 */
        public String sid = "";
        /** 对方地址，客户端重连时用。 */
        public String peerHost = "";
        public int peerPort = PORT;
        /** true = 我这一侧持有监听端口（被邀请方），等对方连回来。 */
        public boolean hostSide;
        /** 断线等待重连中（此时棋盘锁定，双方都不许走子）。 */
        public volatile boolean offline;
        /** 重连结果回调，由对局页设置。 */
        public volatile ResumeCb resumeCb;

        public interface ResumeCb {
            /** incoming=true 表示是我收到了对方的 resume 请求（我方是监听侧）。 */
            void onResumed(int n, String h, boolean incoming);
            void onResumeFailed();
        }

        /** 把一条新连接装上，替换掉旧的（旧 socket 由调用方关闭）。 */
        public synchronized void install(Socket c, BufferedReader i, PrintWriter w) {
            socket = c;
            in = i;
            out = w;
            closed = false;
            offline = false;
        }

        /** 往对端写一行；写失败只标记“这条连接断了”，会话本身还能重连。 */
        public synchronized boolean send(JSONObject o) {
            if (closed || out == null || ended) return false;
            if (!writeLine(out, o.toString())) {
                closed = true;
                closeAsync(socket);
                return false;
            }
            return true;
        }

        /** 结束整个会话：对端离开、主动退出、数据异常时调用，之后不再重连。 */
        public void close() {
            ended = true;
            if (closed) return;
            closed = true;
            closeAsync(socket);
        }
    }

    /** 当前联机对局会话。 */
    public static volatile Session session;
    /** 正在对局 / 邀请中：别的设备会看到“游戏中”，不能再被邀请。 */
    public static volatile boolean busy;

    public static JSONObject msg(String type) {
        JSONObject o = new JSONObject();
        try {
            o.put("t", type);
            o.put("v", 2);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static String deviceName() {
        String m = android.os.Build.MODEL == null ? "Android" : android.os.Build.MODEL;
        return m.length() > 24 ? m.substring(0, 24) : m;
    }

    /** 本机第一个可用的 IPv4（用于提示别人该填哪个地址）；找不到返回空串。 */
    public static String localIPv4() {
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (ni == null || !ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress a = ia == null ? null : ia.getAddress();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        String h = a.getHostAddress();
                        if (h != null && !h.startsWith("169.254.")) return h;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** 关闭放到后台线程：主线程直接 close 在真机上抛 NetworkOnMainThreadException 且 fd 不释放。 */
    static void closeAsync(final Closeable c) {
        if (c == null) return;
        Thread t = new Thread(() -> {
            try {
                c.close();
            } catch (Throwable ignored) {
            }
        }, "lan-close");
        t.setDaemon(true);
        t.start();
    }

    private static void closeQuiet(Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Throwable ignored) {
        }
    }

    private static void closeAsync(final Socket s, final Closeable... rest) {
        if (s == null && rest == null) return;
        Thread t = new Thread(() -> {
            for (Closeable c : rest) closeQuiet(c);
            closeQuiet(s);
        }, "lan-close");
        t.setDaemon(true);
        t.start();
    }

    /**
     * 往 socket 写一行。Android 禁止在主线程做网络 I/O（会抛 NetworkOnMainThreadException），
     * 所以主线程调用时把写操作交给后台线程并等它写完（一行 JSON 几百字节，join 几乎立即返回）。
     * 返回 true 表示写完且没有错误。
     */
    public static boolean writeLine(final PrintWriter w, final String line) {
        if (w == null) return false;
        final boolean[] ok = {false};
        Runnable r = () -> {
            try {
                synchronized (w) {
                    w.println(line);
                    w.flush();
                    ok[0] = !w.checkError();
                }
            } catch (Throwable ignored) {
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Thread t = new Thread(r, "lan-write");
            t.setDaemon(true);
            t.start();
            try {
                t.join();
            } catch (InterruptedException ignored) {
            }
        } else {
            r.run();
        }
        return ok[0];
    }

    // ==================== 附近玩家（UDP 发现） ====================

    public static final class Peer {
        public final String addr;
        public String name;
        public boolean busy;
        long seen;

        Peer(String addr) {
            this.addr = addr;
            this.name = addr;
        }
    }

    /**
     * 手动直连用的伪 Peer：不走 UDP 发现，addr 可写成 "主机:端口"（只写 IP 则用默认端口 28633）。
     * 广播发现不可达时（例如两台设备处于不同网段），用手动地址直连。
     */
    public static Peer manualPeer(String addr) {
        Peer p = new Peer(addr);
        p.name = addr;
        p.busy = false;
        return p;
    }

    /** 把 "host" / "host:port" 解析成 {host, port}；IPv6（含多个冒号）不拆，按默认端口处理。 */
    public static Object[] parseAddr(String addr) {
        String host = addr == null ? "" : addr.trim();
        int port = PORT;
        int ci = host.lastIndexOf(':');
        if (ci > 0 && host.indexOf(':') == ci) {
            try {
                int v = Integer.parseInt(host.substring(ci + 1));
                if (v > 0 && v < 65536) {
                    return new Object[]{host.substring(0, ci), v};
                }
            } catch (Exception ignored) {
            }
        }
        return new Object[]{host, port};
    }

    public interface Listener {
        /** 附近玩家列表有变化（主线程回调）。 */
        void onPeersChanged();

        /** 收到别人的邀请（主线程回调）；需要用户决定 accept() / reject()。 */
        void onInvite(Invite inv);
    }

    /** 对方发来的邀请；accept() 成功后 Net.session 可用。 */
    public static final class Invite {
        public String from = "", addr = "";
        public int game, rule, size;
        public String key = "";
        public boolean renju;
        public String sid = "";
        private Socket socket;
        private BufferedReader in;
        private PrintWriter out;
        private boolean answered;

        /** 接受邀请：回包并建立会话。返回 true 表示会话已建立（Net.session 已就绪）。 */
        public boolean accept() {
            synchronized (this) {
                if (answered) return false;
                answered = true;
            }
            try {
                socket.setSoTimeout(0);
                JSONObject a = msg("accept");
                a.put("you", 2);
                a.put("name", deviceName());
                // 注意：accept() 由弹窗按钮在主线程调用，socket 写必须走 writeLine（后台线程）
                if (!writeLine(out, a.toString())) throw new Exception("write failed");
            } catch (Throwable e) {
                busy = false;
                closeAsync(socket);
                return false;
            }
            Session s = new Session();
            s.socket = socket;
            s.in = in;
            s.out = out;
            s.game = game;
            s.key = key;
            s.rule = rule;
            s.size = size;
            s.renju = renju;
            s.mySide = 2;
            s.peer = from;
            s.sid = sid;
            s.hostSide = true;
            s.peerHost = addr;
            s.peerPort = PORT;
            session = s;
            busy = true;
            return true;
        }

        public void reject() {
            synchronized (this) {
                if (answered) return;
                answered = true;
            }
            writeLine(out, msg("reject").toString());
            busy = false;
            closeAsync(socket);
        }
    }

    private static final Map<String, Peer> PEERS = new HashMap<>();
    private static final Map<String, Long> MUTE = new HashMap<>();
    private static volatile boolean nearbyOn;
    private static DatagramSocket udp;
    private static ServerSocket server;
    private static Listener listener;

    public static void mute(String addr, long ms) {
        synchronized (MUTE) {
            MUTE.put(addr, System.currentTimeMillis() + ms);
        }
    }

    public static boolean isMuted(String addr) {
        synchronized (MUTE) {
            Long t = MUTE.get(addr);
            return t != null && System.currentTimeMillis() < t;
        }
    }

    public static List<Peer> peers() {
        synchronized (LOCK) {
            List<Peer> out = new ArrayList<>(PEERS.values());
            Collections.sort(out, new Comparator<Peer>() {
                @Override
                public int compare(Peer a, Peer b) {
                    return String.valueOf(a.name).compareTo(String.valueOf(b.name));
                }
            });
            return out;
        }
    }

    private static void notifyPeers() {
        final Listener l;
        synchronized (LOCK) {
            l = listener;
        }
        if (l == null) return;
        MAIN.post(() -> {
            Listener cur;
            synchronized (LOCK) {
                cur = listener;
            }
            if (cur != null) cur.onPeersChanged();
        });
    }

    /** 进入联机页面：开启附近发现（UDP 应答 + 探测 + 接受邀请的 TCP 端口）。 */
    public static void startNearby(Context ctx, Listener l) {
        synchronized (LOCK) {
            listener = l;
            if (nearbyOn) {
                notifyPeers();
                return;
            }
            nearbyOn = true;
        }
        Thread t = new Thread(() -> runNearby(), "lan-nearby");
        t.setDaemon(true);
        t.start();
    }

    public static void setListener(Listener l) {
        synchronized (LOCK) {
            listener = l;
        }
    }

    /** 离开联机页面：停止发现并释放端口。 */
    public static void stopNearby() {
        DatagramSocket u;
        ServerSocket s;
        boolean keepTcp;
        synchronized (LOCK) {
            nearbyOn = false;
            listener = null;
            u = udp;
            udp = null;
            Session act = session;
            keepTcp = act != null && !act.closed && act.hostSide;
            if (keepTcp) {
                s = null;          // 保留 server：对局中还要靠它接受对方重连
            } else {
                s = server;
                server = null;
            }
            PEERS.clear();
        }
        closeAsync(u);
        if (!keepTcp) closeAsync(s);
    }

    private static boolean isSelf(String addr) {
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (!ni.isUp()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress a = ia.getAddress();
                    if (a != null && a.getHostAddress().equals(addr)) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static String hereMsg() {
        JSONObject o = msg("here");
        try {
            o.put("name", deviceName());
            o.put("busy", busy);
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    private static void runNearby() {
        DatagramSocket u = null;
        ServerSocket ss = null;
        // 绑定 UDP：收 probe、回 here、收 here
        try {
            u = new DatagramSocket(null);
            u.setReuseAddress(true);
            u.setBroadcast(true);
            u.bind(new InetSocketAddress(PORT));
            u.setSoTimeout(400);
        } catch (Throwable e) {
            u = null;
        }
        // 绑定 TCP：接收邀请
        try {
            ss = new ServerSocket();
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(PORT));
        } catch (Throwable e) {
            ss = null;
        }
        synchronized (LOCK) {
            if (!nearbyOn) {
                closeQuiet(u);
                closeQuiet(ss);
                return;
            }
            udp = u;
            server = ss;
        }
        if (ss != null) {
            final ServerSocket fss = ss;
            Thread at = new Thread(() -> acceptLoop(fss), "lan-accept");
            at.setDaemon(true);
            at.start();
        }
        Thread pt = new Thread(() -> probeLoop(), "lan-probe");
        pt.setDaemon(true);
        pt.start();
        if (u == null) return;
        final DatagramSocket fu = u;
        byte[] buf = new byte[1024];
        while (true) {
            synchronized (LOCK) {
                if (!nearbyOn || udp != fu) break;
            }
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                fu.receive(p);
                JSONObject o = new JSONObject(new String(p.getData(), 0, p.getLength(), UTF8));
                String t = o.optString("t");
                if ("probe".equals(t)) {
                    byte[] d = hereMsg().getBytes(UTF8);
                    fu.send(new DatagramPacket(d, d.length, p.getAddress(), p.getPort()));
                } else if ("here".equals(t)) {
                    String addr = p.getAddress().getHostAddress();
                    if (isSelf(addr)) continue;
                    boolean changed = false;
                    synchronized (LOCK) {
                        Peer peer = PEERS.get(addr);
                        if (peer == null) {
                            peer = new Peer(addr);
                            PEERS.put(addr, peer);
                            changed = true;
                        }
                        String nm = o.optString("name", addr);
                        boolean bs = o.optBoolean("busy", false);
                        if (!nm.equals(peer.name) || bs != peer.busy) changed = true;
                        peer.name = nm;
                        peer.busy = bs;
                        peer.seen = System.currentTimeMillis();
                    }
                    if (changed) notifyPeers();
                }
            } catch (Throwable ignored) {
                // 超时 / 单包异常，继续
            }
        }
    }

    private static List<InetAddress> broadcastTargets() {
        List<InetAddress> out = new ArrayList<>();
        try {
            out.add(InetAddress.getByName("255.255.255.255"));
        } catch (Throwable ignored) {
        }
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    if (ia != null && ia.getBroadcast() != null && ia.getAddress() instanceof Inet4Address)
                        out.add(ia.getBroadcast());
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void probeLoop() {
        final byte[] probe;
        try {
            probe = msg("probe").toString().getBytes(UTF8);
        } catch (Throwable e) {
            return;
        }
        while (true) {
            DatagramSocket u;
            synchronized (LOCK) {
                if (!nearbyOn) break;
                u = udp;
            }
            if (u != null) {
                for (InetAddress a : broadcastTargets()) {
                    try {
                        u.send(new DatagramPacket(probe, probe.length, a, PORT));
                    } catch (Throwable ignored) {
                    }
                }
            }
            try {
                Thread.sleep(700);
            } catch (InterruptedException e) {
                break;
            }
            boolean changed = false;
            long now = System.currentTimeMillis();
            synchronized (LOCK) {
                Iterator<Map.Entry<String, Peer>> it = PEERS.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<String, Peer> en = it.next();
                    if (now - en.getValue().seen > 3500) {
                        it.remove();
                        changed = true;
                    }
                }
            }
            if (changed) notifyPeers();
        }
    }

    private static void acceptLoop(ServerSocket ss) {
        while (true) {
            synchronized (LOCK) {
                // 注意：不再看 nearbyOn——对局进行中会停掉“发现”，但必须留着端口等对方重连
                if (server != ss) break;
            }
            try {
                final Socket c = ss.accept();
                Thread h = new Thread(() -> handleConn(c), "lan-conn");
                h.setDaemon(true);
                h.start();
            } catch (Throwable e) {
                synchronized (LOCK) {
                    if (!nearbyOn || server != ss) break;
                }
                try {
                    Thread.sleep(150);
                } catch (InterruptedException ie) {
                    break;
                }
            }
        }
    }

    /** 别人连上我们的 TCP：读第一行，只有 invite 才处理。 */
    /** 收到对方的“重连”请求：确认是同一局，就把新连接装上，交给对局页校验局面。 */
    private static void onResumeIncoming(Socket c, BufferedReader in, PrintWriter out, JSONObject o) {
        Session s;
        synchronized (LOCK) {
            s = session;
        }
        String sid = o.optString("sid", "");
        if (s == null || s.ended || sid.isEmpty() || !sid.equals(s.sid)) {
            writeLine(out, msg("resume_no").toString());
            closeAsync(c);
            return;
        }
        try {
            c.setTcpNoDelay(true);
            c.setSoTimeout(0);
        } catch (Throwable ignored) {
        }
        s.install(c, in, out);
        Session.ResumeCb cb = s.resumeCb;
        if (cb == null) {
            writeLine(out, msg("resume_no").toString());
            closeAsync(c);
            return;
        }
        final int n = o.optInt("n", -1);
        final String h = o.optString("h", "");
        MAIN.post(() -> cb.onResumed(n, h, true));
    }

    /**
     * 客户端主动重连一次：连上对方端口、发 resume，成功后把新 socket 装进会话。
     * 返回 true 表示连接已替换，调用方要重启读线程等对方的 resume_ok。
     */
    public static boolean resumeConnect(Session s, int n, String h) {
        if (s == null || s.ended) return false;
        if (s.peerHost == null || s.peerHost.isEmpty()) return false;
        Socket c = null;
        try {
            c = new Socket();
            c.connect(new InetSocketAddress(s.peerHost, s.peerPort), 3000);
            c.setTcpNoDelay(true);
            c.setSoTimeout(15000);
            BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), UTF8));
            PrintWriter out = new PrintWriter(c.getOutputStream(), true);
            JSONObject q = msg("resume");
            q.put("sid", s.sid);
            q.put("n", n);
            q.put("h", h);
            if (!writeLine(out, q.toString())) throw new Exception("write failed");
            c.setSoTimeout(0);
            s.install(c, in, out);
            return true;
        } catch (Throwable e) {
            closeAsync(c);
            return false;
        }
    }

    private static void handleConn(final Socket c) {
        try {
            c.setTcpNoDelay(true);
            c.setSoTimeout(20000);
            BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), UTF8));
            PrintWriter out = new PrintWriter(c.getOutputStream(), true);
            String line = in.readLine();
            if (line == null) {
                closeAsync(c);
                return;
            }
            JSONObject o = new JSONObject(line);
            String t0 = o.optString("t");
            if ("resume".equals(t0)) {
                onResumeIncoming(c, in, out, o);
                return;
            }
            if (!"invite".equals(t0)) {
                closeAsync(c);
                return;
            }
            final String addr = c.getInetAddress().getHostAddress();
            if (isMuted(addr)) {
                out.println(msg("reject").toString());
                out.flush();
                closeAsync(c);
                return;
            }
            final Invite inv = new Invite();
            inv.from = o.optString("from", addr);
            inv.addr = addr;
            inv.game = o.optInt("game", GAME_GOMOKU);
            inv.key = o.optString("key", "");
            inv.rule = o.optInt("rule", 0);
            inv.size = o.optInt("size", 0);
            inv.renju = o.optBoolean("renju", false);
            android.util.Log.d("LN", "conn invite from=" + inv.from + " addr=" + addr + " game=" + inv.game + " busy=" + busy);
            boolean acceptedOrBusy;
            final Listener l;
            synchronized (LOCK) {
                acceptedOrBusy = busy;
                l = listener;
            }
            if (acceptedOrBusy || l == null) {
                android.util.Log.d("LN", "conn reply busy (l=" + (l != null) + ")");
                out.println(msg("busy").toString());
                out.flush();
                closeAsync(c);
                return;
            }
            busy = true; // 占位：对话框等待期间不允许其他人再邀请
            inv.socket = c;
            inv.in = in;
            inv.out = out;
            MAIN.post(() -> {
                Listener cur;
                synchronized (LOCK) {
                    cur = listener;
                }
                if (cur == null) {
                    inv.reject();
                    return;
                }
                cur.onInvite(inv);
            });
        } catch (Throwable e) {
            closeAsync(c);
            busy = false;
        }
    }

    // ==================== 发起邀请 ====================

    public interface InviteCb {
        void onAccepted(Session s);

        void onBusy();

        void onRejected();

        void onError(String msg);
    }

    private static volatile Socket inviteSocket;
    private static volatile boolean invitePending;

    /** 向附近某台设备发起邀请（携带棋种与规则）。成功接受后 Net.session 就绪。 */
    public static void invite(final String addr, final int game, final String key, final int rule,
                              final int size, final boolean renju, final InviteCb cb) {
        synchronized (LOCK) {
            if (busy) {
                MAIN.post(cb::onBusy);
                return;
            }
            busy = true;
            invitePending = true;
        }
        Thread t = new Thread(() -> {
            Socket s = null;
            try {
                s = new Socket();
                inviteSocket = s;
                Object[] hp = parseAddr(addr);
                s.connect(new InetSocketAddress((String) hp[0], (Integer) hp[1]), 5000);
                android.util.Log.d("LN", "invite connected " + addr);
                s.setTcpNoDelay(true);
                s.setSoTimeout(120000);
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF8));
                PrintWriter out = new PrintWriter(s.getOutputStream(), true);
                final String sid = Long.toHexString(System.nanoTime())
                        + Integer.toHexString((int) (Math.random() * 0x7fffffff));
                JSONObject q = msg("invite");
                q.put("from", deviceName());
                q.put("sid", sid);
                q.put("game", game);
                q.put("key", key);
                q.put("rule", rule);
                q.put("size", size);
                q.put("renju", renju);
                out.println(q.toString());
                out.flush();
                String line = in.readLine();
                android.util.Log.d("LN", "invite reply: " + line);
                if (line == null) throw new Exception("closed");
                JSONObject r = new JSONObject(line);
                String rt = r.optString("t");
                if ("accept".equals(rt)) {
                    synchronized (LOCK) {
                        invitePending = false;
                        inviteSocket = null;
                    }
                    s.setSoTimeout(0);
                    Session sess = new Session();
                    sess.socket = s;
                    sess.in = in;
                    sess.out = out;
                    sess.game = game;
                    sess.key = key;
                    sess.rule = rule;
                    sess.size = size;
                    sess.renju = renju;
                    sess.mySide = 1;
                    sess.peer = r.optString("name", addr);
                    sess.sid = sid;
                    sess.hostSide = false;
                    sess.peerHost = (String) hp[0];
                    sess.peerPort = (Integer) hp[1];
                    session = sess;
                    busy = true;
                    android.util.Log.d("LN", "invite accepted, mySide=1 peer=" + sess.peer);
                    MAIN.post(() -> cb.onAccepted(sess));
                } else {
                    endInvite();
                    closeAsync(s);
                    if ("busy".equals(rt)) MAIN.post(cb::onBusy);
                    else MAIN.post(cb::onRejected);
                }
            } catch (Throwable e) {
                android.util.Log.d("LN", "invite error: " + e);
                endInvite();
                closeAsync(s);
                MAIN.post(() -> cb.onError(String.valueOf(e.getMessage())));
            }
        }, "lan-invite");
        t.setDaemon(true);
        t.start();
    }

    private static void endInvite() {
        synchronized (LOCK) {
            if (invitePending) {
                invitePending = false;
                busy = false;
            }
            inviteSocket = null;
        }
    }

    /** 取消尚未被接受的邀请。 */
    public static void cancelInvite() {
        Socket s;
        synchronized (LOCK) {
            s = inviteSocket;
            invitePending = false;
            inviteSocket = null;
            if (session == null) busy = false;
        }
        if (s != null) {
            try {
                writeLine(new PrintWriter(s.getOutputStream(), true), msg("cancel").toString());
            } catch (Throwable ignored) {
            }
            closeAsync(s);
        }
    }
}