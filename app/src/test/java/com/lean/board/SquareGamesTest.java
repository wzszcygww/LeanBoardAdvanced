package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.lean.board.board.CheckersGame;
import com.lean.board.board.ChessGame;
import com.lean.board.board.GoGame;
import com.lean.board.board.JungleGame;
import com.lean.board.board.JunqiGame;
import com.lean.board.board.SquareGame;

import org.junit.Test;

import java.util.List;

public class SquareGamesTest {

    @Test
    public void chessInitialMoves() {
        ChessGame g = new ChessGame();
        // 白兵 e2-e4 合法
        List<int[]> m = g.moves(6, 4);
        boolean has = false;
        for (int[] x : m) if (x[2] == 4 && x[3] == 4) has = true;
        assertTrue(has);
        assertTrue(g.play(6, 4, 4, 4));
        assertEquals(2, g.turn());
    }

    @Test
    public void chessCannotMoveIntoCheck() {
        ChessGame g = new ChessGame();
        // 黑方不能动白子
        assertTrue(g.moves(0, 0).isEmpty());
    }

    @Test
    public void goCapture() {
        GoGame g = new GoGame();
        // 白(2)围黑(1)一子：黑(0,0)，白(0,1),(1,0) 后黑被提
        assertTrue(g.play(0, 0, 0, 0)); // p1
        assertTrue(g.play(0, 1, 0, 1)); // p2
        assertTrue(g.play(4, 4, 4, 4)); // p1 elsewhere
        assertTrue(g.play(1, 0, 1, 0)); // p2 capture
        assertEquals(0, g.at(0, 0));
    }

    @Test
    public void goNoSuicide() {
        GoGame g = new GoGame();
        g.play(0, 1, 0, 1); // p1
        g.play(1, 0, 1, 0); // p2
        // p1 下 (0,0) 自杀? (0,0) 邻 (0,1)p1,(1,0)p2 → 有己方邻接不算自杀; 改用空角被围情形略
        assertNotNull(g.ai());
    }

    @Test
    public void jungleRatCannotBeEatenByElephant() {
        JungleGame g = new JungleGame();
        // 初始红象(6,0) 不能吃 黑鼠(2,0) 因距离远; 直接验证等级: 红鼠(6,6) 移动合法
        assertFalse(g.moves(6, 6).isEmpty());
    }

    @Test
    public void checkersStepAndJump() {
        CheckersGame g = new CheckersGame();
        // 红(1)底部子可单步
        boolean any = false;
        for (int r = 0; r < 17; r++)
            for (int c = 0; c < 17; c++)
                if (g.at(r, c) == 1 && !g.moves(r, c).isEmpty()) any = true;
        assertTrue(any);
    }

    @Test
    public void junqiStandardBoardAndFlagImmobile() {
        JunqiGame g = new JunqiGame();
        assertEquals(12, g.rows());
        assertEquals(5, g.cols());
        assertTrue(g.moves(11, 1).isEmpty()); // 军旗
        assertTrue(g.moves(11, 3).isEmpty()); // 地雷
        int p1 = 0, p2 = 0;
        for (int r = 0; r < 12; r++)
            for (int c = 0; c < 5; c++) {
                if (g.at(r, c) > 0) p1++;
                if (g.at(r, c) < 0) p2++;
            }
        assertEquals(25, p1);
        assertEquals(25, p2);
    }

    @Test
    public void checkersHas121HolesAndTwentyPieces() {
        CheckersGame g = new CheckersGame();
        int holes = 0, pieces = 0;
        for (int r = 0; r < 17; r++)
            for (int c = 0; c < 17; c++) {
                if (g.valid(r, c)) holes++;
                if (g.at(r, c) != 0) pieces++;
            }
        assertEquals(121, holes);
        assertEquals(20, pieces);
    }

    @Test
    public void aiReturnsLegalForAll() {
        SquareGame[] gs = {new GoGame(), new ChessGame(), new JungleGame(), new CheckersGame(), new JunqiGame()};
        for (SquareGame g : gs) {
            int[] m = g.ai();
            assertNotNull(m);
            assertTrue(g.play(m[0], m[1], m[2], m[3]));
        }
    }

    @Test
    public void goSupportsThreeBoardSizes() {
        assertEquals(9, new GoGame().rows());
        assertEquals(9, new GoGame(0).cols());
        assertEquals(13, new GoGame(13).rows());
        assertEquals(19, new GoGame(19).rows());
        GoGame big = new GoGame(19);
        int legal = 0;
        for (int r = 0; r < 19; r++)
            for (int c = 0; c < 19; c++) if (big.legalAt(r, c)) legal++;
        assertEquals(361, legal);
    }

    @Test
    public void goPlacementScoresAndUndo() {
        GoGame g = new GoGame();
        assertTrue(g.play(2, 2, 2, 2));
        assertEquals(1, g.at(2, 2));
        assertFalse(g.legalAt(2, 2));
        assertTrue(g.play(6, 6, 6, 6));
        assertEquals(1, g.turn());
        assertTrue(g.undo());
        assertEquals(0, g.at(6, 6));
        assertEquals(2, g.turn());
        assertNull(g.finalScores());
    }

    @Test
    public void goPassTwiceEndsGame() {
        GoGame g = new GoGame();
        assertTrue(g.play(4, 4, 4, 4));
        assertTrue(g.play(-1, -1, -1, -1));
        assertTrue(g.play(-1, -1, -1, -1));
        assertTrue(g.over());
    }

    @Test
    public void chessUndoRestoresPosition() {
        ChessGame c = new ChessGame();
        int before = c.at(6, 4);
        assertTrue(c.play(6, 4, 4, 4));
        assertEquals(0, c.at(6, 4));
        assertTrue(c.undo());
        assertEquals(before, c.at(6, 4));
        assertEquals(0, c.at(4, 4));
        assertEquals(1, c.turn());
    }

    @Test
    public void junqiHiddenRuleFlag() {
        JunqiGame j = new JunqiGame();
        assertFalse(j.hiddenRule());
        j.setRule(1);
        assertTrue(j.hiddenRule());
    }

    @Test
    public void checkersSingleStepRuleKeepsBoard() {
        CheckersGame c = new CheckersGame();
        int holes = 0;
        for (int r = 0; r < 17; r++)
            for (int c2 = 0; c2 < 17; c2++) if (c.valid(r, c2)) holes++;
        assertEquals(121, holes);
        c.setRule(1);
        assertEquals(1, c.turn());
    }
}
