package me.factions;

import java.util.*;

public class Faction {
    final String name;
    final Map<UUID, Rank> ranks = new LinkedHashMap<>();
    final Set<UUID> invites = new HashSet<>();   // cleared on restart
    final Set<String> claims = new HashSet<>();  // "world,chunkX,chunkZ"
    final Map<String, UUID> plotOwners = new HashMap<>();
    final Map<String, Rank> access = new HashMap<>();

    final Set<String> open = new HashSet<>();    // members may build here

    org.bukkit.Location home;

    Faction(String name) {
        this.name = name;
    }

    Rank rank(UUID id) {
        return ranks.get(id);
    }

    void remove(UUID id) {
        ranks.remove(id);
        plotOwners.values().removeIf(id::equals);
    }
}
