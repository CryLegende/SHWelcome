package org.Cry_Legende.sHWelcome;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Phrases de bienvenue écrites par les joueurs. {@link #get} lit la mémoire (fil principal, sans attente) ; les
 * écritures et les recherches par pseudo répondent plus tard, toujours sur le fil principal.
 */
interface PhraseStore {

    /** Phrase d'un joueur et le pseudo qu'il avait en l'écrivant. */
    record Entry(UUID uuid, String name, String phrase) {
    }

    /** Réponse d'une recherche : ok faux si la base n'a pas répondu ; entry nul si le joueur n'a pas de phrase. */
    record Lookup(boolean ok, Entry entry) {
    }

    /** Phrase du joueur, ou null. */
    String get(UUID player);

    /** Joueur connecté : sa phrase est chargée en mémoire si elle vient d'une base. */
    void joined(UUID player);

    /** Joueur parti : sa phrase peut quitter la mémoire. */
    void quit(UUID player);

    /** Enregistre la phrase (vide : supprimée). done reçoit vrai si elle est bien gardée. */
    void save(UUID player, String name, String phrase, Consumer<Boolean> done);

    /** Phrase enregistrée sous ce pseudo. */
    void find(String name, Consumer<Lookup> done);

    /** Supprime la phrase enregistrée sous ce pseudo ; done reçoit celle qui a été supprimée. */
    void delete(String name, Consumer<Lookup> done);

    void close();
}
