package com.lean.board.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;

import com.lean.board.PlayActivity;
import com.lean.board.R;
import com.lean.board.gomoku.GomokuGame;
import com.lean.board.net.Net;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Socket;

/** 1.0.4：附近玩家邀请联机（新 Net）+ 步步同步 + 数据异常（改存档/非法步）校验。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class Round13LanTest {

    static void pump(long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(15);
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    static Socket connect() throws Exception {
        for (int i = 0; i < 40; i++) {
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress("127.0.0.1", Net.PORT), 300);
                return s;
            } catch (Exception e) {
                Thread.sleep(120);
            }
        }
        throw new AssertionError("nearby TCP 端口未就绪");
    }

    @Test
    public void inviteMoveSyncAndTamperDetected() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Net.busy = false;
        Net.session = null;
        final Net.Invite[] got = new Net.Invite[1];
        Net.startNearby(app, new Net.Listener() {
            @Override
            public void onPeersChanged() {
            }

            @Override
            public void onInvite(Net.Invite inv) {
                got[0] = inv;
            }
        });
        Socket cli = connect();
        cli.setSoTimeout(8000);
        BufferedReader in = new BufferedReader(new InputStreamReader(cli.getInputStream(), "UTF-8"));
        PrintWriter out = new PrintWriter(cli.getOutputStream(), true);
        out.println("{\"t\":\"invite\",\"from\":\"tester\",\"game\":0,\"key\":\"\",\"rule\":0,\"size\":0,\"renju\":false}");
        pump(500);
        assertNotNull("应收到邀请", got[0]);
        assertEquals("tester", got[0].from);
        assertEquals(Net.GAME_GOMOKU, got[0].game);
        assertTrue("接受邀请应成功", got[0].accept());
        String reply = in.readLine();
        assertNotNull(reply);
        JSONObject r = new JSONObject(reply);
        assertEquals("accept", r.optString("t"));
        assertEquals(2, r.optInt("you"));
        assertNotNull(Net.session);
        assertEquals(2, Net.session.mySide);
        assertEquals(Net.GAME_GOMOKU, Net.session.game);

        Intent it = new Intent(app, PlayActivity.class);
        it.putExtra("game", 0);
        it.putExtra("mode", PlayActivity.MODE_LAN);
        it.putExtra("side", 1);
        it.putExtra("diff", 1);
        it.putExtra("renju", false);
        ActivityController<PlayActivity> ac = Robolectric.buildActivity(PlayActivity.class, it).setup();
        PlayActivity act = ac.get();
        pump(300);
        assertFalse("联机对局页不应一进来就 finish", act.isFinishing());

        Field f = PlayActivity.class.getDeclaredField("gg");
        f.setAccessible(true);
        GomokuGame gg = (GomokuGame) f.get(act);

        // 对方（先手黑）走 (7,7)，n=0：应被接受并同步到本地棋局
        out.println("{\"t\":\"move\",\"n\":0,\"fr\":0,\"fc\":0,\"tr\":7,\"tc\":7,\"h\":\"\"}");
        pump(500);
        assertEquals("对方第一手应落盘", GomokuGame.BLACK, gg.board[7][7]);
        assertEquals(1, gg.history.size());

        // 我方（白）走 (7,8)：应发出一条带序号与指纹的 move
        Method om = PlayActivity.class.getDeclaredMethod("onBoardMove", int.class, int.class, int.class, int.class);
        om.setAccessible(true);
        om.invoke(act, 0, 0, 7, 8);
        pump(200);
        assertEquals(GomokuGame.WHITE, gg.board[7][8]);
        cli.setSoTimeout(3000);
        String sent = in.readLine();
        assertNotNull("本地走子应同步给对方", sent);
        JSONObject so = new JSONObject(sent);
        assertEquals("move", so.optString("t"));
        assertEquals(1, so.optInt("n"));
        assertEquals(7, so.optInt("tr"));
        assertEquals(8, so.optInt("tc"));
        assertFalse("应带局面指纹", so.optString("h").isEmpty());

        // 对方发来一手带错误指纹的“合法着”→ 数据异常
        out.println("{\"t\":\"move\",\"n\":2,\"fr\":0,\"fc\":0,\"tr\":7,\"tc\":6,\"h\":\"deadbeef\"}");
        pump(600);
        // 弹窗已统一为 GlassDialog（自带布局的 Dialog），不能再按系统 AlertDialog 断言
        android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull("应弹出数据异常提示", d);
        assertTrue(d.isShowing());
        assertTrue("应为玻璃弹窗", d instanceof com.lean.board.GlassDialog);
        assertNull("数据异常后会话应清空", Net.session);
        assertFalse(Net.busy);

        ac.pause().stop().destroy();
        try {
            cli.close();
        } catch (Exception ignored) {
        }
        Net.stopNearby();
    }

    /** 手动地址直连（虚拟机 NAT 经宿主端口映射）："host:port" 必须按显式端口连接并可完成邀请握手。 */
    @Test
    public void manualAddrInviteUsesExplicitPort() throws Exception {
        Net.busy = false;
        Net.session = null;
        final java.net.ServerSocket ss = new java.net.ServerSocket(0, 1,
                java.net.InetAddress.getByName("127.0.0.1"));
        final int port = ss.getLocalPort();
        final String[] seen = new String[1];
        Thread srv = new Thread(() -> {
            try (Socket c = ss.accept()) {
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                PrintWriter w = new PrintWriter(c.getOutputStream(), true);
                seen[0] = r.readLine();
                w.println("{\"t\":\"accept\",\"name\":\"vm2\"}");
                Thread.sleep(1500);
            } catch (Exception ignored) {
            }
        });
        srv.setDaemon(true);
        srv.start();

        final Net.Session[] got = new Net.Session[1];
        Net.Peer mp = Net.manualPeer("127.0.0.1:" + port);
        assertEquals("127.0.0.1:" + port, mp.addr);
        Net.invite(mp.addr, Net.GAME_GOMOKU, "", 0, 0, false, new Net.InviteCb() {
            @Override
            public void onAccepted(Net.Session s) {
                got[0] = s;
            }

            @Override
            public void onBusy() {
            }

            @Override
            public void onRejected() {
            }

            @Override
            public void onError(String msg) {
            }
        });
        pump(1500);
        assertNotNull("手动地址应连上显式端口并收到 accept", got[0]);
        assertNotNull(seen[0]);
        JSONObject q = new JSONObject(seen[0]);
        assertEquals("invite", q.optString("t"));
        assertEquals(Net.GAME_GOMOKU, q.optInt("game"));
        assertEquals("vm2", got[0].peer);
        assertEquals(1, got[0].mySide);

        got[0].close();
        Net.busy = false;
        Net.session = null;
        ss.close();
    }
}