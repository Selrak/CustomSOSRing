# Choix d'architecture

Pourquoi le code est fait ainsi, au vu de la [spécification](SPECIFICATION.md). Le code est dans `app/src/main/java/com/lorenzomarci/sosring/`.

## 1. Un fork qui reste proche de l'original

- **Amont** : JackRushante/SOSRing, tag v2.25.1, commit `f4b962c`. Licence GPL-3.0-or-later, mentions conservées.
- **Branches** : `main` garde la référence amont ; `development` reçoit le travail du fork, par PR fusionnées avec un commit de fusion.
- **Variante `custom`** : mêmes sources que la variante `fdroid`, avec son propre identifiant (`fr.selrak.appelsurgents`) pour s'installer à côté de l'original. Le paquet Kotlin garde le nom d'origine, ce qui facilite les comparaisons avec l'amont.
- **Partage de position retiré** (31/12/2026), avec tout ce qui ne servait qu'à lui : carte, chiffrement entre téléphones, QR codes, serveur, mise à jour automatique et variante `internal`. Les variantes `fdroid` et `custom` ont maintenant les mêmes sources. Les données laissées par cette fonction sont effacées au démarrage. Les anciennes sauvegardes restent lisibles.
- **Aucune fusion automatique** de l'amont : chaque intégration est une décision. Un cherry-pick partiel ne fait pas avancer la référence.
- **Moteur d'appels d'origine conservé** (`RepeatCallTracker`), modifié seulement sur besoin démontré et couvert par des tests.
- Ancien projet `Selrak/urgence-sonnerie` : laissé intact, sa spec a servi de source.

## 2. Principe : la règle d'un côté, Android de l'autre

Chaque décision est une fonction pure dans un objet `*Policy`, `*Form` ou `*Plan`, sans dépendance à l'état du téléphone. Les services Android lisent l'état, appellent la règle, exécutent. Les règles se testent donc sur le Mac, sans téléphone. C'est le style de SOS Ring, prolongé.

| Rôle | Fichiers |
|---|---|
| Surveillance des appels, son, vibration, restauration | `CallMonitorService` |
| Compteur d'appels répétés | `RepeatCallPolicy`, `RepeatCallStore` |
| Lecture des notifications de messages | `VipMessageNotificationListener` |
| Accès temporaires : priorité, reconnaissance et format | `TemporaryAuthorization.kt` |
| Accès temporaires : nuit, prolongation, arrêt, raccourcis, ordre d'affichage | `TemporaryAccessRules.kt` |
| Accès temporaires : stockage | `TemporaryAuthorizationStore` |
| Pause | `PausePolicy` |
| Accueil | `HomeFragment`, dans `MainActivity` |
| Panneau d'un accès ou d'un raccourci | `AccessForm` (règles), `AccessFragment` (écran), `ContactSuggestions` |
| Photos : recherche, dessin du rond | `ContactPhotos`, `PhotoDisc` |
| Notification permanente | `MonitoringNoticePolicy`, `MonitoringNotification` |
| Widget | `ShortcutWidget` |
| Textes de l'accueil, du panneau et du widget | `AccessLabels` |
| Relance | `EscalationPlan`, `TemporaryEscalation`, `SwipeReadPolicy` |
| Création par partage | `ShareToTemporaryActivity`, `SharedContactParser`, `PhoneBookLookup` |
| Avant déverrouillage | `BootReceiver`, `LockedCallService`, `DirectBootSnapshot`, `RingtoneCache` |

## 3. Choix, un par un

### Alerter
- **Départ très bas assumé** (Selrak, 01/01/2027) : un VIP qui raccroche en quelques secondes n'avait sans doute rien d'urgent ; s'il insiste 10 s, l'alerte est au maximum. La montée filtre donc les fausses urgences. La vibration forte, elle, part tout de suite.
- **Montée progressive : deux réponses acceptées pour le niveau de chaque cran**, décibels (documentation d'Android) ou amplitude de 0 à 1 (S25 sous Android 17). Sans quoi la montée part presque au maximum.
- **Ne rien ajouter quand le téléphone sonne déjà, sauf pour une relance** : à la première alerte, le système ou la messagerie sonne en même temps ; à la relance, plus rien ne sonne.
- **Son sur le flux d'alarme** : seul flux qui traverse silencieux et Ne pas déranger sur tous les appareils. On ne touche ni au mode de sonnerie ni au volume de sonnerie : il n'y a que deux réglages à remettre, volume d'alarme et filtre Ne pas déranger.
- **Rien si le téléphone est déjà audible** (`AudioOverridePolicy`) : évite deux sonneries superposées.
- **État sauvegardé avant l'alerte** : si Android tue l'application en pleine alerte, le service remet tout en place à son retour.
- **Restauration prudente** (`DndRestorePolicy`) : on ne remet l'ancien filtre que si le téléphone est encore dans l'état que nous avons imposé. Le volume d'alarme, lui, est toujours remis : une touche de volume pressée pendant l'alerte veut dire « silence », pas « change mon réveil ».
- **Vibration à 255, usage alarme** (`AlertVibrationPolicy`) : l'usage média d'origine peut être atténué par les réglages Samsung.

### Compter les appels
- **Garde de 2 s contre les appels renvoyés par le réseau** (`REPRESENTATION_MS`) : sur O2 Allemagne en itinérance, un appel refusé revient environ 1 s après. Un humain ne rappelle pas si vite : l'établissement seul prend 2,2 à 3,4 s, mesurés.
- **Historique haché, horloge monotone** : aucun numéro sur le disque, et un changement d'heure ne fausse pas la fenêtre.
- **Processus mort pendant un appel** : issue inconnue, donc appel oublié plutôt que supposé manqué.

### Reconnaître un contact

- **Une personne, tous ses numéros** (`PersonPolicy`, `PersonNumbers`) : la fiche est lue au moment de l'appel, donc rien à recopier quand elle change. Le numéro exact est cherché d'abord, puis les autres numéros de sa fiche. Un VIP garde un numéro principal (`number`), clé du compteur et de la sonnerie, et les autres dans `moreNumbers`, secours si le répertoire est illisible : le moteur d'appels n'a pas changé.
- **Numéro sur plusieurs fiches** : écarté du rapprochement si chaque fiche a un numéro que l'autre n'a pas. Une fiche contenue dans une autre est un doublon de la même personne.
- **Appel ordinaire reconnu sans le nom** : deux personnes peuvent porter le même.
- **WhatsApp par le nom** : la notification ne donne qu'un identifiant anonyme (`…@lid`), pas de numéro. Après la première reconnaissance, on mémorise le lien entre l'empreinte de la conversation et l'accès. Ce lien ne sert qu'à reconnaître un contact dont le nom affiché change : il ne passe jamais devant un accès plus récent, et il est oublié quand l'accès est modifié.
- **Du nom affiché au numéro par le répertoire** (`numbersForSender`) : seulement pour ajouter des personnes reconnues. Contrairement aux appels, un numéro trouvé ainsi n'écarte jamais un accès au même nom : un accès créé sans numéro garde sa priorité.
- **Les messages restés silencieux sont mémorisés aussi** (empreinte hachée, 300 conversations au plus) : republiés après l'activation d'un accès, ils passeraient sinon pour nouveaux. Comparer l'heure d'envoi au début de l'accès aurait fait taire un message envoyé avant mais arrivé après, par exemple au retour du réseau.
- **Un message = une conversation et une heure d'envoi.** Le nombre de messages affichés ne compte que si l'heure manque : Google Messages publie un même SMS deux fois, avec un compteur différent.
- **Appels WhatsApp : l'état du téléphone, complété par la notification** (`AppCallPolicy`). Android signale ces appels comme un appel masqué ; la notification de WhatsApp donne l'appelant environ 0,3 s après. On transmet cet appelant au compteur existant pour la même sonnerie, sans second mécanisme : les règles des VIP sont inchangées. Une alerte « Tout le monde » déjà lancée est arrêtée, puis décidée de nouveau.
- **Appelant inconnu : `isInManagedCall`** distingue un appel d'application d'un appel ordinaire masqué, que ce secours ne doit pas toucher. Une notification d'appel d'une autre application (Telegram…) l'annule aussi. Autres voies écartées : le [filtrage d'appels](https://developer.android.com/reference/android/telecom/CallScreeningService) ne mentionne pas les appels d'applications ; le [service d'appel](https://developer.android.com/reference/android/telecom/InCallService) demande de remplacer l'application Téléphone ou une montre associée.
- **Silhouette de WhatsApp reconnue à ses aplats** : trois couleurs couvrent au moins 90 % de l'image. Un logo très simple peut être pris pour elle ; on ne perd qu'une image.
- **Compte WhatsApp inactif : la notification seule** (`isInactiveAccountCall`, `callerIn`). Android ne signale aucun appel ; le titre est le compte appelé et le texte contient l'appelant. Elle n'a pas de type d'appel : on la reconnaît à sa balise `ringing_call`, qu'une mise à jour de WhatsApp peut changer.
- **Lire l'appelant dans la phrase** : un numéro d'abord, après avoir retiré les marques de sens d'écriture et ramené toutes les espaces et tous les tirets à une seule forme ; sinon ce qui suit « Appel vocal de » ; dans une autre langue, la plus longue fin de phrase qui est un contact, un VIP ou une personne en laisser-passer.
- **Une notification qui survit à son appel** : un nouvel appel, WhatsApp ou ordinaire, met fin au précédent et compte à part. La garde de 2 s contre les renvois du réseau ne s'applique pas après un tel appel : mieux vaut une alerte de trop qu'un 2ᵉ appel manqué. Couper l'alerte à 15 s est écarté : elle réveillerait moins sûrement.
- **Pas d'appairage** pour les accès temporaires : il consommerait le premier message, souvent le seul.
- **Une seule règle de priorité, le dernier activé** : pour une même personne, pour « Tout le monde » et pour les homonymes. Pas de question à l'utilisateur, pas d'exception à retenir. « Le plus insistant gagne » est abandonné : il aurait fait sonner Sam en pleine réunion malgré un « Sam vibre 30 min » tout récent.
- **Priorité portée par une heure d'activation**, distincte du début et de l'ordre de la liste : un accès fini que l'on prolonge repasse premier sans être recréé.
- **Des accès jamais combinés** : le dernier activé s'applique seul, même plus discret. Sinon « Sam vibre 30 min » ne pourrait pas faire taire « Sam sonne » pendant une réunion. Pour les deux alertes à la fois : un seul accès, « Vibre » et « Sonne » cochés.
- **Un raccourci reconnaît son accès par un identifiant**, pas par la personne : deux raccourcis pour Sam donnent bien deux accès côte à côte.
- **Pause de nuit jugée aussi sur l'heure du message** : une messagerie peut republier la même notification le matin.
- **Partage par « Exporter la discussion »** : seul chemin de WhatsApp vers le menu de partage d'Android ; « Partager le contact » reste interne à WhatsApp. On ne lit que le sujet, jamais l'archive. Modifier WhatsApp est exclu (conditions d'utilisation, risque pour le compte).
- **Partage reçu** : contenus `content://` seulement, 64 Ko au plus, pour qu'une autre application ne puisse pas nous faire lire un fichier quelconque.

### Groupes de discussion
- **Règles à part** (`DiscussionPolicy`) : un groupe n'est ni un nom ni un numéro. Les mêler à la reconnaissance des personnes aurait mis en jeu des règles éprouvées.
- **Par identifiant de conversation, sinon par nom** : deux groupes peuvent porter le même nom, et un groupe être renommé. Un nom saisi à la main ou un appel n'a pas d'identifiant.
- **Nom saisi rapproché à chaque décision, jamais remplacé dans l'accès** (`TypedNames`) : le vrai groupe peut n'apparaître qu'après un autre de nom voisin, et doit alors l'emporter.
- **Rythme enregistré par activation de l'accès** : toucher de nouveau un raccourci repart de zéro.
- **Appel de groupe** : le nom est lu dans le titre de la notification. Supposé, aucun n'a encore été observé.

### Accès, raccourcis et pause
- **Un groupe est développé à la lecture** (`Groups`) : en mémoire, un accès contient tous ceux qu'il laisse passer, membres des groupes compris ; les règles d'appel et de message n'ont donc pas changé. Sur le disque, seulement ce qui est choisi à part et l'identifiant des groupes : un groupe modifié vaut aussitôt partout.
- **Enregistrer une liste lue avant un changement de groupe** (« Annuler ») : elle est d'abord remise à jour (`Groups.follow`), et personne ne se perd si le groupe a été supprimé entre-temps.
- **Retirer quelqu'un efface la conversation mémorisée** de l'accès, sinon ses messages WhatsApp passeraient encore par elle.
- **Anciens noms de groupe** (jusqu'au 02/01/2027, un nom posé sur des ensembles de personnes) : convertis une fois, à la première lecture, en une seule écriture. Une version antérieure de l'application ne saurait pas relire le résultat.
- **La pause ne passe pas par le moteur des VIP** : elle n'est vérifiée que pour les accès temporaires. Elle n'a donc rien à faire dans la copie lue avant déverrouillage, ni d'alarme de fin : on compare l'heure au moment d'alerter.
- **Plus d'interrupteur ni d'heures calmes** (31/12/2026) : ils pouvaient couper les VIP. Il reste une marque « surveillance déjà démarrée », qui évite de lancer le service au redémarrage avant que l'utilisateur ait donné les autorisations.
- **Deux déclencheurs pour relancer la surveillance** : l'ordre d'Android (démarrage, mise à jour) et la reconnexion de l'écoute des notifications. Android a déjà supprimé le premier sans le livrer (31/12/2026). Sans l'accès aux notifications, seul le premier existe. Tout démarrage passe par `CallMonitorService.launch`, qui avertit en cas de refus au lieu de planter.
- **Arrêter garde l'heure de l'arrêt**, au lieu d'un simple « révoqué » : elle sert à calculer combien de temps l'accès reste affiché.
- **« Jusqu'à ce soir » est une heure calculée, plus une marque** (`untilNight`). La marque permet de déplacer la fin quand la nuit change ; prolonger l'enlève.
- **Un même panneau et un même brouillon** (`AccessDraft`) pour un accès et un raccourci. Une fin non touchée reste vide dans le brouillon : modifier « Vibre » ne relance pas la durée.
- **Un raccourci n'a jamais de date** : il a une durée, ou un jour de la semaine recalculé à chaque touche. Les raccourcis des premières versions du 31/12/2026, enregistrés avec un jour sous une autre clé, sont lus en nombre de jours.
- **Conflits calculés pour l'affichage seulement** : la règle « le dernier activé s'applique » n'en dépend pas. Les groupes suivent les liens de proche en proche : « Tout le monde » peut réunir Sam et Léa.
- **Boutons du panneau sans coche** : la coche élargissait le bouton choisi et faisait passer les suivants à la ligne. Le choix se voit par la couleur seule.
- **Photos** : lues hors du fil principal et gardées en mémoire, relues à chaque ouverture de l'accueil. WhatsApp n'en met aucune dans le répertoire (vérifié le 31/12/2026) ; restent ses notifications : une copie réduite est gardée, renouvelée au plus une fois par jour, dans un dossier exclu des sauvegardes, sous un nom haché.
- **Notification dépliable à contenu propre** (`DecoratedCustomViewStyle`) : le modèle standard n'offre que trois boutons communs à toute la notification, et un groupe de notifications demande deux dépliages. Notifications individuelles abandonnées : trop chargées sur l'écran verrouillé.
- **Bouton « ⋯ » par ligne** : tirer une ligne pour révéler ses boutons est impossible, Android ne transmet pas ce geste et balaye toute la notification. Chaque toucher redessine la notification. « Arrêter » apparaît sous le doigt : un toucher dans les 0,6 s est ignoré.
- **Fond différent des autres notifications** : One UI le choisit pour toute notification dont l'application dessine le contenu, avec ou sans `DecoratedCustomViewStyle` ; l'application n'y a pas accès. Mesuré sur le S25 le 31/12/2026 (T41).
- **Noms raccourcis d'après une largeur estimée** : une notification ne peut pas mesurer sa propre place. En cas d'erreur, le système coupe la fin du nom.
- **Retour après un balayage** : Android ne permet plus de notification impossible à balayer. Une seule alarme exacte, qui ne réveille pas le téléphone, sert au retour et à chaque début ou fin d'accès.
- **Widget** : redessiné à chaque écriture des accès, des raccourcis ou de la pause, et à la prochaine échéance par une alarme qui ne réveille pas le téléphone. Tuiles ajoutées une à une plutôt qu'une liste défilante, qui demanderait un service de plus.
- **Une pastille est un choix, un bouton une action** : dans le panneau, ce qui ouvre un autre écran n'est jamais une pastille parmi les personnes à cocher.
- **Suggestions** lues dans le répertoire et le journal d'appels par l'accueil, avant que le panneau n'en ait besoin, puis relues à son ouverture. Gardées en mémoire seulement, jamais enregistrées. Les derniers appels viennent aussi de notre journal d'évènements : Android ne reçoit de WhatsApp qu'une partie des appels manqués. Il ne garde que des noms, le numéro est donc retrouvé dans le répertoire.
- **« Vibre » et « Sonne » cochés à part** : l'ancien « Sonne » faisait déjà les deux. Les valeurs enregistrées n'ont pas changé de sens, une troisième s'ajoute pour le son seul ; les anciens réglages s'affichent donc « Vibre » + « Sonne ».

### Relancer
- **Décrocher arrête la relance** (`ReminderPolicy`) : la lecture du répertoire n'a lieu qu'avec une relance en cours, pour ne pas retarder l'arrêt de la sonnerie.
- **Alarmes exactes** (`USE_EXACT_ALARM`) : seul moyen de tenir une fréquence en minutes quand le téléphone est en veille. Repli sur des alarmes approximatives si refusé.
- **Lecture déduite du retrait de la notification** : aucune application de messagerie ne signale autrement qu'un message est lu. Seule compte la notification qui porte la relance, pas le résumé de groupe de WhatsApp.
- **Vérification au retour de l'écoute** : si la notification a disparu pendant que l'application n'écoutait plus, la relance s'arrête au lieu de sonner sans fin.
- **Une seule relance à la fois** : simplicité assumée, à revoir à l'usage.

### Fonctionner avant le premier déverrouillage
- Avant le code, Android ne donne accès qu'au stockage « protégé par l'appareil ». Une **copie minimale** des réglages d'appel y est tenue à jour à chaque changement (`DirectBootSnapshot`), ainsi qu'une copie des sonneries (`RingtoneCache`, noms de fichiers hachés). La copie contient tous les numéros de la fiche des VIP, car le répertoire n'est pas lisible avant le code.
- **Service séparé** (`LockedCallService`) plutôt que le service principal, qui a besoin du stockage chiffré. Il s'efface dès le déverrouillage. La pause ne le concerne pas.
- Contrepartie : les numéros des VIP sont lisibles avant déverrouillage par l'application. Sans eux, impossible de reconnaître l'appelant.

### Stocker
- Préférences Android et JSON : volumes minuscules, pas besoin de base. Les accès temporaires ont leur propre fichier, séparé des VIP. Les anciens formats, à une seule personne ou à un seul numéro, restent lus. Raccourcis et heures de nuit sont dans ce même fichier : l'écran et le widget lisent la même liste.
- L'expéditeur d'un message relancé est enregistré le temps de la relance, pour savoir quel accès s'applique à lui, puis effacé.
- Une liste illisible n'est jamais réécrite : un défaut de lecture ne doit pas effacer les données.

### Tenir le journal des évènements
- **Un fichier texte, un évènement JSON par ligne, ajouté à la fin** (`EventLog`) : pas de base de données, et une ligne abîmée n'emporte pas les autres. Réécrit une fois par jour au plus, pour oublier ce qui a plus de 60 jours.
- **Ne peut ni retarder ni casser une alerte** : écriture sur un fil séparé, aucune erreur n'en sort. La recherche du nom dans le répertoire s'y fait aussi.
- **Un appel est écrit dès qu'il sonne**, puis réécrit sous le même identifiant quand on sait qui appelle, puis s'il a été décroché ; la dernière version compte. Attendre la fin perdrait l'appel si l'application était tuée entre-temps, le cas qu'on voudra justement comprendre.
- **Les décisions rendent leur résultat** (`AlertOutcome`) au lieu d'être devinées après coup : le journal dit ce qui a été joué, pas ce qui était prévu.
- **Nom choisi à l'écriture** (`EventLogPolicy.personName`) : les numéros, qui permettent de reconnaître la personne, ne sont jamais enregistrés ; il serait donc trop tard à l'affichage.
- **Des valeurs, pas des phrases** : les mots sont choisis à l'affichage (`EventLogLabels`), dans la langue du téléphone.
- **Laisser-passer** : déduits de la comparaison des listes à chaque enregistrement, au seul endroit par où passent tous les écrans, le widget et la notification. Les expirations sont relevées par l'actualisation de la notification permanente, avec un identifiant fixe pour ne compter qu'une fois.
- **Avant le premier déverrouillage**, les évènements restent en mémoire et sont écrits ensuite : perdus si le téléphone s'éteint sans avoir été déverrouillé, mais aucun nom ne va dans le stockage non chiffré.
- **Partage** par `FileProvider`, limité au dossier du fichier exporté, qui est effacé avec le journal.

## 4. Compiler, signer, vérifier

- JDK 17, `compileSdk` et `targetSdk` 34, `minSdk` 29, arm64 seulement. Ne pas monter `targetSdk` sans essais sur le téléphone.
- **On compile sur le Mac**, bien plus rapide. GitHub ne compile que sur demande, quand on travaille depuis le téléphone sans le Mac : pousser le commit voulu sur la branche `build-apk` (`git push -f origin HEAD:build-apk`), puis prendre l'APK dans les fichiers du run. Une branche dédiée, car le lancement manuel de GitHub exige que le workflow soit sur `main`.
- **Signature** : clé persistante hors du dépôt, lue dans l'environnement ou `local.properties`. Un chemin de clé faux arrête la compilation au lieu de signer avec une clé jetable, qui rendrait la mise à jour impossible. La même clé est dans les secrets GitHub depuis le 31/12/2026 : l'APK `custom` compilé là-bas a la même signature que celui du Mac et s'installe par-dessus (signature comparée, installation pas essayée).
- **Dépôt public** : ni secret, ni numéro réel, ni donnée personnelle, y compris dans les tests et les docs.
- **Émulateur d'abord** : `python3 -I scripts/device-test/emulator.py` rejoue les scénarios d'appels, de SMS et de WhatsApp avant chaque PR, en 5 min environ, sur un émulateur Android 17 à part (`appels_urgents_test`, sans fenêtre ni son, créé au premier lancement). Il ne touche ni le téléphone, ni un autre émulateur. Le résultat est lu dans Android, pas dans les traces de l'application.
  - Deux petites applications d'essai, compilées par l'outil et jamais publiées, imitent WhatsApp (sous son nom de paquet, d'où l'émulateur seulement) et une application SMS.
  - Le téléphone reste nécessaire pour le son réel, la force de la vibration, One UI, le réseau et le vrai WhatsApp : l'imitation ne voit pas un changement fait par WhatsApp.
- Outil d'essai sur téléphone : `scripts/device-test/devtest.py`, mode d'emploi dans le [journal](JOURNAL_ESSAIS.md).

## 5. Veille de l'amont

`.github/workflows/sosring-upstream-watch.yml` compare chaque mois le tag de référence à l'amont, et tient à jour **une seule** issue. En cas d'erreur, il échoue plutôt que d'annoncer à tort « rien de nouveau ». Il ne tourne pas encore : GitHub n'exécute un workflow planifié que depuis la branche par défaut (`main`), et il n'est que sur `development`. Après intégration complète d'une version, avancer `UPSTREAM_BASE`.
