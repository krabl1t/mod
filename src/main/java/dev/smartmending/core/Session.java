package dev.smartmending.core;
import java.util.*;

public class Session {
    private static final String[] NAMES = {"Helmet", "Chest", "Legs", "Boots"};
    private final Port port;
    private final Settings cfg;
    private final Item[] last = new Item[4];
    private final double[] recent = new double[4];
    private final int[] gained = new int[4];
    private final Map<Integer, Stored> removed = new LinkedHashMap<>();
    private record Stored(Item item, int slot) {}
    private record Pending(int from, int to, Item item, int armor, boolean restoring, int due) {}
    private int clock;
    private final List<Pending> pending = new ArrayList<>();
    private boolean active, restoring, thrown, halted, warnedFull;
    private int focus = -1, idle, away, lastBottles, restoreFails;

    public Session(Port port, Settings cfg) { this.port = port; this.cfg = cfg; }

    public boolean isActive() { return active || restoring; }
    public boolean isRemoved(int armor) { return removed.containsKey(armor); }

    /** Forget everything (death, disconnect). Items stay in the inventory. */
    public void reset() {
        removed.clear(); pending.clear(); active = restoring = halted = false;
        Arrays.fill(last, null); Arrays.fill(recent, 0);
    }

    public void tick() {
        track();
        int bottles = port.bottles();
        boolean holding = port.holdingBottle();
        if (!holding && !isActive()) halted = false; // reselecting bottles retries
        clock++;
        confirm();
        if (!active && !restoring && cfg.enabled && cfg.autoActivate && holding && !halted) start(bottles);
        if (active) {
            if (bottles < lastBottles) { thrown = true; idle = 0; } else idle++;
            away = holding ? 0 : away + 1;
            boolean stopped = idle > (thrown ? 40 : 100); // 2 s after a throw, 5 s before one
            boolean done = !cfg.enabled || away > 2 || stopped || !anyDamaged();
            if (stopped) halted = true; // stay dressed until the bottles are reselected
            if (done) { active = false; restoring = true; restoreFails = 0; }
            else if (cfg.manageArmor && !halted && port.canAct()) manage(bottles);
            if (cfg.hud && active) hud(bottles);
        }
        lastBottles = bottles;
        if (restoring) {
            if (removed.isEmpty()) {
                restoring = false;
                if (thrown) note("Smart Mending: session finished, armor in place");
                thrown = false;
            } else if (port.canAct()) for (int i : new ArrayList<>(removed.keySet())) restore(i);
        }
    }

    private void start(int bottles) {
        active = true; thrown = false; warnedFull = false; idle = away = 0;
        lastBottles = bottles; focus = -1; Arrays.fill(gained, 0);
    }

    private void track() {
        for (int i = 0; i < 4; i++) {
            Item now = port.get(5 + i);
            recent[i] *= 0.999; // older combat damage counts less
            if (now != null && last[i] != null && now.key().equals(last[i].key())) {
                int delta = now.damage() - last[i].damage();
                if (delta > 0) recent[i] += delta;
                else if (delta < 0 && active) { gained[i] -= delta; idle = 0; }
            }
            if (now != null) last[i] = now; // a removed piece keeps its last reading
        }
    }

    private Item piece(int i) { Stored s = removed.get(i); return s != null ? s.item() : port.get(5 + i); }

    private boolean anyDamaged() {
        for (int i = 0; i < 4; i++) { Item p = piece(i); if (p != null && p.repairable() > 0) return true; }
        return false;
    }

    /** Which pieces should be wearable for XP right now. */
    boolean[] wanted(int bottles) {
        int[] lost = new int[4]; double[] w = new double[4];
        double budget = (double) bottles * Planner.DURABILITY_PER_BOTTLE;
        for (int i = 0; i < 4; i++) {
            Item p = piece(i);
            int deficit = p == null ? 0 : p.repairable();
            lost[i] = deficit == 0 ? 0 : deficit + gained[i];
            if (deficit > 0) budget += gained[i];
            w[i] = switch (cfg.priority) {
                case DAMAGE_LOST -> lost[i];
                case RECENT_COMBAT -> lost[i] + recent[i];
                case MOST_WORN -> p == null || p.max() == 0 ? 0 : Math.pow((double) lost[i] / p.max(), 2);
            };
        }
        double[] share = Planner.shares(lost, w, budget);
        boolean[] want = new boolean[4];
        double need = 0, given = 0;
        for (int i = 0; i < 4; i++) { need += lost[i]; given += share[i]; }
        boolean covered = given >= need - 1;
        boolean level = cfg.priority == Settings.Priority.DAMAGE_LOST;
        if (!covered && level) {
            int worst = -1;
            for (int i = 0; i < 4; i++) if (wear(i) > 0 && (worst < 0 || wear(i) > wear(worst))) worst = i;
            if (worst >= 0 && (focus < 0 || wear(focus) <= 0 || wear(worst) - wear(focus) > 0.015)) focus = worst;
        } else if (!covered) {
            boolean keep = focus >= 0 && lost[focus] > 0 && share[focus] - gained[focus] >= Planner.DURABILITY_PER_BOTTLE;
            if (!keep) {
                focus = -1; double best = 0;
                for (int i = 0; i < 4; i++) if (lost[i] > 0 && share[i] - gained[i] > best) { best = share[i] - gained[i]; focus = i; }
            }
        }
        for (int i = 0; i < 4; i++) {
            Item p = piece(i);
            want[i] = p != null && p.repairable() > 0 && (covered || focus < 0 || i == focus);
            rank[i] = level ? wear(i) : share[i] - gained[i];
        }
        return want;
    }

    private double wear(int i) {
        Item p = piece(i);
        if (p == null || p.max() == 0) return 0;
        // a removed piece keeps the damage it had when taken off
        // fewer points left = more urgent; helmet and boots have the smallest maximums
        return p.repairable() == 0 ? 0 : 1 - (p.max() - p.damage()) / 1000.0;
    }

    private final double[] rank = new double[4];

    private boolean busy(int armor) { return pending.stream().anyMatch(p -> p.armor() == armor); }

    private void manage(int bottles) {
        boolean[] want = wanted(bottles);
        for (int i : new ArrayList<>(removed.keySet())) if (want[i]) restore(i);
        while (removed.size() < cfg.maxRemoved) {
            int pick = -1;
            for (int i = 0; i < 4; i++) {
                Item p = port.get(5 + i);
                // full or non-Mending pieces cannot absorb XP, so they stay on
                if (want[i] || busy(i) || removed.containsKey(i) || p == null || p.repairable() == 0 || p.binding()) continue;
                if (pick < 0 || rank[i] < rank[pick]) pick = i;
            }
            if (pick < 0) return;
            int free = -1;
            for (int n = 9; n <= 35; n++) if (port.get(n) == null && !reserved(n)) { free = n; break; }
            if (free < 0) {
                if (!pending.isEmpty()) return; // a slot may free up once moves are checked
                if (!warnedFull) note("Smart Mending: inventory full, keeping armor on");
                warnedFull = true; return;
            }
            Item p = port.get(5 + pick);
            removed.put(pick, new Stored(p, free));
            send(5 + pick, free, p, pick, false);
        }
    }

    private boolean reserved(int slot) {
        return pending.stream().anyMatch(p -> p.from() == slot || p.to() == slot);
    }

    private void restore(int i) {
        Stored s = removed.get(i);
        if (s == null || busy(i)) return;
        if (port.get(5 + i) != null) { // player or server put something there
            removed.remove(i); note("Smart Mending: " + NAMES[i] + " slot already filled, leaving it"); return;
        }
        int from = -1;
        if (same(port.get(s.slot()), s.item())) from = s.slot();
        else for (int n = 9; n <= 44; n++) {
            Item found = port.get(n);
            if (!same(found, s.item())) continue;
            if (from < 0 || found.damage() == s.item().damage()) from = n; // prefer an exact match
        }
        if (from < 0) { removed.remove(i); note("Smart Mending: cannot find " + NAMES[i] + ", check inventory"); return; }
        send(from, 5 + i, s.item(), i, true);
    }

    private static boolean same(Item a, Item b) { return a != null && a.key().equals(b.key()); }

    private void send(int from, int to, Item item, int armor, boolean back) {
        port.move(from, to);
        pending.add(new Pending(from, to, item, armor, back, clock + cfg.confirmTicks));
        if (cfg.debug) port.say("move " + from + " -> " + to, false);
    }

    /** The server only corrects mismatches, so wait, then check the result still holds. */
    private void confirm() {
        for (Pending p : new ArrayList<>(pending)) {
            if (clock < p.due()) continue;
            pending.remove(p);
            Item dest = port.get(p.to());
            boolean ok = same(dest, p.item()); // the old slot may already hold something picked up
            if (ok) { if (p.restoring()) removed.remove(p.armor()); continue; }
            halted = true; active = false; restoring = true;
            if (!p.restoring()) { if (port.get(p.from()) != null) removed.remove(p.armor()); }
            else if (++restoreFails >= 3) removed.clear();
            port.say("Smart Mending: move rejected, stopping. Check your armor.", false);
        }
    }

    private void hud(int bottles) {
        int damaged = 0; StringBuilder b = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            Item p = piece(i);
            if (p == null || p.repairable() == 0) continue;
            damaged++;
            b.append(' ').append(NAMES[i]).append(' ').append(100 - 100 * p.damage() / p.max()).append('%');
            if (removed.containsKey(i)) b.append(" (off)");
        }
        port.say("SM " + bottles + " XP bottles | " + damaged + " damaged |" + b, true);
    }

    private void note(String m) { if (cfg.notifications) port.say(m, false); }
}
