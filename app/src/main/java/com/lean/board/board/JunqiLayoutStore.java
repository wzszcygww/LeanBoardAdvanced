package com.lean.board.board;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 军棋布局簿：保存/重命名/预览/切换阵型（标准侧 12×5 编码，跨执子方自动镜像）。 */
public final class JunqiLayoutStore {

    private static final String PREF = "junqi_layouts";
    private static final String KEY = "items";
    private static final int MAX = 30;

    private JunqiLayoutStore() {
    }

    public static final class Layout {
        public String name;
        public int[][] board;
        public boolean preset;
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static List<Layout> presets(Context c) {
        List<Layout> out = new ArrayList<>();
        Layout a = new Layout();
        a.name = "默认阵型";
        a.board = JunqiSetup.canonicalLayout();
        a.preset = true;
        out.add(a);
        Layout b = new Layout();
        b.name = "镜像阵型";
        b.board = JunqiSetup.mirroredLayout();
        b.preset = true;
        out.add(b);
        return out;
    }

    public static List<Layout> userLayouts(Context c) {
        List<Layout> out = new ArrayList<>();
        String s = sp(c).getString(KEY, "");
        if (s.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Layout l = new Layout();
                l.name = o.optString("name", "布局");
                l.preset = false;
                int[][] b = new int[JunqiSetup.ROWS][JunqiSetup.COLS];
                JSONArray rows = o.optJSONArray("board");
                if (rows != null)
                    for (int r = 0; r < Math.min(JunqiSetup.ROWS, rows.length()); r++) {
                        JSONArray row = rows.optJSONArray(r);
                        if (row == null) continue;
                        for (int col = 0; col < Math.min(JunqiSetup.COLS, row.length()); col++)
                            b[r][col] = row.optInt(col, 0);
                    }
                l.board = b;
                out.add(l);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void write(Context c, List<Layout> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Layout l : list) {
                JSONObject o = new JSONObject();
                o.put("name", l.name);
                JSONArray rows = new JSONArray();
                for (int r = 0; r < JunqiSetup.ROWS; r++) {
                    JSONArray row = new JSONArray();
                    for (int col = 0; col < JunqiSetup.COLS; col++)
                        row.put(l.board[r][col]);
                    rows.put(row);
                }
                o.put("board", rows);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        sp(c).edit().putString(KEY, arr.toString()).apply();
    }

    public static void save(Context c, String name, int[][] canonical) {
        List<Layout> list = userLayouts(c);
        Layout l = new Layout();
        l.name = name == null || name.trim().isEmpty() ? "我的布局" : name.trim();
        l.board = canonical;
        list.add(0, l);
        while (list.size() > MAX) list.remove(list.size() - 1);
        write(c, list);
    }

    public static void rename(Context c, int index, String name) {
        List<Layout> list = userLayouts(c);
        if (index < 0 || index >= list.size()) return;
        if (name != null && !name.trim().isEmpty()) list.get(index).name = name.trim();
        write(c, list);
    }

    public static void delete(Context c, int index) {
        List<Layout> list = userLayouts(c);
        if (index < 0 || index >= list.size()) return;
        list.remove(index);
        write(c, list);
    }
}
