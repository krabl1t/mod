import dev.smartmending.core.*;
import java.util.*;

public class SimTest {
    static class Sim implements Port {
        final Map<Integer, Item> inv = new HashMap<>(); int bottles; boolean holding = true, reject, open;
        final List<String> said = new ArrayList<>();
        final Random r;
        Sim(int bottles, long seed, int... dmg) {
            this.bottles = bottles; r = new Random(seed);
            for (int i = 0; i < 4; i++) inv.put(5 + i, new Item("a" + i, dmg[i], 600, true, false));
        }
        public Item get(int s) { return inv.get(s); }
        public int bottles() { return bottles; }
        public boolean holdingBottle() { return holding; }
        public boolean canAct() { return !open; }
        public void move(int f, int t) {
            check(inv.containsKey(f) && !inv.containsKey(t), "overwrite");
            if (!reject) inv.put(t, inv.remove(f));
        }
        public void say(String m, boolean status) { if (!status) said.add(m); }
        boolean heard(String part) { return said.stream().anyMatch(x -> x.contains(part)); }
        /** Vanilla: random damaged worn Mending item per orb, leftover carries on. */
        void throwBottle() {
            bottles--; int xp = 3 + r.nextInt(5) + r.nextInt(5);
            while (xp > 0) {
                List<Integer> c = new ArrayList<>();
                for (int s = 5; s <= 8; s++) if (inv.get(s) != null && inv.get(s).repairable() > 0) c.add(s);
                if (c.isEmpty()) return;
                int s = c.get(r.nextInt(c.size())); Item p = inv.get(s);
                int fix = Math.min(2 * xp, p.damage()); damage(s, p.damage() - fix); xp -= Math.max(1, fix / 2);
            }
        }
        void damage(int s, int d) { Item p = inv.get(s); if (p == null) return; inv.put(s, new Item(p.key(), d, p.max(), true, false)); }
        int total() { return inv.values().stream().mapToInt(Item::damage).sum(); }
        int pieces() { return (int) inv.values().stream().filter(i -> i.max() > 0).count(); }
    }
    static int checks;
    static void check(boolean b, String m) { checks++; if (!b) throw new AssertionError(m); }
    static void run(Session s, int n) { for (int i = 0; i < n; i++) s.tick(); }
    static void throwAll(Sim m, Session s, int n) {
        for (int i = 0; i < n && m.bottles > 0 && m.holding; i++) { m.throwBottle(); run(s, 4); }
    }
    static void finish(Sim m, Session s) {
        m.holding = false; run(s, 300);
        for (int i = 0; i < 4; i++) check(m.get(5 + i) != null && m.get(5 + i).key().equals("a" + i), "not restored " + i);
        check(m.pieces() == 4, "item count");
    }
    public static void main(String[] args) {
        int[][] layouts = {{100,200,150,120},{0,300,0,0},{0,210,120,360},{20,60,35,10},{100,500,100,100}};
        for (int[] d : layouts) for (int b : new int[]{7,16,64,128}) for (int seed = 0; seed < 50; seed++) {
            Sim m = new Sim(b, seed, d); Session s = new Session(m, new Settings());
            run(s, 2);
            throwAll(m, s, b); finish(m, s);
        }
        Sim h = new Sim(16, 3, 40,400,40,40); Session hs = new Session(h, new Settings()); run(hs, 1);
        check(h.get(6) != null && (h.get(5) == null ? 1 : 0) + (h.get(7) == null ? 1 : 0) + (h.get(8) == null ? 1 : 0) == 2, "not removed on select");
        run(hs, 200); check(h.pieces() == 4 && h.get(5) != null && h.get(7) != null && h.get(8) != null, "idle restore");
        for (int max : new int[]{2, 3}) for (boolean manage : new boolean[]{true, false}) {
            double spread = 0;
            for (int seed = 0; seed < 500; seed++) {
                Sim e = new Sim(32, seed, 100,450,250,100); Settings c = new Settings(); c.manageArmor = manage; c.maxRemoved = max;
                Session es = new Session(e, c); run(es, 1); throwAll(e, es, 32); finish(e, es);
                int lo = 999, hi = 0; for (int i = 5; i <= 8; i++) { lo = Math.min(lo, e.get(i).damage()); hi = Math.max(hi, e.get(i).damage()); }
                spread += hi - lo;
            }
            System.out.printf("max off %d, swapping %b: gap between best and worst piece %.0f%n", max, manage, spread / 500);
        }
        // netherite maximums: helmet, chest, legs, boots
        int[] mx = {407,592,555,481};
        int[][] cases = {{200,200,200,200}, {100,500,100,100}};
        for (int[] d : cases) {
            Sim n = new Sim(12, 7, d); for (int i = 0; i < 4; i++) n.inv.put(5 + i, new Item("a" + i, d[i], mx[i], true, false));
            Settings c = new Settings(); c.maxRemoved = 3; Session ns = new Session(n, c); run(ns, 1);
            int first = d[1] == 500 ? 6 : 5;
            for (int i = 5; i <= 8; i++) check((n.get(i) != null) == (i == first), "wrong first piece " + i);
            throwAll(n, ns, 12); finish(n, ns);
            System.out.print("points left H/C/L/B:"); for (int i = 0; i < 4; i++) System.out.print(" " + (mx[i] - n.get(5 + i).damage())); System.out.println();
        }
        // full inventory
        Sim m = new Sim(16, 1, 100,500,100,100); for (int i = 9; i <= 35; i++) m.inv.put(i, new Item("junk", 0, 0, false, false));
        Session s = new Session(m, new Settings()); m.throwBottle(); run(s, 1); throwAll(m, s, 16);
        for (int i = 5; i <= 8; i++) check(m.get(i) != null, "removed with full inventory");
        // rejected operation
        m = new Sim(16, 2, 10,500,10,10); m.reject = true; s = new Session(m, new Settings()); run(s, 1); throwAll(m, s, 16); finish(m, s);
        // stops midway, switches slot, extra combat damage, open screen
        for (int seed = 0; seed < 100; seed++) {
            m = new Sim(64, seed, 300,500,200,100); s = new Session(m, new Settings()); run(s, 1);
            throwAll(m, s, 10); m.damage(8, 400); throwAll(m, s, 10);
            m.open = true; run(s, 50); m.open = false; run(s, 200); finish(m, s);
        }
        // no false "rejected" or "cannot find" errors while pieces are swapped in quick succession
        for (int free : new int[]{1, 2, 3, 27}) for (int seed = 0; seed < 200; seed++) {
            m = new Sim(32, seed, 180,260,250,210); for (int i = 9 + free; i <= 35; i++) m.inv.put(i, new Item("junk", 0, 0, false, false));
            Settings c = new Settings(); c.maxRemoved = 3; s = new Session(m, c); run(s, 1);
            for (int i = 0; i < 32; i++) { m.throwBottle(); run(s, 1 + seed % 12); }
            finish(m, s); check(!m.heard("rejected") && !m.heard("cannot find"), "false error, free " + free + " " + m.said);
        }
        // durability updates just after a piece is taken off
        m = new Sim(16, 4, 40,400,40,40); s = new Session(m, new Settings()); run(s, 1);
        for (int i = 9; i <= 35; i++) if (m.get(i) != null) m.damage(i, m.get(i).damage() + 1);
        finish(m, s); check(!m.heard("cannot find"), "lost a piece after durability update");
        // stop throwing while still holding: armor returns and stays on
        m = new Sim(64, 5, 300,500,200,100); s = new Session(m, new Settings()); run(s, 1); throwAll(m, s, 5); run(s, 80);
        for (int t = 0; t < 400; t++) { s.tick(); for (int i = 5; i <= 8; i++) check(m.get(i) != null, "came off again"); }
        // switching away restores quickly
        m = new Sim(64, 6, 300,500,200,100); s = new Session(m, new Settings()); run(s, 1); throwAll(m, s, 5);
        m.holding = false; run(s, 8); for (int i = 5; i <= 8; i++) check(m.get(i) != null, "slow restore");
        // does priority actually help the most damaged piece?
        double on = 0, off = 0;
        for (int seed = 0; seed < 500; seed++) for (boolean manage : new boolean[]{true, false}) {
            m = new Sim(16, seed, 40,500,40,40); Settings c = new Settings(); c.manageArmor = manage; c.maxRemoved = 3;
            s = new Session(m, c); run(s, 1); throwAll(m, s, 16); finish(m, s);
            double left = m.get(6).damage(); if (manage) on += left; else off += left;
        }
        System.out.printf("chest damage left, 16 bottles: swapping %.0f, vanilla %.0f%n", on / 500, off / 500);
        System.out.println("PASS " + checks + " checks");
    }
}
