package com.lean.board.board;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.lean.board.BaseActivity;
import com.lean.board.GlassDialog;
import com.lean.board.HistoryStore;
import com.lean.board.R;
import com.lean.board.Settings;
import com.lean.board.Ui;
import com.lean.board.WinRateBar;
import com.lean.board.engine.Levels;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** 新增棋类对局页：每种棋独立棋盘几何、玻璃界面、难度/执子/规则、悔棋与重开。 */
public class SquareActivity extends BaseActivity {

    private SquareGame g;
    private String key = "go";
    private int mode = 0;
    private int diff = 1, size = 0, rule = 0;
    private int humanSide = 1, aiSide = 2;
    private boolean vsAi, lan;
    private boolean junqiSetupActive = false;
    private int setupSide = 1, traySelType = 0, dragType = 0, dragFromR = -1, dragFromC = -1;
    private boolean dragMoved = false;
    private float dragX, dragY, dragDownX, dragDownY;
    private int[][] setupBoard = new int[12][5];
    private boolean lanMyReady = false, lanPeerReady = false;
    private int[][] lanPeerLayout;
    private Button btnUndo, btnRestart, btnResign, btnPass, btnMenu;
    private Button setupLayoutBtn, setupClearBtn, setupNextBtn;
    private TextView setupHintView;
    private com.lean.board.net.Net.Session sess;

    private TextView statusView;
    private TextView sideChip, ruleChip;
    private Board board;
    private WinRateBar winRateBar;
    private final ExecutorService evalExec = Executors.newSingleThreadExecutor();
    private volatile int evalSeq = 0;
    private String evalSig = "";
    private final Handler handler = new Handler();
    private int token = 0;
    private int selR = -1, selC = -1;
    private int[] lastMove;
    private List<int[]> targets = new ArrayList<>();
    private boolean resultShown = false;
    private boolean flipped;
    private int checkShownMove = -1;
    private int moveCount = 0;
    private final List<int[]> moveLog = new ArrayList<>();
    private long gameStartAt = System.currentTimeMillis();

    // ===== 断线重连 =====
    private volatile java.net.Socket readerSock;
    private volatile long lastRecv = System.currentTimeMillis();
    private volatile boolean kickNow;
    private volatile boolean reconnecting;
    private boolean leaving;
    private int offN;
    private String offH = "";
    private static final long RESUME_WINDOW_MS = 300000L;
    private static final long SILENT_MS = 60000L;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        key = getIntent().getStringExtra("key");
        if (key == null) key = "go";
        boolean resume = getIntent().getBooleanExtra("resume", false);
        org.json.JSONObject snap = resume ? SquareSave.load(this, key) : null;
        int[][] savedBoard = SquareSave.boardOf(snap);
        if (savedBoard != null) {
            size = snap.optInt("size", 0);
            rule = snap.optInt("rule", 0);
            diff = snap.optInt("diff", 1);
            humanSide = snap.optInt("side", 1);
            mode = snap.optInt("mode", 0);
            vsAi = mode == 0;
            lan = false;
            if (humanSide != 2) humanSide = 1;
            aiSide = 3 - humanSide;
            g = SquareFactory.create(key, size, rule);
            g.setDifficulty(diff);
            g.restore(savedBoard, snap.optInt("turn", 1), snap.optBoolean("over", false), snap.optInt("winner", 0));
            moveCount = snap.optInt("moves", 0);
        } else {
            mode = getIntent().getIntExtra("mode", 1);
            diff = getIntent().getIntExtra("diff", 1);
            size = getIntent().getIntExtra("size", 0);
            rule = getIntent().getIntExtra("rule", 0);
            vsAi = mode == 0;
            lan = mode == 2;
            if (lan) {
                sess = com.lean.board.net.Net.session;
                if (sess == null || sess.closed) {
                    finish();
                    return;
                }
                if (sess.key != null && !sess.key.isEmpty()) key = sess.key;
                size = sess.size;
                rule = sess.rule;
                diff = 1;
                humanSide = sess.mySide == 2 ? 2 : 1;
                com.lean.board.net.Net.busy = true;
            } else {
                humanSide = getIntent().getIntExtra("side", 1);
                if (humanSide != 2) humanSide = 1;
            }
            aiSide = 3 - humanSide;
            g = SquareFactory.create(key, size, rule);
            g.setDifficulty(diff);
        }
        if ("go".equals(key)) {
            diff = Math.min(Levels.clampPercent(diff), Levels.goMaxPercent(size));
            g.setDifficulty(diff);
        } else if ("chess".equals(key)) {
            // 旧版四档存档（没有 pct 标记）迁移到 1–100% 强度；新存档直接 clamp。
            if (savedBoard != null && snap != null && !snap.optBoolean("pct", false)) {
                diff = Levels.chessLegacyPercent(diff);
            }
            diff = Levels.clampPercent(diff);
            g.setDifficulty(diff);
        }
        // 执后手（或联机坐二台）时翻转棋盘，让己方在下方
        flipped = mode != 1 && humanSide == 2;
        if ("junqi".equals(key) && savedBoard == null) startJunqiSetup();
        buildUi();
        refresh();
        if (lan) { bindResume(); startReader(); }
        else if (!junqiSetupActive) {
            persist();
            scheduleAi();
        }
    }

    private void startJunqiSetup() {
        junqiSetupActive = true;
        setupBoard = new int[12][5];
        traySelType = 0;
        resetDrag();
        selR = -1;
        selC = -1;
        targets.clear();
        lastMove = null;
        moveCount = 0;
        moveLog.clear();
        resultShown = false;
        lanMyReady = false;
        lanPeerReady = false;
        lanPeerLayout = null;
        setupSide = (vsAi || lan) ? humanSide : 1;
        if (!lan) {
            SquareSave.save(this, key, SquareSave.make(key, size, rule, diff, humanSide, mode,
                    0, 1, false, 0, new int[12][5]));
        }
    }

    private void resetDrag() {
        dragType = 0;
        dragFromR = -1;
        dragFromC = -1;
        dragMoved = false;
    }

    private void persist() {
        if (lan || g == null || junqiSetupActive) return;
        int rows = g.rows(), cols = g.cols();
        int[][] bd = new int[rows][cols];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) bd[r][c] = g.at(r, c);
        SquareSave.save(this, key, SquareSave.make(key, size, rule, diff, humanSide, mode,
                moveCount, g.turn(), g.over(), g.winner(), bd));
    }

    @Override
    protected void onPause() {
        super.onPause();
        persist();
    }

    /** 回到前台：重连窗口重新计时并立刻重试；若后台期间连接已死则主动转入重连。 */
    @Override
    protected void onResume() {
        super.onResume();
        if (!lan || lanEnded || leaving || sess == null || sess.ended) return;
        if (reconnecting) {
            handler.removeCallbacks(reconnectTimeout);
            handler.postDelayed(reconnectTimeout, RESUME_WINDOW_MS);
            kickNow = true;
        } else if (System.currentTimeMillis() - lastRecv > SILENT_MS) {
            goOffline();
        }
    }

    private void buildUi() {
        LinearLayout root = page();
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackground(Ui.glass(this, 22));
        header.setElevation(dp(3));
        int pad = dp(16);
        header.setPadding(pad, dp(13), pad, dp(13));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(SquareFactory.title(this, key));
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(Ui.text(this));
        titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        sideChip = chip("", true);
        titleRow.addView(sideChip);
        header.addView(titleRow);

        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        chipRow.setPadding(0, dp(8), 0, 0);
        TextView modeChip = chip("", false);
        modeChip.setText(modeLabel());
        chipRow.addView(modeChip);
        ruleChip = chip("", false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.setMargins(dp(8), 0, 0, 0);
        chipRow.addView(ruleChip, clp);
        header.addView(chipRow);

        statusView = new TextView(this);
        statusView.setTextSize(14);
        statusView.setTextColor(Ui.sub(this));
        statusView.setPadding(0, dp(8), 0, 0);
        header.addView(statusView);
        setupHintView = new TextView(this);
        setupHintView.setTextSize(11);
        setupHintView.setTextColor(Ui.sub(this));
        setupHintView.setText(R.string.junqi_setup_hint);
        setupHintView.setPadding(0, dp(4), 0, 0);
        setupHintView.setVisibility(View.GONE);
        header.addView(setupHintView);

        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(dp(12), dp(8), dp(12), 0);
        root.addView(header, hlp);

        winRateBar = new WinRateBar(this);
        if ("chess".equals(key)) {
            // 国际象棋：左侧白方、右侧黑方
            winRateBar.setLabels(getString(R.string.piece_white), getString(R.string.piece_black));
            winRateBar.setColors(0xFFF7F7F7, 0xFF202124);
        } else {
            winRateBar.setLabels(getString(R.string.piece_black), getString(R.string.piece_white));
            winRateBar.setColors(0xFF202124, 0xFFF7F7F7);
        }
        winRateBar.setLeftWin(0.5f, false);
        winRateBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams wrLp = new LinearLayout.LayoutParams(-1, dp(25));
        wrLp.setMargins(dp(22), dp(2), dp(22), dp(4));
        root.addView(winRateBar, wrLp);

        board = new Board();
        root.addView(board, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.glass(this, 22));
        bar.setElevation(dp(3));
        int bpad = dp(8);
        bar.setPadding(bpad, bpad, bpad, bpad);

        btnUndo = action(getString(R.string.undo), this::doUndo);
        bar.addView(btnUndo, actionLp());
        if (!lan) {
            btnRestart = action(getString(R.string.restart), this::confirmRestart);
            bar.addView(btnRestart, actionLp());
            btnResign = action(getString(R.string.resign), this::confirmResign);
            bar.addView(btnResign, actionLp());
        }
        if ("go".equals(key)) {
            btnPass = action(getString(R.string.go_pass), () -> {
                if (locked()) return;
                applyMove(new int[]{-1, -1, -1, -1});
            });
            bar.addView(btnPass, actionLp());
        }
        btnMenu = action(getString(R.string.menu), this::exitLanAware);
        bar.addView(btnMenu, actionLp());
        setupLayoutBtn = action(getString(R.string.junqi_layout), this::showJunqiLayoutDialog);
        setupLayoutBtn.setVisibility(View.GONE);
        bar.addView(setupLayoutBtn, actionLp());
        setupClearBtn = action(getString(R.string.junqi_clear), this::clearJunqiSetupSide);
        setupClearBtn.setVisibility(View.GONE);
        bar.addView(setupClearBtn, actionLp());
        setupNextBtn = action(getString(R.string.junqi_start), this::setupNextAction);
        setupNextBtn.setVisibility(View.GONE);
        bar.addView(setupNextBtn, actionLp());

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(dp(12), dp(6), dp(12), dp(10));
        root.addView(bar, blp);
    }

    private LinearLayout.LayoutParams actionLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private Button action(String text, Runnable r) {
        Button b = btn(text);
        b.setTextSize(12);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(dp(2), dp(10), dp(2), dp(10));
        b.setOnClickListener(v -> r.run());
        return b;
    }

    private String modeLabel() {
        if (lan) return getString(R.string.mode_lan);
        if (vsAi) {
            if ("go".equals(key) || "chess".equals(key))
                return getString(R.string.ai_title_fmt, Levels.label(this, diff));
            return getString(R.string.ai_title_fmt, getString(diff == 0 ? R.string.diff_easy
                    : diff == 2 ? R.string.diff_hard : diff == 3 ? R.string.diff_hell : R.string.diff_normal));
        }
        return getString(R.string.mode_pvp);
    }

    private String sideShort(int side) {
        if ("go".equals(key))
            return getString(side == 1 ? R.string.piece_black : R.string.piece_white);
        if ("chess".equals(key))
            return getString(side == 1 ? R.string.piece_white : R.string.piece_black);
        return getString(side == 1 ? R.string.piece_red : R.string.piece_blue);
    }

    /** 围棋/象棋的先手颜色不同：围棋黑先、象棋白先。 */
    private String firstPieceName() {
        if ("go".equals(key)) return getString(R.string.piece_black);
        if ("chess".equals(key)) return getString(R.string.piece_white);
        return getString(R.string.piece_red);
    }

    private String pieceName(int side) {
        if (side == 1) return firstPieceName();
        if ("go".equals(key)) return getString(R.string.piece_white);
        if ("chess".equals(key)) return getString(R.string.piece_black);
        return getString(R.string.piece_blue);
    }

    private String ruleLabel() {
        String[] names = ruleNamesFor(key);
        return names[Math.max(0, Math.min(names.length - 1, rule))];
    }

    private String[] ruleNamesFor(String k) {
        if ("go".equals(k))
            return new String[]{getString(R.string.rule_china), getString(R.string.rule_japan)};
        if ("chess".equals(k))
            return new String[]{getString(R.string.rule_standard), getString(R.string.rule_no_castle)};
        if ("jungle".equals(k))
            return new String[]{getString(R.string.rule_rat_eats), getString(R.string.rule_rat_safe)};
        if ("checkers".equals(k))
            return new String[]{getString(R.string.rule_chain), getString(R.string.rule_single), getString(R.string.rule_fly)};
        return new String[]{getString(R.string.rule_open), getString(R.string.rule_hidden)};
    }

    private boolean locked() {
        if (g.over() || lanEnded || reconnecting) return true;
        if (vsAi && g.turn() == aiSide) return true;
        return lan && g.turn() != humanSide;
    }

    /** 联机对局结束（断线 / 数据异常）后退出到菜单：先 bye + 关连接，再 finish。 */
    private void exitLanAware() {
        leaving = true;
        if (lan) {
            if (sess != null && !sess.ended) {
                sess.send(com.lean.board.net.Net.msg("bye"));
                sess.close();
            }
            com.lean.board.net.Net.session = null;
            com.lean.board.net.Net.busy = false;
        }
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        evalSeq++;
        evalExec.shutdownNow();
        new Thread(() -> com.lean.board.engine.EngineHub.shutdownAll(), "engine-stop").start();
        handler.removeCallbacksAndMessages(null);
        token++;
        if (leaving && lan && sess != null && !sess.ended) {
            sess.send(com.lean.board.net.Net.msg("bye"));
            sess.close();
            com.lean.board.net.Net.session = null;
            com.lean.board.net.Net.busy = false;
        }
    }

    // ==================== 落子 ====================

    private void applyMove(int[] m) {
        if (m == null || junqiSetupActive) return;
        if (!g.play(m[0], m[1], m[2], m[3])) return;
        if (lan) sendMove(m);
        afterApplied(m);
        persist();
        if (!g.over()) scheduleAi();
    }

    /** 本步已在 g 上生效后的公共收尾（本地落子与对方同步共用）。 */
    private void afterApplied(int[] m) {
        if (m[0] >= 0) moveCount++;
        moveLog.add(new int[]{m[0], m[1], m[2], m[3]});
        lastMove = m[0] < 0 ? null : new int[]{m[0], m[1], m[2], m[3]};
        selR = -1;
        selC = -1;
        targets.clear();
        haptic(board);
        clickSound(board);
        board.startAnim(m);
        refresh();
    }

    private void humanMove(int fr, int fc, int tr, int tc) {
        if (locked()) return;
        applyMove(new int[]{fr, fc, tr, tc});
    }

    private void scheduleAi() {
        if (!vsAi || junqiSetupActive) return;
        handler.removeCallbacksAndMessages(null);
        token++;
        if (g.over() || g.turn() != aiSide) return;
        final int t = token;
        // 在棋盘副本上后台思考，避免 AI 搜索阻塞界面；结果回主线程且用 token 丢弃过期回调
        SquareGame copied = g.copy();
        final SquareGame snap = copied;
        handler.postDelayed(() -> {
            if (t != token || g.over() || g.turn() != aiSide) return;
            Thread th = new Thread(() -> {
                int[] m;
                try {
                    int[] best = null;
                    if (snap != null) {
                        if ("go".equals(key)) {
                            // 围棋全部难度走 KataGo（1–100%）；失败则回退内置 AI
                            best = com.lean.board.engine.EngineHub.goMove(
                                    getApplicationContext(), snap, Levels.clampPercent(diff));
                            if (best != null && best.length == 2) {
                                best = best[0] < 0 ? new int[]{-1, -1, -1, -1}
                                        : new int[]{best[0], best[1], best[0], best[1]};
                            }
                        } else if ("chess".equals(key)) {
                            // 国际象棋：全部 1–100% 都走 Stockfish（MultiPV + 限时 + 加权随机）
                            best = com.lean.board.engine.EngineHub.chessMove(
                                    getApplicationContext(), snap, Levels.clampPercent(diff));
                        }
                    }
                    m = best != null ? best : (snap != null ? snap.ai() : null);
                } catch (Throwable e) {
                    m = null;
                }
                final int[] result = m;
                handler.post(() -> {
                    if (t != token || isFinishing() || isDestroyed()) return;
                    if (result == null) {
                        g.resign(aiSide);
                        refresh();
                        persist();
                        return;
                    }
                    applyMove(result);
                });
            }, "board-ai");
            th.setDaemon(true);
            th.start();
        }, 240);
    }

    // ==================== 悔棋 / 重开 / 认输 ====================

    private void doUndo() {
        if (junqiSetupActive) return;
        if (lan) {
            lanUndo();
            return;
        }
        boolean any = false;
        int undone = 0;
        if (vsAi) {
            // 退到轮到自己为止，最多退两手（AI 一手 + 自己一手）
            for (int i = 0; i < 2; i++) {
                if (!g.undo()) break;
                any = true;
                undone++;
                if (g.turn() == humanSide) break;
            }
        } else {
            any = g.undo();
            if (any) undone = 1;
        }
        if (!any) {
            Toast.makeText(this, getString(R.string.undo_none), Toast.LENGTH_SHORT).show();
            return;
        }
        for (int i = 0; i < undone && !moveLog.isEmpty(); i++)
            moveLog.remove(moveLog.size() - 1);
        token++;
        handler.removeCallbacksAndMessages(null);
        selR = -1;
        selC = -1;
        targets.clear();
        lastMove = null;
        resultShown = false;
        refresh();
        persist();
        scheduleAi();
    }

    private void confirmRestart() {
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.restart))
                .setMessage(getString(R.string.restart_confirm))
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.restart), true, this::restart)
                .show();
    }

    private void restart() {
        token++;
        handler.removeCallbacksAndMessages(null);
        g = SquareFactory.create(key, size, rule);
        g.setDifficulty(diff);
        if ("junqi".equals(key)) {
            startJunqiSetup();
            refresh();
            return;
        }
        selR = -1;
        selC = -1;
        targets.clear();
        lastMove = null;
        resultShown = false;
        moveCount = 0;
        moveLog.clear();
        refresh();
        persist();
        scheduleAi();
    }

    private void confirmResign() {
        if (g.over()) return;
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.resign))
                .setMessage(getString(R.string.resign_confirm))
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.resign), true, () -> {
                    token++;
                    handler.removeCallbacksAndMessages(null);
                    g.resign(vsAi ? humanSide : g.turn());
                    refresh();
                    persist();
                })
                .show();
    }

    // ==================== 联机 ====================

    private boolean lanEnded = false;
    private boolean lanUndoPending;

    /**
     * 联机悔棋两种情形：
     * ① 我刚落子、对方未落子 → 只撤我这一手，单方生效，仅通知对方；
     * ② 对方已落子（现在轮到我）→ 撤“对方一手 + 我一手”，必须对方同意。
     */
    private void lanUndo() {
        if (lanEnded || sess == null || sess.closed || junqiSetupActive) return;
        if (g.over()) {
            toast(getString(R.string.lan_undo_over));
            return;
        }
        if (lanUndoPending) {
            toast(getString(R.string.lan_req_wait));
            return;
        }
        if (g.turn() != humanSide) {
            if (!g.undo() || moveLog.isEmpty()) {
                toast(getString(R.string.undo_none));
                return;
            }
            moveLog.remove(moveLog.size() - 1);
            clearSelAndRefresh();
            try {
                org.json.JSONObject q = com.lean.board.net.Net.msg("undo_solo");
                q.put("n", moveLog.size() - 1);
                q.put("h", digest());
                if (!sess.send(q)) {
                    peerLeft();
                    return;
                }
            } catch (Exception ex) {
                peerLeft();
                return;
            }
            toast(getString(R.string.lan_undo_solo_done));
            return;
        }
        if (moveLog.size() < 2) {
            toast(getString(R.string.undo_lan_na));
            return;
        }
        lanUndoPending = true;
        if (!sess.send(com.lean.board.net.Net.msg("undo_req"))) {
            lanUndoPending = false;
            peerLeft();
            return;
        }
        toast(getString(R.string.lan_undo_sent));
    }

    /** 双方各回退两手。 */
    private void lanUndoTwo() {
        int n = 0;
        while (n < 2 && g.undo()) {
            n++;
            if (!moveLog.isEmpty()) moveLog.remove(moveLog.size() - 1);
        }
        clearSelAndRefresh();
    }

    private void clearSelAndRefresh() {
        token++;
        handler.removeCallbacksAndMessages(null);
        selR = -1;
        selC = -1;
        targets.clear();
        lastMove = null;
        resultShown = false;
        refresh();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** 对方单方撤回一手：本方镜像回退，并核对序号与指纹。 */
    private void handleUndoSolo(org.json.JSONObject o) {
        if (!lan || lanEnded || g.over()) return;
        if (!g.undo()) {
            dataError();
            return;
        }
        if (!moveLog.isEmpty()) moveLog.remove(moveLog.size() - 1);
        if (moveLog.size() - 1 != o.optInt("n", -2)) {
            dataError();
            return;
        }
        String h = o.optString("h", "");
        if (!h.isEmpty() && !h.equals(digest())) {
            dataError();
            return;
        }
        clearSelAndRefresh();
        toast(getString(R.string.lan_undo_solo_peer));
    }

    /** 对方申请回退两手：同意后双方各退两步。 */
    private void handleUndoReq() {
        if (!lan || lanEnded) return;
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.lan_undo_req_title))
                .setMessage(getString(R.string.lan_undo_req_msg))
                .addButton(getString(R.string.decline), false, () -> {
                    if (sess != null && !sess.closed)
                        sess.send(com.lean.board.net.Net.msg("undo_no"));
                })
                .addButton(getString(R.string.accept), true, () -> {
                    lanUndoPending = false;
                    lanUndoTwo();
                    if (sess != null && !sess.closed)
                        sess.send(com.lean.board.net.Net.msg("undo_ok"));
                })
                .show();
    }

    private void sendMove(int[] m) {
        if (sess == null) return;
        try {
            org.json.JSONObject o = com.lean.board.net.Net.msg("move");
            o.put("n", moveLog.size());          // 本步在历史里的序号（对方必须等于其 moveLog.size()）
            o.put("a", m[0]);
            o.put("b", m[1]);
            o.put("c", m[2]);
            o.put("d", m[3]);
            o.put("h", digest());
            if (!sess.send(o)) goOffline();
        } catch (Exception ignored) {
        }
    }

    /** 局面指纹（FNV-1a 64 位）：棋盘 + 行棋方 + 胜负，双方必须逐位一致。 */
    private String digest() {
        long h = 0xcbf29ce484222325L;
        int rows = g.rows(), cols = g.cols();
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) h = (h ^ (g.at(r, c) + 3)) * 0x100000001b3L;
        h = (h ^ g.turn()) * 0x100000001b3L;
        h = (h ^ (g.over() ? 1 : 9)) * 0x100000001b3L;
        h = (h ^ (g.winner() + 1)) * 0x100000001b3L;
        return Long.toHexString(h);
    }

    private final Runnable pingRunnable = new Runnable() {
        @Override
        public void run() {
            if (!lan || lanEnded || sess == null) return;
            if (System.currentTimeMillis() - lastRecv > SILENT_MS) {
                goOffline();
                return;
            }
            if (!sess.send(com.lean.board.net.Net.msg("ping"))) {
                goOffline();
                return;
            }
            handler.postDelayed(this, 10000);
        }
    };

    /** 挂上重连回调：对方发来的 resume 由这里校验局面是否还是同一局。 */
    private void bindResume() {
        if (sess == null) return;
        sess.resumeCb = new com.lean.board.net.Net.Session.ResumeCb() {
            @Override
            public void onResumed(int n, String h, boolean incoming) {
                handler.post(() -> handleResumed(n, h, incoming));
            }

            @Override
            public void onResumeFailed() {
                handler.post(SquareActivity.this::peerLeft);
            }
        };
    }

    /** 读线程可在重连后被重启多次：绑定的 socket 一变就静默退出，不误判掉线。 */
    private void startReader() {
        if (sess == null || sess.socket == null) return;
        final com.lean.board.net.Net.Session s0 = sess;
        final java.net.Socket sock = s0.socket;
        final java.io.BufferedReader rin = s0.in;
        readerSock = sock;
        lastRecv = System.currentTimeMillis();
        Thread t = new Thread(() -> {
            try {
                String line;
                while ((line = rin.readLine()) != null) {
                    lastRecv = System.currentTimeMillis();
                    final org.json.JSONObject o;
                    try {
                        o = new org.json.JSONObject(line);
                    } catch (Exception bad) {
                        continue;
                    }
                    String msgType = o.optString("t");
                    if ("ping".equals(msgType)) continue;
                    if ("move".equals(msgType)) handler.post(() -> handleRemoteMove(o));
                    else if ("setup".equals(msgType)) handler.post(() -> handleSetupMsg(o));
                    else if ("bye".equals(msgType)) handler.post(this::peerLeft);
                    else if ("undo_solo".equals(msgType)) handler.post(() -> handleUndoSolo(o));
                    else if ("undo_req".equals(msgType)) handler.post(this::handleUndoReq);
                    else if ("undo_ok".equals(msgType)) handler.post(() -> {
                        lanUndoPending = false;
                        lanUndoTwo();
                    });
                    else if ("undo_no".equals(msgType)) handler.post(() -> {
                        lanUndoPending = false;
                        toast(getString(R.string.lan_undo_refused));
                    });
                    else if ("resume_ok".equals(msgType)) handler.post(this::finishResume);
                    else if ("resume_bad".equals(msgType) || "resume_no".equals(msgType))
                        handler.post(this::peerLeft);
                }
            } catch (Exception ignored) {
            }
            handler.post(() -> onReaderExit(s0, sock));
        }, "lan-read");
        t.setDaemon(true);
        t.start();
        handler.removeCallbacks(pingRunnable);
        handler.postDelayed(pingRunnable, 10000);
    }

    private void onReaderExit(com.lean.board.net.Net.Session s0, java.net.Socket sock) {
        if (lanEnded || leaving || sess == null || sess != s0) return;
        if (s0.socket != null && s0.socket != sock) return;   // 已经换成新连接了
        goOffline();
    }

    /** 对方离线：锁盘、保留这一局，等对方在窗口期内连回来。 */
    private void goOffline() {
        if (!lan || lanEnded || reconnecting || leaving || sess == null) return;
        reconnecting = true;
        sess.offline = true;
        offN = moveLog.size();
        offH = digest();
        clearSelAndRefresh();
        toast(getString(R.string.lan_reconnecting));
        refresh();
        startReconnectLoop();
        handler.removeCallbacks(reconnectTimeout);
        handler.postDelayed(reconnectTimeout, RESUME_WINDOW_MS);
    }

    private final Runnable reconnectTimeout = () -> {
        if (!reconnecting) return;
        peerLeft();
    };

    /** 监听侧（被邀请方）端口还在，等对方连回来；发起侧主动每 2 秒重连一次。 */
    private void startReconnectLoop() {
        final com.lean.board.net.Net.Session s0 = sess;
        if (s0 == null || s0.ended) return;
        if (s0.hostSide) return;
        Thread t = new Thread(() -> {
            while (reconnecting && !lanEnded && !leaving && !s0.ended) {
                if (com.lean.board.net.Net.resumeConnect(s0, offN, offH)) {
                    handler.post(() -> {
                        if (!lanEnded) startReader();   // 读 resume_ok
                    });
                    return;
                }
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

    /** 收到（或发起后进入的）重连：局面指纹一致才恢复对局。 */
    private void handleResumed(int n, String h, boolean incoming) {
        if (!lan || lanEnded || sess == null) return;
        if (n != moveLog.size() || !h.equals(digest())) {
            if (incoming && !sess.ended) sess.send(com.lean.board.net.Net.msg("resume_bad"));
            toast(getString(R.string.lan_resume_failed));
            resetResumeState();
            peerLeft();
            return;
        }
        if (incoming) {
            startReader();
            sess.send(com.lean.board.net.Net.msg("resume_ok"));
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
        refresh();
        toast(getString(R.string.lan_resumed));
    }

    private void peerLeft() {
        if (!lan || lanEnded) return;
        reconnecting = false;
        handler.removeCallbacks(reconnectTimeout);
        lanEnded = true;
        if (sess != null) sess.close();
        com.lean.board.net.Net.busy = false;
        com.lean.board.net.Net.session = null;
        Toast.makeText(this, getString(R.string.lan_peer_left), Toast.LENGTH_SHORT).show();
        refresh();
    }

    /** 联机“数据异常”：对方同步来的棋步不合法 / 序号对不上 / 局面指纹不一致（有人改过存档）。 */
    private void dataError() {
        if (!lan || lanEnded) return;
        lanEnded = true;
        if (sess != null) sess.close();
        com.lean.board.net.Net.busy = false;
        com.lean.board.net.Net.session = null;
        refresh();
        new com.lean.board.GlassDialog(this)
                .setDialogTitle(getString(R.string.lan_data_error_title))
                .setMessage(getString(R.string.lan_data_error_msg))
                .addButton(getString(R.string.menu), true, this::finish)
                .show();
    }

    /**
     * 对方同步来的一步：必须 ①序号 == 本地历史长度 ②轮到我方行棋 ③按规则走得通 ④走完后指纹一致。
     */
    private void handleRemoteMove(org.json.JSONObject o) {
        if (!lan || junqiSetupActive || lanEnded) return;
        if (g.over()) return;
        int n = o.optInt("n", -1);
        if (n != moveLog.size() || g.turn() == humanSide) {
            dataError();
            return;
        }
        int[] m = {o.optInt("a"), o.optInt("b"), o.optInt("c"), o.optInt("d")};
        if (!g.play(m[0], m[1], m[2], m[3])) {
            dataError();
            return;
        }
        String h = o.optString("h", "");
        if (!h.isEmpty() && !h.equals(digest())) {
            dataError();
            return;
        }
        afterApplied(m);
    }

    // ==================== 界面状态 ====================

    private void refresh() {
        if (vsAi || lan) {
            sideChip.setVisibility(View.VISIBLE);
            sideChip.setText(getString(R.string.side_fmt, sideShort(humanSide)));
        } else {
            sideChip.setVisibility(View.GONE);
        }
        ruleChip.setMaxLines(1);
        ruleChip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ruleChip.setText(ruleLabel() + ("go".equals(key) ? " · " + getString(sizeName(size)) : ""));

        if (junqiSetupActive) {
            refreshJunqiSetupUi();
            board.invalidate();
            return;
        }
        if (setupHintView != null) setupHintView.setVisibility(View.GONE);
        if (setupLayoutBtn != null) setupLayoutBtn.setVisibility(View.GONE);
        if (setupClearBtn != null) setupClearBtn.setVisibility(View.GONE);
        if (setupNextBtn != null) setupNextBtn.setVisibility(View.GONE);
        if (btnUndo != null) btnUndo.setVisibility(View.VISIBLE);
        if (btnRestart != null) btnRestart.setVisibility(lan ? View.GONE : View.VISIBLE);
        if (btnResign != null) btnResign.setVisibility(lan ? View.GONE : View.VISIBLE);
        if (btnPass != null) btnPass.setVisibility("go".equals(key) ? View.VISIBLE : View.GONE);
        if (btnMenu != null) btnMenu.setVisibility(View.VISIBLE);

        String s;
        if (g.over()) {
            s = resultText();
        } else {
            s = getString(R.string.turn_fmt, pieceName(g.turn()));
            if (vsAi && g.turn() == aiSide) s += " · " + getString(R.string.thinking);
            if (lan && g.turn() != humanSide) s += " · " + getString(R.string.lan_peer_turn);
            if ("chess".equals(key) && g.inCheck(g.turn())) s += " · " + getString(R.string.check);
            if (reconnecting) s = getString(R.string.lan_reconnecting);
            if (lanEnded) s = getString(R.string.lan_peer_left);
        }
        boolean inChk = "chess".equals(key) && !g.over() && g.inCheck(g.turn());
        statusView.setTextColor(inChk ? 0xFFE53935 : Ui.sub(this));
        if (inChk) {
            if (moveCount != checkShownMove) {
                checkShownMove = moveCount;
                board.flashCheck();
            }
        } else {
            checkShownMove = -1;
        }
        statusView.setText(s);
        board.invalidate();
        updateWinRate();
        if (g.over() && !resultShown) {
            resultShown = true;
            recordHistory();
            handler.postDelayed(this::showResult, 320);
        }
    }

    /**
     * 围棋 / 国际象棋 双人同屏与联机：棋盘上方显示实时 AI 胜率条。
     * 左侧固定为 1 号方（围棋黑方 / 国际象棋白方），右侧为 2 号方。
     */
    private void updateWinRate() {
        if (winRateBar == null) return;
        boolean isGo = "go".equals(key);
        boolean isChess = "chess".equals(key);
        boolean show = (isGo || isChess) && (mode == 1 || mode == 2);
        if (!show) {
            winRateBar.setVisibility(View.GONE);
            return;
        }
        winRateBar.setVisibility(View.VISIBLE);
        if (g.over()) {
            int w = g.winner();
            float left = w == 1 ? 1f : w == 2 ? 0f : 0.5f;
            evalSeq++;
            evalSig = "over|" + w;
            winRateBar.setLeftWin(left, true);
            return;
        }
        String sig = evalStateSig();
        if (sig.equals(evalSig)) return;
        evalSig = sig;
        final int seq = ++evalSeq;
        if (!hasAnyPiece()) {
            winRateBar.setLeftWin(0.5f, false);
            return;
        }
        final SquareGame snap = g.copy();
        if (snap == null) return;
        final boolean goGame = isGo;
        evalExec.execute(() -> {
            if (seq != evalSeq) return;
            float p = -1f;
            try {
                if (goGame) {
                    p = com.lean.board.engine.EngineHub.goBlackWinrate(getApplicationContext(), snap);
                } else {
                    p = com.lean.board.engine.EngineHub.chessWhiteWinrate(getApplicationContext(), snap);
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

    private String evalStateSig() {
        StringBuilder sb = new StringBuilder();
        int rows = g.rows(), cols = g.cols();
        sb.append(key).append(':').append(rows).append('x').append(cols)
                .append(':').append(g.turn()).append(':');
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                sb.append(g.at(r, c)).append(',');
        return sb.toString();
    }

    private boolean hasAnyPiece() {
        int rows = g.rows(), cols = g.cols();
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                if (g.at(r, c) != 0) return true;
        return false;
    }

    /** 终局后写入应用内历史（供演示回放）。 */
    private void recordHistory() {
        HistoryStore.Entry e = new HistoryStore.Entry();
        e.kind = key;
        e.mode = mode;
        e.side = humanSide;
        e.winner = g.winner();
        e.size = size;
        e.rule = rule;
        e.diff = diff;
        e.sec = (int) ((System.currentTimeMillis() - gameStartAt) / 1000);
        e.at = System.currentTimeMillis();
        for (int[] m : moveLog) e.moves.add(m.clone());
        HistoryStore.add(this, e);
    }

    private int sizeName(int i) {
        return i == 1 ? R.string.size_13 : i == 2 ? R.string.size_19 : R.string.size_9;
    }

    private String resultText() {
        int w = g.winner();
        String who;
        if (w == 0) who = getString(R.string.draw_g);
        else if (vsAi) who = getString(w == humanSide ? R.string.win_you : R.string.win_ai);
        else who = getString(R.string.win_fmt, pieceName(w));
        double[] sc = g.finalScores();
        if (sc != null) who += "  ·  " + getString(R.string.go_score_fmt, sc[0], sc[1]);
        return who;
    }

    private void showResult() {
        if (!g.over()) return;
        GlassDialog d = new GlassDialog(this)
                .setDialogTitle(getString(R.string.game_result_title))
                .setMessage(resultText());
        if (lan) {
            d.addButton(getString(R.string.menu), true, this::exitLanAware);
        } else {
            d.addButton(getString(R.string.menu), false, this::finish)
                    .addButton(getString(R.string.restart), true, this::restart);
        }
        d.show();
    }

    // ==================== 军棋摆棋与布局 ====================

    private void refreshJunqiSetupUi() {
        sideChip.setVisibility(View.VISIBLE);
        sideChip.setText(getString(R.string.side_fmt, sideShort(setupSide)));
        boolean waitPeer = lan && lanMyReady;
        statusView.setTextColor(Ui.sub(this));
        if (waitPeer) {
            statusView.setText(R.string.junqi_wait_peer);
        } else {
            statusView.setText(getString(R.string.junqi_setup_status, pieceName(setupSide),
                    JunqiSetup.placedCount(setupBoard, setupSide), JunqiSetup.totalPieces()));
        }
        if (btnUndo != null) btnUndo.setVisibility(View.GONE);
        if (btnRestart != null) btnRestart.setVisibility(View.GONE);
        if (btnResign != null) btnResign.setVisibility(View.GONE);
        if (btnPass != null) btnPass.setVisibility(View.GONE);
        if (btnMenu != null) btnMenu.setVisibility(View.GONE);
        if (setupHintView != null) setupHintView.setVisibility(waitPeer ? View.GONE : View.VISIBLE);
        if (setupLayoutBtn != null) {
            setupLayoutBtn.setVisibility(waitPeer ? View.GONE : View.VISIBLE);
            setupLayoutBtn.setEnabled(!waitPeer);
            setupLayoutBtn.setAlpha(waitPeer ? .5f : 1f);
        }
        if (setupClearBtn != null) {
            setupClearBtn.setVisibility(waitPeer ? View.GONE : View.VISIBLE);
            setupClearBtn.setEnabled(!waitPeer);
            setupClearBtn.setAlpha(waitPeer ? .5f : 1f);
        }
        if (setupNextBtn != null) {
            setupNextBtn.setVisibility(View.VISIBLE);
            setupNextBtn.setEnabled(!waitPeer);
            setupNextBtn.setAlpha(waitPeer ? .55f : 1f);
            if (lan) setupNextBtn.setText(waitPeer ? R.string.junqi_wait_peer : R.string.junqi_ready);
            else if (!vsAi && setupSide == 1) setupNextBtn.setText(R.string.junqi_next);
            else setupNextBtn.setText(R.string.junqi_start);
        }
    }

    private void clearJunqiSetupSide() {
        if (lan && lanMyReady) return;
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++) {
                int v = setupBoard[r][c];
                if (v != 0 && (v > 0 ? 1 : 2) == setupSide) setupBoard[r][c] = 0;
            }
        traySelType = 0;
        resetDrag();
        Toast.makeText(this, getString(R.string.junqi_cleared), Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void setupNextAction() {
        if (!junqiSetupActive) return;
        if (lan && lanMyReady) return;
        if (JunqiSetup.placedCount(setupBoard, setupSide) != JunqiSetup.totalPieces()) {
            Toast.makeText(this, getString(R.string.junqi_place_all), Toast.LENGTH_SHORT).show();
            return;
        }
        if (lan) {
            lanMyReady = true;
            sendSetupMsg();
            refresh();
            checkLanBothReady();
            return;
        }
        if (!vsAi && mode == 1 && setupSide == 1) {
            setupSide = 2;
            traySelType = 0;
            resetDrag();
            refresh();
            return;
        }
        finishJunqiSetupAndStart();
    }

    private void sendSetupMsg() {
        if (sess == null) return;
        try {
            int[][] canon = JunqiSetup.normalize(setupBoard, setupSide);
            JSONArray rows = new JSONArray();
            for (int r = 0; r < 12; r++) {
                JSONArray row = new JSONArray();
                for (int c = 0; c < 5; c++) row.put(canon[r][c]);
                rows.put(row);
            }
            JSONObject o = new JSONObject();
            o.put("t", "setup");
            o.put("ready", true);
            o.put("board", rows);
            sess.send(o);
        } catch (Exception ignored) {
        }
    }

    private void handleSetupMsg(JSONObject o) {
        if (!lan || !junqiSetupActive) return;
        try {
            JSONArray rows = o.optJSONArray("board");
            if (rows == null) return;
            int[][] canon = new int[12][5];
            for (int r = 0; r < Math.min(12, rows.length()); r++) {
                JSONArray row = rows.optJSONArray(r);
                if (row == null) continue;
                for (int c = 0; c < Math.min(5, row.length()); c++)
                    canon[r][c] = Math.abs(row.optInt(c, 0));
            }
            if (!JunqiSetup.isValidLayout(canon)) {
                dataError();
                return;
            }
            lanPeerLayout = canon;
            lanPeerReady = o.optBoolean("ready", true);
            checkLanBothReady();
        } catch (Exception e) {
            dataError();
        }
    }

    private void checkLanBothReady() {
        if (!lan || !junqiSetupActive) return;
        if (lanMyReady && lanPeerReady && lanPeerLayout != null) finishJunqiSetupAndStart();
    }

    private void finishJunqiSetupAndStart() {
        if (!junqiSetupActive) return;
        int[][] merged = new int[12][5];
        if (lan) {
            if (lanPeerLayout == null) return;
            int peerSide = 3 - humanSide;
            int[][] mine = JunqiSetup.layoutForSide(JunqiSetup.normalize(setupBoard, humanSide), humanSide);
            int[][] peer = JunqiSetup.layoutForSide(lanPeerLayout, peerSide);
            for (int r = 0; r < 12; r++)
                for (int c = 0; c < 5; c++)
                    merged[r][c] = mine[r][c] != 0 ? mine[r][c] : peer[r][c];
        } else if (vsAi) {
            int[][] mine = JunqiSetup.layoutForSide(JunqiSetup.normalize(setupBoard, setupSide), setupSide);
            int[][] ai = JunqiSetup.aiLayout(aiSide);
            for (int r = 0; r < 12; r++)
                for (int c = 0; c < 5; c++)
                    merged[r][c] = mine[r][c] != 0 ? mine[r][c] : ai[r][c];
        } else {
            for (int r = 0; r < 12; r++)
                for (int c = 0; c < 5; c++) merged[r][c] = setupBoard[r][c];
        }
        junqiSetupActive = false;
        lanMyReady = false;
        lanPeerReady = false;
        lanPeerLayout = null;
        traySelType = 0;
        resetDrag();
        selR = -1;
        selC = -1;
        targets.clear();
        lastMove = null;
        moveCount = 0;
        moveLog.clear();
        resultShown = false;
        gameStartAt = System.currentTimeMillis();
        flipped = mode != 1 && humanSide == 2;
        g.setDifficulty(diff);
        g.restore(merged, 1, false, 0);
        refresh();
        persist();
        if (!lan) scheduleAi();
    }

    private void applyJunqiLayout(JunqiLayoutStore.Layout l) {
        if (lan && lanMyReady) return;
        if (l == null || !JunqiSetup.isValidLayout(l.board)) return;
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++) {
                int v = setupBoard[r][c];
                if (v != 0 && (v > 0 ? 1 : 2) == setupSide) setupBoard[r][c] = 0;
            }
        int[][] placed = JunqiSetup.layoutForSide(l.board, setupSide);
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++)
                if (placed[r][c] != 0) setupBoard[r][c] = placed[r][c];
        traySelType = 0;
        resetDrag();
        Toast.makeText(this, getString(R.string.junqi_layout_applied), Toast.LENGTH_SHORT).show();
        refresh();
    }

    private String junqiLayoutName(JunqiLayoutStore.Layout l, int presetIndex) {
        if (l.preset) return getString(presetIndex == 0 ? R.string.junqi_preset_default : R.string.junqi_preset_mirror);
        return l.name;
    }

    private Button tinyLayoutBtn(String text, boolean primary, Runnable r) {
        Button b = btn(text);
        b.setTextSize(12);
        b.setSingleLine(true);
        Ui.styleButton(b, primary);
        b.setMinimumHeight(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(8), dp(4), dp(8), dp(4));
        b.setOnClickListener(v -> r.run());
        return b;
    }

    private View junqiLayoutRow(final JunqiLayoutStore.Layout l, final String displayName,
                                final int userIndex, final Runnable reopen) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));
        JunqiPreviewView pv = new JunqiPreviewView(l.board);
        pv.setTag("junqi_preview");
        row.addView(pv, new LinearLayout.LayoutParams(dp(82), dp(112)));
        pv.setOnClickListener(v -> showJunqiLayoutPreview(l, displayName));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(10), 0, 0, 0);
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView name = new TextView(this);
        name.setText(displayName);
        name.setTextSize(15);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setTextColor(Ui.text(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(name);
        LinearLayout ops = new LinearLayout(this);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        ops.setPadding(0, dp(6), 0, 0);
        Button apply = tinyLayoutBtn(getString(R.string.junqi_apply), true, () -> applyJunqiLayout(l));
        ops.addView(apply);
        if (userIndex >= 0) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(6), 0, 0, 0);
            Button rename = tinyLayoutBtn(getString(R.string.junqi_rename), false,
                    () -> promptJunqiLayoutName(getString(R.string.junqi_rename), displayName,
                            nm -> {
                                JunqiLayoutStore.rename(SquareActivity.this, userIndex, nm);
                                reopen.run();
                            }));
            ops.addView(rename, lp);
            Button del = tinyLayoutBtn(getString(R.string.junqi_delete), false, () ->
                    new GlassDialog(this)
                            .setDialogTitle(getString(R.string.junqi_delete))
                            .setMessage(getString(R.string.junqi_delete_confirm))
                            .addButton(getString(R.string.cancel), false, null)
                            .addButton(getString(R.string.junqi_delete), true, () -> {
                                JunqiLayoutStore.delete(SquareActivity.this, userIndex);
                                reopen.run();
                            }).show());
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-2, -2);
            lp2.setMargins(dp(6), 0, 0, 0);
            ops.addView(del, lp2);
        }
        info.addView(ops);
        return row;
    }

    private void showJunqiLayoutDialog() {
        if (lan && lanMyReady) return;
        final GlassDialog[] holder = new GlassDialog[1];
        Runnable reopen = () -> {
            if (holder[0] != null && holder[0].isShowing()) holder[0].dismiss();
            showJunqiLayoutDialog();
        };
        GlassDialog d = new GlassDialog(this).setDialogTitle(getString(R.string.junqi_layout_title));
        holder[0] = d;
        d.addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.junqi_save_layout), true, this::showSaveLayoutDialog);
        List<JunqiLayoutStore.Layout> presets = JunqiLayoutStore.presets(this);
        for (int i = 0; i < presets.size(); i++) {
            JunqiLayoutStore.Layout l = presets.get(i);
            d.addRow(junqiLayoutRow(l, junqiLayoutName(l, i), -1, reopen));
        }
        List<JunqiLayoutStore.Layout> users = JunqiLayoutStore.userLayouts(this);
        if (users.isEmpty()) {
            d.addHint(getString(R.string.junqi_layout_empty));
        } else {
            for (int i = 0; i < users.size(); i++) {
                JunqiLayoutStore.Layout l = users.get(i);
                d.addRow(junqiLayoutRow(l, l.name, i, reopen));
            }
        }
        d.show();
    }

    private void showJunqiLayoutPreview(JunqiLayoutStore.Layout l, String displayName) {
        GlassDialog d = new GlassDialog(this).setDialogTitle(displayName);
        JunqiPreviewView pv = new JunqiPreviewView(l.board);
        FrameLayout holder = new FrameLayout(this);
        holder.addView(pv, new FrameLayout.LayoutParams(-1, dp(286)));
        d.setBody(holder);
        d.addButton(getString(R.string.cancel), false, null);

        Runnable apply = () -> applyJunqiLayout(l);
        d.addButton(getString(R.string.junqi_apply), true, apply);
        d.show();
    }

    private interface NameCallback {
        void on(String name);
    }

    private void promptJunqiLayoutName(String title, String initial, final NameCallback cb) {
        final String fallback = initial == null || initial.trim().isEmpty() ? "布局" : initial.trim();
        EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText(fallback);
        et.setSelection(et.getText().length());
        et.setTextSize(15);
        et.setTextColor(Ui.text(this));
        et.setHintTextColor(Ui.sub(this));
        et.setBackground(Ui.glass(this, 14));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        new GlassDialog(this)
                .setDialogTitle(title)
                .setBody(et)
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.save), true, () -> {
                    String nm = et.getText().toString().trim();
                    if (nm.isEmpty()) nm = fallback;
                    cb.on(nm);
                }).show();
    }

    private void showSaveLayoutDialog() {
        if (lan && lanMyReady) return;
        if (JunqiSetup.placedCount(setupBoard, setupSide) != JunqiSetup.totalPieces()) {
            Toast.makeText(this, getString(R.string.junqi_place_all), Toast.LENGTH_SHORT).show();
            return;
        }
        final int[][] canon = JunqiSetup.normalize(setupBoard, setupSide);
        if (!JunqiSetup.isValidLayout(canon)) {
            Toast.makeText(this, getString(R.string.junqi_place_all), Toast.LENGTH_SHORT).show();
            return;
        }
        String def = getString(R.string.junqi_layout_default_name,
                JunqiLayoutStore.userLayouts(this).size() + 1);
        promptJunqiLayoutName(getString(R.string.junqi_layout_name), def, nm -> {
            JunqiLayoutStore.save(this, nm, canon);
            Toast.makeText(this, getString(R.string.junqi_layout_saved), Toast.LENGTH_SHORT).show();
            showJunqiLayoutDialog();
        });
    }

    /** 布局簿/预览用迷你棋盘：标准侧（红方在下），5 列 × 12 行。 */
    private class JunqiPreviewView extends View {
        private int[][] layout;

        JunqiPreviewView(int[][] l) {
            super(SquareActivity.this);
            layout = l;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = resolveSize(dp(82), widthMeasureSpec);
            int h = resolveSize(dp(112), heightMeasureSpec);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
            float w = getWidth(), h = getHeight();
            RectF bg = new RectF(dp(1), dp(1), w - dp(1), h - dp(1));
            pt.setColor(0x33000000);
            c.drawRoundRect(bg, dp(8), dp(8), pt);
            pt.setColor(0xFFF1E2BF);
            c.drawRoundRect(bg, dp(8), dp(8), pt);
            float cell = Math.min((w - dp(12)) / 5f, (h - dp(12)) / 12f);
            float ox = w / 2f - 2f * cell, oy = h / 2f - 5.5f * cell;
            pt.setStyle(Paint.Style.STROKE);
            pt.setStrokeWidth(Math.max(1f, cell * .045f));
            pt.setColor(0xFF9C7B52);
            for (int r = 0; r < 12; r++)
                c.drawLine(ox, oy + r * cell, ox + 4 * cell, oy + r * cell, pt);
            for (int col = 0; col < 5; col++)
                c.drawLine(ox + col * cell, oy, ox + col * cell, oy + 11 * cell, pt);
            pt.setStyle(Paint.Style.FILL);
            pt.setColor(0xFF9C4A3E);
            for (int r = 0; r < 12; r++)
                for (int col = 0; col < 5; col++) {
                    if (JunqiGame.isCamp(r, col)) {
                        pt.setStyle(Paint.Style.STROKE);
                        c.drawCircle(ox + col * cell, oy + r * cell, cell * .30f, pt);
                        pt.setStyle(Paint.Style.FILL);
                    }
                }
            if (layout == null) return;
            for (int r = 0; r < 12; r++)
                for (int col = 0; col < 5; col++) {
                    int v = layout[r][col];
                    if (v == 0) continue;
                    float x = ox + col * cell, y = oy + r * cell;
                    float s = cell * .72f;
                    RectF t = new RectF(x - s / 2, y - s / 2, x + s / 2, y + s / 2);
                    pt.setColor(v > 0 ? 0xFFC24535 : 0xFF4A586C);
                    c.drawRoundRect(t, cell * .12f, cell * .12f, pt);
                    pt.setColor(0xFFFFF3D4);
                    c.drawCircle(x, y, Math.max(1f, cell * .10f), pt);
                }
        }
    }

    // ==================== 棋盘 ====================

    private int sideOf(int v) {
        return g.sideByValue() ? v : v > 0 ? 1 : 2;
    }

private class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF tmp = new RectF();
        private final Path path = new Path();
        private float cell, ox, oy;
        private boolean points;
        private final float[][] hx = new float[17][17];
        private final float[][] hy = new float[17][17];
        private int[] anim;
        private float animT = 1f;
        private ValueAnimator animator;
        private ValueAnimator checkAnim;
        private float checkT = 1f;
        private boolean checkAnimating = false;

        void flashCheck() {
            if (checkAnim != null) checkAnim.cancel();
            checkAnimating = true;
            checkT = 0f;
            checkAnim = ValueAnimator.ofFloat(0f, 1f);
            checkAnim.setDuration(1000);
            checkAnim.addUpdateListener(a -> {
                checkT = (float) a.getAnimatedValue();
                invalidate();
            });
            checkAnim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    checkAnimating = false;
                    checkT = 1f;
                    invalidate();
                }
            });
            checkAnim.start();
            invalidate();
        }

        boolean isCheckFlashShowing() {
            return checkAnimating;
        }

        private final int[] CAMP_COLORS = {
                0xFFEF5350, 0xFFFFA726, 0xFFFFEE58, 0xFF42A5F5, 0xFF66BB6A, 0xFFAB47BC
        };

        Board() {
            super(SquareActivity.this);
            setFocusable(true);
        }

        void startAnim(int[] m) {
            if (!Settings.anim(SquareActivity.this)) return;
            if (m == null || m[0] < 0) return;
            anim = m.clone();
            animT = 0f;
            if (animator != null) animator.cancel();
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(160);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(a -> {
                animT = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    anim = null;
                    animT = 1f;
                    invalidate();
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    anim = null;
                    animT = 1f;
                }
            });
            animator.start();
        }

        private float dpf(float v) {
            return Ui.dp(SquareActivity.this, v);
        }

        // ---------- 画笔工具 ----------

        private void reset() {
            p.setShader(null);
            p.setAlpha(255);
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(1f);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setFakeBoldText(false);
            p.setTextAlign(Paint.Align.LEFT);
            p.clearShadowLayer();
        }

        /** 纯色填充（颜色自带透明度）。 */
        private void fill(int color) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
        }

        /** 纯色描边。 */
        private void stroke(int color, float width) {
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeWidth(width);
        }

        /** 着色器填充：先把颜色/alpha 重置为不透明白，再挂 shader（避免继承上一次的 alpha）。 */
        private void gradFill(Shader shader) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setAlpha(255);
            p.setShader(shader);
        }

        // ---------- 几何 ----------

        private void layout() {
            if ("checkers".equals(key)) {
                layoutCheckers();
                return;
            }
            int cols = g.cols(), rows = g.rows();
            float pad = dp(16);
            boolean flat = g.isPlacement() || "junqi".equals(key);
            points = flat;
            if (flat) {
                float bottomExtra = "go".equals(key) ? dp(14) : dp(4);
                // 军棋的木质外框向四周多出 0.42 格，需计入尺寸，否则首尾两行会被裁掉
                float edge = "junqi".equals(key) ? .84f : 0f;
                if ("junqi".equals(key) && junqiSetupActive) {
                    // 摆棋阶段：棋盘收在上方，底部留两排备选棋子托盘
                    cell = Math.min((getWidth() - 2 * pad - dp(24)) / (cols - 1f + edge),
                            (getHeight() - 2 * pad - bottomExtra) / (rows - 1f + edge + 2.35f));
                    ox = (getWidth() - cell * (cols - 1)) / 2f;
                    oy = pad * .35f + cell * .42f;
                } else if ("junqi".equals(key)) {
                    // 上下各预留被吃棋子托盘带（每类一列，最多 3 枚不叠放）
                    float trayCells = 0.72f * CapturedTray.maxColumn(CapturedTray.JUNQI);
                    cell = Math.min((getWidth() - 2 * pad - dp(24)) / (cols - 1f + edge),
                            (getHeight() - 2 * pad - bottomExtra) / (rows - 1f + edge + trayCells + .35f));
                    ox = (getWidth() - cell * (cols - 1)) / 2f;
                    float boardH = cell * (rows - 1f + edge);
                    float free = getHeight() - bottomExtra - boardH;
                    float band = CapturedTray.maxColumn(CapturedTray.JUNQI) * .34f * cell + dp(4);
                    float topGap = Math.max(dp(4), (free - 2 * band) / 2f) + band;
                    oy = topGap + cell * .42f;
                } else {
                    cell = Math.min((getWidth() - 2 * pad - dp(24)) / (cols - 1f + edge),
                            (getHeight() - 2 * pad - bottomExtra) / (rows - 1f + edge));
                    ox = (getWidth() - cell * (cols - 1)) / 2f;
                    oy = (getHeight() - cell * (rows - 1) - bottomExtra) / 2f + ("go".equals(key) ? dp(2) : 0);
                }
            } else {
                float tall = rows + ("chess".equals(key) || "jungle".equals(key)
                        ? 0.68f * CapturedTray.maxColumn(key) : 0f);
                cell = Math.min((getWidth() - 2 * pad - dp(18)) / cols,
                        (getHeight() - 2 * pad - dp(18)) / tall);
                ox = (getWidth() - cell * cols) / 2f;
                oy = (getHeight() - cell * rows) / 2f;
            }
        }

        private void layoutCheckers() {
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
            float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int r = 0; r < 17; r++)
                for (int col = 0; col < 17; col++)
                    if (g.valid(r, col)) {
                        int q = col - 8, rr = r - 8;
                        float x = q + rr * .5f, y = rr * .8660254f;
                        minX = Math.min(minX, x);
                        maxX = Math.max(maxX, x);
                        minY = Math.min(minY, y);
                        maxY = Math.max(maxY, y);
                    }
            float pad = dp(10);
            // 营地底色半径 0.36、孔位 0.27 个格宽，两侧要多留出外圈，否则左右营地会被屏幕裁掉
            float edge = .38f;
            cell = Math.min((getWidth() - 2 * pad) / (maxX - minX + 2 * edge),
                    (getHeight() - 2 * pad) / (maxY - minY + 2 * edge));
            float midX = (minX + maxX) / 2f, midY = (minY + maxY) / 2f;
            for (int r = 0; r < 17; r++)
                for (int col = 0; col < 17; col++)
                    if (g.valid(r, col)) {
                        int q = col - 8, rr = r - 8;
                        float x = q + rr * .5f, y = rr * .8660254f;
                        hx[r][col] = getWidth() / 2f + (x - midX) * cell;
                        hy[r][col] = getHeight() / 2f + (y - midY) * cell;
                    }
        }

        private boolean flipNow() {
            return "junqi".equals(key) && junqiSetupActive ? setupSide == 2 : flipped;
        }

        /** 棋盘坐标 (r,c) 对应屏幕 x（含后手翻转）。 */
        private float px(int r, int c) {
            boolean fl = flipNow();
            if ("checkers".equals(key)) return fl ? getWidth() - hx[r][c] : hx[r][c];
            int col = fl ? g.cols() - 1 - c : c;
            return points ? ox + col * cell : ox + (col + .5f) * cell;
        }

        /** 棋盘坐标 (r,c) 对应屏幕 y（含后手翻转）。 */
        private float py(int r, int c) {
            boolean fl = flipNow();
            if ("checkers".equals(key)) return fl ? getHeight() - hy[r][c] : hy[r][c];
            int row = fl ? g.rows() - 1 - r : r;
            return points ? oy + row * cell : oy + (row + .5f) * cell;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            reset();
            layout();
            if ("go".equals(key)) drawGo(canvas);
            else if ("chess".equals(key)) drawChess(canvas);
            else if ("jungle".equals(key)) drawJungle(canvas);
            else if ("checkers".equals(key)) drawCheckers(canvas);
            else if ("junqi".equals(key)) drawJunqi(canvas);
            if (("chess".equals(key) || "jungle".equals(key) || "junqi".equals(key)) && !junqiSetupActive) {
                drawCapturedTrays(canvas);
            }
            if (checkAnimating) drawCheckSeal(canvas, ox + 4 * cell, oy + 4 * cell);
            reset();
        }

        // ---------- 被吃棋子托盘 + 将军印章 ----------

        private void drawCapturedTrays(Canvas c) {
            if (g == null) return;
            String kind = key;
            if (!CapturedTray.CHESS.equals(kind) && !CapturedTray.JUNGLE.equals(kind)
                    && !CapturedTray.JUNQI.equals(kind)) return;
            int maxType = CapturedTray.initial(kind).length - 1;
            int[] pres1 = new int[maxType + 1], pres2 = new int[maxType + 1];
            int rows = g.rows(), cols = g.cols();
            for (int r = 0; r < rows; r++)
                for (int col = 0; col < cols; col++) {
                    int v = g.at(r, col);
                    if (v == 0) continue;
                    int sd = sideOf(v), t = Math.abs(v);
                    if (t < 1 || t > maxType) continue;
                    if (sd == 1) pres1[t]++; else pres2[t]++;
                }
            int bottomSide = flipped ? 2 : 1;
            int[] bottomPresent = bottomSide == 1 ? pres2 : pres1; // 下方玩家吃掉的敌方子
            int[] topPresent = bottomSide == 1 ? pres1 : pres2;      // 下方玩家自己被吃的子
            int[] bottomMissing = CapturedTray.missing(kind, bottomPresent);
            int[] topMissing = CapturedTray.missing(kind, topPresent);
            int[] order = CapturedTray.order(kind);
            float rad = cell * .17f;
            float stepX = rad * 2.35f;
            float stepY = rad * 2.04f;
            float left = Math.max(rad * 1.1f, ox - 3.2f * rad);
            if (left < rad) left = rad;
            float topStart = rad + dpf(2);
            float bottomStart = getHeight() - rad - dpf(2);
            int col = 0;
            for (int t : order) {
                int cnt = topMissing[t];
                if (cnt <= 0) continue;
                float x = left + col * stepX;
                int victimSide = bottomSide;
                for (int k = 0; k < cnt; k++)
                    drawTrayPiece(c, kind, x, topStart + k * stepY, rad, t, victimSide);
                col++;
            }
            col = 0;
            for (int t : order) {
                int cnt = bottomMissing[t];
                if (cnt <= 0) continue;
                float x = left + col * stepX;
                int victimSide = 3 - bottomSide;
                for (int k = 0; k < cnt; k++)
                    drawTrayPiece(c, kind, x, bottomStart - k * stepY, rad, t, victimSide);
                col++;
            }
            reset();
        }

        private void drawTrayPiece(Canvas c, String kind, float x, float y, float rad, int type, int side) {
            if (CapturedTray.JUNGLE.equals(kind)) {
                String[] animal = {"", "鼠", "猫", "狗", "狼", "豹", "虎", "狮", "象"};
                drawDisc(c, x, y, rad * 1.1f, side, animal[type], String.valueOf(type));
                return;
            }
            if (CapturedTray.JUNQI.equals(kind)) {
                float w = rad * 2f;
                rect.set(x - w / 2, y - w / 2, x + w / 2, y + w / 2);
                fill(0x33000000);
                c.drawRoundRect(rect, rad * .3f, rad * .3f, p);
                gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                        side == 1 ? Color.parseColor("#D25B49") : Color.parseColor("#566378"),
                        side == 1 ? Color.parseColor("#8E2F24") : Color.parseColor("#2B333E"), Shader.TileMode.CLAMP));
                c.drawRoundRect(rect, rad * .28f, rad * .28f, p);
                reset();
                fill(Color.parseColor("#FFF3D4"));
                p.setFakeBoldText(true);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(rad * 1.25f);
                Paint.FontMetrics fm = p.getFontMetrics();
                c.drawText(g.label(type, side), x, y - (fm.ascent + fm.descent) / 2, p);
                p.setFakeBoldText(false);
                reset();
                return;
            }
            // 国际象棋：小号棋子字形
            String[] glyph = {"", "♟", "♞", "♝", "♜", "♛", "♚"};
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(rad * 2.35f);
            p.setFakeBoldText(false);
            Paint.FontMetrics fm = p.getFontMetrics();
            float baseline = y - (fm.ascent + fm.descent) / 2f;
            fill(0x33000000);
            c.drawText(glyph[type], x + rad * .12f, baseline + rad * .18f, p);
            stroke(side == 1 ? Color.parseColor("#4E342E") : Color.parseColor("#D7DEE8"), Math.max(1f, rad * .14f));
            c.drawText(glyph[type], x, baseline, p);
            fill(side == 1 ? Color.parseColor("#FCFAF4") : Color.parseColor("#1D232C"));
            c.drawText(glyph[type], x, baseline, p);
            reset();
        }

        private void drawCheckSeal(Canvas c, float cx, float cy) {
            float t = Math.max(0f, Math.min(1f, checkT));
            float in = Math.min(1f, t / 0.14f);
            float out = t <= 0.55f ? 1f : Math.max(0f, 1f - (t - 0.55f) / 0.45f);
            if (in * out <= .01f) return;
            float scale = .72f + .38f * (1f - (1f - Math.min(1f, t / .28f)) * (1f - Math.min(1f, t / .28f)));
            float size = cell * 2.15f;
            String glyph = getString(R.string.check_glyph);
            if (glyph.length() > 1) size = cell * 1.45f;
            int layer = c.saveLayerAlpha(null, Math.round(255 * Math.min(1f, in * out)));
            c.save();
            c.translate(cx, cy);
            c.rotate(-8f);
            c.scale(scale, scale);
            fill(0x55C62828);
            c.drawCircle(0, 0, size * .95f, p);
            stroke(0x66B71C1C, Math.max(2f, size * .055f));
            c.drawArc(new RectF(-size * .82f, -size * .82f, size * .82f, size * .82f), -52f, 312f, false, p);
            p.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC));
            p.setFakeBoldText(true);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(size);
            Paint.FontMetrics fm = p.getFontMetrics();
            float baseline = -(fm.ascent + fm.descent) / 2f;
            stroke(0xAA7F1010, Math.max(2f, size * .055f));
            c.drawText(glyph, 0, baseline, p);
            gradFill(new LinearGradient(-size * .6f, -size * .6f, size * .6f, size * .6f,
                    new int[]{0xFFD84315, 0xFFB71C1C, 0xFF7F0000}, null, Shader.TileMode.CLAMP));
            c.drawText(glyph, 0, baseline, p);
            c.restore();
            c.restoreToCount(layer);
            p.setTypeface(Typeface.DEFAULT);
            reset();
        }

        // ---------- 通用：高亮 ----------

        private void highlightCell(Canvas c, int r, int col, int color, boolean ring) {
            float x = px(r, col), y = py(r, col);
            if (ring) {
                stroke(color, Math.max(dp(2), cell * .055f));
                c.drawCircle(x, y, cell * .47f, p);
            } else if (points) {
                fill(color);
                c.drawCircle(x, y, cell * .46f, p);
            } else {
                fill(color);
                float h = cell * .5f;
                tmp.set(x - h, y - h, x + h, y + h);
                c.drawRect(tmp, p);
            }
        }

        private void drawMarks(Canvas c, boolean checkers) {
            boolean go = "go".equals(key);
            if (Settings.lastMark(SquareActivity.this) && lastMove != null) {
                int r = lastMove[2], col = lastMove[3];
                if (r >= 0 && col >= 0 && r < 17 && col < 17) {
                    float x = px(r, col), y = py(r, col);
                    if (go) {
                        stroke(Color.parseColor("#FFFF5252"), Math.max(dpf(1.5f), cell * .055f));
                        c.drawCircle(x, y, cell * .17f, p);
                    } else if (checkers) {
                        stroke(Color.parseColor("#FFFFC94D"), cell * .055f);
                        c.drawCircle(x, y, cell * .40f, p);
                    } else {
                        highlightCell(c, r, col, Color.parseColor("#59FFC94D"), false);
                        highlightCell(c, r, col, Color.parseColor("#E6FFB300"), true);
                    }
                }
            }
            if (selR >= 0 && !go) {
                float x = px(selR, selC), y = py(selR, selC);
                if (checkers) {
                    stroke(Ui.accent(SquareActivity.this), cell * .06f);
                    c.drawCircle(x, y, cell * .38f, p);
                } else {
                    highlightCell(c, selR, selC, Ui.accent(SquareActivity.this), true);
                }
            }
            if (Settings.hints(SquareActivity.this))
                for (int[] m : targets) {
                    int r = m[2], col = m[3];
                    if (r < 0 || col < 0 || r >= 17 || col >= 17) continue;
                    float x = px(r, col), y = py(r, col);
                    if (g.at(r, col) == 0) {
                        if (checkers) {
                            stroke(Color.parseColor("#E600C853"), Math.max(dpf(1.5f), cell * .045f));
                            c.drawCircle(x, y, cell * .26f, p);
                            fill(Color.parseColor("#E600A86E"));
                            c.drawCircle(x, y, cell * .13f, p);
                        } else if (go) {
                            fill(Color.parseColor("#CC008A6E"));
                            c.drawCircle(x, y, cell * .12f, p);
                        } else {
                            fill(Color.parseColor("#B3008A6E"));
                            c.drawCircle(x, y, cell * .11f, p);
                        }
                    } else {
                        stroke(Color.parseColor("#CC008A6E"), cell * .05f);
                        c.drawCircle(x, y, cell * .44f, p);
                    }
                }
            reset();
        }

        // ---------- 围棋 ----------

        private void drawGo(Canvas c) {
            boolean night = Ui.night(SquareActivity.this);
            int n = g.rows();
            float pad = cell * .62f;
            rect.set(ox - pad, oy - pad, ox + (n - 1) * cell + pad, oy + (n - 1) * cell + pad);
            float rad = cell * .22f;

            // 投影
            fill(0x40000000);
            tmp.set(rect.left + dp(1), rect.top + dp(5), rect.right + dp(1), rect.bottom + dp(6));
            c.drawRoundRect(tmp, rad + dp(2), rad + dp(2), p);

            // 木面（实木质感渐变，完全不透明）
            gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    Color.parseColor(night ? "#D2A567" : "#F6D9A2"),
                    Color.parseColor(night ? "#A97C42" : "#DDAF68"), Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, rad, rad, p);
            reset();

            // 木纹
            int grain = night ? 0x1FFFE9C2 : 0x14A66F2A;
            for (int i = 0; i < 14; i++) {
                float baseY = rect.top + rect.height() * (i + .55f) / 14.3f;
                path.reset();
                float x0 = rect.left + rad;
                path.moveTo(x0, baseY);
                float span = rect.width() - 2 * rad;
                for (int k = 1; k <= 6; k++) {
                    float xa = x0 + span * (k - 1) / 6f;
                    float xb = x0 + span * k / 6f;
                    float wob = (((i * 37 + k * 53) % 7) - 3) * cell * .045f;
                    float wob2 = (((i * 17 + k * 29) % 5) - 2) * cell * .035f;
                    path.quadTo(xa, baseY + wob, xb, baseY + wob2);
                }
                stroke(grain, Math.max(1f, cell * .022f));
                c.drawPath(path, p);
            }

            // 内缘高光
            stroke(night ? 0x30FFFFFF : 0x66FFFFFF, Math.max(1f, cell * .04f));
            tmp.set(rect.left + cell * .07f, rect.top + cell * .07f, rect.right - cell * .07f, rect.bottom - cell * .07f);
            c.drawRoundRect(tmp, rad, rad, p);

            // 网格（显式 STROKE，外框加粗）
            int line = night ? 0xFF2C1C0C : 0xFF3F2A14;
            float ex = ox + (n - 1) * cell, ey = oy + (n - 1) * cell;
            stroke(line, Math.max(dpf(1f), cell * .03f));
            for (int i = 0; i < n; i++) {
                c.drawLine(ox, oy + i * cell, ex, oy + i * cell, p);
                c.drawLine(ox + i * cell, oy, ox + i * cell, ey, p);
            }
            stroke(line, Math.max(dpf(1.5f), cell * .055f));
            c.drawRect(ox, oy, ex, ey, p);

            // 星位
            fill(line);
            int[][] stars = n == 19
                    ? new int[][]{{3, 3}, {3, 9}, {3, 15}, {9, 3}, {9, 9}, {15, 3}, {15, 9}, {15, 15}, {9, 15}}
                    : n == 13
                    ? new int[][]{{3, 3}, {3, 9}, {6, 6}, {9, 3}, {9, 9}}
                    : new int[][]{{2, 2}, {2, 6}, {4, 4}, {6, 2}, {6, 6}};
            for (int[] st : stars)
                c.drawCircle(px(st[0], st[1]), py(st[0], st[1]), Math.max(dpf(1.8f), cell * .075f), p);

            // 坐标（随翻转对齐棋手视角）
            fill(night ? 0xCCD9B27C : 0xCC5C4022);
            p.setTextSize(cell * .30f);
            p.setTextAlign(Paint.Align.CENTER);
            String letters = "ABCDEFGHJKLMNOPQRST";
            for (int i = 0; i < n; i++) {
                char ch = letters.charAt(flipped ? n - 1 - i : i);
                c.drawText(String.valueOf(ch), ox + i * cell, rect.bottom - cell * .19f, p);
                c.drawText(String.valueOf(flipped ? i + 1 : n - i), rect.left + cell * .27f, oy + i * cell + cell * .105f, p);
            }

            // 棋子
            float sr = cell * .468f;
            for (int r = 0; r < n; r++)
                for (int col = 0; col < n; col++) {
                    int v = g.at(r, col);
                    if (v == 0) continue;
                    if (anim != null && anim[2] == r && anim[3] == col && g.isPlacement()) continue;
                    drawGoStone(c, px(r, col), py(r, col), sr, sideOf(v));
                }
            if (anim != null && g.isPlacement()) {
                int v = g.at(anim[2], anim[3]);
                if (v != 0) {
                    float s = .78f + .22f * animT;
                    drawGoStone(c, px(anim[2], anim[3]), py(anim[2], anim[3]), sr * s, sideOf(v));
                }
            }
            drawMarks(c, false);
            reset();
        }

        /** 立体棋子：实心渐变 + 高光 + 边缘反光，不透明。 */
        private void drawGoStone(Canvas c, float x, float y, float radius, int side) {
            fill(0x4A000000);
            c.drawCircle(x + radius * .09f, y + radius * .14f, radius * 1.02f, p);
            tmp.set(x - radius, y - radius, x + radius, y + radius);
            if (side == 1) {
                gradFill(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                        new int[]{0xFF7E7E7E, 0xFF2C2C2C, 0xFF060606},
                        new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, radius, p);
                // 高光
                fill(0x59FFFFFF);
                tmp.set(x - radius * .56f, y - radius * .66f, x - radius * .06f, y - radius * .28f);
                c.drawOval(tmp, p);
                // 下缘环境反光
                stroke(0x26FFFFFF, Math.max(1f, radius * .09f));
                tmp.set(x - radius * .84f, y - radius * .84f, x + radius * .84f, y + radius * .84f);
                c.drawArc(tmp, 28, 124, false, p);
            } else {
                gradFill(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                        new int[]{0xFFFFFFFF, 0xFFF7F3EA, 0xFFC6BFB0},
                        new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, radius, p);
                stroke(0x38000000, Math.max(1f, radius * .05f));
                c.drawCircle(x, y, radius, p);
                fill(0xE6FFFFFF);
                tmp.set(x - radius * .52f, y - radius * .60f, x - radius * .12f, y - radius * .28f);
                c.drawOval(tmp, p);
            }
            reset();
        }

        // ---------- 国际象棋 ----------

        private void drawChess(Canvas c) {
            float frame = cell * .22f;
            rect.set(ox - frame, oy - frame, ox + 8 * cell + frame, oy + 8 * cell + frame);
            fill(0x33000000);
            tmp.set(rect.left + dp(1), rect.top + dp(4), rect.right + dp(1), rect.bottom + dp(5));
            c.drawRoundRect(tmp, dp(12), dp(12), p);
            gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    Color.parseColor("#4A3221"), Color.parseColor("#241610"), Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, dp(10), dp(10), p);
            reset();
            for (int r = 0; r < 8; r++)
                for (int col = 0; col < 8; col++) {
                    fill((r + col) % 2 == 0 ? Color.parseColor("#F0DFBE") : Color.parseColor("#A87E56"));
                    c.drawRect(ox + col * cell, oy + r * cell, ox + (col + 1) * cell, oy + (r + 1) * cell, p);
                }
            drawMarks(c, false);
            String[] glyph = {"", "♟", "♞", "♝", "♜", "♛", "♚"};
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(cell * .78f);
            p.setFakeBoldText(false);
            for (int r = 0; r < 8; r++)
                for (int col = 0; col < 8; col++) {
                    int v = g.at(r, col);
                    if (v == 0) continue;
                    float x = px(r, col), y = py(r, col);
                    int side = sideOf(v);
                    Paint.FontMetrics fm = p.getFontMetrics();
                    float baseline = y - (fm.ascent + fm.descent) / 2;
                    fill(0x33000000);
                    c.drawText(glyph[Math.abs(v)], x + cell * .02f, baseline + cell * .03f, p);
                    stroke(side == 1 ? Color.parseColor("#4E342E") : Color.parseColor("#D7DEE8"), cell * .04f);
                    c.drawText(glyph[Math.abs(v)], x, baseline, p);
                    fill(side == 1 ? Color.parseColor("#FCFAF4") : Color.parseColor("#1D232C"));
                    c.drawText(glyph[Math.abs(v)], x, baseline, p);
                }
            p.setTextSize(cell * .20f);
            p.setTextAlign(Paint.Align.CENTER);
            fill(0xFFD8C7A8);
            for (int col = 0; col < 8; col++) {
                char ch = (char) (flipped ? 'h' - col : 'a' + col);
                c.drawText(String.valueOf(ch), ox + (col + .5f) * cell, oy + 8 * cell + cell * .16f, p);
            }
            p.setTextAlign(Paint.Align.RIGHT);
            for (int r = 0; r < 8; r++)
                c.drawText(String.valueOf(flipped ? r + 1 : 8 - r), ox - cell * .06f, oy + (r + .5f) * cell + cell * .08f, p);
            p.setTextAlign(Paint.Align.LEFT);
            reset();
        }

        // ---------- 斗兽棋 ----------

        private boolean river(int r, int c) {
            return r >= 3 && r <= 5 && (c == 1 || c == 2 || c == 4 || c == 5);
        }

        private boolean trap(int r, int c) {
            return (r == 0 || r == 8) && (c == 2 || c == 4) || (r == 1 || r == 7) && c == 3;
        }

        private boolean den(int r, int c) {
            return (r == 0 || r == 8) && c == 3;
        }

        private void drawJungle(Canvas c) {
            float frame = cell * .14f;
            rect.set(ox - frame, oy - frame, ox + 7 * cell + frame, oy + 9 * cell + frame);
            fill(0x33000000);
            tmp.set(rect.left + dp(1), rect.top + dp(4), rect.right + dp(1), rect.bottom + dp(5));
            c.drawRoundRect(tmp, dp(12), dp(12), p);
            gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    Color.parseColor("#EAD9A9"), Color.parseColor("#D8C086"), Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, dp(12), dp(12), p);
            reset();
            for (int r = 0; r < 9; r++)
                for (int col = 0; col < 7; col++) {
                    float x = ox + col * cell, y = oy + r * cell;
                    if (river(r, col)) {
                        gradFill(new LinearGradient(x, y, x, y + cell,
                                Color.parseColor("#7CC6E4"), Color.parseColor("#4EA6CF"), Shader.TileMode.CLAMP));
                        c.drawRect(x, y, x + cell, y + cell, p);
                        stroke(0x66FFFFFF, cell * .022f);
                        c.drawArc(new RectF(x + cell * .10f, y + cell * .30f, x + cell * .60f, y + cell * .54f), 10, 160, false, p);
                        c.drawArc(new RectF(x + cell * .46f, y + cell * .50f, x + cell * .92f, y + cell * .74f), 10, 160, false, p);
                    } else {
                        fill((r + col) % 2 == 0 ? Color.parseColor("#F0E2BC") : Color.parseColor("#E3D0A2"));
                        c.drawRect(x, y, x + cell, y + cell, p);
                    }
                    stroke(Color.parseColor("#B79A6B"), Math.max(1f, cell * .016f));
                    c.drawRect(x, y, x + cell, y + cell, p);
                    if (trap(r, col)) {
                        stroke(Color.parseColor("#B0714A"), cell * .03f);
                        c.drawLine(x + cell * .28f, y + cell * .28f, x + cell * .72f, y + cell * .72f, p);
                        c.drawLine(x + cell * .72f, y + cell * .28f, x + cell * .28f, y + cell * .72f, p);
                    } else if (den(r, col)) {
                        fill(Color.parseColor("#6E4B2A"));
                        c.drawCircle(x + cell * .5f, y + cell * .5f, cell * .30f, p);
                        fill(Color.parseColor("#F7E4B0"));
                        p.setTextAlign(Paint.Align.CENTER);
                        p.setTextSize(cell * .26f);
                        Paint.FontMetrics fm = p.getFontMetrics();
                        c.drawText("穴", x + cell * .5f, y + cell * .5f - (fm.ascent + fm.descent) / 2, p);
                    }
                }
            drawMarks(c, false);
            String[] animal = {"", "鼠", "猫", "狗", "狼", "豹", "虎", "狮", "象"};
            p.setTextAlign(Paint.Align.CENTER);
            for (int r = 0; r < 9; r++)
                for (int col = 0; col < 7; col++) {
                    int v = g.at(r, col);
                    if (v == 0) continue;
                    if (anim != null && anim[2] == r && anim[3] == col) continue;
                    drawDisc(c, px(r, col), py(r, col), cell * .40f, sideOf(v), animal[Math.abs(v)], String.valueOf(Math.abs(v)));
                }
            if (anim != null) {
                float t = animT;
                t = 1f - (1f - t) * (1f - t);
                float x = px(anim[0], anim[1]) + (px(anim[2], anim[3]) - px(anim[0], anim[1])) * t;
                float y = py(anim[0], anim[1]) + (py(anim[2], anim[3]) - py(anim[0], anim[1])) * t;
                int v = g.at(anim[2], anim[3]);
                if (v != 0) drawDisc(c, x, y, cell * .40f, sideOf(v), animal[Math.abs(v)], String.valueOf(Math.abs(v)));
            }
            reset();
        }

        private void drawDisc(Canvas c, float x, float y, float radius, int side, String label, String rank) {
            fill(0x40000000);
            c.drawCircle(x + radius * .08f, y + radius * .12f, radius * 1.02f, p);
            gradFill(new RadialGradient(x - radius * .3f, y - radius * .35f, radius * 1.5f,
                    side == 1 ? Color.parseColor("#F07A63") : Color.parseColor("#5AA3D6"),
                    side == 1 ? Color.parseColor("#9E2F22") : Color.parseColor("#22597F"), Shader.TileMode.CLAMP));
            c.drawCircle(x, y, radius, p);
            stroke(Color.parseColor("#F6E3B8"), radius * .10f);
            c.drawCircle(x, y, radius, p);
            fill(Color.WHITE);
            p.setFakeBoldText(true);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(radius * 1.0f);
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(label, x, y - (fm.ascent + fm.descent) / 2 + radius * .10f, p);
            p.setTextSize(radius * .48f);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText(rank, x + radius * .78f, y - radius * .42f, p);
            p.setFakeBoldText(false);
            reset();
        }

        // ---------- 跳棋（六角星，浅/深两套配色） ----------

        private void drawCheckers(Canvas c) {
            boolean night = Ui.night(SquareActivity.this);
            // 面板：浅色为米白木盘，深色为藏青玻璃盘
            float m = dp(4);
            rect.set(m, m, getWidth() - m, getHeight() - m);
            fill(night ? 0x66000000 : 0x33000000);
            tmp.set(rect.left + dp(1), rect.top + dp(5), rect.right + dp(1), rect.bottom + dp(6));
            c.drawRoundRect(tmp, dp(26), dp(26), p);
            gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    Color.parseColor(night ? "#37455F" : "#FDF8EE"),
                    Color.parseColor(night ? "#202A3D" : "#E9DEC8"), Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, dp(24), dp(24), p);
            reset();
            stroke(night ? 0x2EFFFFFF : 0x99FFFFFF, Math.max(dpf(1.2f), dpf(1.5f)));
            tmp.set(rect.left + dpf(2.5f), rect.top + dpf(2.5f), rect.right - dpf(2.5f), rect.bottom - dpf(2.5f));
            c.drawRoundRect(tmp, dp(21), dp(21), p);

            CheckersGame cg = g instanceof CheckersGame ? (CheckersGame) g : null;
            int tint = night ? 0x52 : 0x3B;
            // 六个营地底色：让六角星形状一目了然
            if (cg != null)
                for (int r = 0; r < 17; r++)
                    for (int col = 0; col < 17; col++)
                        if (g.valid(r, col)) {
                            int k = cg.campOf(r, col);
                            if (k >= 0) {
                                fill((CAMP_COLORS[k] & 0x00FFFFFF) | (tint << 24));
                                c.drawCircle(px(r, col), py(r, col), cell * .36f, p);
                            }
                        }
            // 连接线
            stroke(night ? 0x24FFFFFF : 0x246B5A3E, Math.max(1f, cell * .04f));
            int[][] dirs = {{0, 1}, {1, 0}, {-1, 1}};
            for (int r = 0; r < 17; r++)
                for (int col = 0; col < 17; col++)
                    if (g.valid(r, col))
                        for (int[] d : dirs) {
                            int nr = r + d[0], nc = col + d[1];
                            if (nr >= 0 && nr < 17 && nc >= 0 && nc < 17 && g.valid(nr, nc))
                                c.drawLine(px(r, col), py(r, col), px(nr, nc), py(nr, nc), p);
                        }
            // 孔位（内凹，边亮内暗）
            int holeRim = night ? Color.parseColor("#4D5C7C") : Color.parseColor("#C9B994");
            int holeIn = night ? Color.parseColor("#121926") : Color.parseColor("#F3EAD6");
            int holeArc = night ? 0x59FFFFFF : 0xAAFFFFFF;
            for (int r = 0; r < 17; r++)
                for (int col = 0; col < 17; col++)
                    if (g.valid(r, col)) {
                        float x = px(r, col), y = py(r, col);
                        fill(holeRim);
                        c.drawCircle(x, y, cell * .27f, p);
                        fill(holeIn);
                        c.drawCircle(x, y + cell * .012f, cell * .215f, p);
                        stroke(holeArc, Math.max(1f, cell * .035f));
                        tmp.set(x - cell * .27f, y - cell * .27f, x + cell * .27f, y + cell * .27f);
                        c.drawArc(tmp, 25, 130, false, p);
                    }
            drawMarks(c, true);
            for (int r = 0; r < 17; r++)
                for (int col = 0; col < 17; col++) {
                    int v = g.at(r, col);
                    if (v == 0) continue;
                    if (anim != null && anim[2] == r && anim[3] == col) continue;
                    drawMarble(c, px(r, col), py(r, col), cell * .235f, sideOf(v));
                }
            if (anim != null) {
                float t = animT;
                t = 1f - (1f - t) * (1f - t);
                float x = px(anim[0], anim[1]) + (px(anim[2], anim[3]) - px(anim[0], anim[1])) * t;
                float y = py(anim[0], anim[1]) + (py(anim[2], anim[3]) - py(anim[0], anim[1])) * t;
                int v = g.at(anim[2], anim[3]);
                if (v != 0) drawMarble(c, x, y, cell * .235f, sideOf(v));
            }
            reset();
        }

        /** 鲜艳玻璃弹珠：红/亮蓝双色 + 白色描边，深浅背景都醒目。 */
        private void drawMarble(Canvas c, float x, float y, float radius, int side) {
            fill(0x4D000000);
            c.drawCircle(x + radius * .07f, y + radius * .14f, radius * 1.04f, p);
            if (side == 1) {
                gradFill(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                        new int[]{0xFFFFC7BE, 0xFFFF4438, 0xFFA51209},
                        new float[]{0f, .42f, 1f}, Shader.TileMode.CLAMP));
            } else {
                gradFill(new RadialGradient(x - radius * .34f, y - radius * .38f, radius * 1.6f,
                        new int[]{0xFFD2F0FF, 0xFF2E9BFF, 0xFF0A4C9E},
                        new float[]{0f, .42f, 1f}, Shader.TileMode.CLAMP));
            }
            c.drawCircle(x, y, radius, p);
            stroke(0xF2FFFFFF, Math.max(dpf(1.4f), radius * .13f));
            c.drawCircle(x, y, radius, p);
            fill(0xB8FFFFFF);
            tmp.set(x - radius * .52f, y - radius * .60f, x - radius * .08f, y - radius * .26f);
            c.drawOval(tmp, p);
            fill(0x38FFFFFF);
            tmp.set(x - radius * .34f, y + radius * .44f, x + radius * .34f, y + radius * .66f);
            c.drawOval(tmp, p);
            reset();
        }

        // ---------- 军棋 ----------

        private boolean camp(int r, int col) {
            return JunqiGame.isCamp(r, col);
        }

        private void drawJunqi(Canvas c) {
            int rows = 12, cols = 5;
            float frame = cell * .42f;
            rect.set(ox - frame, oy - frame, ox + (cols - 1) * cell + frame, oy + (rows - 1) * cell + frame);
            fill(0x33000000);
            tmp.set(rect.left + dp(1), rect.top + dp(4), rect.right + dp(1), rect.bottom + dp(5));
            c.drawRoundRect(tmp, dp(12), dp(12), p);
            gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    Color.parseColor("#F4E6C3"), Color.parseColor("#DCC79E"), Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, dp(12), dp(12), p);
            reset();
            // 公路（STROKE，粗细生效）
            stroke(Color.parseColor("#9C7B52"), Math.max(1f, cell * .035f));
            for (int r = 0; r < rows; r++)
                for (int col = 0; col < cols; col++) {
                    if (col < cols - 1) c.drawLine(ox + col * cell, oy + r * cell, ox + (col + 1) * cell, oy + r * cell, p);
                    if (r < rows - 1 && !(r == 5 && (col == 1 || col == 3)))
                        c.drawLine(ox + col * cell, oy + r * cell, ox + col * cell, oy + (r + 1) * cell, p);
                    if (r < rows - 1)
                        for (int dc : new int[]{-1, 1}) {
                            int nc = col + dc;
                            if (nc >= 0 && nc < cols && (camp(r, col) || camp(r + 1, nc)))
                                c.drawLine(ox + col * cell, oy + r * cell, ox + nc * cell, oy + (r + 1) * cell, p);
                        }
                }
            // 铁路
            stroke(Color.parseColor("#7E332B"), cell * .13f);
            for (int r : new int[]{1, 5, 6, 10}) c.drawLine(ox, oy + r * cell, ox + (cols - 1) * cell, oy + r * cell, p);
            for (int col : new int[]{0, cols - 1}) c.drawLine(ox + col * cell, oy + cell, ox + col * cell, oy + 10 * cell, p);
            c.drawLine(ox + 2 * cell, oy + 5 * cell, ox + 2 * cell, oy + 6 * cell, p);
            stroke(Color.parseColor("#E8C9B4"), cell * .028f);
            for (int r : new int[]{1, 5, 6, 10}) c.drawLine(ox, oy + r * cell, ox + (cols - 1) * cell, oy + r * cell, p);
            for (int col : new int[]{0, cols - 1}) c.drawLine(ox + col * cell, oy + cell, ox + col * cell, oy + 10 * cell, p);
            // 行营/大本营/点位
            for (int r = 0; r < rows; r++)
                for (int col = 0; col < cols; col++) {
                    float x = ox + col * cell, y = oy + r * cell;
                    if (camp(r, col)) {
                        stroke(Color.parseColor("#9C4A3E"), cell * .05f);
                        c.drawCircle(x, y, cell * .30f, p);
                    } else if (JunqiGame.isHeadquarters(r, col)) {
                        stroke(Color.parseColor("#9C4A3E"), cell * .05f);
                        c.drawRect(x - cell * .30f, y - cell * .26f, x + cell * .30f, y + cell * .26f, p);
                    } else {
                        fill(Color.parseColor("#A7835A"));
                        c.drawCircle(x, y, cell * .05f, p);
                    }
                }
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(cell * .20f);
            fill(Color.parseColor("#9C4A3E"));
            for (int col : new int[]{1, 3}) c.drawText("山界", ox + col * cell, oy + 5.5f * cell + cell * .07f, p);
            if (junqiSetupActive) {
                drawJunqiSetup(c);
                reset();
                return;
            }
            drawMarks(c, false);
            boolean hidden = g instanceof JunqiGame && ((JunqiGame) g).hiddenRule();
            for (int r = 0; r < rows; r++)
                for (int col = 0; col < cols; col++) {
                    int v = g.at(r, col);
                    if (v == 0) continue;
                    if (anim != null && anim[2] == r && anim[3] == col) continue;
                    boolean mask = hidden && !lan && vsAi && sideOf(v) != humanSide;
                    drawJunqiTile(c, px(r, col), py(r, col), sideOf(v), mask ? "?" : g.label(Math.abs(v), sideOf(v)), mask);
                }
            if (anim != null) {
                float t = animT;
                t = 1f - (1f - t) * (1f - t);
                float x = px(anim[0], anim[1]) + (px(anim[2], anim[3]) - px(anim[0], anim[1])) * t;
                float y = py(anim[0], anim[1]) + (py(anim[2], anim[3]) - py(anim[0], anim[1])) * t;
                int v = g.at(anim[2], anim[3]);
                if (v != 0) {
                    boolean mask = hidden && !lan && vsAi && sideOf(v) != humanSide;
                    drawJunqiTile(c, x, y, sideOf(v), mask ? "?" : g.label(Math.abs(v), sideOf(v)), mask);
                }
            }
            reset();
        }

        // ---------- 军棋摆棋绘制 ----------

        private float setupTrayTop() {
            return oy + 11 * cell + .42f * cell + .18f * cell;
        }

        private float setupTileSize() {
            float stepTx = (getWidth() - dp(8) * 2) / 6f;
            return Math.min(cell * .72f, stepTx * .80f);
        }

        private float setupTrayX(int slot) {
            float margin = dp(8);
            float step = (getWidth() - 2 * margin) / 6f;
            return margin + step * (slot % 6 + .5f);
        }

        private float setupTrayY(int row, float ts) {
            return setupTrayTop() + ts * .78f + row * (ts * 1.32f);
        }

        private int setupTrayHit(float x, float y) {
            float ts = setupTileSize();
            int idx = 0;
            for (int t = 1; t <= 12; t++) {
                int rem = JunqiSetup.remaining(setupBoard, setupSide, t);
                if (rem <= 0) continue;
                int slot = idx++;
                int row = slot / 6;
                float cx = setupTrayX(slot), cy = setupTrayY(row, ts);
                if (Math.abs(x - cx) <= ts * .55f && Math.abs(y - cy) <= ts * .55f) return t;
            }
            return -1;
        }

        private void drawJunqiSetup(Canvas c) {
            // 已摆到棋盘上的己方棋子
            for (int r = 0; r < 12; r++)
                for (int col = 0; col < 5; col++) {
                    int v = setupBoard[r][col];
                    if (v == 0 || (v > 0 ? 1 : 2) != setupSide) continue;
                    if (dragType > 0 && dragFromR == r && dragFromC == col) continue;
                    drawJunqiTile(c, px(r, col), py(r, col), setupSide,
                            g.label(Math.abs(v), setupSide), false);
                }
            // 底部备选托盘
            float ts = setupTileSize();
            float top = setupTrayTop();
            rect.set(dp(5), top - dp(2), getWidth() - dp(5), top + 2.30f * ts);
            fill(Ui.night(SquareActivity.this) ? 0x14FFFFFF : 0x12000000);
            c.drawRoundRect(rect, dp(10), dp(10), p);
            reset();
            int idx = 0;
            for (int t = 1; t <= 12; t++) {
                int rem = JunqiSetup.remaining(setupBoard, setupSide, t);
                if (rem <= 0) continue;
                int slot = idx++;
                int row = slot / 6;
                float cx = setupTrayX(slot), cy = setupTrayY(row, ts);
                if (traySelType == t) {
                    stroke(Ui.accent(SquareActivity.this), Math.max(dpf(1.5f), cell * .055f));
                    c.drawCircle(cx, cy, cell * .46f, p);
                    reset();
                }
                drawJunqiTile(c, cx, cy, setupSide, g.label(t, setupSide), false);
                fill(Ui.night(SquareActivity.this) ? 0xFFF2E7D0 : 0xFF3A2A1A);
                p.setFakeBoldText(true);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(Math.max(dpf(9f), ts * .34f));
                c.drawText("×" + rem, cx + ts * .42f, cy - ts * .30f, p);
                p.setFakeBoldText(false);
                reset();
            }
            // 拖动跟随指尖的棋子
            if (dragType > 0) {
                int layer = c.saveLayerAlpha(null, 215);
                drawJunqiTile(c, dragX, dragY, setupSide, g.label(dragType, setupSide), false);
                c.restoreToCount(layer);
                reset();
            }
            reset();
        }

        private void drawJunqiTile(Canvas c, float x, float y, int side, String text, boolean mask) {
            float w = cell * .70f, h = cell * .70f;
            rect.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
            fill(0x40000000);
            tmp.set(rect.left + cell * .02f, rect.top + cell * .04f, rect.right + cell * .02f, rect.bottom + cell * .04f);
            c.drawRoundRect(tmp, cell * .12f, cell * .12f, p);
            if (mask) {
                gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                        Color.parseColor("#6E5A47"), Color.parseColor("#43342A"), Shader.TileMode.CLAMP));
            } else {
                gradFill(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                        side == 1 ? Color.parseColor("#D25B49") : Color.parseColor("#566378"),
                        side == 1 ? Color.parseColor("#8E2F24") : Color.parseColor("#2B333E"), Shader.TileMode.CLAMP));
            }
            c.drawRoundRect(rect, cell * .10f, cell * .10f, p);
            stroke(mask ? Color.parseColor("#66F3D59B") : Color.parseColor("#B3F3D59B"), cell * .025f);
            c.drawRoundRect(rect, cell * .10f, cell * .10f, p);
            fill(Color.parseColor("#FFF3D4"));
            p.setFakeBoldText(true);
            p.setTextSize(cell * .36f);
            p.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(text, x, y - (fm.ascent + fm.descent) / 2, p);
            p.setFakeBoldText(false);
            reset();
        }

        // ---------- 触摸 ----------

        private int[] locate(float x, float y) {
            if ("checkers".equals(key)) {
                int bestR = -1, bestC = -1;
                float best = cell * .48f;
                for (int r = 0; r < 17; r++)
                    for (int col = 0; col < 17; col++)
                        if (g.valid(r, col)) {
                            float d = (float) Math.hypot(x - px(r, col), y - py(r, col));
                            if (d < best) {
                                best = d;
                                bestR = r;
                                bestC = col;
                            }
                        }
                return bestR < 0 ? null : new int[]{bestR, bestC};
            }
            int rows = g.rows(), cols = g.cols();
            boolean fl = flipNow();
            if (points) {
                int sc = Math.round((x - ox) / cell), sr = Math.round((y - oy) / cell);
                int col = fl ? cols - 1 - sc : sc;
                int r = fl ? rows - 1 - sr : sr;
                if (r < 0 || r >= rows || col < 0 || col >= cols) return null;
                if (Math.hypot(x - px(r, col), y - py(r, col)) > cell * .52f) return null;
                return new int[]{r, col};
            }
            int sc = (int) Math.floor((x - ox) / cell), sr = (int) Math.floor((y - oy) / cell);
            int col = fl ? cols - 1 - sc : sc;
            int r = fl ? rows - 1 - sr : sr;
            if (r < 0 || r >= rows || col < 0 || col >= cols) return null;
            return new int[]{r, col};
        }

        private boolean handleSetupTouch(MotionEvent e) {
            if (lan && lanMyReady) return true;
            layout();
            int action = e.getActionMasked();
            float x = e.getX(), y = e.getY();
            if (action == MotionEvent.ACTION_DOWN) {
                dragX = x;
                dragY = y;
                dragDownX = x;
                dragDownY = y;
                dragMoved = false;
                int tt = setupTrayHit(x, y);
                if (tt > 0) {
                    dragType = tt;
                    dragFromR = -1;
                    dragFromC = -1;
                    traySelType = tt;
                    invalidate();
                    return true;
                }
                int[] at = locate(x, y);
                if (at != null) {
                    int v = setupBoard[at[0]][at[1]];
                    if (v != 0 && (v > 0 ? 1 : 2) == setupSide) {
                        dragType = Math.abs(v);
                        dragFromR = at[0];
                        dragFromC = at[1];
                        invalidate();
                        return true;
                    }
                }
                dragType = 0;
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                dragX = x;
                dragY = y;
                if (Math.hypot(x - dragDownX, y - dragDownY) > dpf(6f)) dragMoved = true;
                if (dragType > 0) invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (action == MotionEvent.ACTION_CANCEL) {
                    resetDrag();
                    invalidate();
                    return true;
                }
                boolean changed = false;
                if (dragType > 0) {
                    if (dragFromR >= 0 && !dragMoved) {
                        // 轻点棋盘上的己子：收回托盘
                        setupBoard[dragFromR][dragFromC] = 0;
                        changed = true;
                    } else {
                        int[] at = locate(x, y);
                        if (at != null) {
                            int r = at[0], c = at[1];
                            if (!(dragFromR == r && dragFromC == c)) {
                                int existing = setupBoard[r][c];
                                if (existing == 0 && JunqiSetup.canPlace(setupSide, r, c, dragType)) {
                                    if (dragFromR >= 0) setupBoard[dragFromR][dragFromC] = 0;
                                    setupBoard[r][c] = setupSide == 1 ? dragType : -dragType;
                                    changed = true;
                                    if (dragFromR < 0 &&
                                            JunqiSetup.remaining(setupBoard, setupSide, dragType) <= 0)
                                        traySelType = 0;
                                } else if (dragFromR < 0) {
                                    // 点击/拖到无效位置：保持托盘选中，便于继续摆放
                                    traySelType = dragType;
                                }
                            }
                        }
                    }
                } else {
                    int[] at = locate(x, y);
                    if (at != null) {
                        int r = at[0], c = at[1];
                        int v = setupBoard[r][c];
                        if (v != 0 && (v > 0 ? 1 : 2) == setupSide) {
                            // 轻点棋盘上的己子：收回托盘
                            setupBoard[r][c] = 0;
                            changed = true;
                        } else if (traySelType > 0 && v == 0 &&
                                JunqiSetup.canPlace(setupSide, r, c, traySelType)) {
                            setupBoard[r][c] = setupSide == 1 ? traySelType : -traySelType;
                            changed = true;
                            if (JunqiSetup.remaining(setupBoard, setupSide, traySelType) <= 0)
                                traySelType = 0;
                        } else if (traySelType > 0 && v == 0) {
                            Toast.makeText(SquareActivity.this, getString(R.string.junqi_setup_hint),
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                }
                resetDrag();
                if (changed) {
                    haptic(this);
                    refresh();
                } else {
                    invalidate();
                }
                return true;
            }
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if ("junqi".equals(key) && junqiSetupActive) return handleSetupTouch(e);
            if (e.getAction() == MotionEvent.ACTION_DOWN) return true;
            if (e.getAction() != MotionEvent.ACTION_UP) return true;
            if (locked()) return true;
            layout();
            int[] at = locate(e.getX(), e.getY());
            if (at == null) return true;
            int r = at[0], col = at[1];
            if (g.isPlacement()) {
                if (g.at(r, col) != 0) return true;
                if (!g.legalAt(r, col)) {
                    Toast.makeText(SquareActivity.this, getString(R.string.go_illegal), Toast.LENGTH_SHORT).show();
                    return true;
                }
                humanMove(r, col, r, col);
                return true;
            }
            if (selR >= 0)
                for (int[] t : targets)
                    if (t[2] == r && t[3] == col) {
                        humanMove(selR, selC, r, col);
                        return true;
                    }
            int v = g.at(r, col);
            if (v != 0 && sideOf(v) == g.turn()) {
                selR = r;
                selC = col;
                targets = g.moves(r, col);
                haptic(this);
            } else {
                if (selR >= 0 && g.wouldSelfCheck(selR, selC, r, col)) {
                    Toast.makeText(SquareActivity.this, getString(R.string.check_illegal), Toast.LENGTH_SHORT).show();
                }
                selR = -1;
                selC = -1;
                targets.clear();
            }
            invalidate();
            return true;
        }
    }
}