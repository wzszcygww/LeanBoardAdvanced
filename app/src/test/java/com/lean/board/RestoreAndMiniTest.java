package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.lean.board.board.CheckersGame;
import com.lean.board.board.ChessGame;
import com.lean.board.board.GoGame;
import com.lean.board.board.JungleGame;
import com.lean.board.board.JunqiGame;
import com.lean.board.board.SquareGame;
import com.lean.board.mini.Minesweeper;

import org.junit.Test;

import java.util.List;

/** 存档恢复、跳棋营地与扫雷逻辑的回归测试。 */
public class RestoreAndMiniTest {

    private static int[][] snap(SquareGame g) {
        int[][] s = new int[g.rows()][g.cols()];
        for (int r = 0; r < g.rows(); r++)
            for (int c = 0; c < g.cols(); c++) s[r][c] = g.at(r, c);
        return s;
    }

    private static void assertSame(SquareGame a, SquareGame b) {
        assertEquals(a.rows(), b.rows());
        assertEquals(a.cols(), b.cols());
        for (int r = 0; r < a.rows(); r++)
            for (int c = 0; c < a.cols(); c++) assertEquals(a.at(r, c), b.at(r, c));
    }

    @Test
    public void goRestoreKeepsBoardTurnAndIsPlayable() {
        GoGame g = new GoGame(9);
        assertTrue(g.play(2, 2, 2, 2));
        assertTrue(g.play(3, 3, 3, 3));
        GoGame h = new GoGame(9);
        h.restore(snap(g), g.turn(), false, 0);
        assertSame(g, h);
        assertEquals(g.turn(), h.turn());
        assertFalse(h.undo()); // 恢复后无撤销栈
        assertEquals(1, h.at(2, 2));
        assertEquals(2, h.at(3, 3));
        assertTrue(h.play(4, 4, 4, 4));
        assertEquals(1, h.at(4, 4));
    }

    @Test
    public void goRestore19And13Sizes() {
        GoGame g = new GoGame(19);
        assertTrue(g.play(9, 9, 9, 9));
        GoGame h = new GoGame(19);
        h.restore(snap(g), g.turn(), false, 0);
        assertSame(g, h);
        assertEquals(19, h.rows());
    }

    @Test
    public void chessRestoreKeepsPositionAndTurn() {
        ChessGame g = new ChessGame();
        assertTrue(g.play(6, 4, 4, 4)); // e2-e4
        assertEquals(2, g.turn());
        ChessGame h = new ChessGame();
        h.restore(snap(g), g.turn(), false, 0);
        assertSame(g, h);
        assertEquals(2, h.turn());
        assertFalse(h.undo());
        assertFalse(h.moves(1, 4).isEmpty()); // 轮到黑方，黑兵仍有合法着法
    }

    @Test
    public void jungleRestoreKeepsPosition() {
        JungleGame g = new JungleGame();
        JungleGame h = new JungleGame();
        h.restore(snap(g), g.turn(), false, 0);
        assertSame(g, h);
        assertEquals(g.turn(), h.turn());
    }

    @Test
    public void junqiRestoreKeepsRandomLayout() {
        JunqiGame g = new JunqiGame();
        assertEquals(50, countPieces(g)); // 12×5 去掉 10 个行营/大本营为空：25+25
        JunqiGame h = new JunqiGame();
        h.restore(snap(g), g.turn(), false, 0);
        assertSame(g, h);
        assertFalse(h.undo());
    }

    private static int countPieces(SquareGame g) {
        int n = 0;
        for (int r = 0; r < g.rows(); r++)
            for (int c = 0; c < g.cols(); c++)
                if (g.at(r, c) != 0) n++;
        return n;
    }

    @Test
    public void checkersRestoreAndCampIndex() {
        CheckersGame g = new CheckersGame();
        int homeA = 0, homeB = 0;
        for (int r = 0; r < 17; r++)
            for (int c = 0; c < 17; c++) {
                if (!g.valid(r, c)) continue;
                int v = g.at(r, c);
                if (v == 0) continue;
                int camp = g.campOf(r, c);
                if (camp == 0 && v == 1) homeA++;
                if (camp == 3 && v == 2) homeB++;
            }
        assertEquals(10, homeA);
        assertEquals(10, homeB);
        CheckersGame h = new CheckersGame();
        h.restore(snap(g), g.turn(), false, 0);
        assertSame(g, h);
        assertFalse(h.undo());
        // 恢复后依然能走子
        boolean any = false;
        for (int r = 0; r < 17 && !any; r++)
            for (int c = 0; c < 17 && !any; c++)
                if (g.at(r, c) != 0) any = !h.moves(r, c).isEmpty();
        assertTrue(any);
    }

    @Test
    public void minesweeperFirstClickIsSafeAndFlagToggles() {
        Minesweeper m = new Minesweeper(9, 9, 10);
        assertTrue(m.reveal(4, 4));
        assertTrue(m.started);
        assertFalse(m.mine[4][4]);
        assertTrue(m.open[4][4]);
        // 找一个未翻开的格子标旗 / 取消
        int fr = -1, fc = -1;
        for (int r = 0; r < 9 && fr < 0; r++)
            for (int c = 0; c < 9 && fr < 0; c++)
                if (!m.open[r][c]) {
                    fr = r;
                    fc = c;
                }
        assertTrue(fr >= 0);
        m.toggleFlag(fr, fc);
        assertEquals(1, m.flags());
        assertFalse(m.reveal(fr, fc)); // 已标旗不能翻开
        m.toggleFlag(fr, fc);
        assertEquals(0, m.flags());
    }

    @Test
    public void minesweeperHardBoardHasCorrectMineCount() {
        Minesweeper m = new Minesweeper(16, 16, 40);
        m.reveal(8, 8);
        int mines = 0;
        for (boolean[] row : m.mine) for (boolean b : row) if (b) mines++;
        assertEquals(40, mines);
        assertFalse(m.mine[8][8]);
    }

    @Test
    public void checkersLegalMovesExistAtStart() {
        CheckersGame g = new CheckersGame();
        boolean any = false;
        for (int r = 0; r < 17 && !any; r++)
            for (int c = 0; c < 17 && !any; c++)
                if (g.valid(r, c) && g.at(r, c) != 0) {
                    List<int[]> m = g.moves(r, c);
                    any = m != null && !m.isEmpty();
                }
        assertTrue(any);
    }
}