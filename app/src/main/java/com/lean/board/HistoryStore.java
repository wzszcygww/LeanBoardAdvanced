package com.lean.board;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 棋类对局历史：只记录已结束的对局（含落子序列，供演示回放）。
 * 纯 SharedPreferences + JSON，最多保留 30 条。
 */
public final class HistoryStore {

    private static final String PREF = "game_history";
    private static final String KEY = "entries";
    private static final int MAX = 30;

    private HistoryStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 一条已结束对局。moves：五子棋 {r,c,color}；其余 {fr,fc,tr,tc}。 */
    public static final class Entry {
        public String kind = "";
        public int mode;
        public int side;
        public int winner; // 0 和 / 1 一方 / 2 二方 / -1 无
        public int size, rule, diff;
        public int sec;
        public long at;
        public final List<int[]> moves = new ArrayList<>();
    }

    public static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        String s = sp(c).getString(KEY, "");
        if (s.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.kind = o.optString("kind");
                e.mode = o.optInt("mode");
                e.side = o.optInt("side");
                e.winner = o.optInt("winner", -1);
                e.size = o.optInt("size");
                e.rule = o.optInt("rule");
                e.diff = o.optInt("diff");
                e.sec = o.optInt("sec");
                e.at = o.optLong("at");
                JSONArray mv = o.optJSONArray("moves");
                if (mv != null) {
                    for (int j = 0; j < mv.length(); j++) {
                        JSONArray m = mv.getJSONArray(j);
                        int[] move = new int[m.length()];
                        for (int k = 0; k < m.length(); k++) move[k] = m.getInt(k);
                        e.moves.add(move);
                    }
                }
                out.add(e);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static Entry get(Context c, int index) {
        List<Entry> list = list(c);
        if (index < 0 || index >= list.size()) return null;
        return list.get(index);
    }

    public static void add(Context c, Entry e) {
        List<Entry> list = list(c);
        list.add(0, e);
        while (list.size() > MAX) list.remove(list.size() - 1);
        JSONArray arr = new JSONArray();
        try {
            for (Entry x : list) {
                JSONObject o = new JSONObject();
                o.put("kind", x.kind);
                o.put("mode", x.mode);
                o.put("side", x.side);
                o.put("winner", x.winner);
                o.put("size", x.size);
                o.put("rule", x.rule);
                o.put("diff", x.diff);
                o.put("sec", x.sec);
                o.put("at", x.at);
                JSONArray mv = new JSONArray();
                for (int[] m : x.moves) {
                    JSONArray mm = new JSONArray();
                    for (int v : m) mm.put(v);
                    mv.put(mm);
                }
                o.put("moves", mv);
                arr.put(o);
            }
            sp(c).edit().putString(KEY, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static void clear(Context c) {
        sp(c).edit().remove(KEY).apply();
    }
}
