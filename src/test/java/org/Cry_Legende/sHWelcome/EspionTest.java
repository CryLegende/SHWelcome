package org.Cry_Legende.sHWelcome;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** La ligne envoyée au staff ne doit jamais laisser le texte d'un joueur se déguiser en texte du serveur. */
class EspionTest {

    private static String brut(Component composant) {
        return PlainTextComponentSerializer.plainText().serialize(composant);
    }

    @Test
    @DisplayName("les codes couleur du modèle sont lus, ceux du joueur restent du texte")
    void codesDuJoueurNonLus() {
        Component ligne = Espion.poser("&7Texte écrit &f%phrase%", "Cry",
                Map.of("phrase", "&cSalut &l{joueur} §4!"));
        assertEquals("Texte écrit &cSalut &l{joueur} §4!", brut(ligne));
    }

    @Test
    @DisplayName("le modèle garde ses couleurs, et la valeur du joueur prend celle qui la précède")
    void couleursDuModele() {
        Component ligne = Espion.poser("&7Avant &f%avant%", "Cry", Map.of("avant", "coucou"));
        assertEquals("Avant coucou", brut(ligne));
        assertEquals(NamedTextColor.GRAY, couleurDe(ligne, "Avant "));
        assertEquals(NamedTextColor.WHITE, couleurDe(ligne, "coucou"));
    }

    /** La couleur du morceau de l'arbre qui porte ce texte. */
    private static TextColor couleurDe(Component racine, String texte) {
        if (racine instanceof TextComponent morceau && morceau.content().equals(texte)) {
            return racine.color();
        }
        for (Component enfant : racine.children()) {
            TextColor trouvee = couleurDe(enfant.color() == null ? enfant.color(racine.color()) : enfant, texte);
            if (trouvee != null) {
                return trouvee;
            }
        }
        return null;
    }

    @Test
    @DisplayName("un %nom% écrit par le joueur n'est pas remplacé à son tour")
    void pasDeSecondePasse() {
        Component ligne = Espion.poser("&7écrit &f%phrase% &7aperçu &f%apercu%", "Cry",
                Map.of("phrase", "%apercu% %joueur%", "apercu", "Bienvenue Cry"));
        assertEquals("écrit %apercu% %joueur% aperçu Bienvenue Cry", brut(ligne));
    }

    @Test
    @DisplayName("%joueur% du modèle est remplacé, et une valeur absente reste écrite telle quelle")
    void joueurEtValeurAbsente() {
        assertEquals("SPY Cry a écrit", brut(Espion.poser("&5SPY &d%joueur% &7a écrit", "Cry", Map.of())));
        assertEquals("avant %avant%", brut(Espion.poser("&7avant %avant%", "Cry", Map.of("phrase", "x"))));
    }

    @Test
    @DisplayName("un modèle sans valeur à poser passe sans toucher au texte")
    void modeleSansValeur() {
        assertEquals("Il disait", brut(Espion.poser("&7Il disait", "Cry", Map.of("avant", "coucou"))));
    }
}
