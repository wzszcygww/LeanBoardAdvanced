package com.lean.board.mini;

import java.util.ArrayDeque;
import java.util.Random;

/** 贪吃蛇（老人机经典）：网格定速、四向移动、单颗食物、吃到变长。 */
public final class Snake {

    public static final int W = 16, H = 22;

    public final ArrayDeque<int[]> body = new ArrayDeque<>();
    public int fx, fy;
    public int dir;          // 0=上 1=右 2=下 3=左
    private int pendingDir;
    public boolean dead;
    public int score;

    private final Random rnd;

    public Snake(Random r) {
        rnd = r;
        reset();
    }

    public void reset() {
        body.clear();
        // 横向起手（头朝右），上方与下方都有空间，玩家一进场地就有反应时间
        int cx = W / 2, cy = H / 2;
        body.addLast(new int[]{cx, cy});
        body.addLast(new int[]{cx - 1, cy});
        body.addLast(new int[]{cx - 2, cy});
        dir = 1;
        pendingDir = 1;
        dead = false;
        score = 0;
        placeFood();
    }

    public void turn(int d) {
        if (dead) return;
        if ((d + 2) % 4 == dir) return; // 不能 180° 掉头
        pendingDir = d;
    }

    /** 前进一格；返回 1 吃到食物、0 正常、-1 撞死。 */
    public int step() {
        if (dead) return -1;
        dir = pendingDir;
        int[] head = body.peekFirst();
        int nx = head[0], ny = head[1];
        switch (dir) {
            case 0:
                ny--;
                break;
            case 1:
                nx++;
                break;
            case 2:
                ny++;
                break;
            default:
                nx--;
                break;
        }
        if (nx < 0 || nx >= W || ny < 0 || ny >= H) {
            dead = true;
            return -1;
        }
        // 尾巴这一格本次会移开，除非吃到食物
        boolean eat = nx == fx && ny == fy;
        for (int[] p : body) {
            if (p[0] == nx && p[1] == ny) {
                int[] tail = body.peekLast();
                if (!eat && tail[0] == nx && tail[1] == ny) break;
                dead = true;
                return -1;
            }
        }
        body.addFirst(new int[]{nx, ny});
        if (eat) {
            score += 10;
            placeFood();
            return 1;
        }
        body.removeLast();
        return 0;
    }

    private void placeFood() {
        for (int tries = 0; tries < 400; tries++) {
            int x = rnd.nextInt(W), y = rnd.nextInt(H);
            boolean used = false;
            for (int[] p : body) {
                if (p[0] == x && p[1] == y) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                fx = x;
                fy = y;
                return;
            }
        }
    }

    /** 每步间隔，吃得越多越快。 */
    public long tickMs() {
        int speedUp = Math.min(180, score / 10 * 12);
        return Math.max(90, 320 - speedUp);
    }

    public String encode() {
        StringBuilder sb = new StringBuilder();
        sb.append(dir).append(';').append(pendingDir).append(';').append(fx).append(',').append(fy)
                .append(';').append(score).append(';');
        for (int[] p : body) sb.append(p[0]).append('.').append(p[1]).append(',');
        return sb.toString();
    }

    public boolean decode(String s) {
        if (s == null || !s.contains(";")) return false;
        try {
            String[] seg = s.split(";");
            dir = Integer.parseInt(seg[0]);
            pendingDir = Integer.parseInt(seg[1]);
            String[] f = seg[2].split(",");
            fx = Integer.parseInt(f[0]);
            fy = Integer.parseInt(f[1]);
            score = Integer.parseInt(seg[3]);
            body.clear();
            if (seg.length > 4 && !seg[4].isEmpty()) {
                for (String part : seg[4].split(",")) {
                    if (part.isEmpty()) continue;
                    String[] xy = part.split("\\.");
                    body.addLast(new int[]{Integer.parseInt(xy[0]), Integer.parseInt(xy[1])});
                }
            }
            dead = false;
            return !body.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }
}
