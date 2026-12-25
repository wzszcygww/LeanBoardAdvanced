package com.lean.board;

import android.content.Context;
import android.content.SharedPreferences;

import com.lean.board.gomoku.GomokuGame;
import com.lean.board.xiangqi.XiangqiGame;

/** 两个棋各存一份最近对局（SharedPreferences，无需存储权限）。 */
public final class SaveStore {

    private static final String PREF = "board_save";

    private SaveStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static void saveGomoku(Context c, GomokuGame g) {
        if (c == null || g == null) return;
        sp(c).edit().putString("gomoku", g.serialize()).apply();
    }

    public static GomokuGame loadGomoku(Context c) {
        if (c == null) return null;
        return GomokuGame.deserialize(sp(c).getString("gomoku", null));
    }

    public static void saveXiangqi(Context c, XiangqiGame g) {
        if (c == null || g == null) return;
        sp(c).edit().putString("xiangqi", g.serialize()).apply();
    }

    public static XiangqiGame loadXiangqi(Context c) {
        if (c == null) return null;
        return XiangqiGame.deserialize(sp(c).getString("xiangqi", null));
    }

    public static boolean hasGomoku(Context c) {
        GomokuGame g = loadGomoku(c);
        return g != null && !g.history.isEmpty();
    }

    public static boolean hasXiangqi(Context c) {
        XiangqiGame g = loadXiangqi(c);
        return g != null && !g.history.isEmpty();
    }
}