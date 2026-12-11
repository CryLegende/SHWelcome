package org.Cry_Legende.sHWelcome;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.Cry_Legende.sHWelcome.utils.ActionLog;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Message de bienvenue personnalisé, réservé aux grades (permission {@value #PERMISSION}). Le joueur l'écrit dans un
 * dialogue natif ouvert depuis /settings ; un client trop ancien pour les dialogues l'écrit dans le chat. La phrase est
 * dite à la place des phrases du serveur quand il accueille un nouveau joueur, tant qu'il garde son grade.
 * Chaque changement est écrit dans le journal des bienvenues (SHLogs), pour la modération.
 */
final class Personnalisation implements Listener {

    static final String PERMISSION = "shwelcome.personnaliser";
    private static final String KIND = "phrase";

    private final SHWelcome plugin;
    private final PhraseStore store;
    private final Dialogs dialogs;
    /** Avertit le staff quand un joueur écrit ou retire sa phrase. */
    private final Espion espion;
    // Saisie par le chat (client sans dialogues) : fin de l'attente, en nanosecondes
    private final Map<UUID, Long> chatInput = new ConcurrentHashMap<>();
    private volatile PhraseRules rules;

    Personnalisation(SHWelcome plugin, PhraseStore store, Dialogs dialogs) {
        this.plugin = plugin;
        this.store = store;
        this.dialogs = dialogs;
        this.espion = new Espion(plugin);
        reload();
    }

    /** Relit la variable, la longueur et les expressions interdites de config.yml. */
    void reload() {
        List<String> forbidden = plugin.getConfig().getStringList("phrase-perso.interdits");
        for (String bad : PhraseRules.invalidPatterns(forbidden)) {
            plugin.getLogger().warning("phrase-perso.interdits : expression invalide ignorée : " + bad);
        }
        rules = new PhraseRules(plugin.getConfig().getString("phrase-perso.variable", "{joueur}"),
            plugin.getConfig().getInt("phrase-perso.longueur-max", 60), forbidden);
    }

    boolean enabled() {
        return plugin.getConfig().getBoolean("phrase-perso.actif", true);
    }

    /**
     * Phrase à dire pour accueillir ce nouveau joueur, ou null pour une phrase du serveur : fonction coupée, grade
     * perdu, pas de phrase, ou phrase qui ne passe plus les règles actuelles.
     */
    String phraseFor(Player welcomer, String newPlayer) {
        if (!enabled() || !welcomer.hasPermission(PERMISSION)) {
            return null;
        }
        String own = store.get(welcomer.getUniqueId());
        if (own == null) {
            return null;
        }
        PhraseRules.Result check = rules.check(own);
        if (!check.ok() || check.phrase().isEmpty()) {
            return null;
        }
        return rules.apply(check.phrase(), newPlayer);
    }

    // ------------------------------------------------------------------ ouverture (bouton de /settings)

    /** Ouvre la saisie pour ce joueur : dialogue, ou chat si son client ne sait pas afficher les dialogues. */
    void open(Player player) {
        if (!enabled()) {
            player.sendMessage(plugin.color(plugin.message("phrase-perso.coupee")));
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(plugin.color(plugin.message("phrase-perso.sans-grade")));
            return;
        }
        String current = store.get(player.getUniqueId());
        String initial = current != null ? current : vars(plugin.message("phrase-perso.exemple"));
        if (dialogs != null && dialogs.supported(player) && showDialog(player, null, initial)) {
            return;
        }
        askInChat(player);
    }

    private boolean showDialog(Player player, String error, String initial) {
        Dialogs.Screen screen = new Dialogs.Screen(
            vars(String.join("\n", plugin.messageLines("phrase-perso.titre"))),
            plugin.messageLines("phrase-perso.texte").stream().map(this::vars).toList(),
            error == null ? null : vars(plugin.message("phrase-perso.erreurs." + error)),
            new Dialogs.Field(vars(plugin.message("phrase-perso.champ")), initial, rules.maxLength()),
            plugin.message("phrase-perso.bouton-valider"),
            plugin.message("phrase-perso.bouton-annuler"));
        return dialogs.show(player, KIND, screen, this::answered, () -> askInChat(player));
    }

    private void answered(Player player, boolean confirmed, String text) {
        if (!confirmed) {
            dialogs.close(player);
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            dialogs.close(player);
            player.sendMessage(plugin.color(plugin.message("phrase-perso.sans-grade")));
            return;
        }
        PhraseRules.Result result = rules.check(text);
        if (!result.ok()) {
            // même fenêtre, avec l'erreur en tête et le texte tapé pour le corriger
            if (!showDialog(player, result.error(), result.phrase())) {
                dialogs.close(player);
                player.sendMessage(plugin.color(prefixError(result.error())));
            }
            return;
        }
        dialogs.close(player);
        save(player, result.phrase());
    }

    // ------------------------------------------------------------------ saisie par le chat (clients anciens)

    private void askInChat(Player player) {
        long ttl = Math.max(10L, plugin.getConfig().getLong("phrase-perso.delai-saisie-chat", 60L)) * 1_000_000_000L;
        chatInput.put(player.getUniqueId(), System.nanoTime() + ttl);
        for (String line : plugin.messageLines("phrase-perso.chat")) {
            player.sendMessage(plugin.color(vars(line)));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Long until = chatInput.get(id);
        if (until == null) {
            return;
        }
        if (System.nanoTime() - until >= 0) {
            chatInput.remove(id, until);
            return;
        }
        // ce message est la réponse : il ne part pas dans le chat
        event.setCancelled(true);
        chatInput.remove(id, until);
        String typed = PlainTextComponentSerializer.plainText().serialize(event.message()).strip();
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> chatAnswer(player, typed));
    }

    private void chatAnswer(Player player, String typed) {
        if (!player.isOnline()) {
            return;
        }
        String lower = typed.toLowerCase(Locale.ROOT);
        if (lower.equals(plugin.getConfig().getString("phrase-perso.mot-annuler", "annuler").toLowerCase(Locale.ROOT))) {
            player.sendMessage(plugin.color(plugin.message("phrase-perso.annule")));
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(plugin.color(plugin.message("phrase-perso.sans-grade")));
            return;
        }
        String text = lower.equals(plugin.getConfig().getString("phrase-perso.mot-aucune", "aucune").toLowerCase(Locale.ROOT)) ? "" : typed;
        PhraseRules.Result result = rules.check(text);
        if (!result.ok()) {
            player.sendMessage(plugin.color(prefixError(result.error())));
            askInChat(player);
            return;
        }
        save(player, result.phrase());
    }

    private String prefixError(String error) {
        return plugin.message("phrase-perso.prefixe-erreur") + vars(plugin.message("phrase-perso.erreurs." + error));
    }

    // ------------------------------------------------------------------ enregistrement

    private void save(Player player, String phrase) {
        String before = store.get(player.getUniqueId());
        store.save(player.getUniqueId(), player.getName(), phrase, ok -> {
            if (!ok) {
                player.sendMessage(plugin.color(plugin.message("phrase-perso.echec")));
                return;
            }
            if (phrase.isEmpty()) {
                if (before != null) {
                    log(plugin.message("phrase-perso.journal-retiree"), player.getName(), before);
                    espion.phraseRetiree(player, before);
                }
                player.sendMessage(plugin.color(plugin.message("phrase-perso.retiree")));
                return;
            }
            log(plugin.message("phrase-perso.journal-ecrite"), player.getName(), phrase);
            String apercu = rules.apply(phrase, player.getName());
            espion.phraseEcrite(player, before, phrase, apercu);
            player.sendMessage(plugin.color(plugin.message("phrase-perso.enregistree")
                .replace("%apercu%", apercu)));
        });
    }

    // ------------------------------------------------------------------ staff : /shwelcome voir | effacer

    void show(org.bukkit.command.CommandSender sender, String name) {
        store.find(name, lookup -> {
            if (!lookup.ok()) {
                sender.sendMessage(plugin.color(plugin.message("phrase-perso.echec")));
            } else if (lookup.entry() == null) {
                sender.sendMessage(plugin.color(plugin.message("phrase-perso.staff-aucune").replace("%joueur%", name)));
            } else {
                sender.sendMessage(plugin.color(plugin.message("phrase-perso.staff-voir")
                    .replace("%joueur%", lookup.entry().name()).replace("%phrase%", lookup.entry().phrase())));
            }
        });
    }

    void erase(org.bukkit.command.CommandSender sender, String name) {
        store.delete(name, lookup -> {
            if (!lookup.ok()) {
                sender.sendMessage(plugin.color(plugin.message("phrase-perso.echec")));
            } else if (lookup.entry() == null) {
                sender.sendMessage(plugin.color(plugin.message("phrase-perso.staff-aucune").replace("%joueur%", name)));
            } else {
                log(plugin.message("phrase-perso.journal-effacee").replace("%staff%", sender.getName()),
                    lookup.entry().name(), lookup.entry().phrase());
                sender.sendMessage(plugin.color(plugin.message("phrase-perso.staff-effacee")
                    .replace("%joueur%", lookup.entry().name())));
            }
        });
    }

    private void log(String format, String player, String phrase) {
        ActionLog.write(plugin, plugin.getConfig().getString("log_file", "bienvenues"),
            format.replace("%joueur%", player).replace("%phrase%", phrase));
    }

    /** Remplace %variable% et %max% dans un texte de messages.yml. */
    private String vars(String text) {
        PhraseRules r = rules;
        return text.replace("%variable%", r.variable()).replace("%max%", String.valueOf(r.maxLength()));
    }

    // ------------------------------------------------------------------ connexion

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (event.getPlayer().hasPermission(PERMISSION)) {
            store.joined(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        chatInput.remove(event.getPlayer().getUniqueId());
        store.quit(event.getPlayer().getUniqueId());
    }

    void close() {
        chatInput.clear();
        if (dialogs != null) {
            dialogs.clear();
        }
        store.close();
    }
}
