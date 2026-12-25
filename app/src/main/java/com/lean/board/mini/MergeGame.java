package com.lean.board.mini;

import java.util.ArrayList;
import java.util.Random;

/** 合成大西瓜：圆刚体物理（重力/碰撞/阻尼）+ 同级合并升级。世界坐标 1000×1500。 */
public final class MergeGame {

    public static final float CW = 1000f, CH = 1500f;
    public static final int MAX_LEVEL = 10;
    /** 11 级水果半径（葡萄→西瓜）。 */
    public static final float[] R = {28, 36, 46, 58, 73, 89, 107, 129, 153, 181, 216};
    /** 合并到第 n 级的得分。 */
    public static final int[] SCORE = {1, 3, 6, 10, 15, 21, 28, 36, 45, 55};
    private static final float G = 2600f;
    private static final float LINE_Y = 190f;
    /** 碰撞恢复系数：球-球 / 墙 / 地面。越高越弹，手感更接近原版合成大西瓜。 */
    private static final float E_BALL = 0.62f;
    private static final float E_WALL = 0.68f;
    private static final float E_FLOOR = 0.60f;
    /** 合并容差（世界单位）：碰撞解算会把球刚好推到相切，留一点余量保证贴住必合。 */
    private static final float MERGE_SLOP = 3.5f;

    public static class Ball {
        public float x, y, vx, vy, pop;
        public int lv;

        public float r() {
            return R[lv] * (1f + 0.28f * pop);
        }
    }

    public final ArrayList<Ball> balls = new ArrayList<>();
    public int score, bestLv, merges;
    public boolean over;
    public int holdLv;
    public float holdX = CW / 2f;

    private final Random rnd;
    private float overTime = 0f;

    public MergeGame(Random r) {
        rnd = r;
        reset();
    }

    public void reset() {
        balls.clear();
        score = 0;
        bestLv = 0;
        merges = 0;
        over = false;
        overTime = 0;
        holdX = CW / 2f;
        holdLv = 0;
        next();
    }

    private void next() {
        holdLv = rnd.nextInt(5); // 只出前五级
        holdX = CW / 2f;
    }

    public float lineY() {
        return LINE_Y;
    }

    public boolean canMoveHold(float x) {
        float r = R[holdLv];
        return x >= r && x <= CW - r;
    }

    public void moveHold(float x) {
        float r = R[holdLv];
        holdX = Math.max(r, Math.min(CW - r, x));
    }

    /** 落下一颗；返回新球。 */
    public Ball drop() {
        if (over) return null;
        Ball b = new Ball();
        b.lv = holdLv;
        b.x = holdX;
        b.y = R[holdLv] + 8;
        b.vy = 120;
        balls.add(b);
        next();
        return b;
    }

    public void update(float dt) {
        if (over) return;
        int steps = 4;
        float h = dt / steps;
        for (int i = 0; i < steps; i++) substep(h);
        for (Ball b : balls) if (b.pop > 0) b.pop = Math.max(0f, b.pop - dt * 3.2f);
        checkOver(dt);
    }

    private void substep(float dt) {
        mergePass();
        for (Ball b : balls) {
            b.vy += G * dt;
            b.vx *= 0.9995f;
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            float r = R[b.lv];
            if (b.x - r < 0) {
                b.x = r;
                b.vx = Math.abs(b.vx) * E_WALL;
            } else if (b.x + r > CW) {
                b.x = CW - r;
                b.vx = -Math.abs(b.vx) * E_WALL;
            }
            if (b.y + r > CH) {
                b.y = CH - r;
                if (b.vy > 0) b.vy = -b.vy * E_FLOOR;
                b.vx *= 0.985f;
                if (Math.abs(b.vy) < 26) b.vy = 0;
            }
        }
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < balls.size(); i++) {
                for (int j = i + 1; j < balls.size(); j++) {
                    solve(balls.get(i), balls.get(j), pass == 0);
                }
            }
        }
        clampAll();
        mergePass();
    }

    /** 碰撞解算可能把球挤到墙外，这里统一收回来。 */
    private void clampAll() {
        for (Ball b : balls) {
            float r = R[b.lv];
            if (b.x < r) {
                b.x = r;
                if (b.vx < 0) b.vx = 0;
            } else if (b.x > CW - r) {
                b.x = CW - r;
                if (b.vx > 0) b.vx = 0;
            }
            if (b.y > CH - r) {
                b.y = CH - r;
                if (b.vy > 0) b.vy = 0;
            }
        }
    }

    /** 同级接触就合并；合并后重新扫描（可能有连锁）。 */
    private void mergePass() {
        boolean again = true;
        while (again) {
            again = false;
            outer:
            for (int i = 0; i < balls.size(); i++) {
                for (int j = i + 1; j < balls.size(); j++) {
                    Ball a = balls.get(i), b = balls.get(j);
                    if (a.lv != b.lv || a.lv >= MAX_LEVEL) continue;
                    float dx = b.x - a.x, dy = b.y - a.y;
                    float rr = R[a.lv] + R[b.lv] + MERGE_SLOP;
                    if (dx * dx + dy * dy <= rr * rr) {
                        merge(a, b);
                        again = true;
                        break outer;
                    }
                }
            }
        }
    }

    private void solve(Ball a, Ball b, boolean allowImpulse) {
        float dx = b.x - a.x, dy = b.y - a.y;
        float rr = R[a.lv] + R[b.lv];
        float d2 = dx * dx + dy * dy;
        if (d2 >= rr * rr || d2 < 1e-4f) return;
        float d = (float) Math.sqrt(d2);
        float nx = dx / d, ny = dy / d;
        float ma = R[a.lv] * R[a.lv], mb = R[b.lv] * R[b.lv];
        float tm = ma + mb;
        float push = (rr - d) * 0.55f;
        a.x -= nx * push * (mb / tm);
        a.y -= ny * push * (mb / tm);
        b.x += nx * push * (ma / tm);
        b.y += ny * push * (ma / tm);
        if (!allowImpulse) return;
        float rvx = b.vx - a.vx, rvy = b.vy - a.vy;
        float vn = rvx * nx + rvy * ny;
        if (vn > 0) return;
        float jImp = -(1 + E_BALL) * vn / (1f / ma + 1f / mb);
        a.vx -= jImp * nx / ma;
        a.vy -= jImp * ny / ma;
        b.vx += jImp * nx / mb;
        b.vy += jImp * ny / mb;
        // 切向摩擦，减少抖动
        float tx = -ny, ty = nx;
        float vt = (b.vx - a.vx) * tx + (b.vy - a.vy) * ty;
        a.vx += vt * 0.03f * tx;
        a.vy += vt * 0.03f * ty;
        b.vx -= vt * 0.03f * tx;
        b.vy -= vt * 0.03f * ty;
    }

    private void merge(Ball a, Ball b) {
        Ball n = new Ball();
        n.lv = a.lv + 1;
        float ma = R[a.lv] * R[a.lv], mb = R[b.lv] * R[b.lv];
        float tm = ma + mb;
        n.x = (a.x * ma + b.x * mb) / tm;
        n.y = (a.y * ma + b.y * mb) / tm;
        n.vx = (a.vx + b.vx) * 0.5f;
        n.vy = (a.vy + b.vy) * 0.5f - 80f;
        n.pop = 1f;
        balls.remove(a);
        balls.remove(b);
        balls.add(n);
        score += SCORE[Math.min(SCORE.length - 1, n.lv - 1)];
        merges++;
        bestLv = Math.max(bestLv, n.lv);
    }

    private void checkOver(float dt) {
        boolean risky = false;
        for (Ball b : balls) {
            if (b.y - b.r() < LINE_Y && Math.abs(b.vy) < 260f) {
                risky = true;
                break;
            }
        }
        if (risky) {
            overTime += dt;
            if (overTime > 1.4f) over = true;
        } else {
            overTime = Math.max(0, overTime - dt * 0.6f);
        }
    }

    public String encode() {
        StringBuilder sb = new StringBuilder();
        sb.append(score).append('|').append(bestLv).append('|').append(merges)
                .append('|').append(holdLv).append('|').append(Math.round(holdX)).append('|');
        for (Ball b : balls) {
            sb.append(b.lv).append(',').append(Math.round(b.x)).append(',').append(Math.round(b.y)).append(';');
        }
        return sb.toString();
    }

    public boolean decode(String s) {
        if (s == null || !s.contains("|")) return false;
        try {
            String[] seg = s.split("\\|", -1);
            score = Integer.parseInt(seg[0]);
            bestLv = Integer.parseInt(seg[1]);
            merges = Integer.parseInt(seg[2]);
            holdLv = Integer.parseInt(seg[3]);
            holdX = Float.parseFloat(seg[4]);
            balls.clear();
            if (seg.length > 5 && !seg[5].isEmpty()) {
                for (String part : seg[5].split(";")) {
                    if (part.isEmpty()) continue;
                    String[] v = part.split(",");
                    Ball b = new Ball();
                    b.lv = Integer.parseInt(v[0]);
                    b.x = Float.parseFloat(v[1]);
                    b.y = Float.parseFloat(v[2]);
                    balls.add(b);
                }
            }
            over = false;
            overTime = 0;
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
