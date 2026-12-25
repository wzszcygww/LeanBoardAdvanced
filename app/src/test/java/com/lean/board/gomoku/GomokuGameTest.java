package com.lean.board.gomoku;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

public class GomokuGameTest {

    @Test
    public void horizontalFiveWins() {
        GomokuGame g = new GomokuGame();
        int[][] black = {{7, 0}, {7, 1}, {7, 2}, {7, 3}, {7, 4}};
        int[][] white = {{0, 0}, {0, 1}, {0, 2}, {0, 3}};
        for (int i = 0; i < 4; i++) {
            g.play(black[i][0], black[i][1]);
            g.play(white[i][0], white[i][1]);
        }
        g.play(black[4][0], black[4][1]);
        assertTrue(g.over);
        assertEquals(GomokuGame.BLACK, g.winner);
        assertEquals(5, g.winLine.size());
    }

    @Test
    public void normalAiBlocksOpenFour() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.NORMAL;
        // 黑棋横向连四，两端 (7,2)/(7,7) 空
        int[] cols = {3, 4, 5, 6};
        for (int c : cols) g.board[7][c] = GomokuGame.BLACK;
        g.board[0][0] = GomokuGame.WHITE;
        g.history.add(new int[]{0, 0, GomokuGame.WHITE});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        boolean blocksEnd = (m[0] == 7 && (m[1] == 2 || m[1] == 7));
        assertTrue("AI 应堵在冲四两端，实际: " + m[0] + "," + m[1], blocksEnd);
    }

    @Test
    public void hardAiTakesWinningFive() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.HARD;
        for (int c = 3; c <= 6; c++) g.board[3][c] = GomokuGame.WHITE;
        g.board[0][0] = GomokuGame.BLACK;
        g.history.add(new int[]{0, 0, GomokuGame.BLACK});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        boolean wins = (m[0] == 3 && (m[1] == 2 || m[1] == 7));
        assertTrue("AI 应直接五连，实际: " + m[0] + "," + m[1], wins);
    }

    @Test
    public void allDifficultiesProduceLegalMovesInRandomGame() {
        Random rnd = new Random(42);
        for (int diff = 0; diff < 3; diff++) {
            GomokuGame g = new GomokuGame();
            g.mode = 2;
            g.difficulty = diff;
            g.easyBudgetMs = 100;
            g.normalBudgetMs = 100;
            g.hardBudgetMs = 100;
            for (int step = 0; step < 60 && !g.over; step++) {
                if (g.current == GomokuGame.WHITE) {
                    int[] ai = g.aiMove();
                    if (ai == null) break;
                    assertEquals(GomokuGame.EMPTY, g.board[ai[0]][ai[1]]);
                    assertTrue(g.play(ai[0], ai[1]));
                } else {
                    int r, c, guard = 0;
                    do {
                        r = rnd.nextInt(15);
                        c = rnd.nextInt(15);
                    } while (g.board[r][c] != GomokuGame.EMPTY && guard++ < 300);
                    if (g.board[r][c] != GomokuGame.EMPTY) break;
                    g.play(r, c);
                }
            }
        }
    }

    @Test
    public void easyAiIsDeterministic() {
        int[] first = null;
        for (int trial = 0; trial < 3; trial++) {
            GomokuGame g = new GomokuGame();
            g.mode = 2;
            g.difficulty = GomokuGame.EASY;
            // 构造同一个中盘局面
            int[][] black = {{7, 7}, {7, 9}, {5, 5}};
            int[][] white = {{8, 8}, {6, 9}};
            for (int[] p : black) g.board[p[0]][p[1]] = GomokuGame.BLACK;
            for (int[] p : white) g.board[p[0]][p[1]] = GomokuGame.WHITE;
            g.history.add(new int[]{0, 0, GomokuGame.BLACK});
            g.current = GomokuGame.WHITE;

            int[] m = g.aiMove();
            assertNotNull(m);
            if (first == null) first = m;
            else {
                assertEquals(first[0], m[0]);
                assertEquals(first[1], m[1]);
            }
        }
    }

    @Test(timeout = 10_000)
    public void hardSearchFinishesQuicklyOnMidBoard() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.HARD;
        int[][] moves = {
                {7, 7}, {7, 8}, {8, 7}, {8, 8}, {6, 7}, {9, 8},
                {7, 6}, {6, 9}, {5, 7}, {9, 7}
        };
        for (int i = 0; i < moves.length; i++) {
            g.board[moves[i][0]][moves[i][1]] =
                    (i % 2 == 0) ? GomokuGame.BLACK : GomokuGame.WHITE;
        }
        g.history.add(new int[]{0, 0, GomokuGame.BLACK});
        g.current = GomokuGame.WHITE;
        int[] m = g.aiMove();
        assertNotNull(m);
        assertEquals(GomokuGame.EMPTY, g.board[m[0]][m[1]]);
    }

    @Test
    public void serializationRoundTrip() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.HARD;
        g.play(7, 7);
        g.play(7, 8);
        g.play(8, 7);

        String text = g.serialize();
        GomokuGame h = GomokuGame.deserialize(text);

        assertNotNull(h);
        assertEquals(2, h.mode);
        assertEquals(GomokuGame.HARD, h.difficulty);
        assertEquals(3, h.history.size());
        assertEquals(GomokuGame.BLACK, h.board[7][7]);
        assertEquals(GomokuGame.WHITE, h.board[7][8]);
        assertEquals(GomokuGame.BLACK, h.board[8][7]);
        assertEquals(GomokuGame.WHITE, h.current);
    }

    @Test
    public void deserializeRejectsGarbage() {
        assertNull(GomokuGame.deserialize(null));
        assertNull(GomokuGame.deserialize("not a save"));
    }

    // ---------- 1.3 修复：防点必须被搜索识别 ----------

    private GomokuGame midGame(int difficulty) {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = difficulty;
        g.normalBudgetMs = 1500;
        g.hardBudgetMs = 2000;
        return g;
    }

    @Test
    public void normalAiBlocksDiagonalOpenThree() {
        GomokuGame g = midGame(GomokuGame.NORMAL);
        // 黑棋主对角线活三 (5,5)(6,6)(7,7)，两端 (4,4)/(8,8) 空
        g.board[5][5] = GomokuGame.BLACK;
        g.board[6][6] = GomokuGame.BLACK;
        g.board[7][7] = GomokuGame.BLACK;
        g.board[0][0] = GomokuGame.WHITE;
        g.board[0][14] = GomokuGame.WHITE;
        g.history.add(new int[]{0, 0, GomokuGame.WHITE});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        boolean ok = (m[0] == 4 && m[1] == 4) || (m[0] == 8 && m[1] == 8);
        assertTrue("正常难度应堵斜线活三，实际: " + m[0] + "," + m[1], ok);
    }

    @Test
    public void hardAiBlocksDiagonalOpenThree() {
        GomokuGame g = midGame(GomokuGame.HARD);
        g.board[5][5] = GomokuGame.BLACK;
        g.board[6][6] = GomokuGame.BLACK;
        g.board[7][7] = GomokuGame.BLACK;
        g.board[0][0] = GomokuGame.WHITE;
        g.board[0][14] = GomokuGame.WHITE;
        g.history.add(new int[]{0, 0, GomokuGame.WHITE});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        boolean ok = (m[0] == 4 && m[1] == 4) || (m[0] == 8 && m[1] == 8);
        assertTrue("困难难度应堵斜线活三，实际: " + m[0] + "," + m[1], ok);
    }

    @Test
    public void normalAiBlocksGappedFour() {
        GomokuGame g = midGame(GomokuGame.NORMAL);
        // 黑棋横向 4,5,7，隔一格 6：黑下 6 成两端空的活四
        g.board[7][4] = GomokuGame.BLACK;
        g.board[7][5] = GomokuGame.BLACK;
        g.board[7][7] = GomokuGame.BLACK;
        g.board[0][0] = GomokuGame.WHITE;
        g.board[0][14] = GomokuGame.WHITE;
        g.history.add(new int[]{0, 0, GomokuGame.WHITE});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        boolean ok = (m[0] == 7 && m[1] == 6);
        assertTrue("正常难度应堵隔一格的断四 (7,6)，实际: " + m[0] + "," + m[1], ok);
    }

    @Test
    public void hardAiBlocksDiagonalGappedThreat() {
        GomokuGame g = midGame(GomokuGame.HARD);
        // 黑棋斜向 (4,4)(5,5)(7,7)，隔一格 (6,6)：黑下 6,6 成斜向活四
        g.board[4][4] = GomokuGame.BLACK;
        g.board[5][5] = GomokuGame.BLACK;
        g.board[7][7] = GomokuGame.BLACK;
        g.board[0][0] = GomokuGame.WHITE;
        g.board[0][14] = GomokuGame.WHITE;
        g.history.add(new int[]{0, 0, GomokuGame.WHITE});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        boolean ok = (m[0] == 6 && m[1] == 6);
        assertTrue("困难难度应堵斜向隔一格断四 (6,6)，实际: " + m[0] + "," + m[1], ok);
    }

    @Test
    public void hardCreatesOwnOpenFourOrBetter() {
        GomokuGame g = midGame(GomokuGame.HARD);
        // 白棋斜向 (5,5)(6,6)(8,8)，黑无威胁；白应在 7,7 或 4,4 成势
        g.board[5][5] = GomokuGame.WHITE;
        g.board[6][6] = GomokuGame.WHITE;
        g.board[8][8] = GomokuGame.WHITE;
        g.board[0][0] = GomokuGame.BLACK;
        g.board[14][14] = GomokuGame.BLACK;
        g.history.add(new int[]{0, 0, GomokuGame.BLACK});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        boolean ok = (m[0] == 7 && m[1] == 7) || (m[0] == 4 && m[1] == 4);
        assertTrue("困难难度应自己成四，实际: " + m[0] + "," + m[1], ok);
    }

    // ---------- 1.3 修复：终局后悔棋不能卡死 ----------

    @Test
    public void undoAfterBlackWinRestoresAiTurn() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.EASY;
        for (int i = 0; i < 4; i++) {
            g.play(7, 3 + i);   // 黑
            g.play(0, 3 + i);   // 白（占位）
        }
        g.play(7, 7);           // 黑五连获胜
        assertTrue(g.over);
        assertEquals(GomokuGame.BLACK, g.winner);

        assertTrue(g.undo());
        assertTrue(!g.over);
        // 悔棋后应轮到 AI（白），而不是卡死
        assertEquals(GomokuGame.WHITE, g.current);

        int[] m = g.aiMove();
        assertNotNull(m);
        g.play(m[0], m[1]);
        assertEquals(GomokuGame.BLACK, g.current); // AI 走完后轮到玩家
    }

    @Test
    public void undoAfterWhiteWinRestoresHumanTurn() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.EASY;
        for (int i = 0; i < 4; i++) {
            g.play(14, 14 - 2 * i); // 黑（互不相邻）
            g.play(0, 3 + i);       // 白
        }
        g.play(14, 6);              // 黑
        g.play(0, 7);               // 白五连获胜
        assertTrue(g.over);
        assertEquals(GomokuGame.WHITE, g.winner);

        assertTrue(g.undo());
        assertTrue(!g.over);
        assertEquals(GomokuGame.BLACK, g.current); // 轮到玩家，可继续下
        assertTrue(g.play(10, 10));
    }

    @Test
    public void undoAfterWinClearsWinLine() {
        GomokuGame g = new GomokuGame();
        g.mode = 1;
        for (int i = 0; i < 4; i++) {
            g.play(7, 3 + i);
            g.play(0, 3 + i);
        }
        g.play(7, 7);
        assertTrue(g.over);
        assertTrue(!g.winLine.isEmpty());
        g.undo();
        assertTrue(g.winLine.isEmpty());
        assertTrue(!g.over);
    }

    @Test
    public void aiUndoRemovesTwoMoves() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.play(7, 7);
        int[] ai = g.aiMove();
        g.play(ai[0], ai[1]);
        assertEquals(2, g.history.size());
        g.undo();
        assertEquals(0, g.history.size());
        assertEquals(GomokuGame.BLACK, g.current);
    }

    /** 黑方在 (7,7) 落子会同时形成横、竖两个活三（双三杀），白方必须抢先占 (7,7)。 */
    @Test
    public void hardBlocksDoubleThreeFork() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.HARD;
        g.hardBudgetMs = 1500;
        // 黑：横向 (7,5)(7,6)，竖向 (5,7)(6,7)，交叉点在 (7,7)
        g.board[7][5] = GomokuGame.BLACK;
        g.board[7][6] = GomokuGame.BLACK;
        g.board[5][7] = GomokuGame.BLACK;
        g.board[6][7] = GomokuGame.BLACK;
        g.history.add(new int[]{0, 0, GomokuGame.BLACK});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        // 必须防住黑 (7,7) 的双活三叉点：直接占叉点，或占其活三延伸侧使双三不成立
        String mv = m[0] + "," + m[1];
        assertTrue("应防住双三叉点 (7,7)，实际: " + mv,
                mv.equals("7,7") || mv.equals("7,8") || mv.equals("8,7") || mv.equals("7,4") || mv.equals("4,7"));
    }

    /** 复现用户截图局面（AI 落子前）：黑已双活四点，白必败，但也不能下无关棋，必须堵点或冲四。 */
    @Test
    public void hardInLostPositionStillBlocksOrChecks() {
        String[] rows = {
                "...............",
                "...............",
                "...............",
                "...............",
                ".......W.......",
                ".......W.......",
                "....WBWWWWB....",
                ".....B.B.......",
                "......B........",
                "....BB.B.......",
                "....B...B......",
                "...W.....W.....",
                "...............",
                "...............",
                "..............."
        };
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.HARD;
        g.hardBudgetMs = 1500;
        for (int r = 0; r < 15; r++) {
            for (int c = 0; c < 15; c++) {
                char ch = rows[r].charAt(c);
                if (ch == 'B') g.board[r][c] = GomokuGame.BLACK;
                else if (ch == 'W') g.board[r][c] = GomokuGame.WHITE;
            }
        }
        g.history.add(new int[]{14, 14, GomokuGame.BLACK});
        g.current = GomokuGame.WHITE;

        int[] m = g.aiMove();
        assertNotNull(m);
        boolean blocks = (m[0] == 8 && m[1] == 5) || (m[0] == 9 && m[1] == 6); // F9 / G10
        boolean checks;
        g.board[m[0]][m[1]] = GomokuGame.WHITE;
        checks = g.maxRun(m[0], m[1], GomokuGame.WHITE) >= 4;
        g.board[m[0]][m[1]] = GomokuGame.EMPTY;
        assertTrue("必败时也应堵活四或冲四，实际: " + m[0] + "," + m[1], blocks || checks);
    }

    // ---------- v1.5：专业模式（禁手）与双色 AI ----------

    @Test
    public void renjuDoubleThreeIsForbidden() {
        GomokuGame g = new GomokuGame();
        g.renju = true;
        g.board[7][5] = GomokuGame.BLACK;
        g.board[7][6] = GomokuGame.BLACK;
        g.board[5][7] = GomokuGame.BLACK;
        g.board[6][7] = GomokuGame.BLACK;
        assertTrue("(7,7) 应为三三禁手", g.isForbidden(7, 7));
        assertEquals("三三禁手", g.forbiddenReason(7, 7));
        assertTrue("禁手点不能被黑方落下", !g.play(7, 7));
        assertEquals(GomokuGame.EMPTY, g.board[7][7]);
        // 同一点对白方不适用禁手，可以正常落下
        g.current = GomokuGame.WHITE;
        assertTrue(g.play(7, 7));
        assertEquals(GomokuGame.WHITE, g.board[7][7]);
    }

    @Test
    public void renjuDoubleFourIsForbidden() {
        GomokuGame g = new GomokuGame();
        g.renju = true;
        // 横向 (7,3)(7,4)(7,5) + 竖向 (4,6)(5,6)(6,6)，落 (7,6) 同时成两个四
        int[][] stones = {{7,3},{7,4},{7,5},{4,6},{5,6},{6,6}};
        for (int[] p : stones) g.board[p[0]][p[1]] = GomokuGame.BLACK;
        assertTrue("(7,6) 应为四四禁手", g.isForbidden(7, 6));
        assertEquals("四四禁手", g.forbiddenReason(7, 6));
    }

    @Test
    public void renjuOverlineIsForbidden() {
        GomokuGame g = new GomokuGame();
        g.renju = true;
        int[] cols = {4, 5, 6, 7, 8};
        for (int c : cols) g.board[7][c] = GomokuGame.BLACK;
        // 落 (7,3) 形成 6 连（长连）
        assertTrue("(7,3) 应为长连禁手", g.isForbidden(7, 3));
        assertEquals("长连禁手", g.forbiddenReason(7, 3));
        // 落 (7,9) 同样 6 连
        assertTrue(g.isForbidden(7, 9));
        // 但补中间空缺成恰好五连是合法的
        g.board[7][5] = GomokuGame.EMPTY;
        assertTrue(!g.isForbidden(7, 5));
    }

    @Test
    public void renjuExactFiveWinsEvenIfLooksLikeFork() {
        GomokuGame g = new GomokuGame();
        g.renju = true;
        // 黑：(7,4)(7,5)(7,6)(7,8)，补 (7,7) 恰好五连；同时竖向也有两颗黑子
        g.board[7][4] = GomokuGame.BLACK;
        g.board[7][5] = GomokuGame.BLACK;
        g.board[7][6] = GomokuGame.BLACK;
        g.board[7][8] = GomokuGame.BLACK;
        g.board[5][7] = GomokuGame.BLACK;
        g.board[6][7] = GomokuGame.BLACK;
        assertTrue("成五优先，不算禁手", !g.isForbidden(7, 7));
        assertTrue(g.play(7, 7));
        assertTrue(g.over);
        assertEquals(GomokuGame.BLACK, g.winner);
    }

    @Test
    public void renjuSaveRoundTrip() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.HARD;
        g.renju = true;
        g.play(7, 7);
        g.play(7, 8);
        String text = g.serialize();
        GomokuGame h = GomokuGame.deserialize(text);
        assertNotNull(h);
        assertTrue(h.renju);
        assertEquals(2, h.history.size());
        // 旧版 G1 存档仍能读（renju=false）
        GomokuGame old = GomokuGame.deserialize("G1\n2,2\n7,7,1;7,8,2");
        assertNotNull(old);
        assertTrue(!old.renju);
    }

    @Test
    public void aiCanPlayBlack() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.HARD;
        g.hardBudgetMs = 500;
        g.play(7, 7); // 黑：天元
        g.current = GomokuGame.BLACK; // 假设轮到黑走（白刚下过）
        g.play(7, 8); // 白
        int[] m = g.aiMove(GomokuGame.BLACK);
        assertNotNull(m);
        assertEquals(GomokuGame.EMPTY, g.board[m[0]][m[1]]);
        // 黑方有直接五连时应立即取胜
        GomokuGame h = new GomokuGame();
        h.mode = 2;
        h.difficulty = GomokuGame.HARD;
        for (int c = 3; c <= 6; c++) h.board[3][c] = GomokuGame.BLACK;
        h.board[0][0] = GomokuGame.WHITE;
        h.history.add(new int[]{0, 0, GomokuGame.WHITE});
        h.current = GomokuGame.BLACK;
        int[] w = h.aiMove(GomokuGame.BLACK);
        assertNotNull(w);
        assertTrue(w[0] == 3 && (w[1] == 2 || w[1] == 7));
    }

    @org.junit.Test public void hardBlocksOpenFourPoint() {
        GomokuGame g = new GomokuGame();
        g.mode = 2; g.difficulty = GomokuGame.HARD; g.hardBudgetMs = 400;
        // 黑活四 (7,4)-(7,7)，白必须堵两端之一
        g.play(7,4); g.play(0,0);
        g.play(7,5); g.play(2,2);
        g.play(7,6); g.play(4,4);
        g.play(7,7); g.play(10,10);
        int[] m = g.aiMove(GomokuGame.WHITE);
        org.junit.Assert.assertTrue("must block open four end",
                (m[0]==7&&m[1]==3)||(m[0]==7&&m[1]==8));
    }

    @org.junit.Test public void hardTakesVCFWin() {
        GomokuGame g = new GomokuGame();
        g.mode = 2; g.difficulty = GomokuGame.HARD; g.hardBudgetMs = 400;
        // 白有连续冲四杀：白 (7,4)-(7,6) 活三 + (5,8)-(5,9) 等；构造白冲四起点
        g.play(0,0); g.play(7,4);
        g.play(2,2); g.play(7,5);
        g.play(4,4); g.play(7,6);
        g.play(10,10); g.play(5,8);
        g.play(12,12); g.play(5,9);
        // 白现在 (7,7) 冲四 -> 黑堵 (7,8)? 白再 (5,10) 冲四... 直接断言白能赢或至少做四
        int[] m = g.aiMove(GomokuGame.WHITE);
        org.junit.Assert.assertNotNull(m);
        int ps = g.placementScore(m[0], m[1], GomokuGame.WHITE);
        org.junit.Assert.assertTrue("should make four/five", ps >= 10000);
    }

    /**
     * 回归：15:15 那局（42 手实录）第 28 手白原本走了 (7,10)，
     * 黑随即有 6 手 VCF 连续冲四杀。修复后 AI 必须走能化解黑 VCF 的着法。
     */
    @org.junit.Test public void hardDefendsLongVCF() {
        final int[][] MOVES = {
            {6,7},{7,6},{8,7},{8,6},{9,6},{7,7},{7,8},{6,9},{8,9},{5,6},
            {9,8},{9,9},{6,6},{6,8},{9,5},{5,9},{4,10},{5,7},{5,8},{4,9},
            {3,9},{4,6},{7,9},{5,5},{10,7},{5,4},{5,3},{7,10}};
        GomokuGame g = new GomokuGame();
        g.mode = 2; g.difficulty = GomokuGame.HARD; g.hardBudgetMs = 800;
        for (int i = 0; i < 27; i++) org.junit.Assert.assertTrue(g.play(MOVES[i][0], MOVES[i][1]));
        int[] m = g.aiMove(GomokuGame.WHITE);
        org.junit.Assert.assertNotNull(m);
        org.junit.Assert.assertTrue("AI 仍走败着 (7,10)", !(m[0] == 7 && m[1] == 10));
        g.play(m[0], m[1]);
        GomokuGame.clearSearchCache();
        org.junit.Assert.assertNull("AI 这一手之后黑方不应仍有 VCF", g.findVCF(GomokuGame.BLACK, 12));
    }

    /**
     * 回归：16:22 局。黑 C11(10,2)→白 B11(10,1)→黑 C9(8,2)→白 D9(8,3)→黑 C10(9,2) 活四杀。
     * 根因：旧评分不认“跳四” B_BBB（C9 只评 40 分，被候选宽度剪掉），且 VCF 只在半径 1 找做四点。
     * 修复后 AI 执白在截图前一手不能再走 (4,6)，且黑走 (4,6) 后的 VCF 必须能被 findVCF 抓到。
     */
    @org.junit.Test public void hardSeesBrokenFourForkAndDefends() {
        final int[][] B = {{5,8},{6,7},{7,6},{7,7},{8,4},{8,5},{8,6},{9,5},{9,6},{9,7},{10,3},{10,4},{10,5},{11,2}};
        final int[][] W = {{4,6},{4,9},{5,7},{6,6},{6,8},{7,4},{7,5},{7,8},{8,7},{9,4},{10,6},{11,3},{11,4},{11,5}};
        GomokuGame g = new GomokuGame();
        g.mode = 2; g.renju = true; g.difficulty = GomokuGame.HARD; g.hardBudgetMs = 1500;
        for (int[] p : B) { g.board[p[0]][p[1]] = GomokuGame.BLACK; g.history.add(new int[]{p[0], p[1], GomokuGame.BLACK}); }
        for (int[] p : W) {
            if (p[0] == 4 && p[1] == 6) continue; // 白最后一手 (4,6) 之前
            g.board[p[0]][p[1]] = GomokuGame.WHITE;
            g.history.add(new int[]{p[0], p[1], GomokuGame.WHITE});
        }
        g.current = GomokuGame.WHITE;
        int[] m = g.aiMove(GomokuGame.WHITE);
        org.junit.Assert.assertNotNull(m);
        org.junit.Assert.assertTrue("AI 不应再走败着 (4,6)，实际 (" + m[0] + "," + m[1] + ")",
                !(m[0] == 4 && m[1] == 6));
        org.junit.Assert.assertTrue(g.play(m[0], m[1]));
        GomokuGame.clearSearchCache();
        org.junit.Assert.assertNull("这一手后黑方不应仍有 VCF", g.findVCF(GomokuGame.BLACK, 12));

        GomokuGame h = new GomokuGame();
        h.mode = 2; h.renju = true; h.difficulty = GomokuGame.HARD;
        for (int[] p : B) { h.board[p[0]][p[1]] = GomokuGame.BLACK; h.history.add(new int[]{p[0], p[1], GomokuGame.BLACK}); }
        for (int[] p : W) {
            if (p[0] == 4 && p[1] == 6) continue;
            h.board[p[0]][p[1]] = GomokuGame.WHITE;
            h.history.add(new int[]{p[0], p[1], GomokuGame.WHITE});
        }
        h.current = GomokuGame.WHITE;
        org.junit.Assert.assertTrue(h.play(4, 6));
        org.junit.Assert.assertNotNull("白 (4,6) 后黑方应有 VCF（C11→C9→C10）", h.findVCF(GomokuGame.BLACK, 12));
    }

    /** 根节点并行路径冒烟：强制 4 个 worker，应给出合法且能防住黑 VCF 的着法。 */
    @org.junit.Test public void parallelSearchSmoke() {
        final int[][] MOVES = {
            {6,7},{7,6},{8,7},{8,6},{9,6},{7,7},{7,8},{6,9},{8,9},{5,6},
            {9,8},{9,9},{6,6},{6,8},{9,5},{5,9},{4,10},{5,7},{5,8},{4,9},
            {3,9},{4,6},{7,9},{5,5},{10,7},{5,4},{5,3},{7,10}};
        int old = GomokuGame.searchThreads;
        GomokuGame.searchThreads = 4;
        try {
            GomokuGame g = new GomokuGame();
            g.mode = 2; g.difficulty = GomokuGame.HARD; g.hardBudgetMs = 800;
            for (int i = 0; i < 27; i++) assertTrue(g.play(MOVES[i][0], MOVES[i][1]));
            int[] m = g.aiMove(GomokuGame.WHITE);
            org.junit.Assert.assertNotNull(m);
            org.junit.Assert.assertTrue("并行路径应完成至少 2 层迭代加深", g.reachedDepth() >= 2);
            org.junit.Assert.assertTrue(g.play(m[0], m[1]));
            GomokuGame.clearSearchCache();
            org.junit.Assert.assertNull("并行搜索的着法也应防住黑方 VCF", g.findVCF(GomokuGame.BLACK, 12));
        } finally {
            GomokuGame.searchThreads = old;
        }
    }

    /** 18:28 实战局：困难模式在 w2 不应走 (8,6)（会被黑 7,11→8,10 做杀），应走出带己方 VCF 威胁的先手。 */
    @org.junit.Test public void hardPrefersVcfThreatOverPassiveBlock() {
        final int[][] B0 = {{6,6},{7,7},{7,8},{7,9},{8,8},{9,9}};
        final int[][] W0 = {{5,4},{5,5},{5,7},{6,8},{7,6},{10,10}};
        final int[][] BLK = {{5,6},{8,7}};
        GomokuGame g = new GomokuGame();
        g.mode = 2; g.renju = true; g.difficulty = GomokuGame.HARD;
        for (int[] q : B0) { g.board[q[0]][q[1]] = GomokuGame.BLACK; g.history.add(new int[]{q[0], q[1], GomokuGame.BLACK}); }
        for (int[] q : W0) { g.board[q[0]][q[1]] = GomokuGame.WHITE; g.history.add(new int[]{q[0], q[1], GomokuGame.WHITE}); }
        for (int[] q : BLK) { g.board[q[0]][q[1]] = GomokuGame.BLACK; g.history.add(new int[]{q[0], q[1], GomokuGame.BLACK}); }
        g.board[6][5] = GomokuGame.WHITE; g.history.add(new int[]{6, 5, GomokuGame.WHITE});
        g.current = GomokuGame.WHITE;
        GomokuGame.clearSearchCache();
        int[] m = g.aiMove(GomokuGame.WHITE);
        org.junit.Assert.assertNotNull(m);
        System.out.println("T threat-first w2 move=(" + m[0] + "," + m[1] + ") ms=" + g.lastNodes());
        org.junit.Assert.assertFalse("(8,6) 是败着，不能走", m[0] == 8 && m[1] == 6);
        org.junit.Assert.assertTrue(g.play(m[0], m[1]));
        GomokuGame.clearSearchCache();
        org.junit.Assert.assertNotNull("所选着法后白方应自带 VCF 连续冲四威胁", g.findVCF(GomokuGame.WHITE, 12));
    }

    /** 棋谱文本：手数、坐标、AI 开销、末盘面都要写对。 */
    @org.junit.Test public void gameLogRenderContainsMovesAndBoard() {
        GomokuGame g = new GomokuGame();
        g.mode = 2; g.difficulty = GomokuGame.HARD; g.renju = true;
        org.junit.Assert.assertTrue(g.play(7, 7));
        g.markLastMove(0, -1, 0, 0);
        org.junit.Assert.assertTrue(g.play(8, 8));
        g.markLastMove(1502, 10, 211200, -1234);
        String text = GameLog.render(g);
        System.out.println("T log sample=" + text.replace("\n", " | "));
        org.junit.Assert.assertTrue(text.contains("moves=2"));
        org.junit.Assert.assertTrue(text.contains("1 B H8 - - - -"));
        org.junit.Assert.assertTrue(text.contains("2 W I9 1502 10 211200 -1234"));
        org.junit.Assert.assertTrue(text.contains("result=进行中"));
        org.junit.Assert.assertTrue(text.contains("   ABCDEFGHIJKLMNO"));
        org.junit.Assert.assertEquals(2, g.moveInfo.size());
        org.junit.Assert.assertTrue(g.undo());
        org.junit.Assert.assertEquals(0, g.moveInfo.size());
    }

    // ---------- 合集新增：执子选择 ----------

    @Test
    public void humanWhiteAiOpensAndUndoWorks() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.difficulty = GomokuGame.EASY;
        g.humanSide = GomokuGame.WHITE;
        int[] open = g.aiMove(); // AI 执黑先行
        assertNotNull(open);
        assertTrue(g.play(open[0], open[1]));
        assertEquals(GomokuGame.WHITE, g.current);
        assertEquals(1, g.history.size());
        assertTrue(!g.undo()); // 玩家还没下过，无可悔
        assertTrue(g.play(7, 8));
        int[] ai = g.aiMove();
        assertTrue(g.play(ai[0], ai[1]));
        assertEquals(GomokuGame.WHITE, g.current);
        assertTrue(g.undo()); // 撤 AI + 自己两着
        assertEquals(1, g.history.size());
        assertEquals(GomokuGame.WHITE, g.current);
    }

    @Test
    public void serializeKeepsHumanSide() {
        GomokuGame g = new GomokuGame();
        g.mode = 2;
        g.humanSide = GomokuGame.WHITE;
        g.renju = true;
        assertTrue(g.play(7, 7));
        GomokuGame h = GomokuGame.deserialize(g.serialize());
        assertNotNull(h);
        assertEquals(GomokuGame.WHITE, h.humanSide);
        assertTrue(h.renju);
        assertEquals(GomokuGame.WHITE, h.current);
    }
}
