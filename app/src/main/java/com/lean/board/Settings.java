package com.lean.board;

import android.content.Context;
import android.content.SharedPreferences;

/** 全局设置（SharedPreferences，无需任何权限）。 */
public final class Settings {

    private static final String NAME = "settings";

    public static final int THEME_SYSTEM = 0, THEME_DARK = 1, THEME_LIGHT = 2;
    public static final int LANG_SYSTEM = 0, LANG_ZH = 1, LANG_EN = 2;
    public static final int DEFAULT_PORT = 28633;

    private Settings() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static int theme(Context c) {
        return sp(c).getInt("theme", THEME_SYSTEM);
    }

    public static void setTheme(Context c, int v) {
        sp(c).edit().putInt("theme", v).apply();
    }

    public static int lang(Context c) {
        return sp(c).getInt("lang", LANG_SYSTEM);
    }

    public static void setLang(Context c, int v) {
        sp(c).edit().putInt("lang", v).apply();
    }

    public static boolean remember(Context c) {
        return sp(c).getBoolean("remember", true);
    }

    public static boolean hints(Context c) {
        return sp(c).getBoolean("hints", true);
    }

    public static boolean lastMark(Context c) {
        return sp(c).getBoolean("last_mark", true);
    }

    public static boolean anim(Context c) {
        return sp(c).getBoolean("anim", true);
    }

    public static boolean haptic(Context c) {
        return sp(c).getBoolean("haptic", true);
    }

    public static boolean sound(Context c) {
        return sp(c).getBoolean("sound", false);
    }

    /** 全屏开关已移除：固定为非全屏（状态栏透明可见、内容正常让位），不再隐藏状态栏。 */
    public static boolean fullscreen(Context c) {
        return false;
    }

    public static final int MATERIAL_LIQUID = 0, MATERIAL_SOLID = 2;

    /** 界面材质：0 半透明（原液态玻璃，效果不变） / 2 实色。旧版「半透明(1)」自动归并为半透明。 */
    public static int material(Context c) {
        int v = sp(c).getInt("material", MATERIAL_LIQUID);
        return v == MATERIAL_SOLID ? MATERIAL_SOLID : MATERIAL_LIQUID;
    }

    public static void setMaterial(Context c, int v) {
        sp(c).edit().putInt("material", v == MATERIAL_SOLID ? MATERIAL_SOLID : MATERIAL_LIQUID).apply();
    }

    public static void setBool(Context c, String key, boolean v) {
        sp(c).edit().putBoolean(key, v).apply();
    }

    public static int lastDiff(Context c, int game) {
        return sp(c).getInt("diff_" + game, 1);
    }

    public static int lastSide(Context c, int game) {
        // 五子棋默认执黑(1)，象棋默认执红(0)
        return sp(c).getInt("side_" + game, game == 0 ? 1 : 0);
    }

    public static boolean lastRenju(Context c) {
        return sp(c).getBoolean("renju", false);
    }

    public static void rememberChoice(Context c, int game, int diff, int side, boolean renju) {
        if (!remember(c)) return;
        sp(c).edit().putInt("diff_" + game, diff).putInt("side_" + game, side)
                .putBoolean("renju", renju).apply();
    }

    // ---------- 新增棋类：按棋种字符串键记忆 ----------

    public static int lastDiff(Context c, String key) {
        return sp(c).getInt("diff_" + key, 1);
    }

    public static int lastSide(Context c, String key) {
        return sp(c).getInt("side_" + key, 1);
    }

    public static int lastSize(Context c, String key) {
        return sp(c).getInt("size_" + key, 0);
    }

    public static int lastRule(Context c, String key) {
        return sp(c).getInt("rule_" + key, 0);
    }

    public static void rememberChoice(Context c, String key, int diff, int side, int size, int rule) {
        if (!remember(c)) return;
        sp(c).edit().putInt("diff_" + key, diff).putInt("side_" + key, side)
                .putInt("size_" + key, size).putInt("rule_" + key, rule).apply();
    }

    public static int port(Context c) {
        return sp(c).getInt("port", DEFAULT_PORT);
    }

    public static void setPort(Context c, int v) {
        sp(c).edit().putInt("port", v).apply();
    }

    /** 联机页「手动地址直连」上次填写的 主机:端口（记忆）。 */
    public static String manualAddr(Context c) {
        return sp(c).getString("manual_addr", "");
    }

    public static void setManualAddr(Context c, String v) {
        sp(c).edit().putString("manual_addr", v == null ? "" : v).apply();
    }

    public static void resetAll(Context c) {
        sp(c).edit().clear().apply();
    }
}