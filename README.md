<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHWelcome

*/bienvenue : souhaiter la bienvenue aux nouveaux joueurs contre une petite récompense.*

<img src="https://img.shields.io/badge/Paper-26.4-f2a900?style=for-the-badge" alt="Paper 26.4"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

/bienvenue : souhaiter la bienvenue aux nouveaux joueurs contre une petite récompense.

Utilisé sur : **Opale**.

## Dépendances

- Optionnelles : `SHLogs`, `ViaVersion` (version du client, pour choisir entre fenêtre et chat)

## Limite quotidienne

`daily_limit` bienvenues récompensées par joueur et par jour. Le compteur repart de zéro **à minuit** (heure du serveur) et **survit aux redémarrages** : il est écrit dans `plugins/SHWelcome/compteurs.yml` (le jour en cours seulement, écrit à chaque bienvenue récompensée et à l'arrêt).

## Logs

Chaque bienvenue récompensée est écrite dans SHLogs, dans le fichier `bienvenues` (`log_file`). Le texte de la ligne se règle avec `reward_log_format` et la récompense affichée avec `reward_log_text`. Une bienvenue sans récompense (limite quotidienne atteinte) n'est pas écrite. Sans SHLogs, la ligne est écrite dans la console.

## Message de bienvenue personnalisé

Un joueur qui a la permission `shwelcome.personnaliser` (un grade) écrit sa propre phrase d'accueil dans une fenêtre native de Minecraft, ouverte par `/shwelcome ouvrir <pseudo>` (lancé par la console depuis un bouton de menu). Elle remplace les phrases du serveur quand il accueille un nouveau joueur, tant qu'il garde son grade. La fenêtre prévient que toute utilisation à des fins de publicité ou tout autre abus est sanctionnable.

La phrase doit contenir `{joueur}` (remplacé par le pseudo du nouveau joueur). Elle est refusée si elle commence par `/`, dépasse la longueur maximale ou contient un lien, une adresse de site ou de serveur, une IP (expressions de `phrase-perso.interdits`). Les couleurs sont retirées. Un champ vide revient aux phrases du serveur. Les clients trop anciens pour les fenêtres (avant 1.21.6) écrivent la phrase dans le chat.

Chaque phrase écrite, retirée ou effacée par le staff est notée dans le journal des bienvenues. Les phrases sont gardées dans `phrases.yml`.

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/bienvenue [pseudo]` | `/b` | Accueillir un nouveau joueur (le dernier arrivé sans pseudo). Le clic sur l'annonce lance cette commande. | `shwelcome.use` |
| `/shwelcome ouvrir <pseudo>` | — | Ouvre à ce joueur la fenêtre de son message de bienvenue (refusé sans `shwelcome.personnaliser`). | `shwelcome.admin.ouvrir` |
| `/shwelcome voir <pseudo>` | — | Affiche le message de bienvenue de ce joueur. | `shwelcome.admin.voir` |
| `/shwelcome effacer <pseudo>` | — | Efface le message de bienvenue de ce joueur (noté dans le journal). | `shwelcome.admin.effacer` |
| `/shwelcome reload` | — | Recharge `config.yml` et `messages.yml` (console comprise). Un fichier YAML invalide laisse l'ancienne configuration en place et affiche le fichier et la ligne de l'erreur. Les accueils en attente et les compteurs ne sont pas touchés. | `shwelcome.admin.reload` |

Un nouveau joueur ne peut pas s'accueillir lui-même. Avec Tab, `/bienvenue` propose les nouveaux qu'on peut encore accueillir. Un nouveau reparti aussitôt n'est pas annoncé.

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shwelcome.use` | Souhaiter la bienvenue (`/bienvenue`, alias `/b`). | `true` |
| `shwelcome.admin` | Toutes les sous-commandes de `/shwelcome`. | `op` |
| `shwelcome.admin.reload` | `/shwelcome reload`. | `op` |
| `shwelcome.admin.ouvrir` | `/shwelcome ouvrir`. | `op` |
| `shwelcome.admin.voir` | `/shwelcome voir`. | `op` |
| `shwelcome.admin.effacer` | `/shwelcome effacer`. | `op` |
| `shwelcome.spy` | Prévenu dans le chat quand un joueur écrit ou retire son message de bienvenue, le texte au survol. | `op` |
| `shwelcome.personnaliser` | Écrire son propre message de bienvenue. | `false` |

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHWelcome/
├── <a href="src/main/resources/config.yml">config.yml</a>
└── <a href="src/main/resources/messages.yml">messages.yml</a>
</pre>

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le pom parent et les classes communes viennent de [SHSocle](https://github.com/CryLegende/SHSocle) : `mvn install` dans son dossier avant la première compilation.

Le jar est généré dans `target/`.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
