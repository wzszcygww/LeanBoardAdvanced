package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.lean.board.mini.Game2048;

import org.junit.Test;

public class Game2048Test {

    private Game2048 board(int[][] values) {
        Game2048 g = new Game2048();
        g.g = values;
        g.score = 0;
        g.over = false;
        g.won = false;
        return g;
    }

    @Test
    public void mergeOncePerMove() {
        Game2048 g = board(new int[][]{{2, 2, 2, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}});
        assertTrue(g.move(0));
        assertEquals(4, g.g[0][0]);
        assertEquals(2, g.g[0][1]);
        assertEquals(4, g.lastScoreGain);
        assertEquals(1, g.lastMerges.size());
    }

    @Test
    public void twoPairsMergeIndependently() {
        Game2048 g = board(new int[][]{{2, 2, 2, 2}, {0, 0, 0, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}});
        assertTrue(g.move(0));
        assertEquals(4, g.g[0][0]);
        assertEquals(4, g.g[0][1]);
        assertEquals(8, g.lastScoreGain);
        assertEquals(2, g.lastMerges.size());
    }

    @Test
    public void rightMoveCoordinates() {
        Game2048 g = board(new int[][]{{2, 0, 0, 2}, {0, 0, 0, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}});
        assertTrue(g.move(1));
        assertEquals(4, g.g[0][3]);
        assertEquals(3, g.lastMerges.get(0)[1]);
    }

    @Test
    public void invalidMoveDoesNotSpawn() {
        Game2048 g = board(new int[][]{{2, 4, 8, 16}, {0, 0, 0, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}});
        assertFalse(g.move(0));
        assertEquals(-1, g.lastSpawnR);
        assertTrue(g.lastMotions.isEmpty());
    }

    @Test
    public void motionContainsOldAndNewPosition() {
        Game2048 g = board(new int[][]{{0, 2, 0, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}});
        assertTrue(g.move(0));
        assertEquals(1, g.lastMotions.size());
        Game2048.Motion m = g.lastMotions.get(0);
        assertEquals(1, m.fc);
        assertEquals(0, m.tc);
        assertEquals(2, m.value);
    }
}