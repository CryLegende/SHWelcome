package org.Cry_Legende.sHWelcome;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Avertissement du staff quand un joueur écrit ou retire sa phrase de bienvenue, comme l'espion de SHChatControl
 * prévient quand un joueur pose une pancarte : une ligne courte dans le chat, le texte du joueur au survol, et le
 * clic qui propose de l'effacer.
 *
 * <p>Le texte écrit par le joueur est posé tel quel, sans lire ses codes couleur : une phrase ne peut pas se
 * déguiser en message du serveur. Le staff qui a coupé son espion avec /spy n'est pas prévenu ici non plus : la
 * clé des données du joueur que /spy écrit est lue depuis config.yml, donc rien n'oblige SHChatControl à être là.
 */
final class Espion {

    static final String PERMISSION = "shwelcome.spy";
    /** Les valeurs écrites par le joueur sont posées en une seule passe, pour qu'aucune ne soit relue. */
    private static final Pattern VALEURS = Pattern.compile("%(apercu|phrase|avant)%");

    private final SHWelcome plugin;

    Espion(SHWelcome plugin) {
        this.plugin = plugin;
    }

    private boolean actif() {
        return plugin.getConfig().getBoolean("phrase-perso.espion.actif", true);
    }

    /**
     * Prévient le staff qu'un joueur vient d'écrire sa phrase.
     *
     * @param auteur  le joueur qui l'a écrite ; il n'est pas prévenu
     * @param avant   sa phrase d'avant, ou null s'il n'en avait pas
     * @param phrase  le texte qu'il a écrit
     * @param apercu  la phrase telle que les joueurs la verront
     */
    void phraseEcrite(Player auteur, String avant, String phrase, String apercu) {
        if (!actif()) {
            return;
        }
        envoyer(auteur, "phrase-perso.espion.ecrite", avant, phrase, apercu);
    }

    /**
     * Prévient le staff qu'un joueur vient de retirer sa phrase.
     *
     * @param auteur le joueur qui l'a retirée ; il n'est pas prévenu
     * @param avant  la phrase qu'il avait
     */
    void phraseRetiree(Player auteur, String avant) {
        if (!actif() || !plugin.getConfig().getBoolean("phrase-perso.espion.retraits", true)) {
            return;
        }
        envoyer(auteur, "phrase-perso.espion.retiree", avant, "", "");
    }

    private void envoyer(Player auteur, String cle, String avant, String phrase, String apercu) {
        String aucune = plugin.message("phrase-perso.espion.aucune");
        Map<String, String> valeurs = new LinkedHashMap<>();
        valeurs.put("apercu", apercu == null || apercu.isEmpty() ? aucune : apercu);
        valeurs.put("phrase", phrase == null || phrase.isEmpty() ? aucune : phrase);
        valeurs.put("avant", avant == null || avant.isEmpty() ? aucune : avant);
        Component ligne = composant(cle, auteur.getName(), valeurs);
        if (ligne == null) {
            return;
        }
        for (Player staff : plugin.getServer().getOnlinePlayers()) {
            if (!staff.equals(auteur) && staff.hasPermission(PERMISSION) && !espionCoupe(staff)) {
                staff.sendMessage(ligne);
            }
        }
    }

    /** Vrai quand ce membre du staff a coupé son espion (la clé que /spy écrit dans ses données). */
    private boolean espionCoupe(Player staff) {
        String texte = plugin.getConfig().getString("phrase-perso.espion.cle-espion-coupe", "");
        if (texte == null || texte.isBlank()) {
            return false;
        }
        NamespacedKey cle = NamespacedKey.fromString(texte.toLowerCase(java.util.Locale.ROOT));
        return cle != null && staff.getPersistentDataContainer().has(cle, PersistentDataType.BYTE);
    }

    /**
     * Construit la ligne depuis messages.yml : {@code texte:} la ligne, {@code survol:} les lignes du survol,
     * {@code suggerer:} la commande écrite dans le chat au clic. {@code %joueur%} est remplacé avant la lecture
     * des couleurs, les valeurs écrites par le joueur après, pour que leurs codes restent du texte.
     */
    private Component composant(String cle, String joueur, Map<String, String> valeurs) {
        String texte = plugin.message(cle + ".texte");
        if (texte.isEmpty()) {
            texte = plugin.message(cle);
        }
        if (texte.isEmpty()) {
            return null;
        }
        Component ligne = poser(texte, joueur, valeurs);
        List<String> survol = plugin.messageLines(cle + ".survol");
        if (!survol.isEmpty()) {
            List<Component> lignes = new ArrayList<>();
            for (String brute : survol) {
                lignes.add(poser(brute, joueur, valeurs));
            }
            ligne = ligne.hoverEvent(Component.join(JoinConfiguration.newlines(), lignes));
        }
        String suggerer = plugin.message(cle + ".suggerer");
        if (!suggerer.isEmpty()) {
            ligne = ligne.clickEvent(ClickEvent.suggestCommand(suggerer.replace("%joueur%", joueur)));
        }
        return ligne;
    }

    /**
     * Pose %joueur% avant la lecture des couleurs et les valeurs du joueur après, en une seule passe : un code
     * couleur ou un autre %nom% dans le texte d'un joueur reste du texte.
     */
    static Component poser(String modele, String joueur, Map<String, String> valeurs) {
        Component composant = LegacyComponentSerializer.legacyAmpersand()
                .deserialize(modele.replace("%joueur%", joueur));
        if (!VALEURS.matcher(modele).find()) {
            return composant;
        }
        return composant.replaceText(constructeur -> constructeur.match(VALEURS)
                .replacement((trouvaille, texteTrouve) -> {
                    String valeur = valeurs.get(trouvaille.group(1));
                    return Component.text(valeur == null ? trouvaille.group() : valeur);
                }));
    }
}
