package com.lean.board.board;

/** 军棋摆棋规则与默认/AI 阵型（非随机）：25 子、行营留空、军旗在大本营、地雷在后两排、炸弹不在第一排。 */
public final class JunqiSetup {

    private JunqiSetup() {
    }

    public static final int ROWS = 12, COLS = 5;

    /** 各兵种数量（下标即棋子类型 1..12）。 */
    public static final int[] INVENTORY = {0, 1, 1, 2, 2, 2, 2, 3, 3, 3, 2, 1, 3};

    public static int totalPieces() {
        int s = 0;
        for (int t = 1; t <= 12; t++) s += INVENTORY[t];
        return s;
    }

    public static int sideOfBoard(int r) {
        return r >= 6 ? 1 : 2;
    }

    /** 是否属于该方可以摆子的点位（己方半场、非行营）。 */
    public static boolean ownSlot(int side, int r, int c) {
        if (r < 0 || r >= ROWS || c < 0 || c >= COLS) return false;
        if (side == 1 ? r < 6 : r >= 6) return false;
        return !JunqiGame.isCamp(r, c);
    }

    public static boolean canPlace(int side, int r, int c, int type) {
        if (!ownSlot(side, r, c) || type < 1 || type > 12) return false;
        if (type == 11) return JunqiGame.isHeadquarters(r, c);
        if (type == 12) return side == 1 ? r >= 10 : r <= 1;
        if (type == 10) return side == 1 ? r != 6 : r != 5;
        return true;
    }

    /** 标准侧（side=1，正数编码）的默认阵型：兼顾防守与中路推进，完全确定、无随机。 */
    public static int[][] canonicalLayout() {
        int[][] b = new int[ROWS][COLS];
        // 后两排：军旗入大本营，三颗地雷护旗，炸弹放在二线，工兵分居两侧
        b[11][0] = 9;  b[11][1] = 11; b[11][2] = 12; b[11][3] = 12; b[11][4] = 9;
        b[10][0] = 12; b[10][1] = 10; b[10][2] = 9;  b[10][3] = 10; b[10][4] = 8;
        // 中后方：主力营团与连排按左右均衡展开
        b[9][0] = 8;  b[9][2] = 7;  b[9][4] = 6;
        b[8][0] = 7;  b[8][1] = 5;  b[8][3] = 4;  b[8][4] = 3;
        b[7][0] = 7;  b[7][2] = 5;  b[7][4] = 4;
        // 前线：司令坐镇中路，军长/师长两翼策应，工兵探路
        b[6][0] = 6;  b[6][1] = 3;  b[6][2] = 1;  b[6][3] = 2;  b[6][4] = 8;
        return b;
    }

    public static int[][] mirroredLayout() {
        int[][] src = canonicalLayout();
        int[][] out = new int[ROWS][COLS];
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) out[r][COLS - 1 - c] = src[r][c];
        return out;
    }

    /** AI 摆棋：每局随机生成一套合法阵型（不再固定）；side=2 时上下镜像并转为负数编码。 */
    public static int[][] aiLayout(int side) {
        return layoutForSide(randomLayout(), side);
    }

    /**
     * 随机生成一套满足全部摆棋规则的阵型（标准侧、正数编码）：
     * 军旗随机进一个大本营；3 颗地雷随机放后两排；2 颗炸弹不在第一排；司令/军长不放最后两排；
     * 其余棋子随机打散。生成后仍用 isValidLayout 完整校验一遍。
     */
    public static int[][] randomLayout() {
        java.util.Random rnd = new java.util.Random();
        for (int attempt = 0; attempt < 40; attempt++) {
            int[][] b = new int[ROWS][COLS];
            java.util.List<int[]> slots = new java.util.ArrayList<>();
            for (int r = 6; r < ROWS; r++)
                for (int c = 0; c < COLS; c++)
                    if (ownSlot(1, r, c)) slots.add(new int[]{r, c});
            java.util.List<int[]> hq = new java.util.ArrayList<>();
            for (int[] p : slots) if (JunqiGame.isHeadquarters(p[0], p[1])) hq.add(p);
            if (hq.isEmpty()) return canonicalLayout();
            int[] flag = hq.get(rnd.nextInt(hq.size()));
            b[flag[0]][flag[1]] = 11;
            java.util.List<int[]> back = new java.util.ArrayList<>();
            for (int[] p : slots) if (b[p[0]][p[1]] == 0 && p[0] >= 10) back.add(p);
            if (back.size() < 3) return canonicalLayout();
            java.util.Collections.shuffle(back, rnd);
            for (int i = 0; i < 3; i++) b[back.get(i)[0]][back.get(i)[1]] = 12;
            java.util.List<int[]> notFront = new java.util.ArrayList<>();
            for (int[] p : slots) if (b[p[0]][p[1]] == 0 && p[0] != 6) notFront.add(p);
            if (notFront.size() < 2) return canonicalLayout();
            java.util.Collections.shuffle(notFront, rnd);
            for (int i = 0; i < 2; i++) b[notFront.get(i)[0]][notFront.get(i)[1]] = 10;
            java.util.List<Integer> rest = new java.util.ArrayList<>();
            for (int t = 1; t <= 9; t++)
                for (int i = 0; i < INVENTORY[t]; i++) rest.add(t);
            java.util.List<int[]> left = new java.util.ArrayList<>();
            for (int[] p : slots) if (b[p[0]][p[1]] == 0) left.add(p);
            if (left.size() != rest.size()) return canonicalLayout();
            java.util.Collections.shuffle(left, rnd);
            java.util.Collections.shuffle(rest, rnd);
            // 司令、军长放中前排（第 7~9 排），不蹲最后两排
            for (int i = 0; i < left.size(); i++) {
                int t = rest.get(i);
                if ((t == 1 || t == 2) && left.get(i)[0] >= 10) {
                    for (int j = 0; j < left.size(); j++) {
                        if (left.get(j)[0] >= 10) continue;
                        int t2 = rest.get(j);
                        if (t2 == 1 || t2 == 2) continue;
                        rest.set(i, t2);
                        rest.set(j, t);
                        break;
                    }
                }
            }
            for (int i = 0; i < left.size(); i++) b[left.get(i)[0]][left.get(i)[1]] = rest.get(i);
            if (isValidLayout(b)) return b;
        }
        return canonicalLayout();
    }

    /** 将标准侧（side=1 正数）阵型放入指定方的半场，返回带符号的己方棋子。 */
    public static int[][] layoutForSide(int[][] canonical, int side) {
        int[][] out = new int[ROWS][COLS];
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                int v = canonical[r][c];
                if (v == 0) continue;
                if (side == 1) out[r][c] = v;
                else out[ROWS - 1 - r][c] = -v;
            }
        return out;
    }

    /** 把当前己方摆好的阵型归一化成标准侧（side=1，正数）用于保存。 */
    public static int[][] normalize(int[][] board, int side) {
        int[][] out = new int[ROWS][COLS];
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                if (JunqiSetup.sideOfBoard(r) != side) continue;
                int v = board[r][c];
                if (v == 0) continue;
                if (side == 1) out[r][c] = Math.abs(v);
                else out[ROWS - 1 - r][c] = Math.abs(v);
            }
        return out;
    }

    /** 当前方已摆放棋子数量。 */
    public static int placedCount(int[][] board, int side) {
        int n = 0;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                int v = board[r][c];
                if (v != 0 && (v > 0 ? 1 : 2) == side) n++;
            }
        return n;
    }

    /** 校验标准侧（12×5、正数编码）阵型是否满足规则且 25 子齐全（用于布局簿/联机布局）。 */
    public static boolean isValidLayout(int[][] canonical) {
        if (canonical == null || canonical.length != ROWS) return false;
        int[] seen = new int[13];
        for (int r = 0; r < ROWS; r++) {
            if (canonical[r] == null || canonical[r].length != COLS) return false;
            for (int c = 0; c < COLS; c++) {
                int v = canonical[r][c];
                if (v == 0) {
                    if (ownSlot(1, r, c)) return false;
                    continue;
                }
                if (v < 1 || v > 12) return false;
                if (!ownSlot(1, r, c)) return false;
                if (!canPlace(1, r, c, v)) return false;
                seen[v]++;
            }
        }
        for (int t = 1; t <= 12; t++) if (seen[t] != INVENTORY[t]) return false;
        return true;
    }

    /** 当前方剩余未摆放的某兵种数量。 */
    public static int remaining(int[][] board, int side, int type) {
        int placed = 0;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                int v = board[r][c];
                if (v != 0 && (v > 0 ? 1 : 2) == side && Math.abs(v) == type) placed++;
            }
        return Math.max(0, INVENTORY[type] - placed);
    }
}
