package com.lean.board;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.lean.board.board.SquareFactory;
import com.lean.board.engine.Levels;
import com.lean.board.gomoku.GomokuGame;
import com.lean.board.net.Net;
import com.lean.board.xiangqi.XiangqiGame;

import java.util.Random;

/** 主界面：小游戏 / 棋类 / 牌类 / 我的，玻璃拟态外壳与统一的对局设置。 */
public class MainActivity extends BaseActivity {

    private static final int PAGE_MAIN = 0, PAGE_GAME = 1, PAGE_SETTINGS = 2,
            PAGE_ABOUT = 3, PAGE_LAN = 4, PAGE_JOIN = 5, PAGE_LANHUB = 6;

    private static final int[][] GAMES = {
            {R.string.menu_gomoku, 1},
            {R.string.menu_xiangqi, 1},
            {R.string.menu_doudizhu, 0},
    };

    private static final String[][] SQUARE_GAMES = {
            {"go", "围"}, {"chess", "国"}, {"jungle", "兽"}, {"checkers", "跳"}, {"junqi", "军"}};

    private LinearLayout root;
    private GlassTabBar tabbar;
    private View currentPage;
    private int page = PAGE_MAIN;
    private int curGame = 0;
    private String curKey = "go";
    private int tab = 1;
    private GlassDialog waiting;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        root = page();
        android.widget.FrameLayout shell = new android.widget.FrameLayout(this);
        shell.setBackground(Ui.wallpaper(this));
        shell.addView(root, new android.widget.FrameLayout.LayoutParams(-1, -1));
        tabbar = new GlassTabBar(this);
        android.widget.FrameLayout.LayoutParams tlp = new android.widget.FrameLayout.LayoutParams(
                -1, dp(76), Gravity.BOTTOM);
        tlp.setMargins(dp(10), 0, dp(10), dp(6));
        shell.addView(tabbar, tlp);
        setContentView(shell);
        buildTabs();
        int savedPage = savedInstanceState != null ? savedInstanceState.getInt("page", PAGE_MAIN) : PAGE_MAIN;
        if (savedPage == PAGE_SETTINGS) {
            tab = 3;
            highlightTab();
            showSettings();
        } else if (savedPage == PAGE_ABOUT) {
            tab = 3;
            highlightTab();
            showAbout();
        } else {
            switchTab(1);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("page", page);
        outState.putString("curKey", curKey);
        outState.putInt("curGame", curGame);
    }

    private void buildTabs() {
        String[] names = {getString(R.string.tab_mini), getString(R.string.tab_chess),
                getString(R.string.tab_cards), getString(R.string.tab_me)};
        tabbar.setLabels(names);
        tabbar.setOnTabListener(this::switchTab);
        highlightTab();
    }

    private void highlightTab() {
        tabbar.setSelected(tab);
    }

    private void switchTab(int i) {
        int prev = tab;
        // 已在该标签的根页面时，重复点击不再重建页面、不再重放动画
        if (i == tab && page == PAGE_MAIN && currentPage != null) return;
        tab = i;
        highlightTab();
        Net.stopNearby();
        if (i == 0) showMini();
        else if (i == 1) showMain();
        else if (i == 2) showCards();
        else showProfile();
        if (i != prev) animateIn(currentPage, i > prev);
    }

    /** 标签页水平平移入场动画。 */
    private void animateIn(View v, boolean slideRight) {
        if (v == null || !Settings.anim(this)) return;
        int w = getResources().getDisplayMetrics().widthPixels;
        v.setTranslationX(slideRight ? w : -w);
        v.animate().translationX(0f).setDuration(220)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从对局页返回时刷新模式页，使「继续上次对局」立即出现
        if (page == PAGE_GAME) showGame(curGame);
        else if (page == PAGE_LAN) refreshNearby();
    }

    @Override
    public void onBackPressed() {
        Net.stopNearby();
        switch (page) {
            case PAGE_GAME:
                showMain();
                break;
            case PAGE_SETTINGS:
            case PAGE_ABOUT:
                showProfile();
                break;
            case PAGE_LAN:
                showGame(curGame);
                break;
            case PAGE_JOIN:
                showLan(curGame);
                break;
            case PAGE_LANHUB:
                showMain();
                break;
            default:
                super.onBackPressed();
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void setPage() {
        root.removeAllViews();
    }

    private ScrollView attachColumn(LinearLayout m) {
        ScrollView sc = scrollPage();
        sc.setPadding(0, 0, 0, dp(88));
        sc.addView(m, new ScrollView.LayoutParams(-1, -2));
        root.addView(sc, new LinearLayout.LayoutParams(-1, -1));
        currentPage = sc;
        return sc;
    }

    private String gameName(int g) {
        if (g == 2) return SquareFactory.title(this, curKey);
        return getString(g == 0 ? R.string.menu_gomoku : R.string.menu_xiangqi);
    }

    private int netGame(int g) {
        return g == 2 ? Net.GAME_SQUARE : g;
    }

    private String diffName(int d) {
        return getString(d == 0 ? R.string.diff_easy : d == 2 ? R.string.diff_hard
                : d == 3 ? R.string.diff_hell : R.string.diff_normal);
    }

    /** 围棋/五子棋/中国象棋/国际象棋多了第 4 档「地狱」（外部超强引擎）；其它棋种保持 3 档。 */
    private String[] diffNames(boolean hell) {
        if (hell) {
            return new String[]{getString(R.string.diff_easy), getString(R.string.diff_normal),
                    getString(R.string.diff_hard), getString(R.string.diff_hell)};
        }
        return new String[]{getString(R.string.diff_easy), getString(R.string.diff_normal), getString(R.string.diff_hard)};
    }

    // ---------- 执子/规则/棋盘：0 五子棋 1 象棋 2 新棋类 ----------

    private String[] sideNames(int g) {
        if (g == 2) {
            if ("go".equals(curKey))
                return new String[]{getString(R.string.side_black), getString(R.string.side_white)};
            if ("chess".equals(curKey))
                return new String[]{getString(R.string.side_white_first), getString(R.string.side_blackx)};
            return new String[]{getString(R.string.side_red), getString(R.string.side_blue)};
        }
        return g == 0
                ? new String[]{getString(R.string.side_black), getString(R.string.side_white)}
                : new String[]{getString(R.string.side_red), getString(R.string.side_blackx)};
    }

    private int[] sideValues(int g) {
        if (g == 2) return new int[]{1, 2};
        return g == 0 ? new int[]{GomokuGame.BLACK, GomokuGame.WHITE}
                : new int[]{XiangqiGame.RED, XiangqiGame.BLACK};
    }

    private String[] ruleNames() {
        return new String[]{getString(R.string.rule_free), getString(R.string.rule_renju)};
    }

    private String[] sizeNames() {
        return new String[]{getString(R.string.size_9), getString(R.string.size_13), getString(R.string.size_19)};
    }

    private String[] squareRuleNames(String key) {
        if ("go".equals(key))
            return new String[]{getString(R.string.rule_china), getString(R.string.rule_japan)};
        if ("chess".equals(key))
            return new String[]{getString(R.string.rule_standard), getString(R.string.rule_no_castle)};
        if ("jungle".equals(key))
            return new String[]{getString(R.string.rule_rat_eats), getString(R.string.rule_rat_safe)};
        if ("checkers".equals(key))
            return new String[]{getString(R.string.rule_chain), getString(R.string.rule_single), getString(R.string.rule_fly)};
        return new String[]{getString(R.string.rule_open), getString(R.string.rule_hidden)};
    }

    private String squareDesc(String key) {
        if ("go".equals(key)) return getString(R.string.square_go_desc);
        if ("chess".equals(key)) return getString(R.string.square_chess_desc);
        if ("jungle".equals(key)) return getString(R.string.square_jungle_desc);
        if ("checkers".equals(key)) return getString(R.string.square_checkers_desc);
        return getString(R.string.square_junqi_desc);
    }

    // ==================== 棋类首页 ====================

    private void showMain() {
        page = PAGE_MAIN;
        tab = 1;
        highlightTab();
        Net.stopNearby();
        setPage();
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.tab_chess)));

        m.addView(menuItem("五", getString(R.string.menu_gomoku), getString(R.string.gomoku_desc),
                v -> showGame(0)), cardLp());
        m.addView(menuItem("象", getString(R.string.menu_xiangqi), getString(R.string.xiangqi_desc),
                v -> showGame(1)), cardLp());

        for (String[] s : SQUARE_GAMES) {
            final String k = s[0];
            m.addView(menuItem(s[1], SquareFactory.title(this, k), squareDesc(k), v -> {
                curKey = k;
                showGame(2);
            }), cardLp());
        }

        m.addView(note(getString(R.string.main_footer)));
        attachColumn(m);
    }

    // ==================== 小游戏 ====================

    private void showMini() {
        page = PAGE_MAIN;
        tab = 0;
        highlightTab();
        setPage();
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.tab_mini)));
        m.addView(menuItem("2", "2048", getString(R.string.mini_2048_desc),
                v -> startActivity(new Intent(this, com.lean.board.mini.Game2048Activity.class))), cardLp());
        m.addView(menuItem("雷", getString(R.string.ms_title), getString(R.string.mini_ms_desc),
                v -> startActivity(new Intent(this, com.lean.board.mini.MinesweeperActivity.class))), cardLp());
        m.addView(menuItem("独", getString(R.string.g_sudoku), getString(R.string.g_sudoku_desc),
                v -> startActivity(new Intent(this, com.lean.board.mini.SudokuActivity.class))), cardLp());
        m.addView(menuItem("滑", getString(R.string.g_puzzle), getString(R.string.g_puzzle_desc),
                v -> startActivity(new Intent(this, com.lean.board.mini.Slide15Activity.class))), cardLp());
        m.addView(menuItem("块", getString(R.string.g_tetris), getString(R.string.g_tetris_desc),
                v -> startActivity(new Intent(this, com.lean.board.mini.TetrisActivity.class))), cardLp());
        m.addView(menuItem("蛇", getString(R.string.g_snake), getString(R.string.g_snake_desc),
                v -> startActivity(new Intent(this, com.lean.board.mini.SnakeActivity.class))), cardLp());
        m.addView(menuItem("瓜", getString(R.string.g_merge), getString(R.string.g_merge_desc),
                v -> startActivity(new Intent(this, com.lean.board.mini.MergeActivity.class))), cardLp());
        attachColumn(m);
    }

    // ==================== 牌类 ====================

    private void showCards() {
        page = PAGE_MAIN;
        tab = 2;
        highlightTab();
        setPage();
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.tab_cards)));
        m.addView(menuItem("斗", getString(R.string.menu_doudizhu), getString(R.string.cards_desc),
                v -> startActivity(new Intent(this, com.lean.board.ddz.DdzLobbyActivity.class))), cardLp());
        m.addView(menuItem("＋", getString(R.string.cards_more), null, null), cardLp());
        attachColumn(m);
    }

    // ==================== 我的 ====================

    private void showProfile() {
        page = PAGE_MAIN;
        tab = 3;
        highlightTab();
        setPage();
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.tab_me)));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackground(Ui.glass(this, 22));
        head.setElevation(dp(3));
        int pad = dp(16);
        head.setPadding(pad, pad, pad, pad);
        ImageView av = new ImageView(this);
        av.setImageBitmap(Profile.avatar(this));
        av.setBackground(Ui.chip(this, false));
        head.addView(av, new LinearLayout.LayoutParams(dp(64), dp(64)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), 0, 0, 0);
        TextView nick = new TextView(this);
        nick.setText(Profile.nick(this));
        nick.setTextSize(19);
        nick.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        nick.setTextColor(Ui.text(this));
        col.addView(nick);
        TextView hint = new TextView(this);
        hint.setText(getString(R.string.profile_hint));
        hint.setTextSize(12);
        hint.setTextColor(Ui.sub(this));
        hint.setPadding(0, dp(3), 0, 0);
        col.addView(hint);
        head.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView edit = new TextView(this);
        edit.setText(getString(R.string.profile_edit));
        edit.setTextSize(13);
        edit.setTextColor(Ui.accent(this));
        edit.setBackground(Ui.chip(this, true));
        edit.setPadding(dp(12), dp(6), dp(12), dp(6));
        head.addView(edit);
        head.setOnClickListener(v -> editProfile());
        m.addView(head, rowLp());

        m.addView(menuItem("设", getString(R.string.menu_settings), getString(R.string.settings_desc),
                v -> showSettings()), cardLp());
        m.addView(menuItem("历", getString(R.string.profile_history), getString(R.string.history_games_title),
                v -> startActivity(new Intent(this, HistoryActivity.class))), cardLp());
        m.addView(menuItem("关", getString(R.string.menu_about),
                getString(R.string.about_version_fmt, BuildConfig.VERSION_NAME), v -> showAbout()), cardLp());
        attachColumn(m);
    }

    /** 昵称/头像：随机只在弹窗内预览，保存后才生效。 */
    private void editProfile() {
        final String[] name = {Profile.nick(this)};
        final int[] seed = {Profile.seed(this)};
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        final ImageView av = new ImageView(this);
        av.setImageBitmap(Profile.identicon((name[0] + "#" + seed[0]).hashCode()));
        av.setBackground(Ui.chip(this, false));
        preview.addView(av, new LinearLayout.LayoutParams(dp(64), dp(64)));
        LinearLayout fieldCol = new LinearLayout(this);
        fieldCol.setOrientation(LinearLayout.VERTICAL);
        fieldCol.setPadding(dp(14), 0, 0, 0);
        TextView label = new TextView(this);
        label.setText(getString(R.string.profile_name));
        label.setTextSize(12);
        label.setTextColor(Ui.sub(this));
        fieldCol.addView(label);
        final EditText nickIn = new EditText(this);
        nickIn.setText(name[0]);
        nickIn.setTextSize(17);
        nickIn.setTextColor(Ui.text(this));
        nickIn.setSingleLine(true);
        fieldCol.addView(nickIn);
        preview.addView(fieldCol, new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(preview);

        Button reroll = btn(getString(R.string.profile_reroll));
        reroll.setOnClickListener(v -> {
            name[0] = Profile.randomName(this);
            seed[0] = new Random().nextInt();
            nickIn.setText(name[0]);
            nickIn.setSelection(nickIn.getText().length());
            av.setImageBitmap(Profile.identicon((name[0] + "#" + seed[0]).hashCode()));
        });
        col.addView(reroll, btnLp());
        TextView tip = new TextView(this);
        tip.setText(getString(R.string.profile_reroll_tip));
        tip.setTextSize(12);
        tip.setTextColor(Ui.sub(this));
        col.addView(tip);

        new GlassDialog(this)
                .setDialogTitle(getString(R.string.profile_edit))
                .setBody(col)
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.save), true, () -> {
                    Profile.save(this, nickIn.getText().toString().trim(), seed[0]);
                    showProfile();
                })
                .show();
    }

    // ==================== 某棋的模式页 ====================

    private void showGame(int type) {
        page = PAGE_GAME;
        curGame = type;
        Net.stopNearby();
        setPage();
        LinearLayout m = menuColumn();
        m.addView(title(gameName(type)));
        m.addView(subtitle(type == 2 ? squareDesc(curKey)
                : getString(type == 0 ? R.string.gomoku_desc : R.string.xiangqi_desc)));

        if (type != 2) {
            boolean has = type == 0 ? SaveStore.hasGomoku(this) : SaveStore.hasXiangqi(this);
            if (has) {
                m.addView(menuItem(getString(R.string.mode_continue_badge), getString(R.string.continue_game),
                        getString(R.string.continue_desc), v -> {
                            Intent it = new Intent(this, PlayActivity.class);
                            it.putExtra("game", type);
                            it.putExtra("resume", true);
                            startActivity(it);
                        }), cardLp());
            }
        } else if (com.lean.board.board.SquareSave.has(this, curKey)) {
            m.addView(menuItem(getString(R.string.mode_continue_badge), getString(R.string.continue_game),
                    getString(R.string.continue_desc), v -> {
                        Intent it = new Intent(this, com.lean.board.board.SquareActivity.class);
                        it.putExtra("key", curKey);
                        it.putExtra("resume", true);
                        startActivity(it);
                    }), cardLp());
        }

        m.addView(menuItem(getString(R.string.mode_ai_badge), getString(R.string.mode_ai),
                getString(R.string.mode_ai_desc), v -> aiDialog(type)), cardLp());
        m.addView(menuItem(getString(R.string.mode_pvp_badge), getString(R.string.mode_pvp),
                getString(R.string.mode_pvp_desc), v -> {
                    if (type == 2) pvpDialogSquare();
                    else if (type == 0) pvpDialog();
                    else startPlay(1, PlayActivity.MODE_PVP, 1, XiangqiGame.RED, false);
                }), cardLp());
        m.addView(menuItem(getString(R.string.mode_lan_badge), getString(R.string.mode_lan),
                getString(R.string.mode_lan_desc), v -> showLan(type)), cardLp());

        Button back = btn(getString(R.string.back));
        back.setOnClickListener(v -> showMain());
        m.addView(back, btnLp());
        attachColumn(m);
    }

    private void startPlay(int type, int mode, int diff, int side, boolean renju) {
        Intent it = new Intent(this, PlayActivity.class);
        it.putExtra("game", type);
        it.putExtra("mode", mode);
        it.putExtra("diff", diff);
        it.putExtra("side", side);
        it.putExtra("renju", renju);
        startActivity(it);
    }

    private void startSquare(int mode, int diff, int side, int size, int rule) {
        Intent it = new Intent(this, com.lean.board.board.SquareActivity.class);
        it.putExtra("key", curKey);
        it.putExtra("mode", mode);
        it.putExtra("diff", diff);
        it.putExtra("side", side);
        it.putExtra("size", size);
        it.putExtra("rule", rule);
        startActivity(it);
    }

    // ==================== 人机设置弹窗（难度 / 执子 / 棋盘 / 规则） ====================

    private boolean isPercentGame(int type) {
        return type == 0 || type == 1
                || (type == 2 && ("go".equals(curKey) || "chess".equals(curKey)));
    }

    private int maxPercentFor(int type, int sizeIdx) {
        if (type == 2 && "go".equals(curKey)) return Levels.goMaxPercent(sizeIdx);
        return 100;
    }

    private String percentText(int p) {
        return Levels.label(this, p);
    }

    private String percentHint(int type, int sizeIdx) {
        if (type == 0) return getString(R.string.strength_hint_gomoku);
        if (type == 1) return getString(R.string.strength_hint_xiangqi);
        if ("chess".equals(curKey)) return getString(R.string.strength_hint_chess);
        return getString(Levels.goHintId(sizeIdx));
    }

    private void aiDialog(final int type) {
        final int[] diff = {type == 2 ? Settings.lastDiff(this, curKey) : Settings.lastDiff(this, type)};
        int lastSide = type == 2 ? Settings.lastSide(this, curKey) : Settings.lastSide(this, type);
        final int[] sideIdx = {0};
        int[] vals = sideValues(type);
        for (int i = 0; i < vals.length; i++) if (vals[i] == lastSide) sideIdx[0] = i;
        final boolean[] renju = {type == 0 && Settings.lastRenju(this)};
        final int[] size = {type == 2 ? Settings.lastSize(this, curKey) : 0};
        final int[] rule = {type == 2 ? Settings.lastRule(this, curKey) : 0};
        final boolean pctGame = isPercentGame(type);
        final boolean hasHell = false; // 国际象棋改为 1–100% 滑条后不再使用固定“地狱”档
        if (!pctGame) {
            if (!hasHell && diff[0] > 2) diff[0] = 2;
        } else {
            diff[0] = Math.min(Levels.clampPercent(diff[0]), maxPercentFor(type, size[0]));
        }

        GlassDialog d = new GlassDialog(this).setDialogTitle(getString(R.string.mode_ai));
        final Ui.SliderRow[] sliderRef = {null};
        if (pctGame) {
            final int maxP = maxPercentFor(type, size[0]);
            final Ui.SliderRow sr = Ui.slider(this, getString(R.string.ai_strength), maxP, diff[0],
                    percentText(diff[0]), percentHint(type, size[0]));
            sr.bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    diff[0] = Math.max(1, Math.min(maxPercentFor(type, size[0]), progress + 1));
                    sr.value.setText(percentText(diff[0]));
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
            sliderRef[0] = sr;
            d.addRow(sr.view);
        } else {
            final LinearLayout rDiff = Ui.row(this, getString(R.string.difficulty), diffName(diff[0]), null);
            rDiff.setOnClickListener(v -> Ui.popup(this, v, diffNames(hasHell), diff[0], i -> {
                diff[0] = i;
                Ui.setRowValue(rDiff, diffName(i));
            }));
            d.addRow(rDiff);
        }

        final LinearLayout rSide = Ui.row(this, getString(R.string.side), sideNames(type)[sideIdx[0]], null);
        rSide.setOnClickListener(v -> Ui.popup(this, v, sideNames(type), sideIdx[0], i -> {
            sideIdx[0] = i;
            Ui.setRowValue(rSide, sideNames(type)[i]);
        }));
        d.addRow(rSide);

        if (type == 0) {
            final LinearLayout rRule = Ui.row(this, getString(R.string.rule), ruleNames()[renju[0] ? 1 : 0], null);
            rRule.setOnClickListener(v -> Ui.popup(this, v, ruleNames(), renju[0] ? 1 : 0, i -> {
                renju[0] = i == 1;
                Ui.setRowValue(rRule, ruleNames()[i]);
            }));
            d.addRow(rRule);
            d.addHint(getString(R.string.rule_renju_desc));
        } else if (type == 2) {
            if ("go".equals(curKey)) {
                final LinearLayout rSize = Ui.row(this, getString(R.string.board_size), sizeNames()[size[0]], null);
                rSize.setOnClickListener(v -> Ui.popup(this, v, sizeNames(), size[0], i -> {
                    size[0] = i;
                    Ui.setRowValue(rSize, sizeNames()[i]);
                    int newMax = maxPercentFor(type, size[0]);
                    if (diff[0] > newMax) diff[0] = newMax;
                    if (diff[0] < 1) diff[0] = 1;
                    Ui.SliderRow sr = sliderRef[0];
                    if (sr != null) {
                        sr.hint.setText(percentHint(type, size[0]));
                        sr.bar.setMax(newMax - 1);
                        sr.bar.setProgress(diff[0] - 1);
                        sr.value.setText(percentText(diff[0]));
                    }
                }));
                d.addRow(rSize);
            }
            String[] rules = squareRuleNames(curKey);
            final LinearLayout rRule = Ui.row(this, getString(R.string.rule), rules[rule[0]], null);
            rRule.setOnClickListener(v -> Ui.popup(this, v, rules, rule[0], i -> {
                rule[0] = i;
                Ui.setRowValue(rRule, rules[i]);
            }));
            d.addRow(rRule);
            d.addHint(squareRuleHint(curKey));
        }

        final int[] diffF = diff;
        final int[] sizeF = size;
        final int[] ruleF = rule;
        d.addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.start), true, () -> {
                    int side = sideValues(type)[sideIdx[0]];
                    int finalDiff = diffF[0];
                    if (pctGame) {
                        finalDiff = Math.max(1, Math.min(finalDiff, maxPercentFor(type, sizeF[0])));
                    }
                    if (type == 2) {
                        Settings.rememberChoice(this, curKey, finalDiff, side, sizeF[0], ruleF[0]);
                        startSquare(0, finalDiff, side, sizeF[0], ruleF[0]);
                    } else {
                        Settings.rememberChoice(this, type, finalDiff, side, renju[0]);
                        startPlay(type, PlayActivity.MODE_AI, finalDiff, side, renju[0]);
                    }
                });
        d.show();
    }

    private String squareRuleHint(String key) {
        if ("go".equals(key)) return getString(R.string.rule_go_hint);
        if ("chess".equals(key)) return getString(R.string.rule_chess_hint);
        if ("jungle".equals(key)) return getString(R.string.rule_jungle_hint);
        if ("checkers".equals(key)) return getString(R.string.rule_checkers_hint);
        return getString(R.string.rule_junqi_hint);
    }

    /** 五子棋双人同屏：可选自由 / 禁手规则。 */
    private void pvpDialog() {
        final boolean[] renju = {Settings.lastRenju(this)};
        GlassDialog d = new GlassDialog(this).setDialogTitle(getString(R.string.mode_pvp));
        final LinearLayout rRule = Ui.row(this, getString(R.string.rule), ruleNames()[renju[0] ? 1 : 0], null);
        rRule.setOnClickListener(v -> Ui.popup(this, v, ruleNames(), renju[0] ? 1 : 0, i -> {
            renju[0] = i == 1;
            Ui.setRowValue(rRule, ruleNames()[i]);
        }));
        d.addRow(rRule);
        d.addHint(getString(R.string.rule_renju_desc));
        d.addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.start), true, () -> {
                    Settings.rememberChoice(this, 0, Settings.lastDiff(this, 0),
                            Settings.lastSide(this, 0), renju[0]);
                    startPlay(0, PlayActivity.MODE_PVP, 1, GomokuGame.BLACK, renju[0]);
                });
        d.show();
    }

    /** 新棋类双人同屏：可选棋盘与规则。 */
    private void pvpDialogSquare() {
        final int[] size = {Settings.lastSize(this, curKey)};
        final int[] rule = {Settings.lastRule(this, curKey)};
        GlassDialog d = new GlassDialog(this).setDialogTitle(getString(R.string.mode_pvp));
        if ("go".equals(curKey)) {
            final LinearLayout rSize = Ui.row(this, getString(R.string.board_size), sizeNames()[size[0]], null);
            rSize.setOnClickListener(v -> Ui.popup(this, v, sizeNames(), size[0], i -> {
                size[0] = i;
                Ui.setRowValue(rSize, sizeNames()[i]);
            }));
            d.addRow(rSize);
        }
        if ("junqi".equals(curKey)) {
            rule[0] = 0;
            d.addHint(getString(R.string.rule_junqi_pvp_hint));
        } else {
            String[] rules = squareRuleNames(curKey);
            final LinearLayout rRule = Ui.row(this, getString(R.string.rule), rules[rule[0]], null);
            rRule.setOnClickListener(v -> Ui.popup(this, v, rules, rule[0], i -> {
                rule[0] = i;
                Ui.setRowValue(rRule, rules[i]);
            }));
            d.addRow(rRule);
            d.addHint(squareRuleHint(curKey));
        }
        d.addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.start), true, () -> {
                    Settings.rememberChoice(this, curKey, Settings.lastDiff(this, curKey),
                            Settings.lastSide(this, curKey), size[0], rule[0]);
                    startSquare(1, 1, 1, size[0], rule[0]);
                });
        d.show();
    }

// ==================== 联机（附近玩家 · 邀请对局） ====================

    private LinearLayout nearList;
    private TextView nearStatus;
    private String nearSig = "";
    private GlassDialog inviteDialog;      // 等待对方接受 / 收到邀请 弹窗
    private Net.Invite pendingInvite;      // 对方发来、等待我决定的邀请
    private boolean inviteWaiting;         // 我已发出邀请，等待对方接受

    private void showLanHub() {
        page = PAGE_LANHUB;
        Net.stopNearby();
        setPage();
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.menu_lan_hub)));
        m.addView(subtitle(getString(R.string.lan_hub_desc)));
        for (int gi = 0; gi < GAMES.length; gi++) {
            final int type = gi;
            boolean enabled = GAMES[gi][1] == 1;
            m.addView(menuItem("联", getString(GAMES[gi][0]),
                    enabled ? getString(R.string.mode_lan_desc) : getString(R.string.coming_soon),
                    enabled ? v -> showLan(type) : null), cardLp());
        }
        Button back = btn(getString(R.string.back));
        back.setOnClickListener(v -> showMain());
        m.addView(back, btnLp());
        m.addView(note(getString(R.string.lan_privacy)));
        attachColumn(m);
    }

    /** 联机页：不再建房/加房，直接列出同一 Wi-Fi 下的在线玩家（在线 / 游戏中），点“邀请”选规则。 */
    private void showLan(final int type) {
        page = PAGE_LAN;
        curGame = type;
        Net.stopNearby();
        setPage();
        nearSig = "";
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.lan_title_fmt, gameName(type))));
        m.addView(subtitle(getString(R.string.lan_desc)));
        if (type == 2) m.addView(subtitle(getString(R.string.lan_square_note)));

        nearStatus = subtitle(getString(R.string.lan_nearby_scanning));
        m.addView(nearStatus);
        nearList = new LinearLayout(this);
        nearList.setOrientation(LinearLayout.VERTICAL);
        m.addView(nearList, new LinearLayout.LayoutParams(-1, -2));

        Button manualBtn = btn(getString(R.string.lan_manual_btn));
        manualBtn.setTextSize(14);
        manualBtn.setOnClickListener(v -> manualConnectDialog());
        m.addView(manualBtn, btnLp());

        Button back = btn(getString(R.string.back));
        back.setOnClickListener(v -> showGame(type));
        m.addView(back, btnLp());
        m.addView(note(getString(R.string.lan_nearby_hint)));
        attachColumn(m);

        Net.startNearby(this, new Net.Listener() {
            @Override
            public void onPeersChanged() {
                refreshNearby();
            }

            @Override
            public void onInvite(Net.Invite inv) {
                onInviteReceived(inv);
            }
        });
        refreshNearby();
    }

    private void refreshNearby() {
        if (page != PAGE_LAN || nearList == null) return;
        java.util.List<Net.Peer> ps = Net.peers();
        StringBuilder sig = new StringBuilder();
        for (Net.Peer p : ps) sig.append(p.addr).append('|').append(p.name).append('|').append(p.busy).append(';');
        sig.append('#').append(Net.busy).append('#').append(inviteWaiting).append('#').append(pendingInvite != null);
        if (sig.toString().equals(nearSig)) return;
        nearSig = sig.toString();
        nearList.removeAllViews();
        if (ps.isEmpty()) {
            nearStatus.setText(getString(R.string.lan_nearby_none));
            return;
        }
        nearStatus.setText(getString(R.string.lan_nearby_found, ps.size()));
        for (final Net.Peer p : ps) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.glass(this, 18));
            int pad = dp(14);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView nm = new TextView(this);
            nm.setText(p.name);
            nm.setTextSize(16);
            nm.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            nm.setTextColor(Ui.text(this));
            TextView st = new TextView(this);
            st.setText(getString(p.busy ? R.string.lan_peer_busy : R.string.lan_peer_idle) + " · " + p.addr);
            st.setTextSize(12);
            st.setTextColor(Ui.sub(this));
            col.addView(nm);
            col.addView(st);
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
            Button b = btn(getString(R.string.lan_invite));
            b.setTextSize(14);
            boolean can = !p.busy && !Net.busy && !inviteWaiting && pendingInvite == null;
            b.setEnabled(can);
            b.setAlpha(can ? 1f : 0.45f);
            b.setOnClickListener(v -> {
                if (p.busy) {
                    toast(getString(R.string.lan_invite_busy_toast));
                    return;
                }
                invitePeer(p);
            });
            row.addView(b, new LinearLayout.LayoutParams(dp(88), -2));
            nearList.addView(row, rowLp());
        }
    }

    /**
     * 手动地址直连：输入 主机:端口 后走和「附近玩家邀请」完全相同的规则选择与邀请流程。
     * 广播发现不通时，用手动地址直连（填对端 主机:端口）。
     */
    private void manualConnectDialog() {
        if (Net.busy || inviteWaiting || pendingInvite != null) return;
        final EditText in = editText(Settings.manualAddr(this),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        in.setHint(R.string.lan_manual_hint);
        in.setSingleLine(true);
        new GlassDialog(this)
                .setDialogTitle(getString(R.string.lan_manual_title))
                .setBody(in)
                .addHint(getString(R.string.lan_manual_hint))
                .addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.lan_invite), true, () -> {
                    String a = in.getText().toString().trim();
                    if (a.isEmpty()) {
                        toast(getString(R.string.lan_manual_empty));
                        return;
                    }
                    Settings.setManualAddr(this, a);
                    invitePeer(Net.manualPeer(a));
                })
                .show();
    }

    /** 邀请前的规则选择弹窗（记忆上次规则：Settings.lastRule / lastRenju）。 */
    private void invitePeer(final Net.Peer p) {
        if (p.busy) {
            toast(getString(R.string.lan_invite_busy_toast));
            return;
        }
        if (Net.busy || inviteWaiting || pendingInvite != null) return;
        final int type = curGame;
        final int[] size = {type == 2 ? Settings.lastSize(this, curKey) : 0};
        final int[] rule = {type == 2 ? Settings.lastRule(this, curKey) : 0};
        if (type == 2 && "junqi".equals(curKey)) rule[0] = 0;
        final boolean[] renju = {type == 0 && Settings.lastRenju(this)};
        GlassDialog d = new GlassDialog(this).setDialogTitle(getString(R.string.lan_invite_title, p.name));
        if (type == 0) {
            final LinearLayout rRule = Ui.row(this, getString(R.string.rule), ruleNames()[renju[0] ? 1 : 0], null);
            rRule.setOnClickListener(v -> Ui.popup(this, v, ruleNames(), renju[0] ? 1 : 0, i -> {
                renju[0] = i == 1;
                Ui.setRowValue(rRule, ruleNames()[i]);
            }));
            d.addRow(rRule);
            d.addHint(getString(R.string.rule_renju_desc));
        } else if (type == 2) {
            if ("go".equals(curKey)) {
                final LinearLayout rSize = Ui.row(this, getString(R.string.board_size), sizeNames()[size[0]], null);
                rSize.setOnClickListener(v -> Ui.popup(this, v, sizeNames(), size[0], i -> {
                    size[0] = i;
                    Ui.setRowValue(rSize, sizeNames()[i]);
                }));
                d.addRow(rSize);
            }
            if (!"junqi".equals(curKey)) {
                String[] rules = squareRuleNames(curKey);
                final LinearLayout rRule = Ui.row(this, getString(R.string.rule), rules[rule[0]], null);
                rRule.setOnClickListener(v -> Ui.popup(this, v, rules, rule[0], i -> {
                    rule[0] = i;
                    Ui.setRowValue(rRule, rules[i]);
                }));
                d.addRow(rRule);
            }
            d.addHint(squareRuleHint(curKey));
        }
        d.addHint(getString(R.string.lan_invite_first_hint));
        final int[] sizeF = size, ruleF = rule;
        d.addButton(getString(R.string.cancel), false, null)
                .addButton(getString(R.string.lan_invite), true, () -> {
                    if (type == 2) {
                        Settings.rememberChoice(this, curKey, Settings.lastDiff(this, curKey),
                                Settings.lastSide(this, curKey), sizeF[0], ruleF[0]);
                    } else if (type == 0) {
                        Settings.rememberChoice(this, 0, Settings.lastDiff(this, 0),
                                Settings.lastSide(this, 0), renju[0]);
                    }
                    doInvite(p, type, sizeF[0], ruleF[0], renju[0]);
                });
        d.show();
    }

    private void doInvite(final Net.Peer p, final int type, final int size, final int rule,
                          final boolean renju) {
        inviteWaiting = true;
        nearSig = "";
        refreshNearby();
        final String key = type == 2 ? curKey : "";
        inviteDialog = new GlassDialog(this)
                .setDialogTitle(getString(R.string.lan_invite_title, p.name))
                .setMessage(getString(R.string.lan_invite_wait, p.name))
                .addButton(getString(R.string.cancel), false, () -> Net.cancelInvite());
        inviteDialog.setCancelable(false);
        inviteDialog.show();
        Net.invite(p.addr, netGame(type), key, rule, size, renju, new Net.InviteCb() {
            @Override
            public void onAccepted(Net.Session s) {
                android.util.Log.d("LN", "UI onAccepted mySide=" + s.mySide + " game=" + s.game);
                closeInviteDialog();
                startLanGame(s);
            }

            @Override
            public void onBusy() {
                closeInviteDialog();
                toast(getString(R.string.lan_invite_busy_toast));
            }

            @Override
            public void onRejected() {
                closeInviteDialog();
                toast(getString(R.string.lan_invite_rejected));
            }

            @Override
            public void onError(String msg) {
                closeInviteDialog();
                toast(getString(R.string.lan_failed) + ": " + msg);
            }
        });
    }

    private void closeInviteDialog() {
        inviteWaiting = false;
        pendingInvite = null;
        if (inviteDialog != null) {
            try {
                inviteDialog.dismiss();
            } catch (Throwable ignored) {
            }
            inviteDialog = null;
        }
        nearSig = "";
        refreshNearby();
    }

    /** 收到邀请：显示 谁 · 哪个棋种 · 什么规则，接受/拒绝。 */
    private void onInviteReceived(final Net.Invite inv) {
        android.util.Log.d("LN", "UI onInviteReceived from=" + inv.from + " game=" + inv.game);
        if (inviteDialog != null || pendingInvite != null) {
            inv.reject();
            return;
        }
        pendingInvite = inv;
        nearSig = "";
        refreshNearby();
        String gname;
        String rname;
        if (inv.game == Net.GAME_GOMOKU) {
            gname = getString(R.string.menu_gomoku);
            rname = getString(inv.renju ? R.string.rule_renju : R.string.rule_free);
        } else if (inv.game == Net.GAME_XIANGQI) {
            gname = getString(R.string.menu_xiangqi);
            rname = getString(R.string.rule_standard);
        } else {
            gname = SquareFactory.title(this, inv.key);
            if ("go".equals(inv.key)) {
                gname = gname + " · " + sizeNames()[Math.max(0, Math.min(2, inv.size))];
                rname = squareRuleNames(inv.key)[Math.max(0, Math.min(1, inv.rule))];
            } else if ("junqi".equals(inv.key)) {
                rname = squareRuleNames(inv.key)[0];
            } else {
                String[] rn = squareRuleNames(inv.key);
                rname = rn[Math.max(0, Math.min(rn.length - 1, inv.rule))];
            }
        }
        inviteDialog = new GlassDialog(this)
                .setDialogTitle(getString(R.string.lan_invite_recv_title))
                .setMessage(getString(R.string.lan_invite_recv_fmt, inv.from, gname, rname))
                .addButton(getString(R.string.lan_reject), false, () -> {
                    pendingInvite = null;
                    inv.reject();
                    closeInviteDialog0();
                })
                .addButton(getString(R.string.lan_accept), true, () -> {
                    pendingInvite = null;
                    boolean ok = inv.accept();
                    android.util.Log.d("LN", "UI accept ok=" + ok + " session=" + (Net.session != null));
                    closeInviteDialog0();
                    if (ok && Net.session != null) startLanGame(Net.session);
                    else toast(getString(R.string.lan_failed));
                });
        inviteDialog.setCancelable(false);
        inviteDialog.show();
    }

    /** 只关弹窗并刷新，不动 busy（accept 已置 busy）。 */
    private void closeInviteDialog0() {
        if (inviteDialog != null) {
            try {
                inviteDialog.dismiss();
            } catch (Throwable ignored) {
            }
            inviteDialog = null;
        }
        nearSig = "";
        refreshNearby();
    }

    /** 会话已建立（我是先手 1 / 后手 2）：按会话里的棋种与规则打开对局页。 */
    private void startLanGame(Net.Session s) {
        android.util.Log.d("LN", "UI startLanGame game=" + s.game + " key=" + s.key + " mySide=" + s.mySide);
        if (s.game == Net.GAME_SQUARE) {
            Intent it = new Intent(this, com.lean.board.board.SquareActivity.class);
            it.putExtra("key", s.key);
            it.putExtra("mode", 2);
            it.putExtra("diff", 1);
            it.putExtra("side", s.mySide);
            it.putExtra("size", s.size);
            it.putExtra("rule", s.rule);
            startActivity(it);
        } else {
            int side;
            if (s.game == Net.GAME_GOMOKU) side = s.mySide == 1 ? GomokuGame.BLACK : GomokuGame.WHITE;
            else side = s.mySide == 1 ? XiangqiGame.RED : XiangqiGame.BLACK;
            startPlay(s.game, PlayActivity.MODE_LAN, 1, side, s.renju);
        }
    }

    private EditText editText(String value, int inputType) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setInputType(inputType);
        e.setTextSize(16);
        e.setTextColor(Ui.text(this));
        e.setBackground(Ui.glass(this, 14));
        e.setPadding(dp(14), dp(8), dp(14), dp(8));
        return e;
    }

    // ==================== 设置 ====================

    private interface BoolSet {
        void set(boolean v);
    }

    private LinearLayout switchRow(String label, boolean checked, final BoolSet setter) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.glass(this, 18));
        int pad = dp(16);
        row.setPadding(pad, dp(12), pad, dp(12));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(15);
        t.setTextColor(Ui.text(this));
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((b, v) -> setter.set(v));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    private void showSettings() {
        page = PAGE_SETTINGS;
        setPage();
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.menu_settings)));

        final String[] themeOpts = {getString(R.string.theme_system), getString(R.string.theme_dark), getString(R.string.theme_light)};
        final LinearLayout rTheme = Ui.row(this, getString(R.string.settings_theme), themeOpts[Settings.theme(this)], null);
        rTheme.setOnClickListener(v -> Ui.popup(this, v, themeOpts, Settings.theme(this), i -> {
            Settings.setTheme(this, i);
            recreate();
        }));
        m.addView(rTheme, rowLp());

        final String[] langOpts = {getString(R.string.lang_system), getString(R.string.lang_zh), getString(R.string.lang_en)};
        final LinearLayout rLang = Ui.row(this, getString(R.string.settings_lang), langOpts[Settings.lang(this)], null);
        rLang.setOnClickListener(v -> Ui.popup(this, v, langOpts, Settings.lang(this), i -> {
            Settings.setLang(this, i);
            recreate();
        }));
        m.addView(rLang, rowLp());

        final String[] materialOpts = {getString(R.string.material_liquid), getString(R.string.material_solid)};
        final int curMat = Settings.material(this) == Settings.MATERIAL_SOLID ? 1 : 0;
        final LinearLayout rMaterial = Ui.row(this, getString(R.string.settings_material), materialOpts[curMat], null);
        rMaterial.setOnClickListener(v -> Ui.popup(this, v, materialOpts, curMat, i -> {
            Settings.setMaterial(this, i == 1 ? Settings.MATERIAL_SOLID : Settings.MATERIAL_LIQUID);
            recreate();
        }));
        m.addView(rMaterial, rowLp());

        m.addView(switchRow(getString(R.string.settings_remember), Settings.remember(this),
                v -> Settings.setBool(this, "remember", v)), rowLp());
        m.addView(switchRow(getString(R.string.settings_hints), Settings.hints(this),
                v -> Settings.setBool(this, "hints", v)), rowLp());
        m.addView(switchRow(getString(R.string.settings_last), Settings.lastMark(this),
                v -> Settings.setBool(this, "last_mark", v)), rowLp());
        m.addView(switchRow(getString(R.string.settings_anim), Settings.anim(this),
                v -> Settings.setBool(this, "anim", v)), rowLp());
        m.addView(switchRow(getString(R.string.settings_haptic), Settings.haptic(this),
                v -> Settings.setBool(this, "haptic", v)), rowLp());
        m.addView(switchRow(getString(R.string.settings_sound), Settings.sound(this),
                v -> Settings.setBool(this, "sound", v)), rowLp());

        Button reset = btn(getString(R.string.settings_reset));
        reset.setOnClickListener(v -> {
            Settings.resetAll(this);
            toast(getString(R.string.settings_reset_done));
            recreate();
        });
        m.addView(reset, btnLp());

        Button back = btn(getString(R.string.back));
        back.setOnClickListener(v -> showProfile());
        m.addView(back, btnLp());
        attachColumn(m);
    }

    // ==================== 关于 ====================

    private void showAbout() {
        page = PAGE_ABOUT;
        setPage();
        LinearLayout m = menuColumn();
        m.addView(title(getString(R.string.app_name)));

        // 第一行：数据保存位置（点进去查看每款游戏的数据存在哪）
        LinearLayout rStorage = Ui.row(this, getString(R.string.about_storage),
                getString(R.string.about_storage_view), v -> showStorageDialog());
        m.addView(rStorage, rowLp());

        // 第二行：版本号
        m.addView(infoRow(getString(R.string.about_version_label), BuildConfig.VERSION_NAME), rowLp());

        LinearLayout panel = glassPanel(20);
        TextView desc = new TextView(this);
        desc.setText(getString(R.string.about_desc));
        desc.setTextSize(15);
        desc.setTextColor(Ui.text(this));
        panel.addView(desc);

        TextView feat = new TextView(this);
        feat.setText(getString(R.string.about_features));
        feat.setTextSize(13);
        feat.setTextColor(Ui.sub(this));
        feat.setLineSpacing(dp(4), 1f);
        feat.setPadding(0, dp(10), 0, 0);
        panel.addView(feat);
        m.addView(panel, rowLp());

        m.addView(note(getString(R.string.about_more)));

        Button back = btn(getString(R.string.back));
        back.setOnClickListener(v -> showProfile());
        m.addView(back, btnLp());
        attachColumn(m);
    }

    /** 与 Ui.row 同样式的只读信息行（无箭头、不可点）。 */
    private LinearLayout infoRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.glass(this, 18));
        int padH = dp(18), padV = dp(15);
        row.setPadding(padH, padV, padH, padV);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(16);
        l.setTextColor(Ui.text(this));
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(15);
        v.setTextColor(Ui.accent(this));
        row.addView(v);
        return row;
    }

    /** 数据保存位置：逐游戏列出存档文件/目录。 */
    private void showStorageDialog() {
        GlassDialog d = new GlassDialog(this).setDialogTitle(getString(R.string.about_storage));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        String base = "/data/data/" + getPackageName();
        try {
            if (getFilesDir() != null && getFilesDir().getParentFile() != null)
                base = getFilesDir().getParentFile().getAbsolutePath();
        } catch (Exception ignored) {
        }
        TextView intro = new TextView(this);
        intro.setText(getString(R.string.storage_intro, base));
        intro.setTextSize(13);
        intro.setTextColor(Ui.sub(this));
        intro.setLineSpacing(dp(3), 1f);
        body.addView(intro);

        TextView note = new TextView(this);
        note.setText(getString(R.string.storage_note));
        note.setTextSize(12);
        note.setTextColor(Ui.sub(this));
        note.setPadding(0, dp(6), 0, 0);
        body.addView(note);

        String[][] items = {
                {getString(R.string.menu_gomoku), getString(R.string.storage_gomoku)},
                {getString(R.string.menu_xiangqi), getString(R.string.storage_xiangqi)},
                {getString(R.string.sq_go), getString(R.string.storage_go)},
                {getString(R.string.sq_chess), getString(R.string.storage_chess)},
                {getString(R.string.sq_jungle), getString(R.string.storage_jungle)},
                {getString(R.string.sq_checkers), getString(R.string.storage_checkers)},
                {getString(R.string.sq_junqi), getString(R.string.storage_junqi)},
                {"2048", getString(R.string.storage_2048)},
                {getString(R.string.ms_title), getString(R.string.storage_mines)},
                {getString(R.string.storage_common_title), getString(R.string.storage_common)},
        };
        for (String[] it : items) {
            TextView name = new TextView(this);
            name.setText(it[0]);
            name.setTextSize(14);
            name.setTextColor(Ui.text(this));
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setPadding(0, dp(12), 0, 0);
            body.addView(name);

            TextView path = new TextView(this);
            path.setText(it[1]);
            path.setTextSize(12);
            path.setTextColor(Ui.sub(this));
            path.setLineSpacing(dp(2), 1f);
            path.setTextIsSelectable(true);
            body.addView(path);
        }
        d.setBody(body);
        d.addButton(getString(R.string.ok_btn), true, null);
        d.show();
    }
}
