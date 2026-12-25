package com.lean.board.ddz;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 出牌提示：给出能压过上家的最小一手牌；轮到自己领出时给最小单张。 */
public final class DdzHint {

    private DdzHint() {
    }

    /** @return 建议出的牌（rank 数组）；没有能出的牌返回 null。 */
    public static int[] pick(int[] hand, int[] last) {
        if (hand == null || hand.length == 0) return null;
        List<Integer> h = sorted(hand);
        if (last == null || last.length == 0) {
            // 领出：整手能一次打光就打光，否则出最小的单张
            if (DdzEngine.parse(h) != null) return arr(h);
            return new int[]{h.get(0)};
        }
        DdzEngine.Combo lc = DdzEngine.parse(sorted(last));
        if (lc == null) return null;
        int[] cnt = new int[18];
        for (int r : h) cnt[r]++;
        List<Integer> same = sameType(cnt, lc);
        if (same != null) return arr(same);
        List<Integer> bomb = bomb(cnt, lc);
        return bomb == null ? null : arr(bomb);
    }

    private static List<Integer> sameType(int[] cnt, DdzEngine.Combo lc) {
        switch (lc.type) {
            case DdzEngine.T_SINGLE:
                return pickN(cnt, 1, lc.rank + 1, 17);
            case DdzEngine.T_PAIR:
                return pickN(cnt, 2, lc.rank + 1, 15);
            case DdzEngine.T_TRIPLE:
                return pickN(cnt, 3, lc.rank + 1, 15);
            case DdzEngine.T_TRIPLE1:
                return tripleWith(cnt, lc.rank, 1);
            case DdzEngine.T_TRIPLE2:
                return tripleWith(cnt, lc.rank, 2);
            case DdzEngine.T_STRAIGHT:
                return straight(cnt, lc.rank, lc.len, 1);
            case DdzEngine.T_PAIRSEQ:
                return straight(cnt, lc.rank, lc.len, 2);
            case DdzEngine.T_PLANE:
                return straight(cnt, lc.rank, lc.len, 3);
            case DdzEngine.T_PLANE1:
                return planeWith(cnt, lc, 1);
            case DdzEngine.T_PLANE2:
                return planeWith(cnt, lc, 2);
            case DdzEngine.T_FOUR2:
                return fourWith(cnt, lc.rank, 1);
            case DdzEngine.T_FOUR22:
                return fourWith(cnt, lc.rank, 2);
            case DdzEngine.T_BOMB:
                return pickN(cnt, 4, lc.rank + 1, 15);
            default:
                return null;
        }
    }

    /** 找 n 张同点数、点数在 [from,to] 内最小的那一组。 */
    private static List<Integer> pickN(int[] cnt, int n, int from, int to) {
        // 先找不会拆炸弹的那一档，找不到再退一步允许拆
        for (int pass = 0; pass < 2; pass++) {
            for (int r = Math.max(3, from); r <= to; r++) {
                if (cnt[r] < n) continue;
                if (pass == 0 && n < 4 && cnt[r] == 4) continue;
                List<Integer> out = new ArrayList<>();
                for (int i = 0; i < n; i++) out.add(r);
                return out;
            }
        }
        return null;
    }

    /** 三带一 / 三带二。attach=1 带单张，2 带对子。 */
    private static List<Integer> tripleWith(int[] cnt, int maxRank, int attach) {
        for (int t = maxRank + 1; t <= 15; t++) {
            if (cnt[t] < 3) continue;
            int[] rest = cnt.clone();
            rest[t] -= 3;
            List<Integer> extra = attachList(rest, 1, attach);
            if (extra == null) continue;
            List<Integer> out = new ArrayList<>();
            out.add(t);
            out.add(t);
            out.add(t);
            out.addAll(extra);
            return out;
        }
        return null;
    }

    /** 顺子 / 连对 / 飞机（不带牌）。per=每个点数几张。 */
    private static List<Integer> straight(int[] cnt, int maxRank, int totalLen, int per) {
        int groups = totalLen / per;
        if (groups < 2) return null;
        for (int a = 3; a + groups - 1 <= 14; a++) {
            if (a + groups - 1 <= maxRank) continue;
            boolean ok = true;
            for (int r = a; r < a + groups; r++) {
                if (cnt[r] < per) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            List<Integer> out = new ArrayList<>();
            for (int r = a; r < a + groups; r++) for (int i = 0; i < per; i++) out.add(r);
            return out;
        }
        return null;
    }

    /** 飞机带单 / 带对。 */
    private static List<Integer> planeWith(int[] cnt, DdzEngine.Combo lc, int attach) {
        int groups = lc.len / (3 + attach);
        if (groups < 2) return null;
        for (int a = 3; a + groups - 1 <= 14; a++) {
            if (a + groups - 1 <= lc.rank) continue;
            boolean ok = true;
            for (int r = a; r < a + groups; r++) {
                if (cnt[r] < 3) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            int[] rest = cnt.clone();
            for (int r = a; r < a + groups; r++) rest[r] -= 3;
            List<Integer> extra = attachList(rest, groups, attach);
            if (extra == null) continue;
            List<Integer> out = new ArrayList<>();
            for (int r = a; r < a + groups; r++) {
                out.add(r);
                out.add(r);
                out.add(r);
            }
            out.addAll(extra);
            return out;
        }
        return null;
    }

    /** 四带二单 / 四带两对。 */
    private static List<Integer> fourWith(int[] cnt, int maxRank, int attach) {
        for (int f = maxRank + 1; f <= 15; f++) {
            if (cnt[f] < 4) continue;
            int[] rest = cnt.clone();
            rest[f] -= 4;
            List<Integer> extra = attachList(rest, 2, attach);
            if (extra == null) continue;
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < 4; i++) out.add(f);
            out.addAll(extra);
            return out;
        }
        return null;
    }

    /** 从剩余牌里挑 n 组附加牌，每组 attach 张同点数；先挑不拆三张/炸弹的。 */
    private static List<Integer> attachList(int[] rest, int n, int attach) {
        for (int pass = 0; pass < 2; pass++) {
            int[] c = rest.clone();
            List<Integer> out = new ArrayList<>();
            boolean ok = true;
            for (int g = 0; g < n; g++) {
                int pick = -1;
                for (int r = 3; r <= 17; r++) {
                    if (c[r] < attach) continue;
                    if (attach >= 2 && r > 15) continue;
                    if (pass == 0 && c[r] != attach) continue;
                    pick = r;
                    break;
                }
                if (pick < 0) {
                    ok = false;
                    break;
                }
                for (int i = 0; i < attach; i++) out.add(pick);
                c[pick] -= attach;
            }
            if (ok) return out;
        }
        return null;
    }

    /** 炸弹 / 火箭兜底。 */
    private static List<Integer> bomb(int[] cnt, DdzEngine.Combo lc) {
        if (lc.type == DdzEngine.T_ROCKET) return null;
        for (int r = 3; r <= 15; r++) {
            if (cnt[r] == 4 && (lc.type != DdzEngine.T_BOMB || r > lc.rank)) {
                List<Integer> out = new ArrayList<>();
                for (int i = 0; i < 4; i++) out.add(r);
                return out;
            }
        }
        if (cnt[16] > 0 && cnt[17] > 0) {
            List<Integer> out = new ArrayList<>();
            out.add(16);
            out.add(17);
            return out;
        }
        return null;
    }

    private static List<Integer> sorted(int[] a) {
        List<Integer> l = new ArrayList<>();
        for (int x : a) l.add(x);
        Collections.sort(l);
        return l;
    }

    private static int[] arr(List<Integer> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }
}
