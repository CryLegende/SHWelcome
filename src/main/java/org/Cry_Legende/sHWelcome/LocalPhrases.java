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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Phrases gardées dans phrases.yml (serveur sans SHNetwork). Le fichier est lu une fois au démarrage, puis réécrit en
 * entier hors du fil principal après chaque changement (fichier temporaire puis renommage : jamais à moitié écrit).
 */
final class LocalPhrases implements PhraseStore {

    private final Plugin plugin;
    private final File file;
    private final Map<UUID, Entry> phrases = new ConcurrentHashMap<>();
    private final Object writeLock = new Object();
    // phrases.yml illisible au démarrage : rien n'est réécrit, pour ne pas l'écraser
    private volatile boolean broken;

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


    @Override
    public String get(UUID player) {
        Entry entry = phrases.get(player);
        return entry == null ? null : entry.phrase();
    }

    @Override
    public void joined(UUID player) {
    }

    @Override
    public void quit(UUID player) {
    }

    @Override
    public void save(UUID player, String name, String phrase, Consumer<Boolean> done) {
        if (broken) {
            done.accept(false);
            return;
        }
        if (phrase.isEmpty()) {
            phrases.remove(player);
        } else {
            phrases.put(player, new Entry(player, name, phrase));
        }
        writeLater();
        done.accept(true);
    }

    @Override
    public void find(String name, Consumer<Lookup> done) {
        done.accept(new Lookup(true, byName(name)));
    }

    @Override
    public void delete(String name, Consumer<Lookup> done) {
        Entry entry = byName(name);
        if (entry != null && !broken) {
            phrases.remove(entry.uuid());
            writeLater();
        }
        done.accept(new Lookup(!broken, entry));
    }

    private Entry byName(String name) {
        for (Entry entry : phrases.values()) {
            if (entry.name().equalsIgnoreCase(name)) {
                return entry;
            }
        }
        return null;
    }

    private void writeLater() {
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, this::write);
        } else {
            write();
        }
    }

    private void write() {
        synchronized (writeLock) {
            Map<UUID, Entry> snapshot = new LinkedHashMap<>(phrases);
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().setHeader(java.util.List.of(
                "Phrases de bienvenue écrites par les joueurs (/settings, bouton Message de bienvenue).",
                "Fichier tenu par le plugin : pour retirer une phrase, /shwelcome effacer <pseudo>."));
            for (Entry entry : snapshot.values()) {
                yaml.set(entry.uuid() + ".pseudo", entry.name());
                yaml.set(entry.uuid() + ".phrase", entry.phrase());
            }
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            try {
                Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING, "phrases.yml non écrit : " + e);
            }
        }
    }

    @Override
    public void close() {
    }
}
