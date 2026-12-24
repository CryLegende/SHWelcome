package org.Cry_Legende.sHWelcome;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.Cry_Legende.sHWelcome.utils.ActionLog;
import org.Cry_Legende.socle.Couleurs;
import org.Cry_Legende.socle.DialogBlindness;
import org.Cry_Legende.socle.FichierConfig;
import org.Cry_Legende.socle.FichierYaml;
import org.Cry_Legende.socle.Socle;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

public class SHWelcome extends JavaPlugin implements Listener, TabCompleter {

    private final Map<String, NewPlayerEntry> newPlayers = new ConcurrentHashMap<>();
    // Bienvenues du jour par joueur, gardées dans compteurs.yml et remises à zéro à minuit
    private DailyCounters counters;
    private volatile YamlConfiguration config = new YamlConfiguration();
    private volatile FileConfiguration messages;
    // Message de bienvenue personnalisé (grades) et l'aveuglement pendant ses dialogues
    private Personnalisation perso;
    private DialogBlindness blindness;

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        config = load("config.yml", "réglages");
        messages = load("messages.yml", "textes");
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::cleanupExpiredPlayers, 1200L, 1200L);
        counters = new DailyCounters(new File(getDataFolder(), "compteurs.yml"), Clock.systemDefaultZone());
        String problem = counters.load();
        if (problem != null) {
            getLogger().warning(problem);
        }
        enablePersonalPhrases();

        for (String name : List.of("bienvenue", "shwelcome")) {
            PluginCommand command = getCommand(name);
            if (command != null) {
                command.setExecutor(this);
                command.setTabCompleter(this);
            }
        }
    }

    /** Phrases des joueurs, dans phrases.yml. */
    private void enablePersonalPhrases() {
        LocalPhrases store = new LocalPhrases(this, new File(getDataFolder(), "phrases.yml"));
        String problem = store.load();
        if (problem != null) {
            getLogger().warning(problem);
        }
        blindness = new DialogBlindness(this, getConfig().getBoolean("phrase-perso.aveugler-pendant-dialogues", true));
        Dialogs dialogs = new Dialogs(this, blindness);
        getServer().getPluginManager().registerEvents(dialogs, this);
        perso = new Personnalisation(this, store, dialogs);
        getServer().getPluginManager().registerEvents(perso, this);
    }

    @Override
    public void onDisable() {
        if (perso != null) {
            perso.close();
        }
        if (blindness != null) {
            blindness.shutdown();
        }
        saveCounters();
    }

    /** Écrit les compteurs du jour ; une erreur d'écriture est journalisée, rien d'autre n'est touché. */
    private void saveCounters() {
        if (counters == null) return;
        try {
            counters.save();
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "compteurs.yml non écrit, les bienvenues du jour seront perdues au prochain redémarrage : " + e);
        }
    }

    /** Réglages de config.yml, complétés par les options nouvelles du jar. */
    @Override
    public FileConfiguration getConfig() {
        return config;
    }

    /**
     * Charge un fichier du dossier du plugin, complété par les options nouvelles du jar. Un fichier illisible au
     * démarrage laisse les valeurs du jar.
     */
    private YamlConfiguration load(String name, String what) {
        try {
            return FichierConfig.charger(this, name);
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().warning(name + " illisible, " + what + " du jar utilisés : " + e.getMessage());
            return YamlConfiguration.loadConfiguration(new InputStreamReader(getResource(name), StandardCharsets.UTF_8));
        }
    }

    /**
     * Relit config.yml et messages.yml. Un fichier illisible laisse tout en l'état : l'erreur (fichier, ligne,
     * problème) est donnée à l'expéditeur et à la console. Les accueils en attente et les compteurs de bienvenues
     * ne sont pas touchés.
     */
    void reloadFiles(CommandSender sender) {
        YamlConfiguration loadedConfig;
        YamlConfiguration loadedMessages;
        String current = "config.yml";
        try {
            // les deux sont vérifiés avant que l'un d'eux reçoive ses options nouvelles
            check("config.yml");
            check("messages.yml");
            loadedConfig = FichierConfig.charger(this, "config.yml");
            current = "messages.yml";
            loadedMessages = FichierConfig.charger(this, "messages.yml");
        } catch (FichierYaml.Illisible e) {
            refuseReload(sender, e.fichier(), e.ligne() > 0 ? String.valueOf(e.ligne()) : "?", e.probleme());
            return;
        } catch (IOException | InvalidConfigurationException e) {
            // la cause dit la même chose sans le nom du fichier, donné à part
            Throwable cause = e instanceof InvalidConfigurationException && e.getCause() != null ? e.getCause() : e;
            refuseReload(sender, current, "?", String.valueOf(cause.getMessage()));
            return;
        }
        config = loadedConfig;
        messages = loadedMessages;
        perso.reload();
        blindness.setEnabled(getConfig().getBoolean("phrase-perso.aveugler-pendant-dialogues", true));
        sender.sendMessage(color(message("reload")));
    }

    private void check(String name) throws IOException {
        File file = new File(getDataFolder(), name);
        try {
            if (file.isFile()) {
                FichierYaml.lire(name, Files.readString(file.toPath(), StandardCharsets.UTF_8));
            }
        } catch (CharacterCodingException e) {
            // pas en UTF-8 : FichierConfig le dit en clair juste après
        }
    }

    private void refuseReload(CommandSender sender, String file, String line, String problem) {
        getLogger().warning("Rechargement refusé, ancienne configuration conservée : " + file + " ligne " + line + " : " + problem);
        sender.sendMessage(color(message("reload-failed").replace("%file%", file).replace("%line%", line).replace("%error%", problem)));
    }

    String message(String key) {
        // getString rend le toString() d'une section ou d'une liste au lieu de null : isString dit la vérité
        String value = messages.isString(key) ? messages.getString(key) : null;
        return value == null ? "" : value;
    }

    /** Texte de messages.yml sur plusieurs lignes (liste), ou une seule ligne. */
    List<String> messageLines(String key) {
        if (messages.isList(key)) {
            return messages.getStringList(key);
        }
        String value = messages.getString(key);
        return value == null ? List.of() : List.of(value);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.hasPlayedBefore()) return;
        UUID uuid = player.getUniqueId();
        String name = player.getName();

        Bukkit.getScheduler().scheduleSyncDelayedTask(this, () -> {
            // reparti aussitôt : personne à accueillir
            if (Bukkit.getPlayer(uuid) != null) {
                announce(name, uuid, System.currentTimeMillis());
            }
        }, Math.max(0L, getConfig().getLong("announce_delay_ticks")));
    }

    /**
     * Annonce un nouveau joueur aux joueurs de ce serveur et le garde en mémoire le temps qu'on puisse l'accueillir.
     */
    void announce(String newName, UUID uuid, long joinTime) {
        Component line = Couleurs.composant(message("clickable_message").replace("%player%", newName))
            .clickEvent(ClickEvent.runCommand(message("clickable_command").replace("%player%", newName)))
            .hoverEvent(HoverEvent.showText(Couleurs.composant(message("clickable_hover").replace("%player%", newName))));
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getUniqueId().equals(uuid)) {
                online.sendMessage(line);
            }
        }

        newPlayers.put(newName.toLowerCase(), new NewPlayerEntry(newName, uuid, joinTime));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("shwelcome")) {
            adminCommand(sender, args);
            return true;
        }
        if (!cmd.getName().equalsIgnoreCase("bienvenue")) {
            return false;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color(message("player-only")));
            return true;
        }
        if (!player.hasPermission("shwelcome.use")) {
            player.sendMessage(color(message("no-permission")));
            return true;
        }
        handleWelcomeCommand(player, args);
        return true;
    }

    private void adminCommand(CommandSender sender, String[] args) {
        List<String> allowed = allowedSubcommands(sender);
        if (allowed.isEmpty()) {
            sender.sendMessage(color(message("no-permission")));
        } else if (args.length >= 1 && args[0].equalsIgnoreCase("reload") && allowed.contains("reload")) {
            reloadFiles(sender);
        } else if (args.length == 2 && allowed.contains(args[0].toLowerCase(Locale.ROOT))) {
            String name = cleanName(args[1]);
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "ouvrir" -> {
                    Player target = Bukkit.getPlayerExact(name);
                    if (target == null) {
                        sender.sendMessage(color(message("phrase-perso.hors-ligne").replace("%joueur%", name)));
                    } else {
                        perso.open(target);
                    }
                }
                case "voir" -> perso.show(sender, name);
                case "effacer" -> perso.erase(sender, name);
                default -> sender.sendMessage(color(message("usage-line").replace("%commands%", String.join("|", allowed))));
            }
        } else {
            sender.sendMessage(color(message("usage-line").replace("%commands%", String.join("|", allowed))));
        }
    }

    /** Sous-commandes de /shwelcome que l'expéditeur a le droit d'utiliser. */
    private List<String> allowedSubcommands(CommandSender sender) {
        List<String> subs = new ArrayList<>();
        if (sender.hasPermission("shwelcome.admin.reload")) {
            subs.add("reload");
        }
        for (String sub : List.of("ouvrir", "voir", "effacer")) {
            if (sender.hasPermission("shwelcome.admin." + sub)) {
                subs.add(sub);
            }
        }
        return subs;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!cmd.getName().equalsIgnoreCase("shwelcome")) {
            return args.length == 1 && sender instanceof Player player ? newcomersFor(player.getUniqueId(), args[0]) : List.of();
        }
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String sub : allowedSubcommands(sender)) {
                if (sub.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(sub);
                }
            }
        } else if (args.length == 2 && !args[0].equalsIgnoreCase("reload")
            && allowedSubcommands(sender).contains(args[0].toLowerCase(Locale.ROOT))) {
            return null; // pseudos des joueurs en ligne
        }
        return out;
    }

    private void handleWelcomeCommand(Player player, String[] args) {
        String targetName = args.length > 0 ? String.join(" ", args) : null;
        NewPlayerEntry entry = null;

        if (targetName != null) {
            // Nettoyage des guillemets et caractères spéciaux
            targetName = cleanName(targetName);
            if (targetName.equalsIgnoreCase(player.getName())) {
                player.sendMessage(color(message("cannot_welcome_self")));
                return;
            }
            entry = newPlayers.get(targetName.toLowerCase());
        } else {
            entry = latestEntryFor(player.getUniqueId());
        }

        if (entry == null) {
            player.sendMessage(color(message("no_new_players")));
            return;
        }

        if (isExpired(entry)) {
            player.sendMessage(color(message("cooldown_expired")));
            newPlayers.remove(entry.playerName.toLowerCase());
            return;
        }

        if (!entry.welcomers.add(player.getUniqueId())) {
            player.sendMessage(color(message("already_welcomed")));
            return;
        }

        // Au-delà de la limite du jour (remise à zéro à minuit), la bienvenue part sans récompense
        int limit = getConfig().getInt("daily_limit");
        boolean rewarded = counters.tryTake(player.getUniqueId(), limit);
        if (rewarded) {
            Bukkit.getScheduler().runTaskAsynchronously(this, this::saveCounters);
        } else {
            player.sendMessage(color(message("daily_limit_reached").replace("%limit%", String.valueOf(limit))));
        }

        // par son UUID : une recherche par pseudo trouverait un autre joueur au pseudo proche quand il est reparti
        Player newPlayer = Bukkit.getPlayer(entry.uuid);
        if (newPlayer != null) {
            greet(player, newPlayer.getName());
        }
        if (rewarded) {
            reward(player, entry.playerName);
        }
    }

    /** Pseudo tapé après /b, sans guillemets ni barres obliques inverses. */
    String cleanName(String typed) {
        return typed.replace("\"", "").replace("\\", "");
    }

    /** Pseudos des nouveaux que ce joueur peut encore accueillir et qui commencent par ce qu'il a tapé. */
    private List<String> newcomersFor(UUID welcomer, String typed) {
        String start = cleanName(typed).toLowerCase(Locale.ROOT);
        return newPlayers.values().stream()
            .filter(e -> !e.uuid.equals(welcomer) && !e.welcomers.contains(welcomer) && !isExpired(e))
            .map(e -> e.playerName).filter(name -> name.toLowerCase(Locale.ROOT).startsWith(start)).sorted().toList();
    }

    /** Nouveau joueur encore accueillable que ce joueur n'a pas accueilli, le dernier arrivé. */
    NewPlayerEntry latestEntryFor(UUID welcomer) {
        return latest(newPlayers.values(), welcomer);
    }

    /** Le dernier arrivé que ce joueur peut encore accueillir : jamais lui-même. */
    static NewPlayerEntry latest(Collection<NewPlayerEntry> entries, UUID welcomer) {
        return entries.stream()
            .filter(e -> !e.uuid.equals(welcomer) && !e.welcomers.contains(welcomer))
            .max(Comparator.comparingLong(e -> e.joinTime))
            .orElse(null);
    }

    /** Vrai quand le délai pour accueillir ce joueur est dépassé. */
    boolean isExpired(NewPlayerEntry entry) {
        return System.currentTimeMillis() - entry.joinTime > windowMillis();
    }

    long windowMillis() {
        return getConfig().getInt("cooldown_seconds") * 1000L;
    }

    /** Le joueur écrit dans le chat une ligne de bienvenue au nouveau joueur. */
    void greet(Player welcomer, String newPlayerName) {
        String own = perso.phraseFor(welcomer, newPlayerName);
        if (own != null) {
            welcomer.chat(sanitizeMessage(own));
            return;
        }
        List<String> messages = getConfig().getStringList("messages_de_bienvenue");
        if (messages.isEmpty()) {
            return;
        }
        welcomer.chat(sanitizeMessage(messages.get(ThreadLocalRandom.current().nextInt(messages.size()))
            .replace("%new_player%", newPlayerName)));
    }

    /** Commandes de récompense, puis ligne dans SHLogs. */
    void reward(Player welcomer, String newPlayerName) {
        getConfig().getStringList("reward_commands").forEach(command ->
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                command.replace("%player%", welcomer.getName()))
        );

        ActionLog.write(this, getConfig().getString("log_file", "bienvenues"),
            getConfig().getString("reward_log_format", "%player% -> souhaite la bienvenue à %new_player% (%reward%)")
                .replace("%player%", welcomer.getName())
                .replace("%new_player%", newPlayerName)
                .replace("%reward%", getConfig().getString("reward_log_text", "2 tokens et 5 EXP de network")));
    }

    /** Texte à dire dans le chat : un § ou un caractère de contrôle déconnecterait le joueur qui le dit. */
    private static String sanitizeMessage(String message) {
        return message.replaceAll("§.|[\\p{Cntrl}§]", "");
    }

    private void cleanupExpiredPlayers() {
        newPlayers.values().removeIf(this::isExpired);
    }

    String color(String text) {
        return Couleurs.codes(text);
    }
}
