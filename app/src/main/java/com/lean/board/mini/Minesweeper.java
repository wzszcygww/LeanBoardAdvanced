package com.lean.board.mini;

import java.util.Random;

/** 扫雷纯逻辑：首点保护、泛洪、标旗、胜负。 */
public class Minesweeper {

    public final int rows, cols, mines;
    public boolean[][] mine, open, flag;
    public int[][] adj;
    public boolean started = false;
    public boolean over = false;
    public boolean win = false;
    public int opened = 0;
    private final Random r = new Random();

    public Minesweeper(int rows, int cols, int mines) {
        this.rows = rows;
        this.cols = cols;
        this.mines = mines;
        mine = new boolean[rows][cols];
        open = new boolean[rows][cols];
        flag = new boolean[rows][cols];
        adj = new int[rows][cols];
    }

    /** 首次点击后布雷，保证首点及周围无雷。 */
    public void place(int sr, int sc) {
        int placed = 0;
        while (placed < mines) {
            int y = r.nextInt(rows), x = r.nextInt(cols);
            if (mine[y][x]) continue;
            if (Math.abs(y - sr) <= 1 && Math.abs(x - sc) <= 1) continue;
            mine[y][x] = true;
            placed++;
        }
        for (int y = 0; y < rows; y++)
            for (int x = 0; x < cols; x++) {
                int c = 0;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int ny = y + dy, nx = x + dx;
                        if (ny >= 0 && ny < rows && nx >= 0 && nx < cols && mine[ny][nx]) c++;
                    }
                adj[y][x] = c;
            }
        started = true;
    }

    public boolean reveal(int y, int x) {
        if (over || open[y][x] || flag[y][x]) return false;
        if (!started) place(y, x);
        if (mine[y][x]) {
            over = true;
            win = false;
            open[y][x] = true;
            return true;
        }
        flood(y, x);
        checkWin();
        return true;
    }

    private void flood(int y, int x) {
        if (y < 0 || y >= rows || x < 0 || x >= cols) return;
        if (open[y][x] || flag[y][x] || mine[y][x]) return;
        open[y][x] = true;
        opened++;
        if (adj[y][x] == 0)
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++)
                    flood(y + dy, x + dx);
    }

    public void toggleFlag(int y, int x) {
        if (over || open[y][x]) return;
        flag[y][x] = !flag[y][x];
    }

    private void checkWin() {
        if (opened == rows * cols - mines) {
            over = true;
            win = true;
        }
    }

    public int flags() {
        int c = 0;
        for (boolean[] row : flag) for (boolean b : row) if (b) c++;
        return c;
    }
}