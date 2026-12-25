package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.lean.board.ddz.DdzEngine;

import org.junit.Test;

import java.util.Arrays;

public class DdzEngineTest {

    private DdzEngine.Combo p(Integer... c) {
        return DdzEngine.parse(Arrays.asList(c));
    }

    @Test
    public void types() {
        assertEquals(DdzEngine.T_SINGLE, p(3).type);
        assertEquals(DdzEngine.T_PAIR, p(3, 3).type);
        assertEquals(DdzEngine.T_TRIPLE, p(3, 3, 3).type);
        assertEquals(DdzEngine.T_TRIPLE1, p(3, 3, 3, 4).type);
        assertEquals(DdzEngine.T_TRIPLE2, p(3, 3, 3, 4, 4).type);
        assertEquals(DdzEngine.T_STRAIGHT, p(3, 4, 5, 6, 7).type);
        assertEquals(DdzEngine.T_PAIRSEQ, p(3, 3, 4, 4, 5, 5).type);
        assertEquals(DdzEngine.T_BOMB, p(3, 3, 3, 3).type);
        assertEquals(DdzEngine.T_ROCKET, p(16, 17).type);
        assertEquals(DdzEngine.T_FOUR2, p(3, 3, 3, 3, 4, 5).type);
        assertNull(p(3, 4));
    }

    @Test
    public void straightNoTwo() {
        assertNull(p(11, 12, 13, 14, 15)); // 含2 不成顺
    }

    @Test
    public void beats() {
        assertTrue(p(4).beats(p(3)));
        assertFalse(p(3).beats(p(4)));
        assertTrue(p(3, 3, 3, 3).beats(p(14)));
        assertTrue(p(16, 17).beats(p(3, 3, 3, 3)));
        assertFalse(p(3, 3, 3, 3).beats(p(16, 17)));
        assertTrue(p(4, 4, 4, 4).beats(p(3, 3, 3, 3)));
        assertFalse(p(4).beats(p(3, 3))); // 型不同
    }

    @Test
    public void score() {
        int[] s = DdzEngine.score(0, true, 1, 4);
        assertEquals(8, s[0]);
        assertEquals(-4, s[1]);
        assertEquals(-4, s[2]);
        int[] l = DdzEngine.score(0, false, 1, 4);
        assertEquals(-8, l[0]);
        assertEquals(4, l[1]);
    }

    @Test
    public void deck54() {
        assertEquals(54, DdzEngine.newDeck().size());
    }
}