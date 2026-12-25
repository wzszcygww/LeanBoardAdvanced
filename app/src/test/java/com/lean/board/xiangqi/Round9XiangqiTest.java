package com.lean.board.xiangqi;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** r9 中国象棋：被将军检测与送将（走后己方仍被将）判定。 */
public class Round9XiangqiTest {

    private static XiangqiGame empty(int side) {
        XiangqiGame g = new XiangqiGame();
        Arrays.fill(g.board, 0);
        g.side = side;
        g.over = false;
        g.winner = -1;
        g.rebuildState();
        return g;
    }

    @Test
    public void detectsCheckAndRejectsSelfCheckMove() {
        XiangqiGame g = empty(XiangqiGame.RED);
        // 红帅 (9,4)，黑将 (0,3)，黑车 (1,4) 直线将军，红车 (6,4) 挡在中间
        g.board[9 * 9 + 4] = XiangqiGame.piece(XiangqiGame.KING, XiangqiGame.RED);
        g.board[0 * 9 + 3] = XiangqiGame.piece(XiangqiGame.KING, XiangqiGame.BLACK);
        g.board[1 * 9 + 4] = XiangqiGame.piece(XiangqiGame.ROOK, XiangqiGame.BLACK);
        g.board[6 * 9 + 4] = XiangqiGame.piece(XiangqiGame.ROOK, XiangqiGame.RED);
        g.rebuildState();
        assertFalse("有子挡住不应被将", g.inCheck(XiangqiGame.RED));
        assertTrue("红车横移离开第 4 列会露帅送将", g.wouldSelfCheck(6, 4, 6, 3));
        assertFalse("红车沿第 4 列走仍挡住", g.wouldSelfCheck(6, 4, 5, 4));

        // 去掉挡子：红方正在被将；随便走别的子（远处兵）仍是送将
        g.board[6 * 9 + 4] = 0;
        g.board[6 * 9 + 0] = XiangqiGame.piece(XiangqiGame.PAWN, XiangqiGame.RED);
        g.rebuildState();
        assertTrue(g.inCheck(XiangqiGame.RED));
        assertTrue("被将时走远处兵不解将也是非法送将", g.wouldSelfCheck(6, 0, 5, 0));
    }
}
