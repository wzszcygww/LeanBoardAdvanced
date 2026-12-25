package com.lean.board;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Random;

/** 本地头像 + 昵称。默认随机生成（LocalSend 式别名），头像为对称 identicon。 */
public final class Profile {

    private static final String NAME = "profile";

    private static final String[] ADJ_ZH = {"快乐", "安静", "勇敢", "迷糊", "闪亮", "温柔", "酷炫", "呆萌", "机智", "慵懒", "元气", "神秘"};
    private static final String[] ANI_ZH = {"熊猫", "狐狸", "柴犬", "橘猫", "兔子", "刺猬", "水獭", "企鹅", "考拉", "松鼠", "海豚", "小鹿"};
    private static final String[] ADJ_EN = {"Happy", "Quiet", "Brave", "Sleepy", "Shiny", "Gentle", "Cool", "Cute", "Clever", "Lazy", "Sunny", "Mystic"};
    private static final String[] ANI_EN = {"Panda", "Fox", "Shiba", "Cat", "Rabbit", "Hedgehog", "Otter", "Penguin", "Koala", "Squirrel", "Dolphin", "Deer"};

    private Profile() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static String nickname(Context c) {
        String n = sp(c).getString("nick", null);
        if (n == null || n.trim().isEmpty()) {
            n = randomName(c);
            sp(c).edit().putString("nick", n).apply();
        }
        return n;
    }

    public static void setNickname(Context c, String n) {
        sp(c).edit().putString("nick", n.trim()).apply();
    }

    public static String nick(Context c) {
        return nickname(c);
    }

    public static void setNick(Context c, String n) {
        setNickname(c, n);
    }

    public static void reroll(Context c) {
        reseed(c);
        setNickname(c, randomName(c));
    }

    /** 保存昵称与头像种子：随机按钮只改预览，保存时才落到这里。 */
    public static void save(Context c, String name, int seed) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) n = randomName(c);
        sp(c).edit().putString("nick", n).putInt("seed", seed).apply();
    }

    public static String randomName(Context c) {
        Random r = new Random();
        boolean zh = Settings.lang(c) != Settings.LANG_EN;
        String[] a = zh ? ADJ_ZH : ADJ_EN;
        String[] b = zh ? ANI_ZH : ANI_EN;
        return a[r.nextInt(a.length)] + (zh ? "的" : " ") + b[r.nextInt(b.length)];
    }

    public static int seed(Context c) {
        int s = sp(c).getInt("seed", -1);
        if (s == -1) {
            s = new Random().nextInt();
            sp(c).edit().putInt("seed", s).apply();
        }
        return s;
    }

    public static void reseed(Context c) {
        sp(c).edit().putInt("seed", new Random().nextInt()).apply();
    }

    public static File avatarFile(Context c) {
        return new File(c.getFilesDir(), "avatar.png");
    }

    /** 生成/读取头像；昵称或 seed 变化时重新生成。 */
    public static Bitmap avatar(Context c) {
        int seed = seed(c);
        String nick = nickname(c);
        int key = (nick + "#" + seed).hashCode();
        File f = avatarFile(c);
        int stored = sp(c).getInt("avatar_key", 0);
        if (f.exists() && stored == key) {
            Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b != null) return b;
        }
        Bitmap b = identicon(key);
        try {
            FileOutputStream out = new FileOutputStream(f);
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.close();
            sp(c).edit().putInt("avatar_key", key).apply();
        } catch (Exception ignored) {
        }
        return b;
    }

    /** 5x5 左右对称 identicon。 */
    public static Bitmap identicon(int key) {
        Random r = new Random(key);
        int size = 240, cell = size / 5;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(Color.parseColor("#ECEFF1"));
        int hue = r.nextInt(360);
        int fg = Color.HSVToColor(new float[]{hue, 0.55f, 0.75f});
        Paint p = new Paint();
        p.setColor(fg);
        boolean[][] g = new boolean[5][3];
        for (int y = 0; y < 5; y++)
            for (int x = 0; x < 3; x++)
                g[y][x] = r.nextBoolean();
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 5; x++) {
                int mx = x < 3 ? x : 4 - x;
                if (g[y][mx]) cv.drawRect(x * cell, y * cell, (x + 1) * cell, (y + 1) * cell, p);
            }
        }
        return b;
    }
}