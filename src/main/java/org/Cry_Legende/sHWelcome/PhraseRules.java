package org.Cry_Legende.sHWelcome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Vérifie la phrase de bienvenue écrite par un joueur. La phrase est dite dans le chat par le joueur lui-même
 * ({@code Player#chat}) : elle passe donc aussi par les filtres du chat, mais ce qui ne doit jamais y arriver est refusé
 * ici, dès l'enregistrement : commande (une ligne qui commence par / serait exécutée), couleurs, adresses, longueur.
 */
final class PhraseRules {

    /** Résultat : la phrase nettoyée, ou la clé du message d'erreur (dans la section dialogue de messages.yml). */
    record Result(String phrase, String error) {
        boolean ok() {
            return error == null;
        }
    }

    private static final Pattern COLOR_CODES = Pattern.compile("(?i)[&§](#[0-9a-f]{6}|[0-9a-fk-orx])");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private final String variable;
    private final int maxLength;
    private final List<Pattern> forbidden;

    /**
     * @param variable  texte remplacé par le pseudo du nouveau joueur ({joueur})
     * @param maxLength longueur maximale de la phrase, variable comprise
     * @param forbidden expressions régulières refusées (adresses de sites, de serveurs, liens Discord...) ; une
     *                  expression invalide est ignorée et rapportée par {@link #invalidPatterns}
     */
    PhraseRules(String variable, int maxLength, List<String> forbidden) {
        this.variable = variable;
        this.maxLength = Math.max(variable.length() + 1, maxLength);
        List<Pattern> patterns = new ArrayList<>();
        for (String regex : forbidden) {
            try {
                patterns.add(Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
            } catch (PatternSyntaxException ignored) {
                // signalée au chargement par invalidPatterns
            }
        }
        this.forbidden = patterns;
    }

    static List<String> invalidPatterns(List<String> forbidden) {
        List<String> bad = new ArrayList<>();
        for (String regex : forbidden) {
            try {
                Pattern.compile(regex);
            } catch (PatternSyntaxException e) {
                bad.add(regex);
            }
        }
        return bad;
    }

    String variable() {
        return variable;
    }

    int maxLength() {
        return maxLength;
    }

    /** Phrase nettoyée (espaces, couleurs) ; une phrase vide veut dire « revenir aux phrases du serveur ». */
    Result check(String typed) {
        String phrase = typed == null ? "" : typed;
        phrase = COLOR_CODES.matcher(phrase).replaceAll("");
        phrase = SPACES.matcher(phrase).replaceAll(" ").strip();
        if (phrase.isEmpty()) {
            return new Result("", null);
        }
        if (phrase.length() > maxLength) {
            return new Result(phrase, "trop-longue");
        }
        if (phrase.startsWith("/")) {
            return new Result(phrase, "commande");
        }
        if (!phrase.toLowerCase(Locale.ROOT).contains(variable.toLowerCase(Locale.ROOT))) {
            return new Result(phrase, "sans-pseudo");
        }
        // la variable elle-même ne doit pas fausser le contrôle des adresses
        String scanned = apply(phrase, " ");
        for (Pattern pattern : forbidden) {
            if (pattern.matcher(scanned).find()) {
                return new Result(phrase, "adresse");
            }
        }
        return new Result(phrase, null);
    }

    /** Phrase prête pour le chat : la variable remplacée par le pseudo, quelle que soit sa casse. */
    String apply(String phrase, String newPlayer) {
        return Pattern.compile(Pattern.quote(variable), Pattern.CASE_INSENSITIVE)
            .matcher(phrase).replaceAll(Matcher.quoteReplacement(newPlayer));
    }
}
