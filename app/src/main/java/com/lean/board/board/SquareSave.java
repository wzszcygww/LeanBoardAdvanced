package com.lean.board.board;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/** 五种方形棋类（围棋/国际象棋/斗兽棋/跳棋/军棋）的对局存档。 */
public final class SquareSave {
    private static final String PREF = "board_save";

    private SquareSave() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static void save(Context c, String key, JSONObject snap) {
        if (c == null || key == null || snap == null) return;
        sp(c).edit().putString("square_" + key, snap.toString()).apply();
    }

    public static JSONObject load(Context c, String key) {
        if (c == null || key == null) return null;
        String s = sp(c).getString("square_" + key, null);
        if (s == null) return null;
        try {
            return new JSONObject(s);
        } catch (Exception e) {
            return null;
        }
    }

    /** 是否有一局未结束且已经落子的对局可继续。 */
    public static boolean has(Context c, String key) {
        JSONObject o = load(c, key);
        return o != null && o.optInt("moves", 0) > 0 && !o.optBoolean("over", false);
    }

    public static JSONObject make(String key, int size, int rule, int diff, int side, int mode,
                                  int moves, int turn, boolean over, int winner, int[][] board) {
        JSONObject o = new JSONObject();
        try {
            o.put("key", key);
            o.put("size", size);
            o.put("rule", rule);
            o.put("diff", diff);
            o.put("pct", true); // 新存档的 diff 为 1–100 百分比（国际象棋/围棋）；旧版没有该字段
            o.put("side", side);
            o.put("mode", mode);
            o.put("moves", moves);
            o.put("turn", turn);
            o.put("over", over);
            o.put("winner", winner);
            JSONArray rows = new JSONArray();
            for (int[] row : board) {
                JSONArray r = new JSONArray();
                for (int v : row) r.put(v);
                rows.put(r);
            }
            o.put("board", rows);
        } catch (Exception ignore) {
        }
        return o;
    }

    public static int[][] boardOf(JSONObject o) {
        if (o == null) return null;
        JSONArray rows = o.optJSONArray("board");
        if (rows == null) return null;
        int[][] b = new int[rows.length()][];
        for (int r = 0; r < rows.length(); r++) {
            JSONArray row = rows.optJSONArray(r);
            if (row == null) return null;
            b[r] = new int[row.length()];
            for (int c = 0; c < row.length(); c++) b[r][c] = row.optInt(c, 0);
        }
        return b;
    }
}