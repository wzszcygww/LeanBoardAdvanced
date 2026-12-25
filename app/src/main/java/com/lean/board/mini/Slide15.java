package com.lean.board.mini;

import java.util.Random;

/** 数字华容道：n×n 滑块（0 表示空位），打乱用合法走步保证一定可解。 */
public final class Slide15 {

    public int n = 4;
    public final int[] cells = new int[25];
    public int blank;

    public Slide15(int n) {
        reset(n);
    }

    public void reset(int size) {
        n = size;
        for (int i = 0; i < n * n - 1; i++) cells[i] = i + 1;
        cells[n * n - 1] = 0;
        blank = n * n - 1;
    }

    /** 从完成态随机走 steps 步，保证可解（不会出现无解奇偶性）。 */
    public void shuffle(Random rnd, int steps) {
        int prev = -1;
        for (int i = 0; i < steps; i++) {
            int[] nb = neighbors(blank);
            int pick;
            do {
                pick = nb[rnd.nextInt(nb.length)];
            } while (pick == prev);
            prev = blank;
            swap(pick);
        }
        if (solved()) shuffle(rnd, 20);
    }

    public int[] neighbors(int idx) {
        int r = idx / n, c = idx % n;
        int cnt = 0;
        int[] tmp = new int[4];
        if (r > 0) tmp[cnt++] = idx - n;
        if (r < n - 1) tmp[cnt++] = idx + n;
        if (c > 0) tmp[cnt++] = idx - 1;
        if (c < n - 1) tmp[cnt++] = idx + 1;
        int[] out = new int[cnt];
        System.arraycopy(tmp, 0, out, 0, cnt);
        return out;
    }

    public boolean canMove(int idx) {
        for (int nb : neighbors(blank)) if (nb == idx) return true;
        return false;
    }

    /** 返回 true 表示这一步合法并已移动。 */
    public boolean move(int idx) {
        if (!canMove(idx)) return false;
        swap(idx);
        return true;
    }

    private void swap(int idx) {
        cells[blank] = cells[idx];
        cells[idx] = 0;
        blank = idx;
    }

    public boolean solved() {
        for (int i = 0; i < n * n - 1; i++) if (cells[i] != i + 1) return false;
        return cells[n * n - 1] == 0;
    }

    public String encode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n * n; i++) sb.append((char) ('A' + cells[i]));
        return sb.toString();
    }

    public boolean decode(String s, int size) {
        if (s == null || s.length() != size * size) return false;
        reset(size);
        for (int i = 0; i < size * size; i++) {
            int v = s.charAt(i) - 'A';
            if (v < 0 || v >= size * size) return false;
            cells[i] = v;
            if (v == 0) blank = i;
        }
        return true;
    }
}
