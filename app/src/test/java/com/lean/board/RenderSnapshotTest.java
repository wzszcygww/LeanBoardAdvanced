package com.lean.board;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import com.lean.board.board.SquareActivity;
import com.lean.board.board.SquareFactory;
import com.lean.board.board.SquareGame;
import com.lean.board.board.SquareSave;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/** NATIVE 图形模式真渲染截图（仅本地核对用，输出到 /tmp/shots）。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderSnapshotTest {

    private static void shot(Activity a, String name) throws Exception {
        View decor = a.getWindow().getDecorView();
        int w = 1080, h = 2340;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(bmp));
        File dir = new File(System.getProperty("java.io.tmpdir"), "shots");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, name + ".png");
        try (FileOutputStream o = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        System.out.println("SHOT " + f + " " + f.length());
    }

    private static void saveBoard(Context app, String key, int mode, int side, int[][] moves) throws Exception {
        SquareGame g = SquareFactory.create(key, 0, 0);
        int rows = g.rows(), cols = g.cols();
        int[][] bd = new int[rows][cols];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) bd[r][c] = g.at(r, c);
        for (int[] m : moves) bd[m[0]][m[1]] = m[2];
        SquareSave.save(app, key, SquareSave.make(key, 0, 0, 1, side, mode, moves.length, 1, false, 0, bd));
    }

    private static Object field(Object o, String name) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    @Test
    public void renderAll() throws Exception {
        Context app = RuntimeEnvironment.getApplication();

        // 主界面 浅/深
        shot(Robolectric.buildActivity(MainActivity.class).setup().get(), "main_light");
        Settings.setTheme(app, Settings.THEME_DARK);
        shot(Robolectric.buildActivity(MainActivity.class).setup().get(), "main_dark");
        Settings.setTheme(app, Settings.THEME_LIGHT);

        // 围棋（落几颗子）浅/深/翻转
        saveBoard(app, "go", 0, 1, new int[][]{{2, 2, 1}, {2, 3, 2}, {3, 3, 1}, {4, 4, 2}, {3, 4, 1}});
        Intent go = new Intent(app, SquareActivity.class).putExtra("key", "go").putExtra("resume", true);
        shot(Robolectric.buildActivity(SquareActivity.class, go).setup().get(), "go_light");
        Settings.setTheme(app, Settings.THEME_DARK);
        shot(Robolectric.buildActivity(SquareActivity.class, go).setup().get(), "go_dark");
        Settings.setTheme(app, Settings.THEME_LIGHT);

        saveBoard(app, "go", 0, 2, new int[][]{{2, 2, 1}, {2, 3, 2}, {3, 3, 1}});
        shot(Robolectric.buildActivity(SquareActivity.class, go).setup().get(), "go_flipped");

        // 跳棋 浅/深
        saveBoard(app, "checkers", 0, 1, new int[][]{});
        Intent ck = new Intent(app, SquareActivity.class).putExtra("key", "checkers").putExtra("resume", true);
        shot(Robolectric.buildActivity(SquareActivity.class, ck).setup().get(), "checkers_light");
        Settings.setTheme(app, Settings.THEME_DARK);
        shot(Robolectric.buildActivity(SquareActivity.class, ck).setup().get(), "checkers_dark");
        Settings.setTheme(app, Settings.THEME_LIGHT);

        // 国际象棋 / 斗兽棋 / 军棋
        for (String k : new String[]{"chess", "jungle", "junqi"}) {
            saveBoard(app, k, 0, 1, new int[][]{});
            Intent it = new Intent(app, SquareActivity.class).putExtra("key", k).putExtra("resume", true);
            shot(Robolectric.buildActivity(SquareActivity.class, it).setup().get(), k + "_light");
        }
        // 设置页
        MainActivity set = Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Method showSettings = MainActivity.class.getDeclaredMethod("showSettings");
        showSettings.setAccessible(true);
        showSettings.invoke(set);
        shot(set, "settings_light");

        // 象棋（翻转）
        Intent xq = new Intent(app, PlayActivity.class).putExtra("game", 1).putExtra("mode", 0)
                .putExtra("side", 1).putExtra("diff", 0);
        shot(Robolectric.buildActivity(PlayActivity.class, xq).setup().get(), "xiangqi_flipped");

        // 五子棋
        Intent gk = new Intent(app, PlayActivity.class).putExtra("game", 0).putExtra("mode", 1).putExtra("diff", 0);
        shot(Robolectric.buildActivity(PlayActivity.class, gk).setup().get(), "gomoku");

        // 2048 浅/深
        shot(Robolectric.buildActivity(com.lean.board.mini.Game2048Activity.class).setup().get(), "2048_light");

        // 棋类历史 + 演示回放
        HistoryStore.clear(app);
        HistoryStore.Entry he = new HistoryStore.Entry();
        he.kind = "go";
        he.mode = 0;
        he.side = 1;
        he.winner = 1;
        he.size = 0;
        he.rule = 0;
        he.diff = 1;
        he.sec = 8;
        he.at = System.currentTimeMillis();
        he.moves.add(new int[]{2, 2, 2, 2});
        he.moves.add(new int[]{3, 3, 3, 3});
        he.moves.add(new int[]{4, 4, 4, 4});
        HistoryStore.add(app, he);
        shot(Robolectric.buildActivity(HistoryActivity.class).setup().get(), "history");
        Intent rp = new Intent(app, ReplayActivity.class).putExtra("index", 0);
        ReplayActivity ra = Robolectric.buildActivity(ReplayActivity.class, rp).setup().get();
        shot(ra, "replay");
        java.lang.reflect.Method jump = ReplayActivity.class.getDeclaredMethod("jump", int.class);
        jump.setAccessible(true);
        jump.invoke(ra, 3);
        shot(ra, "replay_end");

        // r6：五子棋 / 象棋 / 跳棋回放使用对局时的真实棋盘
        HistoryStore.Entry hg = new HistoryStore.Entry();
        hg.kind = "gomoku"; hg.mode = 0; hg.side = 1; hg.winner = 1; hg.sec = 20; hg.at = System.currentTimeMillis();
        hg.moves.add(new int[]{7, 7}); hg.moves.add(new int[]{7, 8});
        hg.moves.add(new int[]{8, 8}); hg.moves.add(new int[]{8, 7});
        hg.moves.add(new int[]{9, 9}); hg.moves.add(new int[]{9, 8});
        HistoryStore.add(app, hg);
        HistoryStore.Entry hx = new HistoryStore.Entry();
        hx.kind = "xiangqi"; hx.mode = 0; hx.side = 1; hx.winner = 1; hx.sec = 20; hx.at = System.currentTimeMillis();
        hx.moves.add(new int[]{6, 0, 5, 0}); hx.moves.add(new int[]{3, 0, 4, 0});
        hx.moves.add(new int[]{7, 1, 7, 4}); hx.moves.add(new int[]{2, 1, 2, 4});
        HistoryStore.add(app, hx);
        HistoryStore.Entry hc = new HistoryStore.Entry();
        hc.kind = "checkers"; hc.mode = 0; hc.side = 1; hc.winner = 1; hc.size = 0; hc.rule = 0;
        hc.sec = 20; hc.at = System.currentTimeMillis();
        hc.moves.add(new int[]{13, 7, 12, 7}); hc.moves.add(new int[]{3, 7, 4, 7});
        HistoryStore.add(app, hc);
        ReplayActivity rg = Robolectric.buildActivity(ReplayActivity.class,
                new Intent(app, ReplayActivity.class).putExtra("index", 2)).setup().get();
        jump.invoke(rg, 6);
        shot(rg, "replay_gomoku");
        ReplayActivity rx = Robolectric.buildActivity(ReplayActivity.class,
                new Intent(app, ReplayActivity.class).putExtra("index", 1)).setup().get();
        jump.invoke(rx, 4);
        shot(rx, "replay_xiangqi");
        ReplayActivity rc = Robolectric.buildActivity(ReplayActivity.class,
                new Intent(app, ReplayActivity.class).putExtra("index", 0)).setup().get();
        jump.invoke(rc, 2);
        shot(rc, "replay_checkers");
        // 扫雷 浅/深（先翻开几格展示数字与标旗）
        com.lean.board.mini.MinesweeperActivity msa =
                Robolectric.buildActivity(com.lean.board.mini.MinesweeperActivity.class).setup().get();
        com.lean.board.mini.Minesweeper msGame = (com.lean.board.mini.Minesweeper) field(msa, "game");
        msGame.reveal(4, 4);
        msGame.toggleFlag(0, 0);
        msGame.toggleFlag(8, 8);
        java.lang.reflect.Method refresh = com.lean.board.mini.MinesweeperActivity.class.getDeclaredMethod("refresh");
        refresh.setAccessible(true);
        refresh.invoke(msa);
        shot(msa, "ms_light");
        Settings.setTheme(app, Settings.THEME_DARK);
        shot(Robolectric.buildActivity(com.lean.board.mini.MinesweeperActivity.class).setup().get(), "ms_dark");
        shot(Robolectric.buildActivity(com.lean.board.mini.Game2048Activity.class).setup().get(), "2048_dark");
        Settings.setTheme(app, Settings.THEME_SYSTEM);
    }
}
