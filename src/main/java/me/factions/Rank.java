package me.factions;

public enum Rank {
    MEMBER, VETERAN, MOD, COOWNER, OWNER;

    boolean atLeast(Rank other) {
        return ordinal() >= other.ordinal();
    }

    String label() {
        return this == COOWNER ? "co-owner" : name().toLowerCase(java.util.Locale.ROOT);
    }

    static Rank parse(String text) {
        for (Rank r : values())
            if (r.name().equalsIgnoreCase(text.replace("-", "").replace("veteren", "veteran"))) return r;
        return null;
    }
}
