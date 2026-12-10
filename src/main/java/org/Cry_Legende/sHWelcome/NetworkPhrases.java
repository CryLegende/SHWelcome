package org.Cry_Legende.sHWelcome;

import org.Cry_Legende.sHWelcome.network.WelcomeDatabase;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Phrases gardées en base (avec SHNetwork), les mêmes sur tous les serveurs. La phrase d'un joueur est lue à sa
 * connexion et gardée en mémoire tant qu'il est là : le moment de l'accueil ne touche jamais la base.
 * Chargée seulement avec SHNetwork.
 */
final class NetworkPhrases implements PhraseStore {

    private final Plugin plugin;
    private final WelcomeDatabase db;
    private final Map<UUID, String> online = new ConcurrentHashMap<>();

    NetworkPhrases(Plugin plugin, WelcomeDatabase db) {
        this.plugin = plugin;
        this.db = db;
    }

    @Override
    public String get(UUID player) {
        return online.get(player);
    }

    @Override
    public void joined(UUID player) {
        async(() -> {
            try {
                db.phrase(player).ifPresent(p -> {
                    if (plugin.getServer().getPlayer(player) != null) {
                        online.put(player, p.phrase());
                    }
                });
            } catch (SQLException e) {
                plugin.getLogger().log(Level.FINE, "Phrase de bienvenue non lue : " + e.getMessage());
            }
        });
    }

    @Override
    public void quit(UUID player) {
        online.remove(player);
    }

    @Override
    public void save(UUID player, String name, String phrase, Consumer<Boolean> done) {
        async(() -> {
            boolean ok;
            try {
                db.savePhrase(player, name, phrase, System.currentTimeMillis());
                ok = true;
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING, "Phrase de bienvenue de " + name + " non enregistrée : " + e.getMessage());
                ok = false;
            }
            boolean saved = ok;
            sync(() -> {
                if (saved) {
                    if (phrase.isEmpty()) online.remove(player);
                    else online.put(player, phrase);
                }
                done.accept(saved);
            });
        });
    }

    @Override
    public void find(String name, Consumer<Lookup> done) {
        async(() -> {
            Lookup lookup;
            try {
                lookup = new Lookup(true, db.phraseNamed(name).map(NetworkPhrases::entry).orElse(null));
            } catch (SQLException e) {
                lookup = new Lookup(false, null);
            }
            Lookup result = lookup;
            sync(() -> done.accept(result));
        });
    }

    @Override
    public void delete(String name, Consumer<Lookup> done) {
        async(() -> {
            Lookup lookup;
            try {
                Optional<WelcomeDatabase.Phrase> found = db.phraseNamed(name);
                if (found.isPresent()) {
                    db.savePhrase(found.get().uuid(), found.get().name(), "", System.currentTimeMillis());
                }
                lookup = new Lookup(true, found.map(NetworkPhrases::entry).orElse(null));
            } catch (SQLException e) {
                lookup = new Lookup(false, null);
            }
            Lookup result = lookup;
            sync(() -> {
                if (result.entry() != null) online.remove(result.entry().uuid());
                done.accept(result);
            });
        });
    }

    private static Entry entry(WelcomeDatabase.Phrase p) {
        return new Entry(p.uuid(), p.name(), p.phrase());
    }

    private void async(Runnable task) {
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, task);
        }
    }

    private void sync(Runnable task) {
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, task);
        }
    }

    @Override
    public void close() {
        online.clear();
    }
}
