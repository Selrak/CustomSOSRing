# Roadmap

Ce qui n'existe pas encore. Une fois réalisée, une entrée **disparaît d'ici** et passe dans la [spécification](SPECIFICATION.md) et [l'architecture](ARCHITECTURE.md). Les essais à faire sont dans le [journal](JOURNAL_ESSAIS.md).

Rien ici n'est une spécification complète : les questions ouvertes sont posées à Selrak avant de passer dans la spec, puis dans le code.

Chaque entrée dit d'où elle vient : **idée** (demande de Selrak) ou **constat** (défaut ou limite relevé). Les priorités sont proposées par Claude, sauf celle de la refonte de l'interface ; à corriger librement.

## Priorité élevée

### R18. Moteur des accès temporaires, suite — idée, 31/12/2026
L'essentiel est fait ([spécification](SPECIFICATION.md), § 3.4 et 3.7). Reste :

- **R18.4 Heures de nuit reprises d'Android** : à notre connaissance le mode Coucher d'une autre application n'est pas lisible, mais le prochain réveil l'est. À vérifier sur le S25.
- **R18.6 « Tout le monde », appels des autres applications** : à étudier application par application, en dernier. Voir R37. Groupes : voir R19.

### R51. Une personne, tous ses numéros — constat, 01/01/2027, élargi par la revue du 02/01/2027
Écarts au principe « une personne », lus dans le code ; personne n'est concerné aujourd'hui parmi les VIP et accès du S25.
- **VIP à deux numéros** : ce sont deux VIP distincts. Un appel du premier puis un du second ne font pas deux appels. Un appel WhatsApp est compté sur le premier des deux dans la liste : suivi d'un appel ordinaire de l'autre numéro, il ne fait pas deux appels non plus.
- **Numéro de la fiche absent de la liste**, par exemple ajouté depuis : son appel WhatsApp et son message passent, grâce au nom ; son appel ordinaire, non.
- **Partage d'un contact** vers l'application : un seul de ses numéros est repris.
- Proposition : reconnaître la personne par sa fiche de contact, avec tous ses numéros, et la compter une seule fois ; les numéros enregistrés restent le secours si la fiche n'est pas lisible. Une ligne par VIP, sans choix de numéros. Avant déverrouillage, les numéros viennent de la copie des réglages.
- À décider : un numéro décoché exprès passerait désormais. Touche au compteur des VIP : mêmes précautions que R39.

### R19. Groupes de discussion, suite — demande de Selrak, 01/01/2027
L'essentiel est fait ([spécification](SPECIFICATION.md), § 3.11). Reste :
- **« Mentions seulement »**, au choix avec « tous les messages » : à observer sur une vraie notification avant de coder (T61).
- **Partager « Exporter la discussion »** depuis WhatsApp pour un groupe : donne sans doute le nom exact, à vérifier.
- **À vérifier sur le S25** : Telegram, jamais observé ; l'appel de groupe WhatsApp, imité d'après une supposition ; ce que fait un groupe en sourdine (T60 à T63 du [journal](JOURNAL_ESSAIS.md)).
- L'accueil garde le nom saisi à la main tant que l'accès n'est pas modifié.

### R52. Un seul concept de groupe, présent partout — idée de Selrak, 01/01/2027
« Groupe » désigne deux choses : des personnes réunies et nommées dans l'application ([spécification](SPECIFICATION.md), § 3.10), et une discussion WhatsApp ou Telegram (§ 3.11). Soit les séparer nettement dans les documents et le code, soit en faire un même concept, et alors **toujours les montrer ensemble**.
- **Constat** : « En cours » > « Ajouter » > « Groupe… » ne montre que les discussions. Un groupe de personnes n'est aujourd'hui qu'un nom posé sur une liste de personnes, affiché quand exactement les mêmes sont réunies ; on ne peut pas le choisir.
- **Piste, préférée par Selrak si elle tient** : un groupe existe par lui-même, se choisit, se modifie et se retrouve partout dans l'application.
- **Différence à garder** : un groupe de personnes vaut pour leurs appels et messages directs ; une discussion, pour ce qui y est écrit, avec son rythme.
- À préciser : où créer, modifier et supprimer un groupe ; effet d'une modification sur un accès déjà lancé ; groupe contenant une discussion ; sort des noms déjà donnés.

### R45. VIP vers le compte WhatsApp inactif, téléphone non silencieux — défaut, 31/12/2026
Quand le téléphone n'est pas en silencieux, l'application laisse sonner le système. Mais pour le compte inactif, WhatsApp ne semble jouer qu'un son de notification, bref : un VIP pourrait ne pas réveiller. À confirmer par un essai, puis décider si l'application sonne elle-même dans ce cas.

### R39. Choisir le nombre d'appels qui fait sonner un VIP — idée, 31/12/2026
Aujourd'hui : dès le 1ᵉʳ ou au 2ᵉ appel. **Condition de Selrak : ne pas risquer de casser l'alerte des VIP**, dont le mode « au 2ᵉ appel » est éprouvé. Premier examen du code, sans rien changer :
- **Risque de code limité** : le seuil se décide en un seul endroit et le compteur va déjà jusqu'à 4. Une valeur illisible retombe sur « dès le 1ᵉʳ appel », donc du côté sûr. Mais plusieurs écrans supposent qu'il n'existe que deux choix, et l'alerte avant déverrouillage, qui utilise le même compteur, ne le garde qu'en mémoire.
- **Risque d'usage plus sérieux** : à 3 appels, un VIP pressé doit rappeler deux fois dans la même fenêtre, qui part du 1ᵉʳ appel. Le compte repart de zéro si un réglage ou l'heure du téléphone change, si l'application est tuée pendant un appel, ou si un appel est décroché. Plus le seuil est haut, plus une alerte peut manquer.
- Proposition : 1, 2 ou 3 appels, pas plus ; avertissement au choix de 3 ; les deux modes actuels et leurs tests inchangés ; essais réels T2 et T6 refaits, puis les mêmes à 3 appels, avant toute fusion.
- À préciser : réglage général, VIP par VIP, ou les deux ; à faire avant ou après R51, qui touche au même compteur.

## Priorité moyenne

### R54. Pictogramme pour exactement deux personnes — idée de Selrak, 01/01/2027
L'icône actuelle montre trois personnes : la garder à partir de trois, en ajouter une pour deux. À préciser : celle d'une discussion WhatsApp ou Telegram, aujourd'hui la même (voir R52).

### R55. Personnes proposées dans le panneau, suite — idée de Selrak, 01/01/2027
Le choix actuel est validé, les trois dernières personnes au téléphone sont ajoutées ([spécification](SPECIFICATION.md), § 3.2). Reste, contraire au principe « une personne » :
- Un appel passé **depuis WhatsApp** n'est connu de l'application par aucun moyen trouvé à ce jour.
- Les appels WhatsApp ne comptent pas dans les « plus appelées », les messages nulle part. À décider.

### R57. Relance : parler à la personne devrait suffire — constat, 02/01/2027
Une relance ne s'arrête qu'à la lecture du message. Décrocher un appel de la même personne ne l'arrête pas. Proposition : l'arrêter au décroché, appel ordinaire ou WhatsApp. À décider.

### R58. Journal : un seul nom par personne — constat, 02/01/2027
Un appel ordinaire porte le nom donné dans l'application ; un appel ou un message WhatsApp, celui que WhatsApp affiche. Si les deux diffèrent, la même personne a deux noms. Proposition : toujours celui de l'application, sinon celui du répertoire.

### R46. Essais sur l'émulateur, suite — idée, 31/12/2026
Les scénarios courants sont automatisés ([architecture](ARCHITECTURE.md), « Essais »). Reste, si l'usage le montre utile : écran d'accueil et widget, notification permanente et bouton « ⋯ », téléphone non silencieux (R45), appels en double pendant une communication, messages WhatsApp de groupe, répertoire et journal d'appels aussi remplis que ceux du S25 (T67).

### R44. Animer le bouton « ⋯ » de la notification — idée, 31/12/2026
L'ouverture et la fermeture sont un peu sèches. À l'ouverture, les boutons semblent se déployer depuis les trois points, vers la gauche, en s'étirant. À la fermeture, ils s'écrasent et se fondent dans les trois points. S'inspirer d'une animation standard d'Android. À vérifier d'abord : ce qu'Android permet d'animer dans une notification, où l'application ne dessine pas elle-même.

### R21. Quitter SOS Ring pour notre propre application — idée, 31/12/2026
Un jour, peut-être, si notre spécification s'éloigne trop de la sienne. La raison d'avoir choisi SOS Ring comme base était son expérience : des VIP qui passent **vraiment** toutes les barrières d'Android et sonnent vraiment. C'est donc ce savoir-faire, consigné dans [l'architecture](ARCHITECTURE.md) et le [journal](JOURNAL_ESSAIS.md), qu'il faudrait emporter et réessayer sur le téléphone.

### R49. Plusieurs pages dans le widget — idée de Selrak, 01/01/2027
Quand il y a trop de raccourcis pour la hauteur du widget, ceux en trop n'y apparaissent pas. Les répartir en pages, si possible. À vérifier : tirer de côté change probablement la page de l'écran d'accueil d'Android ; pistes : boutons « ‹ › », ou liste à faire défiler vers le bas.

### R50. Beaucoup de raccourcis sur l'accueil — idée de Selrak, 01/01/2027
Tous les raccourcis s'affichent et repoussent « En cours » vers le bas. Éventuellement des pages, comme pour le widget (R49), ou un autre mécanisme : à méditer.

### R5. Revue des écrans — idée, 20/12/2026
L'accueil et le panneau sont refaits. Reste :
- passer les préférences en revue, avec la règle de concision ;
- retirer le code des alertes de messages de VIP et de l'association de conversations, sans effet et sans écran ;
- rendre réglable « balayer compte comme une lecture ».

### R6. Fausse alerte sur le retrait des autorisations — constat, 20/12/2026
« Android peut retirer ses autorisations… » s'affiche alors que l'option est sans objet sur le S25. « Ne plus afficher » la masque.

### R7. Bouton « Arrêter » sur une relance — idée, 20/12/2026
Prévu dans la spec d'origine, jamais réalisé. Aujourd'hui il faut lire le message ou arrêter l'accès.

### R8. Nouveautés de SOS Ring — idée
- **Activer la veille mensuelle** : mettre le workflow sur `main`, activer Actions et les issues, le lancer une fois à la main et vérifier l'issue et la notification.
- **Écran dans l'application** (demanderait de rétablir l'accès à Internet, retiré le 31/12/2026), avec pastille du nombre de versions non lues :
  - versions stables publiées après la référence, lues directement sur l'API publique de GitHub, sans clé ; notes officielles et lien, jamais traitées comme du HTML exécutable ; préversions ignorées ;
  - « Marquer comme lue », « Tout marquer comme lu », état conservé après redémarrage et mise à jour ; ouvrir la liste ne marque rien comme lu ; une version modifiée après lecture ne redevient pas non lue ;
  - une version lue reste visible, une version intégrée sort de la liste ;
  - référence, date de dernière vérification, bouton « Actualiser », « Copier pour analyse » (aucun envoi automatique à une IA) ;
  - vérification mensuelle en tâche de fond, sans requête à chaque affichage de l'accueil ; hors ligne ou en erreur, garder le dernier état connu, ne jamais afficher zéro ;
  - indépendant de la surveillance des appels.
  - Tests : compteur, pagination, erreurs réseau, notes vides ou très longues, doublons, mode avion.

### R9. Fiabilité — constats, 20/12/2026
- **Sonnerie avant déverrouillage** : une sonnerie ajoutée par l'utilisateur ou propre à un contact peut ne pas se copier ; seul le journal technique le dit. À vérifier, puis avertir. Une sonnerie changée dans Contacts n'est recopiée qu'au prochain démarrage du service.
- **Ne pas déranger** : s'il se termine seul pendant une alerte, il est remis à tort ; si une plage commence pendant l'alerte, la notification dit à tort que l'utilisateur l'a changé. Cette notification devrait être discrète.
- **Test manquant** : rien ne vérifie que l'heure de fin d'appel arrive au moteur, dont dépend la garde de 2 s.

## Priorité basse

### R37. Appels et messages d'autres applications — constat, 01/01/2027
Écarts avec le principe de la [spécification](SPECIFICATION.md), § 1. Priorité basse : les proches de Selrak n'utilisent que les appels ordinaires, WhatsApp et les SMS.
- **Appels Telegram et d'autres applications** : notés au journal, sans compter ni alerter.
- **Messages d'autres applications** que WhatsApp, SMS/RCS et Telegram : ignorés.
- **Nom différent selon l'application** : une personne dont le nom affiché n'est ni celui du répertoire ni celui de l'accès n'est pas reconnue, sauf si l'application affiche son numéro.

### R11. Proposer un accès à l'arrivée d'un message — idée, 20/12/2026
Une notification de l'application quand un contact non autorisé écrit, avec « Faire vibrer pour ce contact pendant 30 min ». À évaluer à l'usage. Ne pas notifier chaque message ; désactivable.

### R12. Relances de plusieurs contacts à la fois — constat
Un message de B remplace la relance de A, même non lue.

### R13. Vibration seule et relance — à décider
Un accès en « vibration seule » avec relance vibre au premier message, puis **sonne** aux relances. Voulu ou non ?

### R14. Tri des messages par une IA sur l'appareil — idée, 20/12/2026
Après la V1. Juger l'urgence d'un message d'un contact autorisé. En complément seulement, jamais seul moyen d'être joint : urgences manquées, manipulation par le texte, comportement imprévisible.

### R15. Relance pour les urgences incertaines — idée, 20/12/2026
Étendre la relance croissante au-delà des messages des accès temporaires.

### R16. Petits défauts techniques — constats, 20/12/2026
- Recherche dans le répertoire sur le fil principal pendant un partage.
- Les listes de conversations reconnues grossissent sans limite.
- Les accès temporaires, les raccourcis et la nuit ne sont pas dans la sauvegarde.
- Tourner le téléphone pendant le choix d'une date ou d'une heure perd ce choix.

### R17. Tests automatiques d'interface — constat, 20/12/2026
Aucun test ne couvre les écrans. À faire une fois la refonte stabilisée ; Robolectric les dessine sur le Mac en 10 à 20 s (voir T34).

### R31. Retour arrière depuis le panneau : modifications perdues sans question — constat, 31/12/2026
Toucher un nom dans la notification demande maintenant s'il faut abandonner les modifications ; le retour arrière et la flèche les perdent toujours sans rien dire. Proposition : poser la même question.

### R29. Photo du contact dans le widget — constat, 31/12/2026
Les photos sont dans l'application seulement. Les tuiles du widget sont étroites : à essayer si le besoin se confirme.

### R22. Partage de position — idée, 31/12/2026
Priorité très basse. Voir où se trouve un proche, comme dans SOS Ring. Retiré de l'application à la demande de Selrak ; le code reste dans l'historique git, avant la PR qui l'enlève.

### R47. Nom du groupe pour un appel de groupe WhatsApp — idée, 01/01/2027
Priorité très basse, cas rare. Un appel de groupe WhatsApp réunissant exactement les personnes d'un groupe nommé ([spécification](SPECIFICATION.md), § 3.10) porterait le nom du groupe dans le journal, au lieu du nom d'une personne. Les appels de groupe sont ignorés aujourd'hui.

## V1.0

Atteinte quand les priorités élevées sont closes, que la campagne finale du [journal](JOURNAL_ESSAIS.md) est passée et que l'application a servi plusieurs jours sans régression.
