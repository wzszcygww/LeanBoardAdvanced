package com.lean.board.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.lean.board.ddz.DdzEngine;
import com.lean.board.ddz.DdzHint;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** r22：斗地主提示（DdzHint）返回的牌必须合法且能压过上家。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class Round22DdzTest {

    private static List<Integer> list(int... a) {
        List<Integer> l = new ArrayList<>();
        for (int x : a) l.add(x);
        return l;
    }

    private static int[] arr(int... a) {
        return a;
    }

    @Test
    public void singleBeatsWithLowestBigger() {
        int[] pick = DdzHint.pick(arr(3, 5, 9), arr(4));
        assertNotNull(pick);
        assertEquals(1, pick.length);
        assertEquals(5, pick[0]);
    }

    @Test
    public void pairBeats() {
        int[] pick = DdzHint.pick(arr(5, 5, 7, 7), arr(4, 4));
        assertNotNull(pick);
        assertEquals(2, pick.length);
        assertEquals(5, pick[0]);
        assertEquals(5, pick[1]);
    }

    @Test
    public void tripleWithOneAttachesSmallest() {
        int[] pick = DdzHint.pick(arr(3, 6, 6, 6), arr(4, 5, 5, 5));
        assertNotNull(pick);
        assertEquals(4, pick.length);
        DdzEngine.Combo c = DdzEngine.parse(list(pick));
        assertNotNull(c);
        assertEquals(DdzEngine.T_TRIPLE1, c.type);
        assertEquals(6, c.rank);
    }

    @Test
    public void straightMustBeLongerRank() {
        // 上家 4~8，手上 3~7 压不过（最大点数 7 < 8）
        assertNull(DdzHint.pick(arr(3, 4, 5, 6, 7), arr(4, 5, 6, 7, 8)));
        // 手上 5~9 可以压
        int[] pick = DdzHint.pick(arr(5, 6, 7, 8, 9), arr(4, 5, 6, 7, 8));
        assertNotNull(pick);
        assertEquals(5, pick.length);
    }

    @Test
    public void pairSequenceBeats() {
        int[] pick = DdzHint.pick(arr(5, 5, 6, 6, 7, 7), arr(3, 3, 4, 4, 5, 5));
        assertNotNull(pick);
        assertEquals(6, pick.length);
        DdzEngine.Combo c = DdzEngine.parse(list(pick));
        assertNotNull(c);
        assertEquals(DdzEngine.T_PAIRSEQ, c.type);
    }

    @Test
    public void planeWithWingsBeats() {
        // 上家 444555 + 两张散牌
        int[] pick = DdzHint.pick(arr(3, 6, 6, 6, 7, 7, 7, 8), arr(4, 4, 4, 5, 5, 5, 9, 10));
        assertNotNull(pick);
        assertEquals(8, pick.length);
        DdzEngine.Combo c = DdzEngine.parse(list(pick));
        assertNotNull(c);
        assertEquals(DdzEngine.T_PLANE1, c.type);
        assertEquals(7, c.rank);
    }

    @Test
    public void bombUsedOnlyAsFallback() {
        // 上家是顺子，手上只剩一个炸弹：只能炸
        int[] pick = DdzHint.pick(arr(9, 9, 9, 9), arr(3, 4, 5, 6, 7));
        assertNotNull(pick);
        assertEquals(4, pick.length);
        assertEquals(DdzEngine.T_BOMB, DdzEngine.parse(list(pick)).type);
        // 有同型能压时不出炸弹，也不会去拆它
        int[] better = DdzHint.pick(arr(9, 9, 9, 9, 7, 7), arr(5, 5));
        assertNotNull(better);
        assertEquals(DdzEngine.T_PAIR, DdzEngine.parse(list(better)).type);
        assertEquals(7, better[0]);
        int[] single = DdzHint.pick(arr(9, 9, 9, 9), arr(5));
        assertNotNull(single);
        assertEquals(1, single.length);
    }

    @Test
    public void rocketBeatsEverything() {
        int[] pick = DdzHint.pick(arr(16, 17), arr(15, 15, 15, 15));
        assertNotNull(pick);
        assertEquals(DdzEngine.T_ROCKET, DdzEngine.parse(list(pick)).type);
    }

    @Test
    public void leadPlaysWholeHandWhenPossible() {
        int[] pick = DdzHint.pick(arr(3, 3), null);
        assertNotNull(pick);
        assertEquals(2, pick.length);
        int[] single = DdzHint.pick(arr(3, 4), null);
        assertNotNull(single);
        assertEquals(1, single.length);
        assertEquals(3, single[0]);
    }

    @Test
    public void everyHintIsLegalAndBeats() {
        int[][] hands = {
                {3, 4, 5, 6, 7, 8, 9, 9, 10, 11, 12, 13, 14, 15, 16, 17, 3},
                {3, 3, 4, 4, 5, 5, 6, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15},
                {6, 6, 6, 7, 7, 7, 8, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12},
        };
        int[][] lasts = {
                {3}, {3, 3}, {4, 4, 4}, {4, 4, 4, 5}, {4, 4, 4, 5, 5},
                {3, 4, 5, 6, 7}, {3, 3, 4, 4, 5, 5}, {4, 4, 4, 5, 5, 5},
                {4, 4, 4, 5, 5, 5, 8, 9}, {4, 4, 4, 5, 5, 5, 8, 8, 9, 9},
                {12}, {14, 14},
        };
        for (int[] h : hands) {
            for (int[] l : lasts) {
                int[] pick = DdzHint.pick(h, l);
                if (pick == null) continue;
                DdzEngine.Combo c = DdzEngine.parse(list(pick));
                assertNotNull("提示的牌不是合法牌型: " + java.util.Arrays.toString(pick), c);
                assertTrue("提示的牌压不过上家: " + java.util.Arrays.toString(pick), c.beats(DdzEngine.parse(list(l))));
                // 提示的牌必须都在手上
                List<Integer> pool = list(h);
                for (int r : pick) {
                    assertTrue("提示用了手上没有的牌", pool.remove(Integer.valueOf(r)));
                }
            }
        }
    }
}
