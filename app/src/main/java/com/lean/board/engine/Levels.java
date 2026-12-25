package com.lean.board.engine;

import android.content.Context;

import com.lean.board.R;

/** 百分比强度档位（1–100）的统一命名、围棋分路上限与显示格式。 */
public final class Levels {
    private Levels() {}

    public static int clampPercent(int p) {
        return Math.max(1, Math.min(100, p));
    }

    /** 围棋棋盘限制：9 路 100%，13 路 50%，19 路 10%（size: 0=9, 1=13, 2=19）。 */
    public static int goMaxPercent(int sizeIndex) {
        if (sizeIndex >= 2) return 10;
        if (sizeIndex == 1) return 50;
        return 100;
    }

    public static int goMaxPercentRows(int rows) {
        if (rows >= 19) return 10;
        if (rows >= 13) return 50;
        return 100;
    }

    /** 旧版国际象棋四档（0 简单 / 1 正常 / 2 困难 / 3 地狱）迁移到百分比强度。 */
    public static int chessLegacyPercent(int oldDiff) {
        switch (oldDiff) {
            case 0: return 10;
            case 1: return 30;
            case 2: return 55;
            case 3: return 100;
            default: return clampPercent(oldDiff);
        }
    }

    public static int tierRes(int p) {
        p = clampPercent(p);
        if (p <= 19) return R.string.level_beginner;
        if (p <= 39) return R.string.level_novice;
        if (p <= 59) return R.string.level_intermediate;
        if (p <= 79) return R.string.level_advanced;
        if (p <= 94) return R.string.level_master;
        return R.string.level_grandmaster;
    }

    /** 例如 “65% · 高级”。 */
    public static String label(Context c, int p) {
        p = clampPercent(p);
        return p + "% · " + c.getString(tierRes(p));
    }

    /** 写棋谱/历史记录用的中文档位名（不依赖界面语言）。 */
    public static String tierZh(int p) {
        p = clampPercent(p);
        if (p <= 19) return "入门";
        if (p <= 39) return "初级";
        if (p <= 59) return "中级";
        if (p <= 79) return "高级";
        if (p <= 94) return "大师";
        return "宗师";
    }

    public static String labelZh(int p) {
        p = clampPercent(p);
        return p + "%(" + tierZh(p) + ")";
    }

    public static int goHintId(int sizeIndex) {
        if (sizeIndex >= 2) return R.string.go_strength_hint_19;
        if (sizeIndex == 1) return R.string.go_strength_hint_13;
        return R.string.go_strength_hint_9;
    }
}