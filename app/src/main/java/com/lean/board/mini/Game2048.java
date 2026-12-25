package com.lean.board.mini;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 2048 纯逻辑，额外输出滑动/合并/生成信息供界面动画使用。 */
public class Game2048 {

    public static final int N = 4;

    public static final class Motion {
        public final int fr, fc, tr, tc, value;
        public final boolean merged;

        Motion(int fr, int fc, int tr, int tc, int value, boolean merged) {
            this.fr = fr;
            this.fc = fc;
            this.tr = tr;
            this.tc = tc;
            this.value = value;
            this.merged = merged;
        }
    }

    public int[][] g = new int[N][N];
    public int score = 0;
    public boolean won = false;
    public boolean over = false;
    public final List<Motion> lastMotions = new ArrayList<>();
    public final List<int[]> lastMerges = new ArrayList<>();
    public int lastSpawnR = -1, lastSpawnC = -1, lastSpawnValue = 0, lastScoreGain = 0;
    private final Random r = new Random();

    public Game2048() {
        spawn();
        spawn();
    }

    public void spawn() {
        List<int[]> empty = new ArrayList<>();
        for (int y = 0; y < N; y++)
            for (int x = 0; x < N; x++)
                if (g[y][x] == 0) empty.add(new int[]{y, x});
        if (empty.isEmpty()) return;
        int[] p = empty.get(r.nextInt(empty.size()));
        int value = r.nextInt(10) == 0 ? 4 : 2;
        g[p[0]][p[1]] = value;
        lastSpawnR = p[0];
        lastSpawnC = p[1];
        lastSpawnValue = value;
    }

    private int[] pos(int i, int j, int dir) {
        switch (dir) {
            case 0: return new int[]{i, j};
            case 1: return new int[]{i, N - 1 - j};
            case 2: return new int[]{j, i};
            default: return new int[]{N - 1 - j, i};
        }
    }

    /** dir 0=左 1=右 2=上 3=下。返回是否有变化。 */
    public boolean move(int dir) {
        if (over || dir < 0 || dir > 3) return false;
        lastMotions.clear();
        lastMerges.clear();
        lastSpawnR = lastSpawnC = -1;
        lastSpawnValue = 0;
        lastScoreGain = 0;
        int[][] next = new int[N][N];
        boolean changed = false;
        for (int i = 0; i < N; i++) {
            List<int[]> tiles = new ArrayList<>(); // {r,c,value}
            for (int j = 0; j < N; j++) {
                int[] p = pos(i, j, dir);
                if (g[p[0]][p[1]] != 0) tiles.add(new int[]{p[0], p[1], g[p[0]][p[1]]});
            }
            int source = 0, output = 0;
            while (source < tiles.size()) {
                int[] a = tiles.get(source);
                int[] dest = pos(i, output, dir);
                boolean merge = source + 1 < tiles.size() && a[2] == tiles.get(source + 1)[2];
                if (merge) {
                    int[] b = tiles.get(source + 1);
                    lastMotions.add(new Motion(a[0], a[1], dest[0], dest[1], a[2], true));
                    lastMotions.add(new Motion(b[0], b[1], dest[0], dest[1], b[2], true));
                    next[dest[0]][dest[1]] = a[2] * 2;
                    lastMerges.add(new int[]{dest[0], dest[1]});
                    lastScoreGain += a[2] * 2;
                    changed = true;
                    source += 2;
                } else {
                    lastMotions.add(new Motion(a[0], a[1], dest[0], dest[1], a[2], false));
                    next[dest[0]][dest[1]] = a[2];
                    if (a[0] != dest[0] || a[1] != dest[1]) changed = true;
                    source++;
                }
                output++;
            }
        }
        if (!changed) {
            lastMotions.clear();
            lastMerges.clear();
            return false;
        }
        g = next;
        score += lastScoreGain;
        spawn();
        if (!won) for (int[] row : g) for (int v : row) if (v >= 2048) won = true;
        over = !canMove();
        return true;
    }

    public boolean canMove() {
        for (int y = 0; y < N; y++)
            for (int x = 0; x < N; x++) {
                if (g[y][x] == 0) return true;
                if (x + 1 < N && g[y][x] == g[y][x + 1]) return true;
                if (y + 1 < N && g[y][x] == g[y + 1][x]) return true;
            }
        return false;
    }
}