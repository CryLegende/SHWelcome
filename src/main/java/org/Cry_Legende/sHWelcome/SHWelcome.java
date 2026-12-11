package org.Cry_Legende.sHWelcome;

import net.md_5.bungee.api.chat.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.Cry_Legende.sHWelcome.network.NetBus;
import org.Cry_Legende.sHWelcome.network.ShNetworkBus;
import org.Cry_Legende.sHWelcome.network.WelcomeDatabase;
import org.Cry_Legende.sHWelcome.utils.ActionLog;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public class SHWelcome extends JavaPlugin implements Listener, TabCompleter {

    private final Map<String, NewPlayerEntry> newPlayers = new ConcurrentHashMap<>();
    // Sans SHNetwork : bienvenues du jour par joueur, gardées dans compteurs.yml et remises à zéro à minuit
    private DailyCounters counters;
    private volatile YamlConfiguration config = new YamlConfiguration();
    private volatile FileConfiguration messages;
    // Non nul seulement avec SHNetwork : nouveau joueur décidé pour tout le réseau, accueils comptés en base
    private NetworkWelcome net;
    // Section 'reseau' lue au démarrage : un reload qui la voit changer prévient qu'un redémarrage est nécessaire
    private Map<String, Object> startNetworkSettings = Map.of();
    // Message de bienvenue personnalisé (grades) et l'aveuglement pendant ses dialogues
    private Personnalisation perso;
    private DialogBlindness blindness;

    @Override
    public void onEnable() {
        config = load("config.yml", "réglages");
        messages = load("messages.yml", "textes");
        startNetworkSettings = networkSettings();
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::cleanupExpiredPlayers, 1200L, 1200L);
        enableNetwork();
        if (net == null) {
            counters = new DailyCounters(new File(getDataFolder(), "compteurs.yml"), Clock.systemDefaultZone());
            String problem = counters.load();
            if (problem != null) {
                getLogger().warning(problem);
            }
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

    /** Phrases des joueurs : en base avec SHNetwork, sinon dans phrases.yml. */
    private void enablePersonalPhrases() {
        PhraseStore store;
        if (net != null) {
            store = new NetworkPhrases(this, net.database());
        } else {
            LocalPhrases local = new LocalPhrases(this, new File(getDataFolder(), "phrases.yml"));
            String problem = local.load();
            if (problem != null) {
                getLogger().warning(problem);
            }
            store = local;
        }
        blindness = new DialogBlindness(this, getConfig().getBoolean("phrase-perso.aveugler-pendant-dialogues", true));
        Dialogs dialogs = new Dialogs(this, blindness);
        getServer().getPluginManager().registerEvents(dialogs, this);
        perso = new Personnalisation(this, store, dialogs);
        getServer().getPluginManager().registerEvents(perso, this);
        // rechargement à chaud : les joueurs déjà là retrouvent leur phrase
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission(Personnalisation.PERMISSION)) {
                store.joined(online.getUniqueId());
            }
        }
    }

    @Override
    public void onDisable() {
        if (perso != null) {
            perso.close();
        }
        if (blindness != null) {
            blindness.shutdown();
        }
        if (net != null) {
            net.close();
        }
        saveCounters();
    }

    /** Écrit les compteurs du jour (sans SHNetwork) ; une erreur d'écriture est journalisée, rien d'autre n'est touché. */
    private void saveCounters() {
        if (counters == null) return;
        try {
            counters.save();
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "compteurs.yml non écrit, les bienvenues du jour seront perdues au prochain redémarrage : " + e);
        }
    }

    /**
     * Passe en mode réseau si SHNetwork est installé et 'reseau.actif' est vrai. Les classes qui touchent à SHNetwork
     * ne sont résolues qu'ici : sans lui, rien n'est chargé et le plugin garde son fonctionnement d'origine.
     */
    private void enableNetwork() {
        if (!getConfig().getBoolean("reseau.actif", true)) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("SHNetwork")) return;
        WelcomeDatabase db = null;
        try {
            NetBus bus = ShNetworkBus.open();
            db = new WelcomeDatabase(
                getConfig().getString("reseau.base-de-donnees.url"),
                getConfig().getString("reseau.base-de-donnees.utilisateur"),
                getConfig().getString("reseau.base-de-donnees.mot-de-passe"),
                Math.max(250, getConfig().getInt("reseau.base-de-donnees.delai-ms", 3000)),
                getConfig().getString("reseau.premiere-connexion.table", "Global.sh_track_firstseen"));
            NetworkWelcome welcome = new NetworkWelcome(this, bus, db, getConfig().getString("reseau.canal", "welcome"));
            net = welcome;
            welcome.enable();
            getLogger().info("SHNetwork détecté : nouveaux joueurs et accueils partagés entre les serveurs, en base.");
        } catch (RuntimeException | LinkageError e) {
            net = null;
            if (db != null) db.close();
            getLogger().log(Level.SEVERE, "SHNetwork présent mais inutilisable, accueils locaux à ce serveur : " + e);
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
            YamlConfiguration jar = new YamlConfiguration();
            try (InputStream in = getResource(name)) {
                if (in != null) {
                    jar.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                }
            } catch (IOException | InvalidConfigurationException ex) {
                getLogger().warning(name + " par défaut illisible : " + ex.getMessage());
            }
            return jar;
        }
    }

    /** Relit un fichier déjà vérifié par {@link ReloadException#read} et y ajoute les options nouvelles du jar. */
    private YamlConfiguration reload(String name) throws ReloadException {
        try {
            return FichierConfig.charger(this, name);
        } catch (IOException | InvalidConfigurationException e) {
            throw new ReloadException(name, 0, String.valueOf(e.getMessage()));
        }
    }

    private Map<String, Object> networkSettings() {
        ConfigurationSection section = getConfig().getConfigurationSection("reseau");
        return section == null ? Map.of() : section.getValues(true);
    }

    /**
     * Relit config.yml et messages.yml. Un fichier illisible laisse tout en l'état : l'erreur (fichier, ligne,
     * problème) est donnée à l'expéditeur et à la console. Les accueils en attente et les compteurs de bienvenues
     * ne sont pas touchés.
     */
    void reloadFiles(CommandSender sender) {
        YamlConfiguration loadedConfig;
        YamlConfiguration loadedMessages;
        try {
            ReloadException.read(new File(getDataFolder(), "config.yml"));
            ReloadException.read(new File(getDataFolder(), "messages.yml"));
            loadedConfig = reload("config.yml");
            loadedMessages = reload("messages.yml");
        } catch (ReloadException e) {
            getLogger().warning("Rechargement refusé, ancienne configuration conservée : " + e.getMessage());
            sender.sendMessage(color(message("reload-failed")
                .replace("%file%", e.file()).replace("%line%", e.line()).replace("%error%", e.problem())));
            return;
        }
        config = loadedConfig;
        messages = loadedMessages;
        if (perso != null) {
            perso.reload();
        }
        if (blindness != null) {
            blindness.setEnabled(getConfig().getBoolean("phrase-perso.aveugler-pendant-dialogues", true));
        }
        sender.sendMessage(color(message("reload")));
        if (!networkSettings().equals(startNetworkSettings)) {
            sender.sendMessage(color(message("reload-network")));
        }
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
            if (net != null) {
                // Joueur jamais vu sur ce serveur : le réseau décide s'il est vraiment nouveau
                net.newcomerJoined(uuid, name);
                return;
            }
            announce(name, uuid, System.currentTimeMillis());
        }, Math.max(0L, getConfig().getLong("announce_delay_ticks")));
    }

    /**
     * Annonce un nouveau joueur aux joueurs de ce serveur et le garde en mémoire le temps qu'on puisse l'accueillir.
     * Avec SHNetwork, l'annonce arrive du bus sur chaque serveur.
     */
    void announce(String newName, UUID uuid, long joinTime) {
        String rawMessage = sanitizeMessage(message("clickable_message"))
            .replace("%player%", newName);

        TextComponent component = new TextComponent(TextComponent.fromLegacyText(
            ChatColor.translateAlternateColorCodes('&', rawMessage)
        ));

        component.setClickEvent(new ClickEvent(
            ClickEvent.Action.RUN_COMMAND,
            message("clickable_command").replace("%player%", newName)
        ));

        component.setHoverEvent(new HoverEvent(
            HoverEvent.Action.SHOW_TEXT,
            new ComponentBuilder().append(TextComponent.fromLegacyText(color(message("clickable_hover").replace("%player%", newName)))).create()
        ));

        Bukkit.getOnlinePlayers().stream()
            .filter(p -> !p.getName().equalsIgnoreCase(newName))
            .forEach(p -> p.spigot().sendMessage(component));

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
        } else if (args.length == 2 && allowed.contains(args[0].toLowerCase(Locale.ROOT)) && perso != null) {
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
            return null; // /bienvenue : pseudos des joueurs en ligne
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
        if (net != null) {
            net.welcome(player, targetName);
            return;
        }
        NewPlayerEntry entry = null;

        if (targetName != null) {
            // Nettoyage des guillemets et caractères spéciaux
            targetName = cleanName(targetName);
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

        if (entry.welcomers.contains(player.getUniqueId())) {
            player.sendMessage(color(message("already_welcomed")));
            return;
        }

        // Vérification de la limite journalière (remise à zéro à minuit)
        if (counters.count(player.getUniqueId()) >= getConfig().getInt("daily_limit")) {
            player.sendMessage(color(message("daily_limit_reached")
                .replace("%limit%", String.valueOf(getConfig().getInt("daily_limit")))));
            // Même si la récompense n'est pas donnée, on marque que le joueur a effectué son accueil
            entry.welcomers.add(player.getUniqueId());

            // Envoi du message de bienvenue
            Player newPlayer = Bukkit.getPlayer(entry.playerName);
            if (newPlayer != null && newPlayer.isOnline()) {
                greet(player, newPlayer.getName());
            }
            return;
        }

        // Si la limite n'est pas atteinte, on poursuit normalement
        entry.welcomers.add(player.getUniqueId());
        counters.increment(player.getUniqueId());
        if (isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(this, this::saveCounters);
        }

        Player newPlayer = Bukkit.getPlayer(entry.playerName);
        if (newPlayer != null && newPlayer.isOnline()) {
            greet(player, newPlayer.getName());
        }

        reward(player, entry.playerName);
    }

    /** Pseudo tapé après /b, sans guillemets ni barres obliques inverses. */
    String cleanName(String typed) {
        return typed.replace("\"", "").replace("\\", "");
    }

    /** Nouveau joueur encore accueillable que ce joueur n'a pas accueilli, le dernier arrivé. */
    NewPlayerEntry latestEntryFor(UUID welcomer) {
        return newPlayers.values().stream()
            .filter(e -> !e.welcomers.contains(welcomer))
            .max(Comparator.comparingLong(e -> e.joinTime))
            .orElse(null);
    }

    NewPlayerEntry entryNamed(String name) {
        return newPlayers.get(name.toLowerCase());
    }

    /** Garde en mémoire un nouveau joueur connu par la base mais dont l'annonce n'est pas arrivée sur ce serveur. */
    NewPlayerEntry remember(String name, UUID uuid, long joinTime) {
        return newPlayers.computeIfAbsent(name.toLowerCase(), k -> new NewPlayerEntry(name, uuid, joinTime));
    }

    void forget(NewPlayerEntry entry) {
        newPlayers.remove(entry.playerName.toLowerCase());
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
        String own = perso == null ? null : perso.phraseFor(welcomer, sanitizeMessage(newPlayerName));
        if (own != null) {
            welcomer.chat(sanitizeMessage(own));
            return;
        }
        List<String> messages = getConfig().getStringList("messages_de_bienvenue");
        if (messages.isEmpty()) {
            return;
        }
        String msg = messages.get(new Random().nextInt(messages.size()))
            .replace("%new_player%", sanitizeMessage(newPlayerName));
        // Envoi sécurisé du message
        welcomer.chat(sanitizeMessage(msg));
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

    private String sanitizeMessage(String message) {
        return ChatColor.stripColor(message);
    }

    private void cleanupExpiredPlayers() {
        long currentTime = System.currentTimeMillis();
        newPlayers.entrySet().removeIf(entry ->
            currentTime - entry.getValue().joinTime > getConfig().getInt("cooldown_seconds") * 1000L
        );
    }

    String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}
