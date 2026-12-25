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
    private record Pending(int from, int to, Item item, int armor, boolean restoring) {}
    private Pending pending;
    private boolean active, restoring, thrown, halted, warnedFull;
    private int wait, idle, away, lastBottles, restoreFails;

    public Session(Port port, Settings cfg) { this.port = port; this.cfg = cfg; }

    public boolean isActive() { return active || restoring; }
    public boolean isRemoved(int armor) { return removed.containsKey(armor); }

    /** Forget everything (death, disconnect). Items stay in the inventory. */
    public void reset() {
        removed.clear(); pending = null; active = restoring = halted = false;
        Arrays.fill(last, null); Arrays.fill(recent, 0);
    }

    public void tick() {
        track();
        int bottles = port.bottles();
        boolean holding = port.holdingBottle();
        if (!holding && !isActive()) halted = false; // reselecting bottles retries
        if (pending != null && !confirm()) return;
        if (!active && !restoring && cfg.enabled && cfg.autoActivate && holding && !halted) start(bottles);
        if (active) {
            if (bottles < lastBottles) { thrown = true; idle = 0; } else idle++;
            away = holding ? 0 : away + 1;
            boolean done = !cfg.enabled || away > 10 || (bottles == 0 && idle > 60)
                    || (thrown && idle > 100) || !anyDamaged();
            if (done) { active = false; restoring = true; restoreFails = 0; }
            else if (thrown && cfg.manageArmor && !halted && pending == null && port.canAct()) manage(bottles);
            if (cfg.hud && active) hud(bottles);
        }
        lastBottles = bottles;
        if (restoring && pending == null) {
            if (removed.isEmpty()) {
                restoring = false;
                if (thrown) note("Smart Mending: session finished, armor in place");
                thrown = false;
            } else if (port.canAct()) restore(removed.keySet().iterator().next());
        }
    }

    private void start(int bottles) {
        active = true; thrown = false; warnedFull = false; idle = away = 0;
        lastBottles = bottles; Arrays.fill(gained, 0);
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
        boolean[] want = new boolean[4]; boolean any = false;
        for (int i = 0; i < 4; i++) {
            Item p = piece(i);
            want[i] = p != null && p.repairable() > 0 && share[i] - gained[i] >= 1;
            any |= want[i];
        }
        // never leave XP with nowhere to go
        if (!any) for (int i = 0; i < 4; i++) { Item p = piece(i); want[i] = p != null && p.repairable() > 0; }
        return want;
    }

    private void manage(int bottles) {
        boolean[] want = wanted(bottles);
        for (int i : new ArrayList<>(removed.keySet())) if (want[i]) { restore(i); return; }
        if (removed.size() >= cfg.maxRemoved) return;
        for (int i = 0; i < 4; i++) {
            Item p = port.get(5 + i);
            // full or non-Mending pieces cannot absorb XP, so they stay on
            if (want[i] || p == null || p.repairable() == 0 || p.binding()) continue;
            int free = -1;
            for (int s = 9; s <= 35; s++) if (port.get(s) == null) { free = s; break; }
            if (free < 0) {
                if (!warnedFull) note("Smart Mending: inventory full, keeping armor on");
                warnedFull = true; return;
            }
            removed.put(i, new Stored(p, free));
            send(new Pending(5 + i, free, p, i, false));
            return;
        }
    }

    private void restore(int i) {
        Stored s = removed.get(i);
        if (port.get(5 + i) != null) { // player or server put something there
            removed.remove(i); note("Smart Mending: " + NAMES[i] + " slot already filled, leaving it"); return;
        }
        int from = -1;
        if (matches(port.get(s.slot()), s.item())) from = s.slot();
        else for (int n = 9; n <= 44; n++) if (matches(port.get(n), s.item())) { from = n; break; }
        if (from < 0) { removed.remove(i); note("Smart Mending: cannot find " + NAMES[i] + ", check inventory"); return; }
        send(new Pending(from, 5 + i, s.item(), i, true));
    }

    private static boolean matches(Item a, Item b) {
        return a != null && a.key().equals(b.key()) && a.damage() == b.damage();
    }

    private void send(Pending p) {
        port.move(p.from(), p.to()); pending = p; wait = cfg.confirmTicks;
        if (cfg.debug) port.say("move " + p.from() + " -> " + p.to(), false);
    }

    /** The server only corrects mismatches, so wait, then check the result still holds. */
    private boolean confirm() {
        if (--wait > 0) return false;
        Pending p = pending; pending = null;
        Item dest = port.get(p.to());
        boolean ok = dest != null && dest.key().equals(p.item().key()) && port.get(p.from()) == null;
        if (ok) { if (p.restoring()) removed.remove(p.armor()); return true; }
        halted = true; active = false; restoring = true;
        if (!p.restoring()) { if (port.get(p.from()) != null) removed.remove(p.armor()); }
        else if (++restoreFails >= 3) removed.clear();
        port.say("Smart Mending: move rejected, stopping. Check your armor.", false);
        return true;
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
