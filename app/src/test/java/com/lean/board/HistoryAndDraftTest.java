package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;

import com.lean.board.board.GoGame;
import com.lean.board.mini.MiniStore;
import com.lean.board.mini.Minesweeper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.util.List;

/** 棋类历史/回放、2048 与扫雷草稿、胜负记录的回归测试。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class HistoryAndDraftTest {

    private static void pump(Activity a) {
        View decor = a.getWindow().getDecorView();
        int w = 1080, h = 2340;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(bmp));
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    @Test
    public void historyStoreRoundTrip() {
        Context app = RuntimeEnvironment.getApplication();
        HistoryStore.clear(app);

        HistoryStore.Entry e = new HistoryStore.Entry();
        e.kind = "go";
        e.mode = 1;
        e.side = 1;
        e.winner = 1;
        e.size = 0;
        e.rule = 0;
        e.diff = 1;
        e.sec = 12;
        e.at = 1700000000000L;
        e.moves.add(new int[]{3, 3, 3, 3});
        e.moves.add(new int[]{4, 4, 4, 4});
        HistoryStore.add(app, e);

        List<HistoryStore.Entry> list = HistoryStore.list(app);
        assertEquals(1, list.size());
        HistoryStore.Entry r = list.get(0);
        assertEquals("go", r.kind);
        assertEquals(1, r.winner);
        assertEquals(2, r.moves.size());
        assertEquals(4, r.moves.get(1)[1]);
        assertNotNull(HistoryStore.get(app, 0));
        assertNull(HistoryStore.get(app, 5));
    }

    @Test
    public void draft2048RoundTripAndClear() {
        Context app = RuntimeEnvironment.getApplication();
        MiniStore.clear2048Draft(app);
        assertNull(MiniStore.load2048Draft(app));

        int[][] board = new int[4][4];
        board[0][0] = 2048;
        board[1][1] = 128;
        MiniStore.save2048Draft(app, board, 300, 2048, 1, 45);
        MiniStore.Draft2048 d = MiniStore.load2048Draft(app);
        assertNotNull(d);
        assertEquals(300, d.score);
        assertEquals(2048, d.tile);
        assertEquals(1, d.won);
        assertEquals(45, d.sec);
        assertEquals(2048, d.board[0][0]);
        assertEquals(128, d.board[1][1]);
        MiniStore.clear2048Draft(app);
        assertNull(MiniStore.load2048Draft(app));
    }

    @Test
    public void draftMinesweeperRoundTrip() {
        Context app = RuntimeEnvironment.getApplication();
        MiniStore.clearMsDraft(app);
        assertNull(MiniStore.loadMsDraft(app));

        Minesweeper m = new Minesweeper(9, 9, 10);
        m.reveal(4, 4);
        MiniStore.DraftMs d = new MiniStore.DraftMs();
        d.level = 0;
        d.rows = m.rows;
        d.cols = m.cols;
        d.mines = m.mines;
        d.started = m.started ? 1 : 0;
        d.over = m.over ? 1 : 0;
        d.win = m.win ? 1 : 0;
        d.opened = m.opened;
        d.sec = 30;
        d.mine = m.mine;
        d.open = m.open;
        d.flag = m.flag;
        d.adj = m.adj;
        MiniStore.saveMsDraft(app, d);

        MiniStore.DraftMs back = MiniStore.loadMsDraft(app);
        assertNotNull(back);
        assertEquals(9, back.rows);
        assertEquals(10, back.mines);
        assertTrue(back.started == 1);
        assertEquals(m.opened, back.opened);
        assertTrue(back.open[4][4]);
        MiniStore.clearMsDraft(app);
        assertNull(MiniStore.loadMsDraft(app));
    }

    @Test
    public void minesweeperRecordsWinAndLossBestOnlyWins() {
        Context app = RuntimeEnvironment.getApplication();
        MiniStore.clearMsDraft(app);
        // 清空历史便于断言
        app.getSharedPreferences("mini_stats", Context.MODE_PRIVATE).edit().remove("rms").apply();

        Minesweeper win = new Minesweeper(9, 9, 1);
        win.reveal(4, 4);
        for (int r = 0; r < 9; r++)
            for (int c = 0; c < 9; c++)
                if (!win.mine[r][c] && !win.open[r][c]) win.reveal(r, c);
        assertTrue(win.over);
        assertTrue(win.win);
        MiniStore.addMs(app, 0, 20, true);

        Minesweeper lose = new Minesweeper(9, 9, 10);
        lose.reveal(4, 4);
        int mr = -1, mc = -1;
        for (int r = 0; r < 9 && mr < 0; r++)
            for (int c = 0; c < 9 && mc < 0; c++)
                if (lose.mine[r][c]) { mr = r; mc = c; }
        lose.reveal(mr, mc);
        assertTrue(lose.over);
        assertFalse(lose.win);
        MiniStore.addMs(app, 0, 99, false);

        List<MiniStore.Rec> list = MiniStore.listMs(app);
        assertEquals(2, list.size());
        assertEquals(0, list.get(0).result); // 最新插入在首位：失败记录
        assertEquals(1, list.get(1).result);
        assertEquals(20, MiniStore.bestMs(app, 0)); // 最佳只算胜利
    }

    @Test
    public void minesweeperWinDetectionOnForcedBoard() {
        Minesweeper m = new Minesweeper(9, 9, 1);
        m.reveal(4, 4);
        for (int r = 0; r < 9; r++)
            for (int c = 0; c < 9; c++)
                if (!m.mine[r][c] && !m.open[r][c]) m.reveal(r, c);
        assertTrue("all safe cells opened should win", m.win);
        assertTrue(m.over);
    }

    @Test
    public void historyAndReplayActivitiesSmoke() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        HistoryStore.clear(app);

        GoGame gg = new GoGame(9);
        assertTrue(gg.play(2, 2, 2, 2));
        assertTrue(gg.play(3, 3, 3, 3));
        HistoryStore.Entry e = new HistoryStore.Entry();
        e.kind = "go";
        e.mode = 0;
        e.side = 1;
        e.winner = 1;
        e.size = 0;
        e.rule = 0;
        e.diff = 1;
        e.sec = 8;
        e.at = System.currentTimeMillis();
        e.moves.add(new int[]{2, 2, 2, 2});
        e.moves.add(new int[]{3, 3, 3, 3});
        HistoryStore.add(app, e);

        HistoryActivity ha = Robolectric.buildActivity(HistoryActivity.class).setup().get();
        pump(ha);

        ReplayActivity ra = Robolectric.buildActivity(ReplayActivity.class,
                new Intent(app, ReplayActivity.class).putExtra("index", 0)).setup().get();
        pump(ra);
        int step = (int) field(ra, "step");
        assertEquals(0, step);
        View board = (View) field(ra, "board");
        assertNotNull(board);
    }

    @Test
    public void settingsAndAboutBackReturnToProfileTab() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        pump(a);

        java.lang.reflect.Method showSettings = MainActivity.class.getDeclaredMethod("showSettings");
        showSettings.setAccessible(true);
        showSettings.invoke(a);
        a.onBackPressed();
        assertEquals(0, (int) field(a, "page"));
        assertEquals(3, (int) field(a, "tab"));

        java.lang.reflect.Method showAbout = MainActivity.class.getDeclaredMethod("showAbout");
        showAbout.setAccessible(true);
        showAbout.invoke(a);
        a.onBackPressed();
        assertEquals(0, (int) field(a, "page"));
        assertEquals(3, (int) field(a, "tab"));
    }
}
