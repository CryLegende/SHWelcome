package org.Cry_Legende.sHWelcome;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nouveau joueur qu'on peut encore accueillir. Chaque joueur tape /bienvenue sur le fil de son monde : plusieurs l'accueillent en
 * même temps.
 */
final class NewPlayerEntry {

    final long joinTime;
    final Set<UUID> welcomers = ConcurrentHashMap.newKeySet();
    final String playerName;
    final UUID uuid;

    NewPlayerEntry(String playerName, UUID uuid, long joinTime) {
        this.playerName = playerName;
        this.uuid = uuid;
        this.joinTime = joinTime;
    }
}
