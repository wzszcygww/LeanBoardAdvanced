package com.lean.board;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import com.lean.board.xiangqi.XiangqiBoardView;
import com.lean.board.xiangqi.XiangqiGame;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;

/** r10 真渲染核对：象棋被吃子托盘位置/大小、关于页与数据保存位置弹窗（仅本地核对，输出 /tmp/shots）。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Round10RenderTest {

    private static void save(Bitmap bmp, String name) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "shots");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, name + ".png");
        try (FileOutputStream o = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        System.out.println("SHOT " + f + " " + f.length());
    }

    private static void shot(Activity a, String name) throws Exception {
        View decor = a.getWindow().getDecorView();
        int w = 1080, h = 2340;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(bmp));
        save(bmp, name);
    }

    /** 残局：双方各被吃若干子（含 5 个卒一列），检查托盘是否放大且完全在棋盘之外。 */
    private static XiangqiGame midgame() {
        XiangqiGame g = new XiangqiGame();
        int[] bd = new int[90];
        int R = 0, B = 1;
        bd[0 * 9 + 4] = XiangqiGame.piece(XiangqiGame.KING, B);
        bd[0 * 9 + 3] = XiangqiGame.piece(XiangqiGame.ADVISOR, B);
        bd[2 * 9 + 4] = XiangqiGame.piece(XiangqiGame.ELEPHANT, B);
        bd[2 * 9 + 2] = XiangqiGame.piece(XiangqiGame.HORSE, B);
        bd[0 * 9 + 0] = XiangqiGame.piece(XiangqiGame.ROOK, B);
        bd[2 * 9 + 7] = XiangqiGame.piece(XiangqiGame.CANNON, B);
        for (int c = 0; c < 9; c += 2) bd[6 * 9 + c] = XiangqiGame.piece(XiangqiGame.PAWN, B); // 5 卒

        bd[9 * 9 + 4] = XiangqiGame.piece(XiangqiGame.KING, R);
        bd[9 * 9 + 3] = XiangqiGame.piece(XiangqiGame.ADVISOR, R);
        bd[9 * 9 + 2] = XiangqiGame.piece(XiangqiGame.ELEPHANT, R);
        bd[7 * 9 + 6] = XiangqiGame.piece(XiangqiGame.HORSE, R);
        bd[7 * 9 + 0] = XiangqiGame.piece(XiangqiGame.ROOK, R);
        bd[7 * 9 + 4] = XiangqiGame.piece(XiangqiGame.CANNON, R);
        bd[4 * 9 + 0] = XiangqiGame.piece(XiangqiGame.PAWN, R);
        bd[4 * 9 + 2] = XiangqiGame.piece(XiangqiGame.PAWN, R);
        bd[4 * 9 + 4] = XiangqiGame.piece(XiangqiGame.PAWN, R);
        g.board = bd;
        g.side = XiangqiGame.RED;
        return g;
    }

    @Test
    public void renderXiangqiTrays() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        int w = 1080, h = 2000;
        for (boolean flipped : new boolean[]{false, true}) {
            XiangqiBoardView v = new XiangqiBoardView(app);
            v.setGame(midgame());
            v.setFlipped(flipped);
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(bmp));
            save(bmp, flipped ? "xiangqi_tray_flipped" : "xiangqi_tray");
        }
    }

    @Test
    public void renderAboutAndStorageDialog() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Method showAbout = MainActivity.class.getDeclaredMethod("showAbout");
        showAbout.setAccessible(true);
        showAbout.invoke(a);
        shot(a, "about_r10");
        Method showStorage = MainActivity.class.getDeclaredMethod("showStorageDialog");
        showStorage.setAccessible(true);
        showStorage.invoke(a);
        Dialog d = ShadowDialog.getLatestDialog();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(1200));
        View dv = d.findViewById(android.R.id.content);
        dv.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY));
        dv.layout(0, 0, 1080, 2340);
        Bitmap bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF667788);
        dv.draw(c);
        save(bmp, "storage_dialog_r10");
        d.dismiss();
    }
}