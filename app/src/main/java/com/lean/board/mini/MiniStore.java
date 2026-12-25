package com.lean.board.mini;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 小游戏历史成绩与偏好存取，纯 SharedPreferences。 */
public final class MiniStore {

    private static final String PREF = "mini_stats";

    private MiniStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 一条历史记录：2048 用 score/tile/sec，扫雷用 score=难度(0简单/1困难)、sec；result 1=胜 0=负。 */
    public static final class Rec {
        public int score, tile, sec;
        public int result = 1;
        public long at;
    }

    private static List<Rec> parse(String s) {
        List<Rec> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(";")) {
            if (part.isEmpty()) continue;
            String[] f = part.split(",");
            if (f.length < 3) continue;
            try {
                Rec r = new Rec();
                r.score = Integer.parseInt(f[0].trim());
                r.tile = Integer.parseInt(f[1].trim());
                r.sec = Integer.parseInt(f[2].trim());
                r.at = f.length > 3 ? Long.parseLong(f[3].trim()) : 0L;
                r.result = f.length > 4 ? Integer.parseInt(f[4].trim()) : 1;
                out.add(r);
            } catch (Exception ignore) {
            }
        }
        return out;
    }

    private static String join(List<Rec> list) {
        StringBuilder sb = new StringBuilder();
        for (Rec r : list) {
            if (sb.length() > 0) sb.append(';');
            sb.append(r.score).append(',').append(r.tile).append(',').append(r.sec).append(',')
                    .append(r.at).append(',').append(r.result);
        }
        return sb.toString();
    }

    // ---------- 2048 ----------

    public static List<Rec> list2048(Context c) {
        return parse(sp(c).getString("r2048", ""));
    }

    /** 新增一局 2048 成绩，按分数降序保留前 10。 */
    public static void add2048(Context c, int score, int tile, int sec) {
        if (score <= 0) return;
        List<Rec> list = list2048(c);
        Rec r = new Rec();
        r.score = score;
        r.tile = tile;
        r.sec = Math.max(0, sec);
        r.at = System.currentTimeMillis();
        list.add(r);
        Collections.sort(list, new Comparator<Rec>() {
            @Override
            public int compare(Rec a, Rec b) {
                if (a.score != b.score) return b.score - a.score;
                return a.sec - b.sec;
            }
        });
        while (list.size() > 10) list.remove(list.size() - 1);
        sp(c).edit().putString("r2048", join(list)).apply();
    }

    // ---------- 扫雷 ----------

    public static List<Rec> listMs(Context c) {
        return parse(sp(c).getString("rms", ""));
    }

    /** 新增一场扫雷记录（胜/负都记），按时间倒序保留前 12。 */
    public static void addMs(Context c, int level, int sec, boolean win) {
        List<Rec> list = listMs(c);
        Rec r = new Rec();
        r.score = level;
        r.tile = 0;
        r.sec = Math.max(0, sec);
        r.result = win ? 1 : 0;
        r.at = System.currentTimeMillis();
        list.add(0, r);
        while (list.size() > 12) list.remove(list.size() - 1);
        sp(c).edit().putString("rms", join(list)).apply();
    }

    /** 兼容旧调用：记为胜利。 */
    public static void addMs(Context c, int level, int sec) {
        addMs(c, level, sec, true);
    }

    /** 某难度的最佳用时（秒），只统计胜利局，没有记录返回 -1。 */
    public static int bestMs(Context c, int level) {
        int best = -1;
        for (Rec r : listMs(c))
            if (r.score == level && r.result == 1 && (best < 0 || r.sec < best)) best = r.sec;
        return best;
    }

    public static int lastMsLevel(Context c) {
        return sp(c).getInt("ms_level", 0);
    }

    public static void setLastMsLevel(Context c, int level) {
        sp(c).edit().putInt("ms_level", level).apply();
    }

    // ---------- 小游戏历史（数独 / 华容道 / 俄罗斯方块 / 贪吃蛇 / 合成大西瓜） ----------

    private static List<Rec> listKey(Context c, String key) {
        return parse(sp(c).getString(key, ""));
    }

    /** 按时间倒序保留最近 max 条。 */
    private static void addRecent(Context c, String key, Rec r, int max) {
        List<Rec> list = listKey(c, key);
        list.add(0, r);
        while (list.size() > max) list.remove(list.size() - 1);
        sp(c).edit().putString(key, join(list)).apply();
    }

    /** 按分数降序（同分用时短在前）保留前 max 条。 */
    private static void addRanked(Context c, String key, Rec r, int max) {
        List<Rec> list = listKey(c, key);
        list.add(r);
        Collections.sort(list, new Comparator<Rec>() {
            @Override
            public int compare(Rec a, Rec b) {
                if (a.score != b.score) return b.score - a.score;
                return a.sec - b.sec;
            }
        });
        while (list.size() > max) list.remove(list.size() - 1);
        sp(c).edit().putString(key, join(list)).apply();
    }

    private static Rec rec(int score, int tile, int sec) {
        Rec r = new Rec();
        r.score = score;
        r.tile = tile;
        r.sec = Math.max(0, sec);
        r.at = System.currentTimeMillis();
        return r;
    }

    /** 数独：score=难度(0/1/2)，sec=用时；按时间倒序保留 12 条。 */
    public static List<Rec> listSudoku(Context c) {
        return listKey(c, "rsudoku");
    }

    public static void addSudoku(Context c, int diff, int sec) {
        Rec r = rec(diff, 0, sec);
        r.result = 1;
        addRecent(c, "rsudoku", r, 12);
    }

    /** 数字华容道：score=阶数(3/4)，tile=步数，sec=用时；按时间倒序保留 12 条。 */
    public static List<Rec> listSlide(Context c) {
        return listKey(c, "rslide");
    }

    public static void addSlide(Context c, int size, int moves, int sec) {
        Rec r = rec(size, moves, sec);
        r.result = 1;
        addRecent(c, "rslide", r, 12);
    }

    /** 俄罗斯方块：score=分数，tile=消行，result=等级，sec=用时；按分数降序保留 10 条。 */
    public static List<Rec> listTetris(Context c) {
        return listKey(c, "rtetris");
    }

    public static void addTetris(Context c, int score, int lines, int level, int sec) {
        Rec r = rec(score, lines, sec);
        r.result = level;
        addRanked(c, "rtetris", r, 10);
    }

    /** 贪吃蛇：score=分数，tile=蛇长，sec=用时；按分数降序保留 10 条。 */
    public static List<Rec> listSnake(Context c) {
        return listKey(c, "rsnake");
    }

    public static void addSnake(Context c, int score, int len, int sec) {
        Rec r = rec(score, len, sec);
        r.result = 1;
        addRanked(c, "rsnake", r, 10);
    }

    /** 合成大西瓜：score=分数，tile=最大水果等级，sec=用时；按分数降序保留 10 条。 */
    public static List<Rec> listMerge(Context c) {
        return listKey(c, "rmerge");
    }

    public static void addMerge(Context c, int score, int bestLv, int sec) {
        Rec r = rec(score, bestLv, sec);
        r.result = 1;
        addRanked(c, "rmerge", r, 10);
    }

    // ---------- 工具 ----------

    // ---------- 2048 未结束对局草稿 ----------

    public static final class Draft2048 {
        public int[][] board = new int[4][4];
        public int score, tile, won, sec;
    }

    public static Draft2048 load2048Draft(Context c) {
        String s = sp(c).getString("d2048", "");
        if (s.isEmpty()) return null;
        String[] f = s.split(",");
        if (f.length < 20) return null;
        Draft2048 d = new Draft2048();
        try {
            d.score = Integer.parseInt(f[0].trim());
            d.tile = Integer.parseInt(f[1].trim());
            d.won = Integer.parseInt(f[2].trim());
            d.sec = Integer.parseInt(f[3].trim());
            for (int i = 0; i < 16; i++)
                d.board[i / 4][i % 4] = Integer.parseInt(f[4 + i].trim());
        } catch (Exception e) {
            return null;
        }
        return d;
    }

    public static void save2048Draft(Context c, int[][] g, int score, int tile, int won, int sec) {
        StringBuilder sb = new StringBuilder();
        sb.append(score).append(',').append(tile).append(',').append(won).append(',').append(sec);
        for (int r = 0; r < 4; r++)
            for (int col = 0; col < 4; col++) sb.append(',').append(g[r][col]);
        sp(c).edit().putString("d2048", sb.toString()).apply();
    }

    public static void clear2048Draft(Context c) {
        sp(c).edit().remove("d2048").apply();
    }

    // ---------- 扫雷未结束对局草稿 ----------

    public static final class DraftMs {
        public int level, rows, cols, mines, started, over, win, opened, sec;
        public boolean[][] mine, open, flag;
        public int[][] adj;
    }

    public static DraftMs loadMsDraft(Context c) {
        return loadMsDraft(c, 0);
    }

    /** 按难度读取草稿：简单与困难各自保存一份（旧版单份草稿 dms 自动迁移）。 */
    public static DraftMs loadMsDraft(Context c, int level) {
        int lv = level == 1 ? 1 : 0;
        String s = sp(c).getString("dms" + lv, "");
        if (s.isEmpty() && lastMsLevel(c) == lv) s = sp(c).getString("dms", "");
        if (s.isEmpty()) return null;
        String[] parts = s.split("\\|");
        if (parts.length < 4) return null;
        try {
            String[] h = parts[0].split(",");
            DraftMs d = new DraftMs();
            d.level = Integer.parseInt(h[0]);
            d.rows = Integer.parseInt(h[1]);
            d.cols = Integer.parseInt(h[2]);
            d.mines = Integer.parseInt(h[3]);
            d.started = Integer.parseInt(h[4]);
            d.over = Integer.parseInt(h[5]);
            d.win = Integer.parseInt(h[6]);
            d.opened = Integer.parseInt(h[7]);
            d.sec = Integer.parseInt(h[8]);
            if (d.level != lv) return null;
            int n = d.rows * d.cols;
            d.mine = bits(parts[1], n, d.cols);
            d.open = bits(parts[2], n, d.cols);
            d.flag = bits(parts[3], n, d.cols);
            d.adj = new int[d.rows][d.cols];
            if (parts.length > 4 && !parts[4].isEmpty()) {
                String[] a = parts[4].split(",");
                for (int i = 0; i < n && i < a.length; i++)
                    d.adj[i / d.cols][i % d.cols] = Integer.parseInt(a[i].trim());
            }
            return d;
        } catch (Exception e) {
            return null;
        }
    }

    public static void saveMsDraft(Context c, DraftMs d) {
        StringBuilder sb = new StringBuilder();
        sb.append(d.level).append(',').append(d.rows).append(',').append(d.cols).append(',')
                .append(d.mines).append(',').append(d.started).append(',').append(d.over).append(',')
                .append(d.win).append(',').append(d.opened).append(',').append(d.sec);
        sb.append('|').append(bitRow(d.mine)).append('|').append(bitRow(d.open))
                .append('|').append(bitRow(d.flag));
        StringBuilder adj = new StringBuilder();
        for (int r = 0; r < d.rows; r++)
            for (int col = 0; col < d.cols; col++)
                adj.append(adj.length() == 0 ? "" : ",").append(d.adj[r][col]);
        sb.append('|').append(adj);
        int lv = d.level == 1 ? 1 : 0;
        sp(c).edit().putString("dms" + lv, sb.toString()).remove("dms").apply();
    }

    /** 清除全部扫雷草稿（两个难度）。 */
    public static void clearMsDraft(Context c) {
        sp(c).edit().remove("dms").remove("dms0").remove("dms1").apply();
    }

    /** 只清除指定难度的扫雷草稿。 */
    public static void clearMsDraft(Context c, int level) {
        int lv = level == 1 ? 1 : 0;
        sp(c).edit().remove("dms" + lv).remove("dms").apply();
    }

    private static String bitRow(boolean[][] a) {
        StringBuilder sb = new StringBuilder();
        for (boolean[] row : a) for (boolean v : row) sb.append(v ? '1' : '0');
        return sb.toString();
    }

    private static boolean[][] bits(String s, int n, int cols) {
        boolean[][] b = new boolean[(n - 1) / cols + 1][cols];
        for (int i = 0; i < n && i < s.length(); i++) b[i / cols][i % cols] = s.charAt(i) == '1';
        return b;
    }

    /** 秒 → mm:ss（超过一小时 h:mm:ss）。 */
    public static String clock(int sec) {
        if (sec < 0) sec = 0;
        int h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    public static String date(long at) {
        if (at <= 0) return "";
        return new java.text.SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new java.util.Date(at));
    }
}