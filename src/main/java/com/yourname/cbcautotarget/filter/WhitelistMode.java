package com.yourname.cbcautotarget.filter;

public enum WhitelistMode {
    TARGET,
    IGNORE,
    FOLLOW;

    private static final WhitelistMode[] VALUES = values();

    public static WhitelistMode fromId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : TARGET;
    }

    public int id() { return ordinal(); }
}
