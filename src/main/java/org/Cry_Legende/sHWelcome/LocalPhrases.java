package org.Cry_Legende.sHWelcome;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Phrases de bienvenue écrites par les joueurs, gardées dans phrases.yml. Le fichier est lu une fois au démarrage, puis réécrit en
 * entier hors du fil principal après chaque changement (fichier temporaire puis renommage : jamais à moitié écrit).
 */
final class LocalPhrases {

    /** Phrase d'un joueur et le pseudo qu'il avait en l'écrivant. */
    record Entry(UUID uuid, String name, String phrase) {
    }

    private final Plugin plugin;
    private final File file;
    private final Map<UUID, Entry> phrases = new ConcurrentHashMap<>();
    private final Object writeLock = new Object();
    // phrases.yml illisible au démarrage : rien n'est réécrit, pour ne pas l'écraser
    private volatile boolean broken;
    // Un changement n'est pas encore dans le fichier
    private volatile boolean dirty;

    LocalPhrases(Plugin plugin, File file) {
        this.plugin = plugin;
        this.file = file;
    }

    /** Lit phrases.yml ; renvoie un problème à journaliser, ou null. Un fichier illisible n'est jamais réécrit vide. */
    String load() {
        if (!file.exists()) {
            return null;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            broken = true;
            return "phrases.yml illisible, phrases des joueurs ignorées et fichier laissé tel quel : " + e.getMessage();
        }
        for (String key : yaml.getKeys(false)) {
            ConfigurationSection section = yaml.getConfigurationSection(key);
            if (section == null) continue;
            try {
                UUID id = UUID.fromString(key);
                String phrase = section.getString("phrase", "");
                if (!phrase.isEmpty()) {
                    phrases.put(id, new Entry(id, section.getString("pseudo", "?"), phrase));
                }
            } catch (IllegalArgumentException ignored) {
                // clé qui n'est pas un UUID : ignorée
            }
        }
        return null;
    }

    /** Phrase du joueur, ou null. */
    String get(UUID player) {
        Entry entry = phrases.get(player);
        return entry == null ? null : entry.phrase();
    }

    /** Faux si phrases.yml était illisible au démarrage : rien ne s'enregistre tant qu'il n'est pas réparé. */
    boolean writable() {
        return !broken;
    }

    /** Enregistre la phrase (vide : supprimée). Faux si elle ne peut pas être gardée. */
    boolean save(UUID player, String name, String phrase) {
        if (broken) {
            return false;
        }
        if (phrase.isEmpty()) {
            phrases.remove(player);
        } else {
            phrases.put(player, new Entry(player, name, phrase));
        }
        writeLater();
        return true;
    }

    /** Phrase enregistrée sous ce pseudo, ou null. */
    Entry find(String name) {
        for (Entry entry : phrases.values()) {
            if (entry.name().equalsIgnoreCase(name)) {
                return entry;
            }
        }
        return null;
    }

    /** Supprime la phrase enregistrée sous ce pseudo ; rend celle qui a été supprimée, ou null. */
    Entry delete(String name) {
        Entry entry = broken ? null : find(name);
        if (entry != null) {
            phrases.remove(entry.uuid());
            writeLater();
        }
        return entry;
    }

    private void writeLater() {
        dirty = true;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, this::write);
    }

    /** Écrit le fichier s'il ne l'est pas déjà ; à l'arrêt, un changement qui attendait son tour n'est pas perdu. */
    void write() {
        synchronized (writeLock) {
            if (!dirty) {
                return;
            }
            // baissé avant la copie : une phrase changée pendant l'écriture en demande une autre
            dirty = false;
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().setHeader(List.of(
                "Phrases de bienvenue écrites par les joueurs (/settings, bouton Message de bienvenue).",
                "Fichier tenu par le plugin : pour retirer une phrase, /shwelcome effacer <pseudo>."));
            for (Entry entry : phrases.values()) {
                yaml.set(entry.uuid() + ".pseudo", entry.name());
                yaml.set(entry.uuid() + ".phrase", entry.phrase());
            }
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            try {
                Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                dirty = true;
                plugin.getLogger().log(Level.WARNING, "phrases.yml non écrit : " + e);
            }
        }
    }
}
