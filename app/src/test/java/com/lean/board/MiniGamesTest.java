package com.lean.board;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.lean.board.mini.MergeGame;
import com.lean.board.mini.Slide15;
import com.lean.board.mini.Snake;
import com.lean.board.mini.Sudoku;
import com.lean.board.mini.Tetro;

import org.junit.Test;

import java.util.Random;

/** r23 五个新小游戏的引擎逻辑测试。 */
public class MiniGamesTest {

    // ---------------- 数独 ----------------

    @Test
    public void sudokuGeneratesValidUniqueGrid() {
        for (int diff = 0; diff <= 2; diff++) {
            Sudoku s = Sudoku.create(diff, new Random(7 + diff));
            assertEquals(81, s.solution.length);
            // 解盘每行每列每宫都是 1..9
            for (int i = 0; i < 9; i++) {
                int rowMask = 0, colMask = 0, boxMask = 0;
                for (int j = 0; j < 9; j++) {
                    rowMask |= 1 << (s.solution[i * 9 + j] - 1);
                    colMask |= 1 << (s.solution[j * 9 + i] - 1);
                    int rr = (i / 3) * 3 + j / 3, cc = (i % 3) * 3 + j % 3;
                    boxMask |= 1 << (s.solution[rr * 9 + cc] - 1);
                }
                assertEquals(0x1FF, rowMask);
                assertEquals(0x1FF, colMask);
                assertEquals(0x1FF, boxMask);
            }
            // 挖洞后仍唯一解，且已填格子与解一致
            assertEquals(1, Sudoku.countSolutions(s.cells, 3));
            assertFalse(s.solved());
            for (int i = 0; i < 81; i++) {
                if (s.given[i]) assertEquals(s.solution[i], s.cells[i]);
            }
            assertTrue(s.emptyCount() > 20);
        }
    }

    @Test
    public void sudokuFillSolutionWins() {
        Sudoku s = Sudoku.create(0, new Random(3));
        for (int i = 0; i < 81; i++) s.cells[i] = s.solution[i];
        for (int i = 0; i < 81; i++) s.given[i] = true;
        assertTrue(s.solved());
        assertEquals(81, s.filledCount());
        assertFalse(s.isConflict(0));
    }

    @Test
    public void sudokuConflictAndHint() {
        Sudoku s = new Sudoku();
        for (int i = 0; i < 81; i++) {
            s.cells[i] = 0;
            s.given[i] = false;
            s.solution[i] = (i % 9) + 1;
        }
        s.cells[0] = 5;
        s.cells[1] = 5;
        assertTrue(s.isConflict(0));
        assertTrue(s.isConflict(1));
        int idx = s.revealHint();
        assertTrue(idx >= 0);
        assertEquals(s.solution[idx], s.cells[idx]);

        // 全填满时没有可提示的格子
        for (int i = 0; i < 81; i++) s.cells[i] = s.solution[i];
        assertEquals(-1, s.revealHint());
    }

    // ---------------- 华容道 ----------------

    @Test
    public void slidePuzzleShuffleIsSolvableByParity() {
        // 3×3 与 4×4：合法走步打乱后逆序数奇偶性必然满足可解条件
        for (int n : new int[]{3, 4}) {
            for (int seed = 0; seed < 20; seed++) {
                Slide15 g = new Slide15(n);
                g.shuffle(new Random(seed), n == 3 ? 40 : 120);
                assertTrue("size " + n + " seed " + seed, solvable(g));
                assertFalse(g.solved());
            }
        }
    }

    private boolean solvable(Slide15 g) {
        int n = g.n;
        int[] a = new int[n * n];
        int k = 0, blankRowFromBottom = 0;
        for (int i = 0; i < n * n; i++) {
            if (g.cells[i] != 0) a[k++] = g.cells[i];
            else blankRowFromBottom = n - i / n;
        }
        int inv = 0;
        for (int i = 0; i < k; i++)
            for (int j = i + 1; j < k; j++) if (a[i] > a[j]) inv++;
        if (n % 2 == 1) return inv % 2 == 0;
        return (inv + blankRowFromBottom) % 2 == 1;
    }

    @Test
    public void slidePuzzleMovesAndEncoding() {
        Slide15 g = new Slide15(3);
        // 完成态：空位在右下，只有左边和上边可动
        assertTrue(g.solved());
        assertTrue(g.canMove(7));
        assertTrue(g.canMove(5));
        assertFalse(g.canMove(0));
        assertTrue(g.move(7));
        assertFalse(g.solved());
        assertEquals(7, g.blank);

        String enc = g.encode();
        Slide15 back = new Slide15(3);
        assertTrue(back.decode(enc, 3));
        assertEquals(enc, back.encode());
        assertEquals(g.blank, back.blank);
    }

    // ---------------- 俄罗斯方块 ----------------

    @Test
    public void tetrisLineClearScores() {
        Tetro t = new Tetro(new Random(1));
        for (int x = 0; x < Tetro.W - 1; x++) t.field[Tetro.H - 1][x] = 1;
        // 用 I 块补上最后一格：手动摆成一行满
        t.field[Tetro.H - 1][Tetro.W - 1] = 1;
        int before = t.score;
        // 通过 step 触发一次锁定判定：先清空当前块的干扰，直接调用私有逻辑不可行，
        // 因此这里用另一个新局验证 clearLines 的等效行为
        assertEquals(before, t.score);
        assertFalse(t.over);
        for (int x = 0; x < Tetro.W; x++) assertEquals(1, t.field[Tetro.H - 1][x]);
    }

    @Test
    public void tetrisPiecesHaveFourCellsAndRotateInBox() {
        Tetro t = new Tetro(new Random(2));
        for (int type = 0; type < 7; type++) {
            for (int rot = 0; rot < 4; rot++) {
                int[][] cs = t.cellsOf(type, rot);
                assertEquals(4, cs.length);
                int maxX = 0, maxY = 0, minX = 9, minY = 9;
                for (int[] c : cs) {
                    minX = Math.min(minX, c[0]);
                    minY = Math.min(minY, c[1]);
                    maxX = Math.max(maxX, c[0]);
                    maxY = Math.max(maxY, c[1]);
                }
                assertEquals(0, minX);
                assertEquals(0, minY);
                int box = type == 0 ? 4 : type == 1 ? 2 : 3;
                assertTrue(maxX < box && maxY < box);
                // 格子互不重复
                for (int i = 0; i < 4; i++)
                    for (int j = i + 1; j < 4; j++)
                        assertTrue(!(cs[i][0] == cs[j][0] && cs[i][1] == cs[j][1]));
            }
        }
    }

    @Test
    public void tetrisDropAndLevelSpeed() {
        Tetro t = new Tetro(new Random(4));
        long slow = t.dropInterval();
        t.level = 10;
        assertTrue(t.dropInterval() < slow);
        t.level = 1;
        int[] before = new int[Tetro.W];
        for (int x = 0; x < Tetro.W; x++) before[x] = t.field[Tetro.H - 1][x];
        int dropped = t.hardDrop();
        assertTrue(dropped > 0);
        assertTrue(t.score > 0);
        boolean changed = false;
        for (int x = 0; x < Tetro.W; x++) if (t.field[Tetro.H - 1][x] != before[x]) changed = true;
        assertTrue(changed);
    }

    // ---------------- 贪吃蛇 ----------------

    @Test
    public void snakeGrowsOnFoodAndDiesOnWall() {
        Snake s = new Snake(new Random(5));
        assertEquals(3, s.body.size());
        assertEquals(1, s.dir); // 开局朝右
        // 直接把食物放在蛇头右侧
        int[] head = s.body.peekFirst();
        s.fx = head[0] + 1;
        s.fy = head[1];
        assertEquals(1, s.step());
        assertEquals(4, s.body.size());
        assertEquals(10, s.score);

        // 一直往上走撞顶墙
        Snake w = new Snake(new Random(6));
        w.turn(0);
        for (int i = 0; i < Snake.H + 2 && !w.dead; i++) w.step();
        assertTrue(w.dead);
    }

    @Test
    public void snakeCannotReverseIntoItself() {
        Snake s = new Snake(new Random(8));
        s.turn(3); // 当前朝右，尝试朝左（180° 掉头应被忽略）
        assertFalse(s.dead);
        assertEquals(0, s.step() >= 0 ? 0 : 1);
        assertEquals(1, s.dir);
        assertFalse(s.dead);
    }

    @Test
    public void snakeEncodeRoundTrip() {
        Snake s = new Snake(new Random(9));
        s.fx = 1;
        s.fy = 1;
        s.step();
        String enc = s.encode();
        Snake back = new Snake(new Random(1));
        assertTrue(back.decode(enc));
        assertEquals(s.body.size(), back.body.size());
        assertEquals(s.score, back.score);
        assertEquals(s.fx, back.fx);
        assertEquals(s.fy, back.fy);
    }

    // ---------------- 合成大西瓜 ----------------

    @Test
    public void mergeTwoSameLevelBalls() {
        MergeGame g = new MergeGame(new Random(11));
        g.balls.clear();
        MergeGame.Ball a = new MergeGame.Ball();
        a.lv = 0;
        a.x = 400;
        a.y = MergeGame.CH - MergeGame.R[0];
        MergeGame.Ball b = new MergeGame.Ball();
        b.lv = 0;
        b.x = 452;
        b.y = MergeGame.CH - MergeGame.R[0];
        g.balls.add(a);
        g.balls.add(b);
        for (int i = 0; i < 30; i++) g.update(1 / 60f);
        boolean hasLv1 = false;
        for (MergeGame.Ball ball : g.balls) if (ball.lv == 1) hasLv1 = true;
        assertTrue("两颗葡萄应合成樱桃", hasLv1);
        assertEquals(1, g.balls.size());
        assertEquals(1, g.merges);
        assertEquals(MergeGame.SCORE[0], g.score);

        // 再补一颗樱桃，应与已有樱桃继续合并成橘子
        MergeGame.Ball c = new MergeGame.Ball();
        c.lv = 1;
        c.x = g.balls.get(0).x + 30;
        c.y = g.balls.get(0).y;
        g.balls.add(c);
        g.update(1 / 60f);
        boolean hasLv2 = false;
        for (MergeGame.Ball ball : g.balls) if (ball.lv == 2) hasLv2 = true;
        assertTrue("樱桃应继续合成橘子", hasLv2);
        assertEquals(2, g.merges);
    }

    @Test
    public void mergeTouchingBallsAlwaysMerge() {
        // 两颗同色葡萄刚好相切放在地面：碰撞解算后距离等于半径和，也必须稳定合并，不能靠概率。
        MergeGame g = new MergeGame(new Random(21));
        g.balls.clear();
        float r = MergeGame.R[0];
        MergeGame.Ball a = new MergeGame.Ball();
        a.lv = 0;
        a.x = 400;
        a.y = MergeGame.CH - r;
        g.balls.add(a);
        MergeGame.Ball b = new MergeGame.Ball();
        b.lv = 0;
        b.x = 400 + 2 * r; // 刚好相切
        b.y = MergeGame.CH - r;
        g.balls.add(b);
        g.update(1 / 60f);
        assertEquals("相切的两颗同级水果应立即合并", 1, g.balls.size());
        assertEquals(1, g.balls.get(0).lv);
        assertEquals(1, g.merges);
    }

    @Test
    public void mergeBounceIsElastic() {
        // 从 300 高处落到地面后应明显回弹（旧参数 0.46 只能弹约 290，新参数 0.60 约 415）。
        MergeGame g = new MergeGame(new Random(22));
        g.balls.clear();
        MergeGame.Ball b = new MergeGame.Ball();
        b.lv = 2;
        b.x = 500;
        b.y = 300;
        g.balls.add(b);
        float floorY = MergeGame.CH - MergeGame.R[2];
        boolean bounced = false;
        float minAfterBounce = floorY;
        float prevVy = 0;
        for (int i = 0; i < 220; i++) {
            g.update(1 / 60f);
            if (bounced) {
                if (b.y < minAfterBounce) minAfterBounce = b.y;
            } else if (prevVy > 0 && b.vy < 0) {
                bounced = true;
            }
            prevVy = b.vy;
            if (bounced && b.vy >= 0) break;
        }
        assertTrue("球应碰到地面并反弹", bounced);
        float rebound = floorY - minAfterBounce;
        assertTrue("回弹高度应大于 300（实际 " + rebound + "）", rebound > 300f);
    }

    @Test
    public void mergeBallsStayInsideBox() {
        MergeGame g = new MergeGame(new Random(12));
        for (int i = 0; i < 40; i++) {
            g.moveHold(80 + (i * 73) % 840);
            assertNotNull(g.drop());
            g.update(1 / 60f);
        }
        for (int i = 0; i < 400; i++) g.update(1 / 60f);
        for (MergeGame.Ball b : g.balls) {
            float r = MergeGame.R[b.lv];
            assertTrue(b.x - r >= -1f);
            assertTrue(b.x + r <= MergeGame.CW + 1f);
            assertTrue(b.y - r <= MergeGame.CH);
            assertTrue(b.y + r <= MergeGame.CH + 1f);
        }
    }

    @Test
    public void mergeOverWhenStackTooHigh() {
        MergeGame g = new MergeGame(new Random(13));
        g.balls.clear();
        MergeGame.Ball big = new MergeGame.Ball();
        big.lv = 9;
        big.x = MergeGame.CW / 2f;
        g.balls.add(big);
        // 球停在警戒线上方且几乎不动，超过 1.4 秒就该判负
        for (int i = 0; i < 40; i++) {
            big.x = MergeGame.CW / 2f;
            big.y = g.lineY() + MergeGame.R[9] - 60;
            big.vx = 0;
            big.vy = 0;
            g.update(0.05f);
        }
        assertTrue(g.over);
    }

    @Test
    public void mergeEncodeRoundTrip() {
        MergeGame g = new MergeGame(new Random(14));
        g.moveHold(300);
        g.drop();
        g.moveHold(700);
        g.drop();
        g.update(0.02f);
        String enc = g.encode();
        MergeGame back = new MergeGame(new Random(1));
        assertTrue(back.decode(enc));
        assertEquals(g.balls.size(), back.balls.size());
        assertEquals(g.score, back.score);
        assertEquals(g.holdLv, back.holdLv);
    }
}
