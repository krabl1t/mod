package dev.smartmending.core;
/** key identifies the item regardless of its damage. */
public record Item(Object key, int damage, int max, boolean mending, boolean binding) {
    public int repairable() { return mending ? damage : 0; }
}
