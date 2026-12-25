package com.lean.board;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.lean.board.gomoku.GomokuBoardView;
import com.lean.board.gomoku.GomokuGame;
import com.lean.board.gomoku.GameLog;
import com.lean.board.net.Net;
import com.lean.board.xiangqi.XiangqiBoardView;
import com.lean.board.xiangqi.XiangqiGame;
import com.lean.board.engine.Levels;

import org.json.JSONObject;

import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 对局页：人机 / 双人 / 局域网联机，两种棋共用。 */
public class PlayActivity extends BaseActivity {

    public static final int MODE_AI = 0, MODE_PVP = 1, MODE_LAN = 2;

    private int gameType;   // 0 五子棋 1 象棋
    private int mode;
    private int humanSide;  // 各棋自己的颜色编码
    private boolean renju;

    private GomokuGame gg;
    private XiangqiGame xg;
    private BoardUi board;
    private TextView status;
    private TextView checkBanner;
    private WinRateBar winRateBar;
    private final ExecutorService evalExec = Executors.newSingleThreadExecutor();
    private volatile int evalSeq = 0;
    private String evalSig = "";
    private int checkShownMove = -1;
    private LinearLayout root;
    private final Handler handler = new Handler();
    private int aiToken = 0;
    private boolean archived = false;

    private Net.Session sess;
    private boolean lanEnded = false;
    private boolean undoPending, drawPending, rematchPending, endDialogShown;
    // ===== 断线重连 =====
    private volatile Socket readerSock;
    private boolean reconnecting;
    private boolean leaving;
    private int offN;
    private String offH = "";
    /** 最近一次收到对方任何数据的时刻，用来判断“连接已经半死”。 */
    private volatile long lastRecv = System.currentTimeMillis();
    /** 回到前台时立刻叫醒重连线程，不用等 2 秒轮询。 */
    private volatile boolean kickNow;
    /** 断线后给对方多少时间回来（切后台很久也能接上）。 */
    private static final long RESUME_WINDOW_MS = 300000L;
    /** 超过这么久没收到对方任何数据（含心跳），就判定掉线。 */
    private static final long SILENT_MS = 60000L;
    private GlassDialog endDialog;
    /** forceEnd 专用：判和棋。 */
    private static final int DRAW = -2;
    private final long gameStartAt = System.currentTimeMillis();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent it = getIntent();
        gameType = it.getIntExtra("game", 0);
        mode = it.getIntExtra("mode", MODE_AI);
        humanSide = it.getIntExtra("side", gameType == 0 ? GomokuGame.BLACK : XiangqiGame.RED);
        renju = it.getBooleanExtra("renju", false);
        int diff = it.getIntExtra("diff", 1);
        if (mode == MODE_AI) diff = Levels.clampPercent(diff);

        root = page();
        setContentView(root);

        if (mode == MODE_LAN) {
            sess = Net.session;
            if (sess == null || sess.ended) {
                finish();
                return;
            }
            if (sess.game == Net.GAME_GOMOKU || sess.game == Net.GAME_XIANGQI) gameType = sess.game;
            if (gameType == 0) humanSide = sess.mySide == 2 ? GomokuGame.WHITE : GomokuGame.BLACK;
            else humanSide = sess.mySide == 2 ? XiangqiGame.BLACK : XiangqiGame.RED;
            renju = sess.renju;
            Net.busy = true;
        }

        if (it.getBooleanExtra("resume", false)) {
            if (gameType == 0) gg = SaveStore.loadGomoku(this);
            else xg = SaveStore.loadXiangqi(this);
            if (gg != null) {
                humanSide = gg.humanSide;
                renju = gg.renju;
                mode = gg.mode == 1 ? MODE_PVP : MODE_AI;
            } else if (xg != null) {
                humanSide = xg.humanSide;
                mode = xg.mode == 1 ? MODE_PVP : MODE_AI;
            }
        }
        if (gameType == 0) {
            if (gg == null) {
                gg = new GomokuGame();
                gg.mode = mode == MODE_AI ? 2 : (mode == MODE_PVP ? 1 : 3);
                gg.difficulty = diff;
                gg.humanSide = humanSide;
                gg.renju = renju;
            }
            GomokuBoardView v = new GomokuBoardView(this);
            v.setGame(gg);
            v.setOnMoveListener((r, c) -> onBoardMove(0, 0, r, c));
            board = v;
        } else {
            if (xg == null) {
                xg = new XiangqiGame();
                xg.mode = mode == MODE_AI ? 2 : (mode == MODE_PVP ? 1 : 3);
                xg.difficulty = diff;
                xg.humanSide = humanSide;
            }
            XiangqiBoardView v = new XiangqiBoardView(this);
            v.setGame(xg);
            // 人机/联机执黑（后手）时翻转棋盘，让黑方在下方
            v.setFlipped(mode != MODE_PVP && humanSide == XiangqiGame.BLACK);
            v.setOnMoveListener(this::onBoardMove);
            v.setOnIllegalCheckListener(() -> toast(getString(R.string.check_illegal)));
            board = v;
        }
        board.setPrefs(Settings.hints(this), Settings.lastMark(this), Settings.anim(this));
        archived = isOver();

        status = new TextView(this);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(Ui.text(this));
        status.setPadding(16, 20, 16, 12);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.glass(this, 22));
        bar.setElevation(dp(3));
        int bp = dp(8);
        bar.setPadding(bp, bp, bp, bp);
        Button undo = btn(getString(R.string.undo));
        Button restart = btn(getString(R.string.restart));
        Button resign = btn(getString(R.string.lan_resign));
        Button drawBtn = btn(getString(R.string.lan_draw));
        Button menu = btn(getString(R.string.menu));
        undo.setTextSize(13);
        restart.setTextSize(13);
        resign.setTextSize(13);
        drawBtn.setTextSize(13);
        menu.setTextSize(13);
        undo.setOnClickListener(v -> doUndo());
        restart.setOnClickListener(v -> doRestart());
        resign.setOnClickListener(v -> doResign());
        drawBtn.setOnClickListener(v -> doDrawReq());
        menu.setOnClickListener(v -> exitToMenu());
        Button[] barBtns = mode == MODE_LAN
                ? new Button[]{undo, resign, drawBtn, menu}
                : new Button[]{undo, restart, menu};
        for (Button b : barBtns) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, -2, 1f);
            blp.setMargins(dp(3), 0, dp(3), 0);
            bar.addView(b, blp);
        }

        root.addView(status);

        checkBanner = new TextView(this);
        checkBanner.setText(getString(R.string.check));
        checkBanner.setTextSize(19);
        checkBanner.setGravity(Gravity.CENTER);
        checkBanner.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        checkBanner.setTextColor(0xFFE53935);
        checkBanner.setPadding(12, 2, 12, 8);
        checkBanner.setVisibility(View.GONE);
        root.addView(checkBanner, new LinearLayout.LayoutParams(-1, -2));

        winRateBar = new WinRateBar(this);
        if (gameType == 0) {
            winRateBar.setLabels(getString(R.string.piece_black), getString(R.string.piece_white));
            winRateBar.setColors(0xFF202124, 0xFFF7F7F7);
        } else {
            winRateBar.setLabels(getString(R.string.piece_red), getString(R.string.piece_black));
            winRateBar.setColors(0xFFD32F2F, 0xFF212121);
        }
        winRateBar.setLeftWin(0.5f, false);
        winRateBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams wrLp = new LinearLayout.LayoutParams(-1, dp(25));
        wrLp.setMargins(dp(22), dp(2), dp(22), dp(4));
        root.addView(winRateBar, wrLp);

        if (gameType == 0) {
            // 五子棋棋盘稍微下移一点，视觉更居中
            android.widget.FrameLayout box = new android.widget.FrameLayout(this);
            box.setPadding(0, dp(22), 0, dp(2));
            box.addView(board.view(), new android.widget.FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            root.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            root.addView(board.view(), new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, -2);
        barLp.setMargins(dp(12), dp(6), dp(12), dp(10));
        root.addView(bar, barLp);
        refresh();
        if (!historyEmpty()) writeCurrentLog();

        if (mode == MODE_LAN) {
            bindResume();
            startReader();
        } else scheduleAiIfNeeded();
    }

    // ==================== 引擎适配 ====================

    private boolean isOver() {
        return gameType == 0 ? gg.over : xg.over;
    }

    private int cur() {
        return gameType == 0 ? gg.current : xg.side;
    }

    private int historySize() {
        return gameType == 0 ? gg.history.size() : xg.history.size();
    }

    private boolean historyEmpty() {
        return historySize() == 0;
    }

    private int aiColor() {
        if (gameType == 0) return humanSide == GomokuGame.BLACK ? GomokuGame.WHITE : GomokuGame.BLACK;
        return humanSide == XiangqiGame.RED ? XiangqiGame.BLACK : XiangqiGame.RED;
    }

    private int capturedAt(int tr, int tc) {
        return gameType == 0 ? 0 : xg.board[tr * 9 + tc];
    }

    private boolean play(int fr, int fc, int tr, int tc) {
        return gameType == 0 ? gg.play(tr, tc) : xg.play(fr, fc, tr, tc);
    }

    private boolean engineUndo() {
        return gameType == 0 ? gg.undo() : xg.undo();
    }

    private void engineReset() {
        if (gameType == 0) gg.reset();
        else xg.reset();
    }

    private String serialize() {
        return gameType == 0 ? gg.serialize() : xg.serialize();
    }

    private void markLast(int ms, int depth, int nodes, int score) {
        if (gameType == 0) gg.markLastMove(ms, depth, nodes, score);
        else xg.markLastMove(ms, depth, nodes, score);
    }

    private void persist() {
        if (mode == MODE_LAN) return;
        if (gameType == 0) SaveStore.saveGomoku(this, gg);
        else SaveStore.saveXiangqi(this, xg);
    }

    private void writeCurrentLog() {
        if (gameType == 0) GameLog.writeCurrent(this, gg);
        else com.lean.board.xiangqi.GameLog.writeCurrent(this, xg);
    }

    private void archiveLog() {
        if (gameType == 0) GameLog.archive(this, gg);
        else com.lean.board.xiangqi.GameLog.archive(this, xg);
    }

    // ==================== 走子 ====================

    private void onBoardMove(int fr, int fc, int tr, int tc) {
        if (isOver() || cur() != humanSide && mode != MODE_PVP) return;
        int cap = capturedAt(tr, tc);
        if (play(fr, fc, tr, tc)) {
            haptic(board.view());
            clickSound(board.view());
            board.animateMove(fr, fc, tr, tc, cap);
            if (mode == MODE_LAN) sendMove(fr, fc, tr, tc);
            afterChange();
        } else if (gameType == 0 && renju && gg.current == GomokuGame.BLACK
                && gg.board[tr][tc] == GomokuGame.EMPTY) {
            String why = gg.forbiddenReason(tr, tc);
            if (why != null) {
                status.setText(modeTitle() + "  " + getString(R.string.forbidden_fmt, reasonEn(why)));
            }
        }
    }

    private String reasonEn(String zh) {
        if (Settings.lang(this) == Settings.LANG_ZH) return zh;
        if (zh.contains("长连")) return getString(R.string.forbidden_overline);
        if (zh.contains("四四")) return getString(R.string.forbidden_44);
        if (zh.contains("三三")) return getString(R.string.forbidden_33);
        return getString(R.string.forbidden_generic);
    }

    private void afterChange() {
        refresh();
        if (mode == MODE_LAN) {
            // 联机对局也进历史（供回放），终局只记一次
            if (isOver()) {
                if (!archived) {
                    recordHistory();
                    archived = true;
                }
            } else {
                archived = false;
            }
            return;
        }
        {
            persist();
            writeCurrentLog();
            if (isOver()) {
                if (!archived) {
                    archiveLog();
                    recordHistory();
                    archived = true;
                }
            } else {
                archived = false;
            }
            scheduleAiIfNeeded();
        }
    }

    /** 终局后写入应用内历史（供演示回放）。 */
    private void recordHistory() {
        HistoryStore.Entry e = new HistoryStore.Entry();
        e.kind = gameType == 0 ? "gomoku" : "xiangqi";
        e.mode = mode;
        e.side = humanSide;
        e.winner = gameType == 0 ? gg.winner : xg.winner;
        e.diff = gameType == 0 ? gg.difficulty : xg.difficulty;
        e.rule = renju ? 1 : 0;
        e.sec = (int) ((System.currentTimeMillis() - gameStartAt) / 1000);
        e.at = System.currentTimeMillis();
        if (gameType == 0) {
            for (int[] m : gg.history) e.moves.add(m.clone());
        } else {
            for (int[] m : xg.history) e.moves.add(m.clone());
        }
        HistoryStore.add(this, e);
    }

    // ==================== AI ====================

    private void scheduleAiIfNeeded() {
        if (mode != MODE_AI) return;
        handler.removeCallbacksAndMessages(null);
        aiToken++;
        if (!isOver() && cur() != humanSide) {
            final int token = aiToken;
            handler.postDelayed(() -> startAi(token), 280);
        }
    }

    private void startAi(final int token) {
        if (token != aiToken || isOver() || cur() == humanSide) return;
        final String snap = serialize();
        final int movesBefore = historySize();
        Thread t = new Thread(() -> {
            long t0 = System.currentTimeMillis();
            final int[] m;
            final int ms, depth, nodes, score;
            if (gameType == 0) {
                GomokuGame s = GomokuGame.deserialize(snap);
                if (s == null) return;
                int[] best = null;
                // 所有难度都走 Rapfi（1–100% 强度）；任何异常回退到内置 AI
                best = com.lean.board.engine.EngineHub.gomokuMove(
                        getApplicationContext(), s, aiColor(), Levels.clampPercent(s.difficulty));
                m = best != null ? best : s.aiMove(aiColor());
                ms = (int) (System.currentTimeMillis() - t0);
                depth = s.reachedDepth();
                nodes = s.lastNodes();
                score = s.lastScore();
            } else {
                XiangqiGame s = XiangqiGame.deserialize(snap);
                if (s == null) return;
                int[] best = null;
                // 所有难度都走 Pikafish（1–100% 强度）；任何异常回退到内置 AI
                best = com.lean.board.engine.EngineHub.xiangqiMove(
                        getApplicationContext(), s, Levels.clampPercent(s.difficulty));
                m = best != null ? best : s.aiMove(aiColor());
                ms = (int) (System.currentTimeMillis() - t0);
                depth = s.reachedDepth();
                nodes = s.lastNodes();
                score = s.lastScore();
            }
            handler.post(() -> {
                if (token != aiToken || isOver() || cur() == humanSide
                        || historySize() != movesBefore || m == null) return;
                if (gameType == 0) {
                    if (!gg.play(m[0], m[1])) return;
                    gg.markLastMove(ms, depth, nodes, score);
                    board.animateMove(m[0], m[1], m[0], m[1], 0);
                } else {
                    int cap = capturedAt(m[2], m[3]);
                    if (!xg.play(m[0], m[1], m[2], m[3])) return;
                    xg.markLastMove(ms, depth, nodes, score);
                    board.animateMove(m[0], m[1], m[2], m[3], cap);
                }
                haptic(board.view());
                clickSound(board.view());
                afterChange();
            });
        }, "board-ai");
        t.setDaemon(true);
        t.start();
    }

    // ==================== 悔棋 / 重开 / 退出 ====================

    private void doUndo() {
        if (mode == MODE_LAN) {
            doUndoReq();
            return;
        }
        if (engineUndo()) {
            board.clearSelection();
            afterChange();
        }
    }

    private void doRestart() {
        if (mode == MODE_LAN) {
            toast(getString(R.string.lan_no_restart));
            return;
        }
        engineReset();
        board.clearSelection();
        afterChange();
    }

    // ==================== 联机：悔棋申请 / 认输 / 求和 / 再来一局（换色） ====================

    /**
     * 联机悔棋分两种：
     * ① 我刚落子、对方还没走 → 只撤我这一手，单方生效，仅通知对方（对方镜像回退一手）；
     * ② 对方已经落子（现在轮到我）→ 要撤的是“对方一手 + 我一手”，必须对方同意。
     */
    private void doUndoReq() {
        if (lanEnded || sess == null || sess.closed) return;
        if (isOver()) {
            toast(getString(R.string.lan_undo_over));
            return;
        }
        if (undoPending) {
            toast(getString(R.string.lan_req_wait));
            return;
        }
        if (historySize() < 1) {
            toast(getString(R.string.undo_lan_na));
            return;
        }
        if (cur() != humanSide) {
            // 窗口①：我方刚落子、对方未落子 → 直接撤回，无需同意
            if (!engineUndo()) {
                toast(getString(R.string.undo_lan_na));
                return;
            }
            board.clearSelection();
            try {
                JSONObject o = Net.msg("undo_solo");
                o.put("n", historySize() - 1);
                o.put("h", digest());
                if (!sess.send(o)) {
                    goOffline();
                    return;
                }
            } catch (Exception ex) {
                goOffline();
                return;
            }
            toast(getString(R.string.lan_undo_solo_done));
            afterChange();
            return;
        }
        // 窗口②：对方已落子 → 双方各回退两手，需对方同意
        if (historySize() < 2) {
            toast(getString(R.string.undo_lan_na));
            return;
        }
        undoPending = true;
        if (!sess.send(Net.msg("undo_req"))) {
            undoPending = false;
            goOffline();
            return;
        }
        toast(getString(R.string.lan_undo_sent));
    }

    /** 双方同时回退两手（一手我方、一手对方），轮次回到申请方。 */
    private void undoTwo() {
        int n = 0;
        while (n < 2 && historySize() > 0 && engineUndo()) n++;
        board.clearSelection();
        afterChange();
    }

    private void doResign() {
        if (isOver() || lanEnded) return;
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.lan_resign))
                .setMessage(getString(R.string.lan_resign_confirm))
                .addCancel(getString(R.string.cancel))
                .addButton(getString(R.string.lan_resign), true, () -> {
                    if (mode == MODE_LAN && sess != null && !sess.closed) sess.send(Net.msg("resign"));
                    forceEnd(opponentSide());
                    afterChange();
                })
                .show();
    }

    private void doDrawReq() {
        if (mode != MODE_LAN || isOver() || lanEnded || sess == null || sess.closed) return;
        if (drawPending) {
            toast(getString(R.string.lan_req_wait));
            return;
        }
        drawPending = true;
        if (!sess.send(Net.msg("draw_req"))) {
            drawPending = false;
            goOffline();
            return;
        }
        toast(getString(R.string.lan_draw_sent));
    }

    /** 直接把本局判为结束：winner 传具体胜方，和棋传 DRAW。 */
    private void forceEnd(int winner) {
        if (gameType == 0) {
            gg.over = true;
            gg.winner = winner == DRAW ? GomokuGame.EMPTY : winner;
        } else {
            xg.over = true;
            xg.winner = winner == DRAW ? -1 : winner;
        }
        board.setLocked(true);
    }

    private int opponentSide() {
        if (gameType == 0) return humanSide == GomokuGame.BLACK ? GomokuGame.WHITE : GomokuGame.BLACK;
        return humanSide == XiangqiGame.RED ? XiangqiGame.BLACK : XiangqiGame.RED;
    }

    /** 联机再来一局：双方交换执子（先后手对调）后清空棋局。 */
    private void doRematchReq() {
        if (lanEnded || sess == null || sess.closed) return;
        if (rematchPending) {
            toast(getString(R.string.lan_req_wait));
            return;
        }
        rematchPending = true;
        if (!sess.send(Net.msg("rematch"))) {
            rematchPending = false;
            goOffline();
            return;
        }
        toast(getString(R.string.lan_rematch_sent));
    }

    private void swapAndReset() {
        // 结束弹窗可能还叠在屏幕上（对方请求再来一局时），先关掉再重开
        if (endDialog != null && endDialog.isShowing()) endDialog.dismiss();
        endDialog = null;
        humanSide = opponentSide();
        engineReset();
        board.clearSelection();
        undoPending = drawPending = rematchPending = false;
        endDialogShown = false;
        lanEnded = false;
        afterChange();
        toast(getString(R.string.lan_rematch_start));
    }

    /** 联机终局弹窗：再来一局（换色）/ 退出。 */
    private void maybeShowEndDialog() {
        if (mode != MODE_LAN || !isOver() || endDialogShown || lanEnded) return;
        endDialogShown = true;
        int winner = gameType == 0 ? gg.winner : xg.winner;
        boolean draw = gameType == 0 ? winner == GomokuGame.EMPTY : winner < 0;
        String title = draw ? getString(R.string.lan_game_draw)
                : (winner == humanSide ? getString(R.string.lan_game_win) : getString(R.string.lan_game_lose));
        endDialog = new GlassDialog(this)
                .setDialogTitle(title)
                .setMessage(getString(R.string.lan_rematch_hint))
                .addButton(getString(R.string.menu), false, this::exitToMenu)
                .addButton(getString(R.string.lan_again), true, this::doRematchReq);
        endDialog.setCancelable(false);
        endDialog.show();
    }

    private void exitToMenu() {
        leaving = true;
        if (mode == MODE_LAN) {
            if (sess != null && !sess.closed) {
                sess.send(Net.msg("bye"));
                sess.close();
            }
            Net.session = null;
            Net.busy = false;
        } else {
            persist();
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        exitToMenu();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mode != MODE_LAN) persist();
    }

    /** 回到前台：重连窗口重新计时并立刻重试；若后台期间连接已死则主动转入重连。 */
    @Override
    protected void onResume() {
        super.onResume();
        if (mode != MODE_LAN || lanEnded || leaving || sess == null || sess.ended) return;
        if (reconnecting) {
            handler.removeCallbacks(reconnectTimeout);
            handler.postDelayed(reconnectTimeout, RESUME_WINDOW_MS);
            kickNow = true;
        } else if (System.currentTimeMillis() - lastRecv > SILENT_MS) {
            goOffline();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        evalSeq++;
        evalExec.shutdownNow();
        new Thread(() -> com.lean.board.engine.EngineHub.shutdownAll(), "engine-stop").start();
        handler.removeCallbacksAndMessages(null);
        aiToken++;
        // 只有用户主动退出（退出菜单/返回键）才告诉对方“我走了”；
        // 切后台、被系统回收不算退出，交给断线重连去处理。
        if (leaving && mode == MODE_LAN && sess != null && !sess.ended) {
            sess.send(Net.msg("bye"));
            sess.close();
            Net.session = null;
            Net.busy = false;
        }
    }

    // ==================== 联机 ====================

    private final Runnable ping = new Runnable() {
        @Override
        public void run() {
            if (sess == null || lanEnded) return;
            if (System.currentTimeMillis() - lastRecv > SILENT_MS) {
                // 连接半死（对方进程被冻结/网络切换）：读线程还阻塞着，只能靠心跳发现
                goOffline();
                return;
            }
            if (!sess.send(Net.msg("ping"))) {
                // 写不出去说明这条连接已经断了（切后台 / 换网络）：立刻转入重连
                goOffline();
                return;
            }
            handler.postDelayed(this, 15000);
        }
    };

    /** 挂上重连回调：收到对方的 resume 由这里校验局面。 */
    private void bindResume() {
        if (sess == null) return;
        sess.resumeCb = new Net.Session.ResumeCb() {
            @Override
            public void onResumed(int n, String h, boolean incoming) {
                handler.post(() -> handleResumed(n, h, incoming));
            }

            @Override
            public void onResumeFailed() {
                handler.post(PlayActivity.this::peerLeft);
            }
        };
    }

    /** 读线程可以在重连后被重启多次；绑定的 socket 一变就静默退出，不误判掉线。 */
    private void startReader() {
        if (sess == null || sess.socket == null) return;
        final Net.Session s0 = sess;
        final Socket sock = s0.socket;
        final java.io.BufferedReader rin = s0.in;
        readerSock = sock;
        lastRecv = System.currentTimeMillis();
        Thread t = new Thread(() -> {
            try {
                String line;
                while ((line = rin.readLine()) != null) {
                    final JSONObject o;
                    try {
                        o = new JSONObject(line);
                    } catch (Exception bad) {
                        continue;
                    }
                    lastRecv = System.currentTimeMillis();
                    if ("ping".equals(o.optString("t"))) continue;
                    handler.post(() -> handleNet(o));
                }
            } catch (Exception ignored) {
            }
            handler.post(() -> onReaderExit(s0, sock));
        }, "lan-read");
        t.setDaemon(true);
        t.start();
        handler.removeCallbacks(ping);
        handler.postDelayed(ping, 15000);
    }

    private void onReaderExit(Net.Session s0, Socket sock) {
        if (lanEnded || leaving || sess == null || sess != s0) return;
        if (s0.socket != null && s0.socket != sock) return;   // 已经换成新连接了
        goOffline();
    }

    /** 进入“对方离线、重连中”状态：锁盘、保留对这局的判定，60 秒内可恢复。 */
    private void goOffline() {
        if (lanEnded || reconnecting || leaving) return;
        reconnecting = true;
        if (sess != null) sess.offline = true;
        offN = historySize();
        offH = digest();
        board.clearSelection();
        board.setLocked(true);
        status.setText(getString(R.string.lan_reconnecting));
        startReconnectLoop();
        handler.removeCallbacks(reconnectTimeout);
        handler.postDelayed(reconnectTimeout, RESUME_WINDOW_MS);
    }

    private final Runnable reconnectTimeout = () -> {
        if (!reconnecting) return;
        peerLeft();
    };

    /** 监听侧（被邀请方）什么都不用做，端口还在；发起侧（客户端）每 2 秒连一次。 */
    private void startReconnectLoop() {
        final Net.Session s0 = sess;
        if (s0 == null || s0.ended) return;
        if (s0.hostSide) return;
        Thread t = new Thread(() -> {
            while (reconnecting && !lanEnded && !leaving && !s0.ended) {
                if (Net.resumeConnect(s0, offN, offH)) {
                    handler.post(() -> {
                        if (!lanEnded) startReader();   // 读 resume_ok
                    });
                    return;
                }
                // 2 秒一轮，但回到前台时可以插队立刻重试
                kickNow = false;
                for (int i = 0; i < 20; i++) {
                    if (!reconnecting || lanEnded || leaving || s0.ended) return;
                    if (kickNow) break;
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "lan-reconnect");
        t.setDaemon(true);
        t.start();
    }

    /** 收到（或由我发起后进入的）重连：校验局面指纹，一致才恢复对局。 */
    private void handleResumed(int n, String h, boolean incoming) {
        if (lanEnded || sess == null) return;
        if (n != historySize() || !h.equals(digest())) {
            if (incoming && !sess.closed) sess.send(Net.msg("resume_bad"));
            toast(getString(R.string.lan_resume_failed));
            resetResumeState();
            peerLeft();
            return;
        }
        if (incoming) {
            // 我是监听侧：新连接已装上，先把读线程挂到新 socket 上，再回执
            startReader();
            sess.send(Net.msg("resume_ok"));
            finishResume();
        }
        // 发起侧：等 resume_ok 再恢复
    }

    private void resetResumeState() {
        reconnecting = false;
        handler.removeCallbacks(reconnectTimeout);
        if (sess != null) sess.offline = false;
    }

    private void finishResume() {
        resetResumeState();
        board.setLocked(false);
        refresh();
        toast(getString(R.string.lan_resumed));
    }

    private void peerLeft() {
        if (lanEnded || sess == null) return;
        reconnecting = false;
        handler.removeCallbacks(reconnectTimeout);
        lanEnded = true;
        sess.close();
        Net.busy = false;
        Net.session = null;
        board.setLocked(true);
        refresh();
        toast(getString(R.string.lan_peer_left));
    }

    /** 联机“数据异常”：对方同步来的棋步/局面指纹与本地对不上（被改过存档或走了非法步）。 */
    private void desync() {
        android.util.Log.d("LN", "desync!");
        if (lanEnded) return;
        lanEnded = true;
        if (sess != null) sess.close();
        Net.busy = false;
        Net.session = null;
        board.setLocked(true);
        refresh();
        GlassDialog gd = new GlassDialog(this)
                .setDialogTitle(getString(R.string.lan_data_error_title))
                .setMessage(getString(R.string.lan_data_error_msg))
                .addButton(getString(R.string.menu), true, () -> {
                    leaving = true;
                    finish();
                });
        gd.setCancelable(false);
        gd.show();
    }

    /** 局面指纹（FNV-1a 64 位）：棋盘 + 行棋方 + 胜负，双方必须一致。 */
    private String digest() {
        long h = 0xcbf29ce484222325L;
        if (gameType == 0) {
            for (int[] row : gg.board) {
                for (int v : row) h = (h ^ (v + 3)) * 0x100000001b3L;
            }
            h = (h ^ gg.current) * 0x100000001b3L;
            h = (h ^ (gg.over ? 1 : 9)) * 0x100000001b3L;
            h = (h ^ (gg.winner + 1)) * 0x100000001b3L;
        } else {
            for (int v : xg.board) h = (h ^ (v + 3)) * 0x100000001b3L;
            h = (h ^ xg.side) * 0x100000001b3L;
            h = (h ^ (xg.over ? 1 : 9)) * 0x100000001b3L;
            h = (h ^ (xg.winner + 1)) * 0x100000001b3L;
        }
        return Long.toHexString(h);
    }

    private void sendMove(int fr, int fc, int tr, int tc) {
        JSONObject o = Net.msg("move");
        try {
            o.put("n", historySize() - 1);
            o.put("fr", fr);
            o.put("fc", fc);
            o.put("tr", tr);
            o.put("tc", tc);
            o.put("h", digest());
        } catch (Exception ignored) {
        }
        if (!sess.send(o)) goOffline();
    }

    /**
     * 处理对方消息：
     * move 必须满足 ①步序号 == 本地历史长度 ②轮到我方行棋 ③按规则走得通 ④走完后的局面指纹与对方一致；
     * 任一不满足即“数据异常”。
     */
    private void handleNet(JSONObject o) {
        android.util.Log.d("LN", "handleNet " + o);
        if (lanEnded || sess == null) return;
        String t = o.optString("t");
        try {
            if ("move".equals(t)) {
                int n = o.optInt("n", -1);
                if (n != historySize() || cur() == humanSide) {
                    desync();
                    return;
                }
                int fr = o.optInt("fr"), fc = o.optInt("fc"), tr = o.optInt("tr"), tc = o.optInt("tc");
                int cap = capturedAt(tr, tc);
                if (!play(fr, fc, tr, tc)) {
                    desync();
                    return;
                }
                String h = o.optString("h", "");
                if (!h.isEmpty() && !h.equals(digest())) {
                    desync();
                    return;
                }
                board.animateMove(fr, fc, tr, tc, cap);
                haptic(board.view());
                clickSound(board.view());
                afterChange();
            } else if ("undo_req".equals(t)) {
                if (historySize() < 2) {
                    sess.send(Net.msg("undo_no"));
                    toast(getString(R.string.lan_undo_na_peer));
                    return;
                }
                new GlassDialog(this)
                        .setDialogTitle(getString(R.string.lan_undo_req_title))
                        .setMessage(getString(R.string.lan_undo_req_msg))
                        .addButton(getString(R.string.decline), false, () -> {
                            if (sess != null && !sess.closed) sess.send(Net.msg("undo_no"));
                        })
                        .addButton(getString(R.string.accept), true, () -> {
                            if (sess != null && !sess.closed) {
                                undoTwo();
                                undoPending = false;
                                sess.send(Net.msg("undo_ok"));
                            }
                        })
                        .show();
            } else if ("undo_ok".equals(t)) {
                undoPending = false;
                undoTwo();
                toast(getString(R.string.lan_undo_ok));
            } else if ("undo_no".equals(t)) {
                undoPending = false;
                toast(getString(R.string.lan_undo_refused));
            } else if ("resign".equals(t)) {
                forceEnd(humanSide);
                afterChange();
                toast(getString(R.string.lan_peer_resigned));
            } else if ("draw_req".equals(t)) {
                new GlassDialog(this)
                        .setDialogTitle(getString(R.string.lan_draw_req_title))
                        .setMessage(getString(R.string.lan_draw_req_msg))
                        .addButton(getString(R.string.decline), false, () -> {
                            if (sess != null && !sess.closed) sess.send(Net.msg("draw_no"));
                        })
                        .addButton(getString(R.string.accept), true, () -> {
                            forceEnd(DRAW);
                            afterChange();
                            if (sess != null && !sess.closed) sess.send(Net.msg("draw_ok"));
                        })
                        .show();
            } else if ("draw_ok".equals(t)) {
                drawPending = false;
                forceEnd(DRAW);
                afterChange();
                toast(getString(R.string.lan_draw_ok));
            } else if ("draw_no".equals(t)) {
                drawPending = false;
                toast(getString(R.string.lan_draw_refused));
            } else if ("rematch".equals(t)) {
                new GlassDialog(this)
                        .setDialogTitle(getString(R.string.lan_rematch_req_title))
                        .setMessage(getString(R.string.lan_rematch_req_msg))
                        .addButton(getString(R.string.decline), false, () -> {
                            if (sess != null && !sess.closed) sess.send(Net.msg("rematch_no"));
                        })
                        .addButton(getString(R.string.accept), true, () -> {
                            if (sess != null && !sess.closed) sess.send(Net.msg("rematch_ok"));
                            swapAndReset();
                        })
                        .show();
            } else if ("rematch_ok".equals(t)) {
                rematchPending = false;
                swapAndReset();
            } else if ("rematch_no".equals(t)) {
                rematchPending = false;
                toast(getString(R.string.lan_rematch_refused));
            } else if ("undo_solo".equals(t)) {
                // 对方撤回了自己刚走的一手：本方镜像回退一手
                if (!engineUndo()) {
                    desync();
                    return;
                }
                if (historySize() - 1 != o.optInt("n", -2)) {
                    desync();
                    return;
                }
                String hh = o.optString("h", "");
                if (!hh.isEmpty() && !hh.equals(digest())) {
                    desync();
                    return;
                }
                board.clearSelection();
                toast(getString(R.string.lan_undo_solo_peer));
                afterChange();
            } else if ("resume_ok".equals(t)) {
                finishResume();
            } else if ("resume_bad".equals(t)) {
                toast(getString(R.string.lan_resume_failed));
                resetResumeState();
                peerLeft();
            } else if ("resume_no".equals(t)) {
                // 对方暂不认这条连接，客户端重连循环会继续重试
            } else if ("bye".equals(t)) {
                peerLeft();
            }
        } catch (Exception e) {
            desync();
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ==================== 状态栏 ====================

    private String gameName() {
        return getString(gameType == 0 ? R.string.menu_gomoku : R.string.menu_xiangqi);
    }

    private String diffName(int d) {
        return Levels.label(this, d);
    }

    private String modeTitle() {
        if (mode == MODE_PVP) {
            return getString(R.string.pvp_title) + (gameType == 0 && renju ? " · " + getString(R.string.rule_renju) : "");
        }
        if (mode == MODE_LAN) {
            return getString(R.string.lan_title_fmt, gameName()) + " · " + (sess != null ? sess.peer : "");
        }
        return getString(R.string.ai_title_fmt, diffName(gg != null ? gg.difficulty : xg.difficulty))
                + (gameType == 0 && renju ? " · " + getString(R.string.rule_renju) : "");
    }

    private void refresh() {
        String s;
        if (isOver()) {
            int winner = gameType == 0 ? gg.winner : xg.winner;
            boolean draw = gameType == 0 ? winner == GomokuGame.EMPTY : winner < 0;
            if (draw) {
                s = getString(gameType == 0 ? R.string.draw_g : R.string.draw_x);
            } else if (mode != MODE_PVP && winner == humanSide) {
                s = getString(R.string.win_you);
            } else if (mode == MODE_AI) {
                s = getString(R.string.win_ai);
            } else if (gameType == 0) {
                s = getString(winner == GomokuGame.BLACK ? R.string.win_black : R.string.win_white);
            } else {
                s = getString(winner == XiangqiGame.RED ? R.string.win_red : R.string.win_blackx);
            }
        } else {
            if (gameType == 0) {
                s = getString(gg.current == GomokuGame.BLACK ? R.string.turn_black : R.string.turn_white);
            } else {
                s = getString(xg.side == XiangqiGame.RED ? R.string.turn_red : R.string.turn_blackx);
            }
            if (mode == MODE_AI && cur() != humanSide) s += " · " + getString(R.string.thinking);
            if (mode == MODE_LAN && cur() != humanSide && !lanEnded)
                s += " · " + getString(R.string.lan_peer_turn);
            if (lanEnded) s = getString(R.string.lan_peer_left);
            else if (reconnecting) s = getString(R.string.lan_reconnecting);
        }
        boolean inChk = gameType == 1 && !isOver() && xg.inCheck(xg.side);
        if (inChk) {
            if (checkBanner != null) checkBanner.setVisibility(View.VISIBLE);
            status.setTextColor(0xFFE53935);
            if (board instanceof XiangqiBoardView && historySize() != checkShownMove) {
                checkShownMove = historySize();
                ((XiangqiBoardView) board).flashCheck();
            }
        } else {
            if (checkBanner != null) checkBanner.setVisibility(View.GONE);
            status.setTextColor(Ui.text(this));
            checkShownMove = -1;
        }
        status.setText(modeTitle() + "  " + s);
        board.setLocked(mode == MODE_AI && !isOver() && cur() != humanSide
                || mode == MODE_LAN && (lanEnded || reconnecting || cur() != humanSide));
        board.refresh();
        updateWinRate();
        if (mode == MODE_LAN && isOver() && !endDialogShown) {
            handler.post(this::maybeShowEndDialog);
        }
    }

    /** 双人同屏 / 联机模式：棋盘上方显示实时 AI 胜率条（左侧黑或红）。 */
    private void updateWinRate() {
        if (winRateBar == null) return;
        if (mode != MODE_PVP && mode != MODE_LAN) {
            winRateBar.setVisibility(View.GONE);
            return;
        }
        winRateBar.setVisibility(View.VISIBLE);
        if (isOver()) {
            int winner = gameType == 0 ? gg.winner : xg.winner;
            float left;
            if (gameType == 0) {
                left = winner == GomokuGame.BLACK ? 1f : winner == GomokuGame.WHITE ? 0f : 0.5f;
            } else {
                left = winner == XiangqiGame.RED ? 1f : winner == XiangqiGame.BLACK ? 0f : 0.5f;
            }
            evalSeq++;
            evalSig = "over|" + gameType + "|" + winner;
            winRateBar.setLeftWin(left, true);
            return;
        }
        String sig = gameType + "|" + serialize();
        if (sig.equals(evalSig)) return;
        evalSig = sig;
        final int seq = ++evalSeq;
        if (historyEmpty()) {
            winRateBar.setLeftWin(0.5f, false);
            return;
        }
        final String snap = serialize();
        final int gt = gameType;
        evalExec.execute(() -> {
            if (seq != evalSeq) return;
            float p = -1f;
            try {
                if (gt == 0) {
                    GomokuGame g = GomokuGame.deserialize(snap);
                    if (g != null) p = com.lean.board.engine.EngineHub.gomokuBlackWinrate(
                            getApplicationContext(), g);
                } else {
                    XiangqiGame g = XiangqiGame.deserialize(snap);
                    if (g != null) p = com.lean.board.engine.EngineHub.xiangqiRedWinrate(
                            getApplicationContext(), g);
                }
            } catch (Throwable ignored) {
            }
            final float fp = p;
            if (fp < 0f) return;
            handler.post(() -> {
                if (seq == evalSeq && !isFinishing() && !isDestroyed()) {
                    winRateBar.setLeftWin(fp, true);
                }
            });
        });
    }
}