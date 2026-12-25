package com.lean.board.mini;

import java.util.Random;

/**
 * 数独：随机满盘生成 -> 逐格挖洞并保证唯一解 -> 位掩码快速计数求解。
 * 难度只影响挖洞目标数（36 / 46 / 54），挖不满就停在唯一解允许的最多洞数。
 */
public final class Sudoku {

    public final int[] cells = new int[81];
    public final int[] notes = new int[81];
    public final boolean[] given = new boolean[81];
    public final int[] solution = new int[81];
    public int difficulty;

    private final int[] row = new int[9];
    private final int[] col = new int[9];
    private final int[] box = new int[9];

    public static Sudoku create(int difficulty, Random rnd) {
        Sudoku s = new Sudoku();
        s.difficulty = difficulty;
        int[] g = new int[81];
        s.clearMasks();
        s.fill(g, 0, rnd);
        System.arraycopy(g, 0, s.solution, 0, 81);
        int holes = difficulty <= 0 ? 36 : difficulty == 1 ? 46 : 54;
        int[] order = new int[81];
        for (int i = 0; i < 81; i++) order[i] = i;
        for (int i = 80; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        int removed = 0;
        for (int i = 0; i < 81 && removed < holes; i++) {
            int pos = order[i];
            int keep = g[pos];
            if (keep == 0) continue;
            g[pos] = 0;
            if (count(g, 2) != 1) {
                g[pos] = keep;
            } else {
                removed++;
            }
        }
        System.arraycopy(g, 0, s.cells, 0, 81);
        for (int i = 0; i < 81; i++) s.given[i] = s.cells[i] != 0;
        return s;
    }

    private void clearMasks() {
        for (int i = 0; i < 9; i++) {
            row[i] = 0;
            col[i] = 0;
            box[i] = 0;
        }
    }

    private boolean fill(int[] g, int pos, Random rnd) {
        if (pos == 81) return true;
        int r = pos / 9, c = pos % 9, b = (r / 3) * 3 + c / 3;
        int used = row[r] | col[c] | box[b];
        int[] cand = new int[9];
        int n = 0;
        for (int v = 1; v <= 9; v++) if ((used & (1 << (v - 1))) == 0) cand[n++] = v;
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = cand[i];
            cand[i] = cand[j];
            cand[j] = t;
        }
        for (int i = 0; i < n; i++) {
            int v = cand[i], bit = 1 << (v - 1);
            g[pos] = v;
            row[r] |= bit;
            col[c] |= bit;
            box[b] |= bit;
            if (fill(g, pos + 1, rnd)) return true;
            g[pos] = 0;
            row[r] &= ~bit;
            col[c] &= ~bit;
            box[b] &= ~bit;
        }
        return false;
    }

    /** 数解个数，最多数到 limit 就停；scratch 只是复用数组避免反复分配。 */
    private static int count(int[] g, int limit) {
        int[] r = new int[9], c = new int[9], b = new int[9];
        for (int i = 0; i < 81; i++) {
            int v = g[i];
            if (v == 0) continue;
            int bit = 1 << (v - 1);
            int rr = i / 9, cc = i % 9, bb = (rr / 3) * 3 + cc / 3;
            r[rr] |= bit;
            c[cc] |= bit;
            b[bb] |= bit;
        }
        int[] found = new int[]{0};
        solve(g, r, c, b, limit, found);
        return found[0];
    }

    private static void solve(int[] g, int[] r, int[] c, int[] b, int limit, int[] found) {
        int best = -1, bestMask = 0, bestCount = 10;
        for (int i = 0; i < 81; i++) {
            if (g[i] != 0) continue;
            int rr = i / 9, cc = i % 9, bb = (rr / 3) * 3 + cc / 3;
            int avail = (~(r[rr] | c[cc] | b[bb])) & 0x1FF;
            int cnt = Integer.bitCount(avail);
            if (cnt == 0) return;
            if (cnt < bestCount) {
                bestCount = cnt;
                best = i;
                bestMask = avail;
                if (cnt == 1) break;
            }
        }
        if (best < 0) {
            found[0]++;
            return;
        }
        int rr = best / 9, cc = best % 9, bb = (rr / 3) * 3 + cc / 3;
        for (int v = 1; v <= 9; v++) {
            int bit = 1 << (v - 1);
            if ((bestMask & bit) == 0) continue;
            g[best] = v;
            r[rr] |= bit;
            c[cc] |= bit;
            b[bb] |= bit;
            solve(g, r, c, b, limit, found);
            g[best] = 0;
            r[rr] &= ~bit;
            c[cc] &= ~bit;
            b[bb] &= ~bit;
            if (found[0] >= limit) return;
        }
    }

    public boolean isConflict(int idx) {
        int v = cells[idx];
        if (v == 0) return false;
        int r = idx / 9, c = idx % 9;
        for (int i = 0; i < 81; i++) {
            if (i == idx || cells[i] != v) continue;
            int rr = i / 9, cc = i % 9;
            boolean sameBox = (rr / 3 == r / 3) && (cc / 3 == c / 3);
            if (rr == r || cc == c || sameBox) return true;
        }
        return false;
    }

    public boolean solved() {
        for (int i = 0; i < 81; i++) if (cells[i] != solution[i]) return false;
        return true;
    }

    public int emptyCount() {
        int n = 0;
        for (int i = 0; i < 81; i++) if (cells[i] == 0) n++;
        return n;
    }

    public int filledCount() {
        return 81 - emptyCount();
    }

    /** 找第一个空格提示，返回填入的下标，没有则 -1。 */
    public int revealHint() {
        int first = -1;
        for (int i = 0; i < 81; i++) {
            if (cells[i] == 0) {
                if (first < 0) first = i;
            } else if (cells[i] != solution[i] && !given[i]) {
                cells[i] = solution[i];
                notes[i] = 0;
                return i;
            }
        }
        if (first >= 0) {
            cells[first] = solution[first];
            notes[first] = 0;
            return first;
        }
        return -1;
    }

    /** 供测试/校验用：统计解的数量，最多数到 limit。 */
    public static int countSolutions(int[] grid, int limit) {
        int[] g = grid.clone();
        return count(g, limit);
    }
}
