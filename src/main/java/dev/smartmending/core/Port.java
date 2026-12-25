package dev.smartmending.core;
/** Slots are player-screen ids: armor 5..8, main inventory 9..35. */
public interface Port {
    Item get(int slot);          // null when empty
    int bottles();
    boolean holdingBottle();
    boolean canAct();            // no screen open, cursor empty
    void move(int from, int to); // two pickup clicks
    void say(String message, boolean status);
}
