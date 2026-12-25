package com.lean.board.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.lean.board.net.Net;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 断线重连的核心语义：socket 断了（closed=true）不代表这一局结束（ended=false），
 * 客户端仍然必须能重连上去；只有会话真的结束后才允许拒绝重连。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class Round21ResumeTest {

    /** 假的“监听侧”：收一行 resume，回 resume_ok，并把收到的内容交给测试。 */
    private static ServerSocket fakeHost(AtomicReference<JSONObject> seen) throws Exception {
        final ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            try {
                Socket c = ss.accept();
                BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                PrintWriter out = new PrintWriter(c.getOutputStream(), true);
                String line = in.readLine();
                if (line != null && seen != null) seen.set(new JSONObject(line));
                out.println("{\"t\":\"resume_ok\"}");
                Thread.sleep(200);
                c.close();
            } catch (Exception ignored) {
            }
        }, "fake-host");
        t.setDaemon(true);
        t.start();
        return ss;
    }

    @Test
    public void resumeWorksAfterSocketDropped() throws Exception {
        AtomicReference<JSONObject> seen = new AtomicReference<>();
        ServerSocket ss = fakeHost(seen);
        Net.Session s = new Net.Session();
        s.sid = "sid-1";
        s.peerHost = "127.0.0.1";
        s.peerPort = ss.getLocalPort();
        s.hostSide = false;
        // 关键：连接已经断过（读线程退出 / 写失败都会把 closed 置 true）
        s.closed = true;

        assertTrue("断线后必须还能重连", Net.resumeConnect(s, 7, "abc123"));
        assertNotNull(s.socket);
        assertFalse("装上新的连接后 closed 应复位", s.closed);

        JSONObject q = seen.get();
        for (int i = 0; i < 60 && q == null; i++) {   // 假 host 线程读行有延迟，等最多 3s
            Thread.sleep(50);
            q = seen.get();
        }
        assertNotNull("监听侧应收到 resume", q);
        assertEquals("resume", q.optString("t"));
        assertEquals("sid-1", q.optString("sid"));
        assertEquals(7, q.optInt("n"));
        assertEquals("abc123", q.optString("h"));
        ss.close();
    }

    @Test
    public void resumeRejectedAfterSessionEnded() throws Exception {
        ServerSocket ss = fakeHost(null);
        Net.Session s = new Net.Session();
        s.sid = "sid-2";
        s.peerHost = "127.0.0.1";
        s.peerPort = ss.getLocalPort();
        s.hostSide = false;
        s.closed = true;
        s.close();          // 会话彻底结束（对方离开 / 主动退出 / 数据异常）
        assertTrue(s.ended);
        assertFalse("会话结束后不能再重连", Net.resumeConnect(s, 1, "x"));
        ss.close();
    }

    /** 收端校验也用 ended：被邀请方会话结束后应回 resume_no 而不是装上连接。 */
    @Test
    public void incomingResumeRejectedForEndedSession() throws Exception {
        Net.busy = false;
        Net.session = null;
        Net.startNearby(org.robolectric.RuntimeEnvironment.getApplication(), new Net.Listener() {
            @Override
            public void onPeersChanged() {
            }

            @Override
            public void onInvite(Net.Invite inv) {
            }
        });
        // 等监听端口起来
        Socket c = null;
        for (int i = 0; i < 40; i++) {
            try {
                c = new Socket();
                c.connect(new java.net.InetSocketAddress("127.0.0.1", Net.PORT), 300);
                break;
            } catch (Exception e) {
                Thread.sleep(120);
            }
        }
        assertNotNull(c);
        c.close();

        Net.Session s = new Net.Session();
        s.sid = "sid-3";
        s.hostSide = true;
        s.close();
        Net.session = s;

        Socket prober = new Socket();
        prober.connect(new java.net.InetSocketAddress("127.0.0.1", Net.PORT), 800);
        prober.setSoTimeout(3000);
        BufferedReader in = new BufferedReader(new InputStreamReader(prober.getInputStream(), "UTF-8"));
        PrintWriter out = new PrintWriter(prober.getOutputStream(), true);
        out.println("{\"t\":\"resume\",\"sid\":\"sid-3\",\"n\":0,\"h\":\"x\"}");
        String reply = in.readLine();
        assertNotNull(reply);
        assertEquals("resume_no", new JSONObject(reply).optString("t"));

        prober.close();
        Net.session = null;
        Net.stopNearby();
    }
}
