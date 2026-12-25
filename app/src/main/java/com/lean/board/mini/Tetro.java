package com.lean.board.mini;

import java.util.Random;

/** 俄罗斯方块引擎：10×20 场地、7-bag 随机、SRS 简化旋转 + 墙踢、消行计分。 */
public final class Tetro {

    public static final int W = 10, H = 20;

    /** 0 = 空，1..7 = 方块颜色索引。 */
    public final int[][] field = new int[H][W];

    public int px, py, rot, type;
    public int nextType;
    public int score, lines, level = 1;
    public boolean over;

    private int bagLeft;
    private final int[] bag = new int[7];
    private final Random rnd;

    /** 每块的 4 个格子坐标（x,y），box 尺寸 3，I 用 4，O 用 2。 */
    private static final int[][][] BASE = {
            {{0, 1}, {1, 1}, {2, 1}, {3, 1}},   // I
            {{0, 0}, {1, 0}, {0, 1}, {1, 1}},   // O
            {{1, 0}, {0, 1}, {1, 1}, {2, 1}},   // T
            {{1, 0}, {2, 0}, {0, 1}, {1, 1}},   // S
            {{0, 0}, {1, 0}, {1, 1}, {2, 1}},   // Z
            {{0, 0}, {0, 1}, {1, 1}, {2, 1}},   // J
            {{2, 0}, {0, 1}, {1, 1}, {2, 1}},   // L
    };
    private static final int[] BOX = {4, 2, 3, 3, 3, 3, 3};

    public Tetro(Random r) {
        rnd = r;
        newGame();
    }

    public void newGame() {
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) field[y][x] = 0;
        score = 0;
        lines = 0;
        level = 1;
        over = false;
        bagLeft = 0;
        nextType = pull();
        spawn();
    }

    private int pull() {
        if (bagLeft == 0) {
            for (int i = 0; i < 7; i++) bag[i] = i;
            for (int i = 6; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                int t = bag[i];
                bag[i] = bag[j];
                bag[j] = t;
            }
            bagLeft = 7;
        }
        return bag[--bagLeft];
    }

    private void spawn() {
        type = nextType;
        nextType = pull();
        rot = 0;
        px = type == 0 ? 3 : 3;
        py = type == 0 ? 0 : 0;
        if (collide(px, py, rot, type)) over = true;
    }

    private int[][] cells(int rotation, int t) {
        int n = BOX[t];
        int[][] out = new int[4][2];
        for (int i = 0; i < 4; i++) {
            int x = BASE[t][i][0], y = BASE[t][i][1];
            for (int k = 0; k < rotation; k++) {
                int nx = n - 1 - y, ny = x;
                x = nx;
                y = ny;
            }
            out[i][0] = x;
            out[i][1] = y;
        }
        // 归一化到左上角
        int minX = 9, minY = 9;
        for (int i = 0; i < 4; i++) {
            minX = Math.min(minX, out[i][0]);
            minY = Math.min(minY, out[i][1]);
        }
        for (int i = 0; i < 4; i++) {
            out[i][0] -= minX;
            out[i][1] -= minY;
        }
        return out;
    }

    public int[][] currentCells() {
        return cells(rot, type);
    }

    public int[][] cellsOf(int t, int rotation) {
        return cells(rotation, t);
    }

    private boolean collide(int ox, int oy, int rotation, int t) {
        int[][] cs = cells(rotation, t);
        for (int[] c : cs) {
            int x = ox + c[0], y = oy + c[1];
            if (x < 0 || x >= W || y >= H) return true;
            if (y >= 0 && field[y][x] != 0) return true;
        }
        return false;
    }

    public boolean move(int dx, int dy) {
        if (over) return false;
        if (collide(px + dx, py + dy, rot, type)) return false;
        px += dx;
        py += dy;
        return true;
    }

    public boolean rotate() {
        if (over) return false;
        int nr = (rot + 1) % 4;
        int[] kicks = {0, -1, 1, -2, 2};
        for (int k : kicks) {
            if (!collide(px + k, py, nr, type)) {
                px += k;
                rot = nr;
                return true;
            }
        }
        return false;
    }

    /** 硬降到底并按返回的落地行数加分。 */
    public int hardDrop() {
        int d = 0;
        while (move(0, 1)) d++;
        score += d * 2;
        lock();
        return d;
    }

    /** 下落一格；已到底则锁定。返回是否锁定。 */
    public boolean step() {
        if (over) return false;
        if (move(0, 1)) return false;
        lock();
        return true;
    }

    public int ghostY() {
        int y = py;
        while (!collide(px, y + 1, rot, type)) y++;
        return y;
    }

    private void lock() {
        int[][] cs = cells(rot, type);
        for (int[] c : cs) {
            int x = px + c[0], y = py + c[1];
            if (y >= 0 && y < H && x >= 0 && x < W) field[y][x] = type + 1;
        }
        int cleared = clearLines();
        if (cleared > 0) {
            int[] base = {0, 100, 300, 500, 800};
            score += base[Math.min(4, cleared)] * level;
            lines += cleared;
            level = 1 + lines / 10;
        }
        spawn();
    }

    private int clearLines() {
        int cleared = 0;
        for (int y = H - 1; y >= 0; y--) {
            boolean full = true;
            for (int x = 0; x < W; x++) {
                if (field[y][x] == 0) {
                    full = false;
                    break;
                }
            }
            if (full) {
                for (int yy = y; yy > 0; yy--) System.arraycopy(field[yy - 1], 0, field[yy], 0, W);
                for (int x = 0; x < W; x++) field[0][x] = 0;
                cleared++;
                y++;
            }
        }
        return cleared;
    }

    /** 每格下落的毫秒间隔，随等级加快。 */
    public long dropInterval() {
        int lv = Math.min(15, level);
        return (long) (800 * Math.pow(0.85, lv - 1));
    }

    public boolean occupied(int x, int y) {
        return x >= 0 && x < W && y >= 0 && y < H && field[y][x] != 0;
    }
}
