package com.lean.board.engine;

import android.content.Context;
import android.util.Log;

import com.lean.board.board.ChessGame;
import com.lean.board.board.GoGame;
import com.lean.board.board.SquareGame;
import com.lean.board.gomoku.GomokuGame;
import com.lean.board.xiangqi.XiangqiGame;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * Advanced 分支的强 AI 引擎层（全部为 Android arm64 原生二进制，放在 jniLibs 里）：
 * - 五子棋：Rapfi（Piskvork 协议，INFO STRENGTH 1–100，INFO WINRATE 胜率）
 * - 中国象棋：Pikafish（NNUE，UCI：MultiPV + 限时 + 按强度加权选招，WDL 胜率）
 * - 国际象棋：Stockfish（NNUE，UCI：MultiPV + 限时 + 按强度加权选招，WDL 胜率，1–100 档）
 * - 围棋：KataGo（Eigen CPU，tf2-b10c384 网络；按百分比分配 visits/时限，rootInfo 胜率）
 *
 * 所有调用都在后台线程进行；引擎进程常驻复用，Activity 退出时调用 {@link #shutdownAll()} 释放。
 * 任何异常（缺少二进制、超时、输出异常）都会返回 null / -1，由调用方回退内置 AI 或隐藏预测。
 */
public final class EngineHub {

    private static final String TAG = "EngineHub";

    private static final long RAPFI_MOVETIME_MS = 1600L;
    private static final long RAPFI_EVAL_MS = 320L;
    private static final long UCI_MOVETIME_MS = 1600L;

    // 围棋难度百分比 → 搜索预算：100% = 120 visits / 7 秒（9 路）；10% = 12 visits / 1.6 秒（19 路）
    private static final double GO_VISITS_PER_PERCENT = 1.2;
    private static final double GO_TIME_BASE_SEC = 1.0;
    private static final double GO_TIME_PER_PERCENT_SEC = 0.06;
    private static final int GO_EVAL_VISITS = 16;
    private static final double GO_EVAL_TIME_SEC = 1.5;

    private static final Pattern RAPFI_COORD = Pattern.compile("^-?\\d+,-?\\d+$");
    private static final String GTP_COLS = "ABCDEFGHJKLMNOPQRST";

    private static EngineProc rapfi, pikafish, stockfish, katago;
    private static int rapfiRule = -1;
    private static int rapfiStrength = -1;
    private static int pikaMultiPv = -1;
    private static boolean pikaWdl = false;
    private static int sfMultiPv = -1;
    private static int kataSeq = 0;
    private static boolean kataEverReady = false;

    // 围棋胜率校准：以空盘（当前棋盘尺寸 + 规则 + 贴目）的五五开为基准做 logit 平移。
    // 这些基线由 tf2-b10c384 实测得到（24 visits，Eigen CPU），只影响胜率条显示，不影响 AI 落子。
    private static final double[] GO_BASE_9 = {0.0753, 0.2867};    // 0 中国(7.5) / 1 日本(6.5)
    private static final double[] GO_BASE_13 = {0.2338, 0.4149};
    private static final double[] GO_BASE_19 = {0.3675, 0.4758};

    private static final Random RND = new Random();

    private EngineHub() {
    }

    // ==================== 五子棋：Rapfi ====================

    /**
     * 让 Rapfi 走一步。strengthPercent 1–100 直接写入 INFO STRENGTH（100=最强，1=最弱）。
     * 返回 {r, c}；失败（或引擎给出非法点）返回 null。
     */
    public static synchronized int[] gomokuMove(Context ctx, GomokuGame g, int aiColor, int strengthPercent) {
        EngineProc p = null;
        try {
            p = ensureRapfi(ctx, g.renju);
            int strength = Levels.clampPercent(strengthPercent);
            if (rapfiStrength != strength) {
                p.send("INFO STRENGTH " + strength);
                rapfiStrength = strength;
            }
            p.send("INFO TIMEOUT_TURN " + RAPFI_MOVETIME_MS);
            p.drain();
            p.send(rapfiBoard(g, aiColor));
            String line = p.waitMatch(new EngineProc.LineTest() {
                @Override
                public boolean test(String s) {
                    return RAPFI_COORD.matcher(s).matches();
                }
            }, 25000);
            return verifyRapfiMove(g, line);
        } catch (Throwable e) {
            Log.e(TAG, "rapfi failed: " + e + " tail=" + (p != null ? p.tailText() : ""));
            killRapfi(p);
            return null;
        }
    }

    /**
     * 预测五子棋黑方胜率（0..1）；失败返回 -1。
     * 使用 Rapfi 的 INFO WINRATE（行棋方视角）；空盘按 50/50 处理，便于直接上胜率条。
     */
    public static synchronized float gomokuBlackWinrate(Context ctx, GomokuGame g) {
        if (g == null || g.history == null || g.history.isEmpty()) return 0.5f;
        EngineProc p = null;
        try {
            p = ensureRapfi(ctx, g.renju);
            if (rapfiStrength != 100) {
                p.send("INFO STRENGTH 100");
                rapfiStrength = 100;
            }
            p.send("INFO TIMEOUT_TURN " + RAPFI_EVAL_MS);
            p.drain();
            p.send(rapfiBoard(g, g.current));
            final float[] wr = {-1f};
            p.waitMatch(new EngineProc.LineTest() {
                @Override
                public boolean test(String s) {
                    return RAPFI_COORD.matcher(s).matches();
                }
            }, 25000, new EngineProc.LineSink() {
                @Override
                public void onLine(String s) {
                    if (s.startsWith("INFO WINRATE ")) {
                        try {
                            float v = Float.parseFloat(s.substring("INFO WINRATE ".length()).trim());
                            if (!Float.isNaN(v)) wr[0] = Math.max(0f, Math.min(1f, v));
                        } catch (Exception ignored) {
                        }
                    }
                }
            });
            if (wr[0] < 0f) return -1f;
            return g.current == GomokuGame.BLACK ? wr[0] : 1f - wr[0];
        } catch (Throwable e) {
            Log.e(TAG, "rapfi winrate failed: " + e + " tail=" + (p != null ? p.tailText() : ""));
            killRapfi(p);
            return -1f;
        }
    }

    private static EngineProc ensureRapfi(Context ctx, boolean renju) throws Exception {
        if (rapfi == null || rapfi.isClosed()) {
            rapfi = null;
            rapfiRule = -1;
            rapfiStrength = -1;
            startRapfi(app(ctx));
        }
        int rule = renju ? 4 : 0; // 0 自由规则 / 4 连珠禁手
        if (rapfiRule != rule) {
            rapfi.send("INFO RULE " + rule);
            rapfiRule = rule;
        }
        return rapfi;
    }

    private static String rapfiBoard(GomokuGame g, int engineColor) {
        StringBuilder sb = new StringBuilder("BOARD\n");
        List<int[]> history = g.history;
        for (int i = 0; i < history.size(); i++) {
            int[] m = history.get(i);
            int color = m.length > 2 ? m[2] : (i % 2 == 0 ? GomokuGame.BLACK : GomokuGame.WHITE);
            int field = color == engineColor ? 1 : 2; // 1=引擎自己的子 2=对方的子
            sb.append(m[1]).append(',').append(m[0]).append(',').append(field).append('\n');
        }
        sb.append("DONE\n");
        return sb.toString();
    }

    private static int[] verifyRapfiMove(GomokuGame g, String line) {
        String[] xy = line.split(",");
        int x = Integer.parseInt(xy[0].trim());
        int y = Integer.parseInt(xy[1].trim());
        if (x < 0 || x >= GomokuGame.N || y < 0 || y >= GomokuGame.N) return null;
        GomokuGame test = GomokuGame.deserialize(g.serialize());
        if (test == null || test.board[y][x] != GomokuGame.EMPTY) return null;
        if (!test.play(y, x)) return null;
        return new int[]{y, x};
    }

    private static void killRapfi(EngineProc p) {
        if (p == null) return;
        p.kill();
        if (rapfi == p) {
            rapfi = null;
            rapfiRule = -1;
            rapfiStrength = -1;
        }
    }

    private static void startRapfi(Context app) throws Exception {
        File dir = EngineAssets.ensure(app, "rapfi");
        File bin = nativeLib(app, "rapfi");
        File cfg = new File(dir, "config.toml");
        EngineProc p = new EngineProc(
                new String[]{bin.getAbsolutePath(), "--config", cfg.getAbsolutePath()}, dir);
        try {
            p.send("START 15");
            p.waitPrefix("OK", 25000);
            int cores = Runtime.getRuntime().availableProcessors();
            p.send("INFO THREAD_NUM " + Math.max(1, Math.min(2, cores)));
            p.send("INFO TIMEOUT_TURN " + RAPFI_MOVETIME_MS);
            p.send("INFO SHOW_DETAIL 2"); // 输出 INFO WINRATE / INFO PV，供胜率预测读取
            p.send("INFO STRENGTH 100");
        } catch (Exception e) {
            p.kill();
            throw e;
        }
        rapfi = p;
        rapfiRule = -1;
        rapfiStrength = 100;
    }

    // ==================== 中国象棋：Pikafish（UCI） ====================

    private static final class UciEval {
        int wdlW = -1, wdlD = -1, wdlL = -1;
        boolean hasWdl;
        int cp = 0;
        boolean hasCp;
        int mate = 0;
        boolean hasMate;
    }

    /**
     * Pikafish 100 档强度：用「思考时间 + MultiPV + 按强度加权随机选根着法」组合逼近。
     * 1% 约 45ms / 8 个候选且近乎均等；100% 固定 1600ms、只取最优着法。
     * 返回 {fr, fc, tr, tc}；失败返回 null。
     */
    public static synchronized int[] xiangqiMove(Context ctx, XiangqiGame g, int strengthPercent) {
        EngineProc p = null;
        try {
            p = ensurePikafish(ctx);
            int pct = Levels.clampPercent(strengthPercent);
            int multiPv = multiPvForStrength(pct);
            if (pikaMultiPv != multiPv) {
                p.send("setoption name MultiPV value " + multiPv);
                pikaMultiPv = multiPv;
            }
            long ms = moveTimeForStrength(pct);
            final String[] pvMoves = new String[16];
            p.drain();
            p.send("position fen " + g.engineFen());
            p.send("go movetime " + ms);
            String bm = p.waitMatch(new EngineProc.LineTest() {
                @Override
                public boolean test(String s) {
                    return s.startsWith("bestmove ");
                }
            }, 25000, new EngineProc.LineSink() {
                @Override
                public void onLine(String s) {
                    parsePvLine(s, pvMoves);
                }
            });
            String bestToken = secondToken(bm);
            List<String> cands = new ArrayList<>();
            if (isUciToken(bestToken)) cands.add(bestToken);
            for (String m : pvMoves) {
                if (isUciToken(m) && !cands.contains(m)) cands.add(m);
            }
            if (cands.isEmpty()) return null;
            String pick = pickWeightedCandidate(cands, pct);
            int[] chosen = parseUciMove("bestmove " + pick, false);
            if (validXiangqiMove(g, chosen)) return chosen;
            // 随机抽到的候选异常时退回最优着法，再不行退回其他候选
            for (String m : cands) {
                int[] mv = parseUciMove("bestmove " + m, false);
                if (validXiangqiMove(g, mv)) return mv;
            }
            return null;
        } catch (Throwable e) {
            Log.e(TAG, "pikafish failed: " + e + " tail=" + (p != null ? p.tailText() : ""));
            killPika(p);
            return null;
        }
    }

    /** 预测中国象棋红方胜率（0..1）；优先使用 Pikafish 的 WDL，缺失时退回 cp/mate 换算。失败返回 -1。 */
    public static synchronized float xiangqiRedWinrate(Context ctx, XiangqiGame g) {
        if (g == null) return -1f;
        EngineProc p = null;
        try {
            p = ensurePikafish(ctx);
            if (pikaMultiPv != 1) {
                p.send("setoption name MultiPV value 1");
                pikaMultiPv = 1;
            }
            final UciEval ev = new UciEval();
            p.drain();
            p.send("position fen " + g.engineFen());
            p.send("go movetime 280");
            p.waitMatch(new EngineProc.LineTest() {
                @Override
                public boolean test(String s) {
                    return s.startsWith("bestmove ");
                }
            }, 25000, new EngineProc.LineSink() {
                @Override
                public void onLine(String s) {
                    if (s.startsWith("info ")) parseUciEval(s, ev);
                }
            });
            double sideWin = uciSideWin(ev);
            if (sideWin < 0) return -1f;
            return (float) (g.side == XiangqiGame.RED ? sideWin : 1.0 - sideWin);
        } catch (Throwable e) {
            Log.e(TAG, "pikafish winrate failed: " + e + " tail=" + (p != null ? p.tailText() : ""));
            killPika(p);
            return -1f;
        }
    }

    private static void parsePvLine(String s, String[] pvMoves) {
        if (!s.startsWith("info ") || !s.contains(" pv ")) return;
        String[] tok = s.trim().split("\\s+");
        int pvIdx = -1;
        int mpv = 1;
        for (int i = 0; i < tok.length - 1; i++) {
            if ("multipv".equals(tok[i])) {
                try {
                    mpv = Integer.parseInt(tok[i + 1]);
                } catch (Exception e) {
                    mpv = 1;
                }
            } else if ("pv".equals(tok[i])) {
                pvIdx = i;
                break;
            }
        }
        if (pvIdx <= 0 || pvIdx + 1 >= tok.length) return;
        if (mpv < 1 || mpv > pvMoves.length) return;
        String m = tok[pvIdx + 1];
        if (isUciToken(m)) pvMoves[mpv - 1] = m;
    }

    private static void parseUciEval(String s, UciEval ev) {
        String[] tok = s.trim().split("\\s+");
        for (int i = 0; i < tok.length; i++) {
            if ("wdl".equals(tok[i]) && i + 3 < tok.length) {
                try {
                    ev.wdlW = Integer.parseInt(tok[i + 1]);
                    ev.wdlD = Integer.parseInt(tok[i + 2]);
                    ev.wdlL = Integer.parseInt(tok[i + 3]);
                    ev.hasWdl = true;
                } catch (Exception ignored) {
                }
            } else if ("score".equals(tok[i]) && i + 2 < tok.length) {
                try {
                    if ("cp".equals(tok[i + 1])) {
                        ev.cp = Integer.parseInt(tok[i + 2]);
                        ev.hasCp = true;
                    } else if ("mate".equals(tok[i + 1])) {
                        ev.mate = Integer.parseInt(tok[i + 2]);
                        ev.hasMate = true;
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** 1–100 档共用的 MultiPV 档位（1–15 → 8，16–35 → 6，36–55 → 4，56–75 → 3，76–90 → 2，91–100 → 1）。 */
    static int multiPvForStrength(int pct) {
        pct = Levels.clampPercent(pct);
        if (pct <= 15) return 8;
        if (pct <= 35) return 6;
        if (pct <= 55) return 4;
        if (pct <= 75) return 3;
        if (pct <= 90) return 2;
        return 1;
    }

    /** 1–100 档共用的限时：1% 约 45ms，按 1.6 次幂平滑涨到 100% 的 1600ms。 */
    static long moveTimeForStrength(int pct) {
        pct = Levels.clampPercent(pct);
        return Math.round(45 + (UCI_MOVETIME_MS - 45) * Math.pow(pct / 100.0, 1.6));
    }

    /** 在 MultiPV 候选里按 exp(-k·i) 加权随机选一个；100% 或单候选固定选最优。 */
    private static String pickWeightedCandidate(List<String> cands, int pct) {
        if (pct >= 100 || cands.size() <= 1) return cands.get(0);
        double k = 0.06 + 2.4 * Math.pow(pct / 100.0, 1.35);
        double total = 0;
        double[] w = new double[cands.size()];
        for (int i = 0; i < w.length; i++) {
            w[i] = Math.exp(-k * i);
            total += w[i];
        }
        double r = RND.nextDouble() * total;
        for (int i = 0; i < w.length; i++) {
            r -= w[i];
            if (r <= 0) return cands.get(i);
        }
        return cands.get(0);
    }

    /** UCI 的 score/wdl 都是行棋方视角；返回行棋方胜率（含和棋半分），无有效评估返回 -1。 */
    private static double uciSideWin(UciEval ev) {
        double sideWin;
        if (ev.hasWdl && ev.wdlW >= 0 && ev.wdlD >= 0 && ev.wdlL >= 0) {
            sideWin = (ev.wdlW + 0.5 * ev.wdlD) / 1000.0;
        } else if (ev.hasMate) {
            sideWin = ev.mate > 0 ? 0.995 : 0.005;
        } else if (ev.hasCp) {
            sideWin = 1.0 / (1.0 + Math.pow(10.0, -ev.cp / 400.0));
        } else {
            return -1;
        }
        return Math.max(0.005, Math.min(0.995, sideWin));
    }

    private static boolean validXiangqiMove(XiangqiGame g, int[] mv) {
        if (mv == null) return false;
        XiangqiGame copy = XiangqiGame.deserialize(g.serialize());
        return copy != null && copy.play(mv[0], mv[1], mv[2], mv[3]);
    }

    private static void killPika(EngineProc p) {
        if (p == null) return;
        p.kill();
        if (pikafish == p) {
            pikafish = null;
            pikaMultiPv = -1;
            pikaWdl = false;
        }
    }

    private static EngineProc ensurePikafish(Context ctx) throws Exception {
        if (pikafish == null || pikafish.isClosed()) {
            pikafish = null;
            pikaMultiPv = -1;
            pikaWdl = false;
            startPikafish(app(ctx));
        }
        return pikafish;
    }

    private static void startPikafish(Context app) throws Exception {
        File dir = EngineAssets.ensure(app, "pikafish");
        File bin = nativeLib(app, "pikafish");
        EngineProc p = new EngineProc(new String[]{bin.getAbsolutePath()}, dir);
        try {
            p.send("uci");
            p.waitPrefix("uciok", 15000);
            int cores = Runtime.getRuntime().availableProcessors();
            p.send("setoption name Threads value " + Math.max(1, Math.min(2, cores)));
            p.send("setoption name Hash value 64");
            p.send("setoption name MultiPV value 1");
            p.send("setoption name UCI_ShowWDL value true");
            File nnue = new File(dir, "pikafish.nnue");
            if (nnue.isFile()) p.send("setoption name EvalFile value " + nnue.getAbsolutePath());
            p.send("isready");
            p.waitPrefix("readyok", 40000);
        } catch (Exception e) {
            p.kill();
            throw e;
        }
        pikafish = p;
        pikaMultiPv = 1;
        pikaWdl = true;
    }

    // ==================== 国际象棋：Stockfish（UCI） ====================

    /**
     * Stockfish 1–100 档强度：与国际象棋/中国象棋一致的「思考时间 + MultiPV + 按强度加权随机选根着法」。
     * 1% 约 45ms / 8 个候选且近乎均等；100% 固定 1600ms、只取最优着法。
     * 返回 {fr, fc, tr, tc}；失败返回 null。
     */
    public static synchronized int[] chessMove(Context ctx, SquareGame g, int strengthPercent) {
        EngineProc p = null;
        try {
            p = ensureStockfish(ctx);
            String fen = g.engineFen();
            if (fen == null || fen.isEmpty()) return null;
            int pct = Levels.clampPercent(strengthPercent);
            int multiPv = multiPvForStrength(pct);
            if (sfMultiPv != multiPv) {
                p.send("setoption name MultiPV value " + multiPv);
                sfMultiPv = multiPv;
            }
            long ms = moveTimeForStrength(pct);
            final String[] pvMoves = new String[16];
            p.drain();
            p.send("position fen " + fen);
            p.send("go movetime " + ms);
            String bm = p.waitMatch(new EngineProc.LineTest() {
                @Override
                public boolean test(String s) {
                    return s.startsWith("bestmove ");
                }
            }, 25000, new EngineProc.LineSink() {
                @Override
                public void onLine(String s) {
                    parsePvLine(s, pvMoves);
                }
            });
            String bestToken = secondToken(bm);
            List<String> cands = new ArrayList<>();
            if (isUciToken(bestToken)) cands.add(bestToken);
            for (String m : pvMoves) {
                if (isUciToken(m) && !cands.contains(m)) cands.add(m);
            }
            if (cands.isEmpty()) return null;
            String pick = pickWeightedCandidate(cands, pct);
            int[] chosen = parseUciMove("bestmove " + pick, true);
            if (validChessMove(g, chosen)) return chosen;
            for (String m : cands) {
                int[] mv = parseUciMove("bestmove " + m, true);
                if (validChessMove(g, mv)) return mv;
            }
            return null;
        } catch (Throwable e) {
            Log.e(TAG, "stockfish failed: " + e + " tail=" + (p != null ? p.tailText() : ""));
            killStockfish(p);
            return null;
        }
    }

    /**
     * 预测国际象棋白方胜率（0..1）；优先使用 Stockfish 的 WDL（行棋方视角），
     * 缺失时退回 cp/mate 换算。失败返回 -1。
     */
    public static synchronized float chessWhiteWinrate(Context ctx, SquareGame g) {
        if (g == null) return -1f;
        EngineProc p = null;
        try {
            p = ensureStockfish(ctx);
            if (sfMultiPv != 1) {
                p.send("setoption name MultiPV value 1");
                sfMultiPv = 1;
            }
            final UciEval ev = new UciEval();
            p.drain();
            p.send("position fen " + g.engineFen());
            p.send("go movetime 280");
            p.waitMatch(new EngineProc.LineTest() {
                @Override
                public boolean test(String s) {
                    return s.startsWith("bestmove ");
                }
            }, 25000, new EngineProc.LineSink() {
                @Override
                public void onLine(String s) {
                    if (s.startsWith("info ")) parseUciEval(s, ev);
                }
            });
            double sideWin = uciSideWin(ev);
            if (sideWin < 0) return -1f;
            // ChessGame: 1 = 白方，2 = 黑方
            return (float) (g.turn() == 1 ? sideWin : 1.0 - sideWin);
        } catch (Throwable e) {
            Log.e(TAG, "stockfish winrate failed: " + e + " tail=" + (p != null ? p.tailText() : ""));
            killStockfish(p);
            return -1f;
        }
    }

    private static boolean validChessMove(SquareGame g, int[] mv) {
        if (mv == null) return false;
        SquareGame copy = g.copy();
        return copy != null && copy.play(mv[0], mv[1], mv[2], mv[3]);
    }

    private static EngineProc ensureStockfish(Context ctx) throws Exception {
        if (stockfish == null || stockfish.isClosed()) {
            stockfish = null;
            sfMultiPv = -1;
            startStockfish(app(ctx));
        }
        return stockfish;
    }

    private static void killStockfish(EngineProc p) {
        if (p == null) return;
        p.kill();
        if (stockfish == p) {
            stockfish = null;
            sfMultiPv = -1;
        }
    }

    private static void startStockfish(Context app) throws Exception {
        File dir = EngineAssets.ensure(app, "stockfish");
        File bin = nativeLib(app, "stockfish");
        EngineProc p = new EngineProc(new String[]{bin.getAbsolutePath()}, dir);
        try {
            p.send("uci");
            p.waitPrefix("uciok", 15000);
            int cores = Runtime.getRuntime().availableProcessors();
            p.send("setoption name Threads value " + Math.max(1, Math.min(2, cores)));
            p.send("setoption name Hash value 64");
            p.send("setoption name MultiPV value 1");
            p.send("setoption name UCI_ShowWDL value true");
            p.send("isready");
            p.waitPrefix("readyok", 40000);
        } catch (Exception e) {
            p.kill();
            throw e;
        }
        stockfish = p;
        sfMultiPv = 1;
    }

    /**
     * 解析 UCI/ICCS 走法：象棋 b2e2（a-i 文件，0-9 行，行 0 为红方底线）；
     * 国际象棋 e2e4（a-h 文件，1-8 行，行 1 为白方底线）。
     */
    private static int[] parseUciMove(String bestmove, boolean chess) {
        String mv = secondToken(bestmove);
        if (!isUciToken(mv)) return null;
        try {
            int fc = mv.charAt(0) - 'a';
            int tc = mv.charAt(2) - 'a';
            int fr, tr;
            if (chess) {
                fr = 8 - (mv.charAt(1) - '0');
                tr = 8 - (mv.charAt(3) - '0');
                if (fc < 0 || fc > 7 || tc < 0 || tc > 7 || fr < 0 || fr > 7 || tr < 0 || tr > 7) return null;
            } else {
                fr = 9 - (mv.charAt(1) - '0');
                tr = 9 - (mv.charAt(3) - '0');
                if (fc < 0 || fc > 8 || tc < 0 || tc > 8 || fr < 0 || fr > 9 || tr < 0 || tr > 9) return null;
            }
            return new int[]{fr, fc, tr, tc};
        } catch (Exception e) {
            return null;
        }
    }

    private static String secondToken(String line) {
        if (line == null) return null;
        String[] tok = line.trim().split("\\s+");
        return tok.length >= 2 ? tok[1] : null;
    }

    private static boolean isUciToken(String mv) {
        if (mv == null || mv.length() < 4 || "0000".equals(mv) || mv.startsWith("(")) return false;
        for (int i = 0; i < 4; i++) {
            char ch = mv.charAt(i);
            boolean ok = i % 2 == 0 ? (ch >= 'a' && ch <= 'i') : (ch >= '0' && ch <= '9');
            if (!ok) return false;
        }
        return true;
    }

    // ==================== 围棋：KataGo（JSON analysis） ====================

    /**
     * 按强度百分比让 KataGo 走一步。percent 1–100（19 路 10% / 13 路 50% / 9 路 100% 为各自上限，
     * 超过上限会按棋盘大小自动压回）。
     * 返回 {r, c}；停一手返回 {-1, -1}；失败返回 null。
     */
    public static synchronized int[] goMove(Context ctx, SquareGame g, int strengthPercent) {
        if (!(g instanceof GoGame)) return null;
        GoGame go = (GoGame) g;
        EngineProc p = null;
        try {
            p = ensureKataGo(ctx);
            int n = go.rows();
            int pct = Math.min(Levels.clampPercent(strengthPercent), Levels.goMaxPercentRows(n));
            int visits = Math.max(6, (int) Math.round(pct * GO_VISITS_PER_PERCENT));
            double maxTime = GO_TIME_BASE_SEC + pct * GO_TIME_PER_PERCENT_SEC;
            JSONObject q = buildKataQuery(go, "q" + (++kataSeq), visits, maxTime);
            p.send(q.toString());
            JSONObject resp = waitKataResponse(p, "\"id\":\"" + q.getString("id") + "\"");
            JSONArray infos = resp.optJSONArray("moveInfos");
            if (infos == null || infos.length() == 0) return null;

            int bestR = -1, bestC = -1;
            int bestVisits = -1;
            int passVisits = -1;
            for (int i = 0; i < infos.length(); i++) {
                JSONObject info = infos.optJSONObject(i);
                if (info == null) continue;
                String mv = info.optString("move", "");
                int v = info.optInt("visits", 0);
                if ("pass".equalsIgnoreCase(mv)) {
                    if (v > passVisits) passVisits = v;
                    continue;
                }
                int[] rc = parseGtpCoord(mv, n);
                if (rc == null) continue;
                if (!go.legalAt(rc[0], rc[1])) continue;
                if (v > bestVisits) {
                    bestVisits = v;
                    bestR = rc[0];
                    bestC = rc[1];
                }
            }
            if (passVisits >= 0 && passVisits >= bestVisits) return new int[]{-1, -1};
            if (bestR >= 0) return new int[]{bestR, bestC};
            return null;
        } catch (Throwable e) {
            Log.e(TAG, "katago failed: " + e + " tail=" + (p != null ? p.tailText() : ""));
            killKataGo(p);
            return null;
        }
    }

    /**
     * 预测围棋黑方胜率（0..1）；失败返回 -1。
     * 读取 rootInfo.winrate（配置 reportAnalysisWinratesAs = BLACK，即黑方视角），
     * 再以空盘 50/50 做 logit 校准（消除 tf2 网络在小棋盘贴目上的先验偏差，只改显示刻度）。
     */
    public static synchronized float goBlackWinrate(Context ctx, SquareGame g) {
        if (!(g instanceof GoGame)) return -1f;
        GoGame go = (GoGame) g;
        if (!hasAnyStone(go)) return 0.5f;
        int n = go.rows();
        EngineProc p = null;
        try {
            p = ensureKataGo(ctx);
            JSONObject q = buildKataQuery(go, "e" + (++kataSeq), GO_EVAL_VISITS, GO_EVAL_TIME_SEC);
            p.send(q.toString());
            JSONObject resp = waitKataResponse(p, "\"id\":\"" + q.getString("id") + "\"");
            double raw = Double.NaN;
            JSONObject ri = resp.optJSONObject("rootInfo");
            if (ri != null) raw = ri.optDouble("winrate", Double.NaN);
            if (Double.isNaN(raw)) {
                JSONArray infos = resp.optJSONArray("moveInfos");
                if (infos != null && infos.length() > 0) {
                    JSONObject first = infos.optJSONObject(0);
                    if (first != null) raw = first.optDouble("winrate", Double.NaN);
                }
            }
            if (Double.isNaN(raw) || raw < 0 || raw > 1) return -1f;
            return calibrateGoBlack(n, go.japaneseRule(), raw);
        } catch (Throwable e) {
            Log.e(TAG, "katago winrate failed: " + e + " tail=" + (p != null ? p.tailText() : ""));
            killKataGo(p);
            return -1f;
        }
    }

    private static boolean hasAnyStone(GoGame go) {
        for (int r = 0; r < go.rows(); r++)
            for (int c = 0; c < go.cols(); c++)
                if (go.at(r, c) == 1 || go.at(r, c) == 2) return true;
        return false;
    }

    static float calibrateGoBlack(int n, boolean japanese, double raw) {
        raw = Math.max(0.004, Math.min(0.996, raw));
        double base;
        if (n <= 9) base = GO_BASE_9[japanese ? 1 : 0];
        else if (n <= 13) base = GO_BASE_13[japanese ? 1 : 0];
        else base = GO_BASE_19[japanese ? 1 : 0];
        base = Math.max(0.004, Math.min(0.996, base));
        double logitRaw = Math.log(raw / (1.0 - raw));
        double logitBase = Math.log(base / (1.0 - base));
        double p = 1.0 / (1.0 + Math.exp(-(logitRaw - logitBase)));
        return (float) Math.max(0.01, Math.min(0.99, p));
    }

    private static JSONObject buildKataQuery(GoGame go, String id, int maxVisits, double maxTime) throws Exception {
        int n = go.rows();
        JSONObject q = new JSONObject();
        q.put("id", id);
        JSONArray stones = new JSONArray();
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                int v = go.at(r, c);
                if (v == 1 || v == 2) {
                    JSONArray st = new JSONArray();
                    st.put(v == 1 ? "B" : "W");
                    st.put(gtpCoord(r, c, n));
                    stones.put(st);
                }
            }
        }
        q.put("initialStones", stones);
        q.put("moves", new JSONArray());
        q.put("initialPlayer", go.turn() == 1 ? "B" : "W");
        boolean jp = go.japaneseRule();
        q.put("rules", jp ? "japanese" : "chinese");
        q.put("komi", jp ? 6.5 : 7.5);
        q.put("boardXSize", n);
        q.put("boardYSize", n);
        q.put("maxVisits", maxVisits);
        q.put("includePolicy", false);
        JSONObject ov = new JSONObject();
        ov.put("maxTime", maxTime);
        ov.put("wideRootNoise", 0.0);
        q.put("overrideSettings", ov);
        return q;
    }

    private static JSONObject waitKataResponse(EngineProc p, String idToken) throws Exception {
        String line = p.waitMatch(new EngineProc.LineTest() {
            @Override
            public boolean test(String s) {
                if (!s.startsWith("{")) return false;
                if (!s.contains(idToken)) return false;
                return s.contains("\"isDuringSearch\":false") || s.contains("\"error\"");
            }
        }, kataEverReady ? 45000 : 120000);
        kataEverReady = true;
        JSONObject resp = new JSONObject(line);
        if (resp.has("error")) throw new IOException("katago: " + resp.optString("error"));
        return resp;
    }

    private static EngineProc ensureKataGo(Context ctx) throws Exception {
        if (katago == null || katago.isClosed()) {
            katago = null;
            kataEverReady = false;
            startKataGo(app(ctx));
        }
        return katago;
    }

    private static void killKataGo(EngineProc p) {
        if (p == null) return;
        p.kill();
        if (katago == p) {
            katago = null;
            kataEverReady = false;
        }
    }

    private static void startKataGo(Context app) throws Exception {
        File dir = EngineAssets.ensure(app, "katago");
        File bin = nativeLib(app, "katago");
        // 构建工具在合并 assets 时可能把 .gz 自动解压（如 model.bin.gz → model.bin），这里全部兼容。
        File model = new File(dir, "model.bin");
        if (!model.isFile()) model = new File(dir, "model.bin.gz");
        if (!model.isFile()) model = new File(dir, "model.txt");
        if (!model.isFile()) model = new File(dir, "model.txt.gz");
        File cfg = new File(dir, "analysis.cfg");
        if (!model.isFile()) throw new IOException("missing katago model: " + model);
        if (!cfg.isFile()) throw new IOException("missing katago config: " + cfg);
        EngineProc p = new EngineProc(new String[]{
                bin.getAbsolutePath(), "analysis", "-model", model.getAbsolutePath(),
                "-config", cfg.getAbsolutePath()}, dir);
        katago = p;
        kataEverReady = false;
    }

    private static String gtpCoord(int r, int c, int n) {
        return "" + GTP_COLS.charAt(c) + (n - r);
    }

    private static int[] parseGtpCoord(String s, int n) {
        if (s == null || s.length() < 2) return null;
        char colCh = Character.toUpperCase(s.charAt(0));
        int c = GTP_COLS.indexOf(colCh);
        if (c < 0 || c >= n) return null;
        try {
            int rowNum = Integer.parseInt(s.substring(1));
            int r = n - rowNum;
            if (r < 0 || r >= n) return null;
            return new int[]{r, c};
        } catch (Exception e) {
            return null;
        }
    }

    // ==================== 生命周期 ====================

    /** 结束所有引擎进程（阻塞在引擎计算上的后台线程会很快收到 EOF 并返回 null / -1）。 */
    public static synchronized void shutdownAll() {
        List<EngineProc> list = new ArrayList<>();
        if (rapfi != null) list.add(rapfi);
        if (pikafish != null) list.add(pikafish);
        if (stockfish != null) list.add(stockfish);
        if (katago != null) list.add(katago);
        rapfi = null;
        pikafish = null;
        stockfish = null;
        katago = null;
        rapfiRule = -1;
        rapfiStrength = -1;
        pikaMultiPv = -1;
        pikaWdl = false;
        sfMultiPv = -1;
        kataEverReady = false;
        for (EngineProc p : list) p.kill();
    }

    private static Context app(Context ctx) {
        Context a = ctx.getApplicationContext();
        return a != null ? a : ctx;
    }

    private static File nativeLib(Context app, String name) throws IOException {
        String dir = app.getApplicationInfo().nativeLibraryDir;
        if (dir == null) throw new IOException("nativeLibraryDir null");
        File f = new File(dir, "lib" + name + ".so");
        if (!f.isFile()) throw new IOException("missing native lib: " + f);
        return f;
    }
}