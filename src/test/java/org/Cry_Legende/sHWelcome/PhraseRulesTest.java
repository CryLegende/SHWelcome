package org.Cry_Legende.sHWelcome;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Règles de la phrase perso, avec les expressions interdites de la config fournie dans le jar. */
class PhraseRulesTest {

    private static PhraseRules rules() {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        List<String> forbidden = config.getStringList("phrase-perso.interdits");
        assertTrue(PhraseRules.invalidPatterns(forbidden).isEmpty());
        assertEquals(5, forbidden.size());
        return new PhraseRules(config.getString("phrase-perso.variable"), config.getInt("phrase-perso.longueur-max"), forbidden);
    }

    private static String error(String phrase) {
        return rules().check(phrase).error();
    }

    @Test
    void acceptsNormalPhrases() {
        for (String ok : List.of("Bienvenue {joueur} !", "Hey {JOUEUR}, amuse-toi bien. Pro tip : /is",
            "{joueur} bienvenue sur SkyHand :)", "Salut {joueur}. Me voilà pour t'aider", "Bienvenue {joueur}, 3.5 étoiles")) {
            assertNull(error(ok), ok);
        }
    }

    @Test
    void refusesAdvertising() {
        for (String pub : List.of("Bienvenue {joueur} viens sur play.autre.fr", "{joueur} discord.gg/abc",
            "{joueur} rejoins monserv(.)com", "{joueur} monserv dot net", "{joueur} https://x", "{joueur} www.site",
            "{joueur} ip 51.12.3.4", "{joueur} 51 . 12 . 3 . 4", "{joueur} discord dot gg slash x")) {
            assertEquals("adresse", error(pub), pub);
        }
    }

    @Test
    void otherRefusals() {
        assertEquals("commande", error("/op {joueur}"));
        assertEquals("sans-pseudo", error("Bienvenue à toi !"));
        assertEquals("trop-longue", error("{joueur} " + "a".repeat(80)));
    }

    @Test
    void cleansColoursAndSpacesAndEmptyMeansReset() {
        PhraseRules.Result r = rules().check("  &cBienvenue   §l{joueur}  &#ff0000! ");
        assertNull(r.error());
        assertEquals("Bienvenue {joueur} !", r.phrase());
        assertEquals("", rules().check("   ").phrase());
        assertNull(rules().check("").error());
    }

    @Test
    void appliesNameWhateverTheCase() {
        assertEquals("Bienvenue Steve_$1 et Steve_$1", rules().apply("Bienvenue {Joueur} et {joueur}", "Steve_$1"));
    }
}
