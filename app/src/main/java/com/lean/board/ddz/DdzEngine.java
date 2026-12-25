package com.lean.board.ddz;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 斗地主纯逻辑：牌型识别/比较/计分。rank 3..15(2=15),16小王,17大王。 */
public final class DdzEngine {

    public static final int T_SINGLE = 1, T_PAIR = 2, T_TRIPLE = 3, T_TRIPLE1 = 4, T_TRIPLE2 = 5,
            T_STRAIGHT = 6, T_PAIRSEQ = 7, T_PLANE = 8, T_PLANE1 = 9, T_PLANE2 = 10,
            T_FOUR2 = 11, T_FOUR22 = 12, T_BOMB = 13, T_ROCKET = 14;

    public static class Combo {
        public int type, rank, len;

        public Combo(int t, int r, int l) {
            type = t;
            rank = r;
            len = l;
        }

        public boolean beats(Combo o) {
            if (o == null) return true;
            if (type == T_ROCKET) return true;
            if (o.type == T_ROCKET) return false;
            if (type == T_BOMB && o.type != T_BOMB) return true;
            if (type != T_BOMB && o.type == T_BOMB) return false;
            if (type != o.type || len != o.len) return false;
            return rank > o.rank;
        }
    }

    public static List<Integer> newDeck() {
        List<Integer> d = new ArrayList<>();
        for (int r = 3; r <= 15; r++) for (int i = 0; i < 4; i++) d.add(r);
        d.add(16);
        d.add(17);
        return d;
    }

    public static Map<Integer, Integer> counts(List<Integer> cards) {
        Map<Integer, Integer> m = new HashMap<>();
        for (int c : cards) {
            Integer old = m.get(c);
            m.put(c, old == null ? 1 : old + 1);
        }
        return m;
    }

    private static boolean consec(List<Integer> ks, int max) {
        for (int i = 1; i < ks.size(); i++) if (ks.get(i) != ks.get(i - 1) + 1) return false;
        return !ks.isEmpty() && ks.get(ks.size() - 1) <= max;
    }

    public static Combo parse(List<Integer> cards) {
        if (cards == null || cards.isEmpty()) return null;
        List<Integer> s = new ArrayList<>(cards);
        Collections.sort(s);
        int n = s.size();
        Map<Integer, Integer> m = counts(s);
        List<Integer> ks = new ArrayList<>(m.keySet());
        Collections.sort(ks);
        if (n == 2 && m.containsKey(16) && m.containsKey(17)) return new Combo(T_ROCKET, 17, 2);
        if (n == 4 && ks.size() == 1) return new Combo(T_BOMB, ks.get(0), 4);
        if (n == 1) return new Combo(T_SINGLE, s.get(0), 1);
        if (n == 2 && ks.size() == 1) return new Combo(T_PAIR, ks.get(0), 2);
        if (n == 3 && ks.size() == 1) return new Combo(T_TRIPLE, ks.get(0), 3);
        if (n == 4 && ks.size() == 2) {
            for (int k : ks) if (m.get(k) == 3) return new Combo(T_TRIPLE1, k, 4);
        }
        if (n == 5 && ks.size() == 2) {
            int t = -1, p = -1;
            for (int k : ks) {
                if (m.get(k) == 3) t = k;
                if (m.get(k) == 2) p = k;
            }
            if (t > 0 && p > 0) return new Combo(T_TRIPLE2, t, 5);
        }
        if (n >= 5 && ks.size() == n && consec(ks, 14)) return new Combo(T_STRAIGHT, ks.get(ks.size() - 1), n);
        if (n >= 6 && n % 2 == 0 && allCount(m, 2) && consec(ks, 14)) return new Combo(T_PAIRSEQ, ks.get(ks.size() - 1), n);
        // plane
        List<Integer> triples = new ArrayList<>();
        for (int k : ks) if (m.get(k) >= 3 && k <= 14) triples.add(k);
        for (int len = triples.size(); len >= 2; len--) {
            for (int st = 0; st + len <= triples.size(); st++) {
                List<Integer> run = triples.subList(st, st + len);
                if (!consec(run, 14)) continue;
                int base = 3 * len;
                int rem = n - base;
                if (rem == 0) return new Combo(T_PLANE, run.get(len - 1), n);
                if (rem == len) return new Combo(T_PLANE1, run.get(len - 1), n);
                if (rem == 2 * len) {
                    Map<Integer, Integer> left = new HashMap<>(m);
                    for (int k : run) left.put(k, left.get(k) - 3);
                    boolean ok = true;
                    for (int v : left.values()) if (v != 0 && v != 2) ok = false;
                    if (ok) return new Combo(T_PLANE2, run.get(len - 1), n);
                }
            }
        }
        if (n == 6) {
            for (int k : ks) if (m.get(k) == 4) return new Combo(T_FOUR2, k, 6);
        }
        if (n == 8) {
            int four = -1;
            for (int k : ks) if (m.get(k) == 4) four = k;
            if (four > 0) {
                boolean pairs = true;
                for (int k : ks) if (k != four && m.get(k) != 2) pairs = false;
                if (pairs) return new Combo(T_FOUR22, four, 8);
            }
        }
        return null;
    }

    private static boolean allCount(Map<Integer, Integer> m, int v) {
        for (int x : m.values()) if (x != v) return false;
        return true;
    }

    public static String rankName(int r) {
        if (r == 16) return "小王";
        if (r == 17) return "大王";
        if (r == 15) return "2";
        if (r == 14) return "A";
        if (r == 13) return "K";
        if (r == 12) return "Q";
        if (r == 11) return "J";
        return String.valueOf(r);
    }

    /** 计分：base*mult，地主±2份，农民各±1份。返回 int[3]。 */
    public static int[] score(int landlord, boolean landlordWin, int base, int mult) {
        int[] s = new int[3];
        int unit = base * mult;
        for (int i = 0; i < 3; i++) {
            if (i == landlord) s[i] = landlordWin ? 2 * unit : -2 * unit;
            else s[i] = landlordWin ? -unit : unit;
        }
        return s;
    }
}