package dev.smartmending.core;
public class Settings {
    public enum Priority { DAMAGE_LOST, RECENT_COMBAT, MOST_WORN }
    public boolean enabled = true, autoActivate = true, manageArmor = true,
            notifications = true, hud = true, debug = false;
    public Priority priority = Priority.DAMAGE_LOST;
    public int maxRemoved = 2;     // armor pieces allowed off at once
    public int confirmTicks = 10;  // raise on high ping
}
