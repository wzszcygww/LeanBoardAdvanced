package com.lean.board.xiangqi;

import com.lean.board.BuildConfig;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 棋谱导出：把对局写成纯文本，放在应用专属外部目录
 * Android/data/com.lean.board/files/records/xiangqi/
 * 该目录由系统按应用分配，不需要任何存储权限，文件管理器可直接打开。
 */
public final class GameLog {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String CURRENT = "当前对局.txt";

    private GameLog() {
    }

    private static File dir(Context ctx) {
        File base = null;
        try {
            base = ctx.getExternalFilesDir(null);
        } catch (Exception ignored) {
        }
        if (base == null) base = ctx.getFilesDir();
        File d = new File(base, "records/xiangqi");
        if (!d.exists()) {
            //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        }
        return d;
    }

    /** 给界面显示的路径说明。 */
    public static String dirLabel() {
        return "Android/data/com.lean.board/files/records/xiangqi";
    }

    /** 每走一手就刷新“当前对局.txt”，对局结束后再归档一份带日期的。 */
    public static void writeCurrent(Context ctx, XiangqiGame g) {
        if (ctx == null || g == null) return;
        write(new File(dir(ctx), CURRENT), render(g));
    }

    /** 对局结束后归档，文件名带时间与结果。 */
    public static void archive(Context ctx, XiangqiGame g) {
        if (ctx == null || g == null) return;
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.CHINA).format(new Date());
        String name = "对局_" + stamp + "_" + shortResult(g) + ".txt";
        write(new File(dir(ctx), name), render(g));
    }

    /** 归档目录里已有的棋谱数量（显示用）。 */
    public static int countArchived(Context ctx) {
        File[] files = dir(ctx).listFiles();
        if (files == null) return 0;
        int n = 0;
        for (File f : files) {
            if (f.isFile() && f.getName().startsWith("对局_")) n++;
        }
        return n;
    }

    private static void write(File f, String text) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(f, false);
            out.write(text.getBytes(UTF8));
            out.flush();
        } catch (Exception ignored) {
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
    }

    private static String ruleLabel(XiangqiGame g) {
        if (g.mode == 1) return "双人同屏";
        String d = com.lean.board.engine.Levels.labelZh(g.difficulty);
        return "人机-" + d + " 玩家执红 AI执黑";
    }

    private static String shortResult(XiangqiGame g) {
        if (!g.over) return "进行中";
        if (g.winner < 0) return "和棋";
        return g.winner == XiangqiGame.RED ? "红胜" : "黑胜";
    }

    private static String resultLabel(XiangqiGame g) {
        if (!g.over) return "进行中（共 " + g.history.size() + " 手）";
        if (g.winner < 0) return "和棋";
        return (g.winner == XiangqiGame.RED ? "红方" : "黑方") + "获胜";
    }

    /** 坐标：列 A-I 从左到右，行 1-10 从上到下（黑方底线为第 1 行）。 */
    static String coord(int r, int c) {
        return String.valueOf((char) ('A' + c)) + (r + 1);
    }

    /** 盘面字母：红方大写 R车 H马 E相 A仕 K帅 C炮 P兵，黑方小写。 */
    static char pieceChar(int p) {
        if (p == 0) return '.';
        char ch;
        switch (p & 7) {
            case XiangqiGame.KING:
                ch = 'K';
                break;
            case XiangqiGame.ADVISOR:
                ch = 'A';
                break;
            case XiangqiGame.ELEPHANT:
                ch = 'E';
                break;
            case XiangqiGame.HORSE:
                ch = 'H';
                break;
            case XiangqiGame.ROOK:
                ch = 'R';
                break;
            case XiangqiGame.CANNON:
                ch = 'C';
                break;
            default:
                ch = 'P'; // 兵/卒
        }
        return XiangqiGame.colorOf(p) == XiangqiGame.RED ? ch : Character.toLowerCase(ch);
    }

    /**
     * 生成棋谱文本（纯函数，方便单元测试）。
     * 格式：key=value 头部 + 逐手记录 + 末盘面。
     */
    public static String render(XiangqiGame g) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("# 精简中国象棋 棋谱\n");
        sb.append("version=").append(BuildConfig.VERSION_NAME).append('\n');
        sb.append("saved_at=").append(now()).append('\n');
        sb.append("rule=").append(ruleLabel(g)).append('\n');
        sb.append("result=").append(resultLabel(g)).append('\n');
        sb.append("moves=").append(g.history.size()).append('\n');
        sb.append("# 坐标：列 A-I 从左到右，行 1-10 从上到下（黑方底线是第 1 行，红方底线是第 10 行）\n");
        sb.append("# 棋子字母：红方大写 R车 H马 E相 A仕 K帅 C炮 P兵；黑方小写 r h e a k c p\n");
        sb.append("# 用时/深度/节点/评分 仅 AI 着法有值，人工着法记 -\n");
        sb.append("# 评分是搜索对“走这一步之前局面”的判断，正数对走棋方有利，±10000000 附近表示已算到必胜/必败\n");
        sb.append("# no side move ms depth nodes score\n");
        List<int[]> hist = g.history;
        List<int[]> info = g.moveInfo;
        for (int i = 0; i < hist.size(); i++) {
            int[] m = hist.get(i);
            int[] inf = info != null && i < info.size() ? info.get(i) : null;
            sb.append(i + 1).append(' ')
                    .append(i % 2 == 0 ? "R" : "B").append(' ')
                    .append(coord(m[0], m[1])).append('-').append(coord(m[2], m[3]));
            if (inf != null && inf[1] >= 0) {
                sb.append(' ').append(inf[0]).append(' ').append(inf[1]).append(' ').append(inf[2]);
                if (inf[1] > 0) sb.append(' ').append(inf[3]);
                else sb.append(" -");
            } else {
                sb.append(" - - - -");
            }
            sb.append('\n');
        }
        sb.append("# board\n");
        sb.append("    ");
        for (int c = 0; c < XiangqiGame.COLS; c++) sb.append((char) ('A' + c)).append(' ');
        sb.append('\n');
        for (int r = 0; r < XiangqiGame.ROWS; r++) {
            sb.append(r + 1 < 10 ? " " : "").append(r + 1).append("  ");
            for (int c = 0; c < XiangqiGame.COLS; c++) {
                sb.append(pieceChar(g.board[r * XiangqiGame.COLS + c])).append(' ');
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}