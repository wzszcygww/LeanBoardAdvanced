package com.lean.board.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * r12 回归：跳棋「隔空跳（可连跳）」的连跳搜索没有把起跳格腾空，
 * 导致第二跳之后的支点可能落在“自己刚才离开的原格（幽灵支点）”上，
 * 从而跳出规则之外的落点（用户截图：蓝棋 (10,7) 一路跳到 (8,5)，位移不是任何棋格方向的整数倍）。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class Round12Test {

    /** 截图局面：坐标 (rr,q) → grid[rr+8][q+8]。红=1 在上方，蓝=2（AI）；红刚走完，轮到蓝。 */
    static int[][] screenshotBoard() {
        int[][] red = {{8, -4}, {7, -4}, {6, -3}, {5, -1}, {4, 2}, {4, 0}, {3, 0}, {3, -5}, {2, 0}, {0, -2}};
        int[][] blue = {{2, -1}, {-3, 0}, {-5, 4}, {-5, 3}, {-5, 1}, {-6, 3}, {-6, 2}, {-6, 4}, {-7, 3}, {-7, 4}};
        int[][] b = new int[17][17];
        for (int[] p : red) b[p[0] + 8][p[1] + 8] = 1;
        for (int[] p : blue) b[p[0] + 8][p[1] + 8] = 2;
        return b;
    }

    private static boolean has(List<int[]> ms, int fr, int fc, int tr, int tc) {
        for (int[] m : ms)
            if (m[0] == fr && m[1] == fc && m[2] == tr && m[3] == tc) return true;
        return false;
    }

    private static Set<Long> endpoints(List<int[]> ms) {
        Set<Long> s = new HashSet<>();
        for (int[] m : ms) s.add(((long) m[2] << 8) | m[3]);
        return s;
    }

    /**
     * 截图那一步：蓝棋在 (10,7)（即 rr=2,q=-1），不能借自己的原格当支点连跳到 (8,5)。
     * 原 bug 路径：(10,7)→(10,9)[越 (10,8)]→(12,7)[越 (11,8)]→(8,7)[越 已腾空的 (10,7)!]→(8,5)[越 (8,6)]。
     */
    @Test
    public void checkersFlyingJumpCannotUseOwnOriginAsPivot() {
        CheckersGame g = new CheckersGame();
        g.setRule(2);
        int[][] b = screenshotBoard();
        g.restore(b, 2, false, 0); // 轮到蓝（AI）
        List<int[]> ms = g.moves(10, 7);
        assertFalse("不得越过自己刚离开的原格 (10,7) 落到 (8,5)", has(ms, 10, 7, 8, 5));
        assertFalse("不得把原格当支点落到 (8,7)", has(ms, 10, 7, 8, 7));

        // 真实可跳的落点：(10,9)、(12,7)、(12,9)、(12,11)（均为合法的一跳/连跳终点），另加 5 个相邻单步
        Set<Long> ends = endpoints(ms);
        assertEquals(9, ends.size());
        assertTrue(has(ms, 10, 7, 10, 9));   // 越红子 (10,8)
        assertTrue(has(ms, 10, 7, 12, 7));   // 再越红子 (11,8)
        assertTrue(has(ms, 10, 7, 12, 9));   // 再越红子 (12,8)
        assertTrue(has(ms, 10, 7, 12, 11));  // 再越红子 (12,10)

        // 生成着法不能把棋盘上的棋子改掉（原格必须恢复）
        assertEquals(2, g.at(10, 7));
        assertEquals(1, g.at(10, 8));
    }

    /** 修复后：连跳仍能用真实存在的棋子作支点（同一局面，蓝棋的合法连跳链不应被误伤）。 */
    @Test
    public void checkersFlyingJumpChainsThroughRealPiecesStillWork() {
        CheckersGame g = new CheckersGame();
        g.setRule(2);
        g.restore(screenshotBoard(), 2, false, 0);
        List<int[]> ms = g.moves(10, 7);
        assertTrue("越 (10,8) 红子 → (10,9)", has(ms, 10, 7, 10, 9));
        assertTrue("越 (11,8) 红子 → (12,7)", has(ms, 10, 7, 12, 7));
        assertTrue("越 (12,8) 红子 → (12,9)", has(ms, 10, 7, 12, 9));
        assertTrue("越 (12,10) 红子 → (12,11)", has(ms, 10, 7, 12, 11));
    }

    /** 用独立实现的“真实规则”（每跳时支点必须是场上真实棋子）暴力枚举，校验引擎给出的所有落点都合法。 */
    @Test
    public void checkersFlyingJumpMovesAllLegalByIndependentOracle() {
        CheckersGame g = new CheckersGame();
        g.setRule(2);
        int[][] b = screenshotBoard();
        g.restore(b, 2, false, 0);
        Set<Long> oracle = oracleFlyingJump(10, 7, b, 2, 0);
        Set<Long> engine = endpoints(g.moves(10, 7));
        assertEquals(oracle, engine);
    }

    /** 修复后 AI 在截图局面中给出的着法必须是合法着法（不能出现“幽灵支点”式跳跃）。 */
    @Test
    public void checkersAiMoveInScreenshotPositionIsLegal() {
        CheckersGame g = new CheckersGame();
        g.setRule(2);
        g.setDifficulty(2);
        g.restore(screenshotBoard(), 2, false, 0);
        Set<Long> legal = oracleFlyingJump(10, 7, screenshotBoard(), 2, 0);
        // 除该子外其它蓝子的合法着法也收集进来（AI 可能走别的子）
        Set<Long> allLegal = new HashSet<>();
        for (int r = 0; r < 17; r++)
            for (int c = 0; c < 17; c++)
                if (screenshotBoard()[r][c] == 2) allLegal.addAll(endpoints(g.moves(r, c)));
        int[] m = g.ai();
        assertNotNull(m);
        long key = ((long) m[2] << 8) | m[3];
        assertTrue("AI 着法必须是合法着法", allLegal.contains(key));
        assertTrue(g.play(m[0], m[1], m[2], m[3]));
        assertTrue(legal.size() >= 4);
    }

    /** 独立规则枚举：站在 (rr,q) 起点，DFS 连跳；每跳先把起点从棋盘拿掉。 */
    private static Set<Long> oracleFlyingJump(int r, int c, int[][] src, int side, int targetCamp) {
        int[][] g = new int[17][17];
        for (int i = 0; i < 17; i++) g[i] = src[i].clone();
        g[r][c] = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, -1}, {-1, 1}}; // {dq, dr}
        Set<Long> ends = new HashSet<>();
        boolean inTarget = campOf(r, c) == targetCamp;
        for (int[] d : dirs) {
            int nr = r + d[1], nc = c + d[0];
            if (nr < 0 || nr > 16 || nc < 0 || nc > 16 || !isHole(nr, nc) || g[nr][nc] != 0) continue;
            if (inTarget && campOf(nr, nc) != targetCamp) continue;
            ends.add(((long) nr << 8) | nc);
        }
        boolean[][] seen = new boolean[17][17];
        seen[r][c] = true;
        java.util.ArrayDeque<int[]> stack = new java.util.ArrayDeque<>();
        stack.push(new int[]{r, c});
        while (!stack.isEmpty()) {
            int[] cur = stack.pop();
            boolean curIn = campOf(cur[0], cur[1]) == targetCamp;
            for (int[] d : dirs) {
                int step = 1;
                int mr = cur[0] + d[1], mc = cur[1] + d[0];
                while (mr >= 0 && mr < 17 && mc >= 0 && mc < 17 && g[mr][mc] == 0 && isHole(mr, mc)) {
                    step++;
                    mr += d[1];
                    mc += d[0];
                }
                if (mr < 0 || mr > 16 || mc < 0 || mc > 16 || !isHole(mr, mc) || g[mr][mc] == 0) continue;
                int nr = cur[0] + 2 * step * d[1], nc = cur[1] + 2 * step * d[0];
                if (nr < 0 || nr > 16 || nc < 0 || nc > 16 || !isHole(nr, nc) || g[nr][nc] != 0) continue;
                boolean clear = true;
                for (int k = step + 1; k < 2 * step; k++) {
                    int tr = cur[0] + k * d[1], tc = cur[1] + k * d[0];
                    if (tr < 0 || tr > 16 || tc < 0 || tc > 16 || !isHole(tr, tc) || g[tr][tc] != 0) {
                        clear = false;
                        break;
                    }
                }
                if (!clear) continue;
                boolean landIn = campOf(nr, nc) == targetCamp;
                if (curIn && !landIn) continue;
                if (seen[nr][nc]) continue;
                seen[nr][nc] = true;
                ends.add(((long) nr << 8) | nc);
                stack.push(new int[]{nr, nc});
            }
        }
        return ends;
    }

    private static final int[][] HOME1 = {{-4, 5}, {-3, 5}, {-2, 5}, {-1, 5}, {-4, 6}, {-3, 6}, {-2, 6}, {-4, 7}, {-3, 7}, {-4, 8}};

    private static int campOf(int r, int c) {
        int rr = r - 8, q = c - 8;
        if (Math.abs(q + rr) <= 4 && Math.abs(q) <= 4 && Math.abs(rr) <= 4) return -1;
        for (int k = 0; k < 6; k++) {
            for (int[] p : HOME1) {
                int hq = p[0], hr = p[1];
                for (int n = 0; n < k; n++) {
                    int t = hq;
                    hq = -hr;
                    hr = t + hr;
                }
                if (hq == q && hr == rr) return k;
            }
        }
        return -2;
    }

    private static boolean isHole(int r, int c) {
        return campOf(r, c) != -2;
    }
}