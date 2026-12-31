# Roadmap

Ce qui n'existe pas encore. Une fois réalisée, une entrée **disparaît d'ici** et passe dans la [spécification](SPECIFICATION.md) et [l'architecture](ARCHITECTURE.md). Les essais à faire sont dans le [journal](JOURNAL_ESSAIS.md).

Rien ici n'est une spécification complète : les questions ouvertes sont posées à Selrak avant de passer dans la spec, puis dans le code.

Chaque entrée dit d'où elle vient : **idée** (demande de Selrak) ou **constat** (défaut ou limite relevé). Les priorités sont proposées par Claude, sauf celle de la refonte de l'interface ; à corriger librement.

## Priorité élevée

### R18. Moteur des accès temporaires, suite — idée, 31/12/2026
L'essentiel est fait ([spécification](SPECIFICATION.md), § 3.4 et 3.7). Reste :

- **R18.4 Heures de nuit reprises d'Android** : à notre connaissance le mode Coucher d'une autre application n'est pas lisible, mais le prochain réveil l'est. À vérifier sur le S25.
- **R18.6 « Tout le monde », appels des autres applications** : à étudier application par application, en dernier. Appels WhatsApp : voir R37. Groupes : voir R19.

### R37. Appels WhatsApp, suite — idée, 31/12/2026
Un appel WhatsApp compte comme un appel standard ([spécification](SPECIFICATION.md), § 2.1). Reste :
- **Une option dans « Plus de réglages » pour les distinguer** : à préciser, par exemple les ignorer dans un laisser-passer donné.
- **Compte WhatsApp inactif** du téléphone : la notification de l'appel ne montre pas l'appelant dans son titre ; son texte pendant la sonnerie reste à voir.

### R41. Appel WhatsApp sans appelant connu — idée, 31/12/2026
Si les notifications de WhatsApp sont bloquées, ou l'accès de l'application aux notifications retiré, Android signale l'appel sans dire de qui. (Une notification seulement silencieuse reste lisible.)
- **Laisser-passer** : secours décidé par Selrak. Si un laisser-passer de moins d'un jour alerte pour les appels, **tous** les appels WhatsApp sans appelant connu alertent comme lui.
- **VIP** : ne pas sonner au maximum pour un inconnu, ni compter un appel inconnu. Proposition : prévenir dès le premier appel WhatsApp non identifié (« les appels WhatsApp des VIP ne seront pas reconnus »). Les appels ordinaires des VIP ne sont pas touchés.
- Autres voies cherchées : le [filtrage d'appels](https://developer.android.com/reference/android/telecom/CallScreeningService) d'Android ne mentionne pas ces appels ; le [service d'appel](https://developer.android.com/reference/android/telecom/InCallService) demande de remplacer l'application Téléphone ou d'être associé à une montre. Écartées, sauf avis contraire.
- À vérifier : distinguer un appel WhatsApp inconnu d'un appel ordinaire masqué ; délai d'attente de la notification avant le secours (2 s proposées).

### R39. Choisir le nombre d'appels qui fait sonner un VIP — idée, 31/12/2026
Aujourd'hui : dès le 1ᵉʳ ou au 2ᵉ appel. **Condition de Selrak : ne pas risquer de casser l'alerte des VIP**, dont le mode « au 2ᵉ appel » est éprouvé. Premier examen du code, sans rien changer :
- **Risque de code limité** : le seuil se décide en un seul endroit et le compteur va déjà jusqu'à 4. Une valeur illisible retombe sur « dès le 1ᵉʳ appel », donc du côté sûr. Mais plusieurs écrans supposent qu'il n'existe que deux choix, et l'alerte avant déverrouillage, qui utilise le même compteur, ne le garde qu'en mémoire.
- **Risque d'usage plus sérieux** : à 3 appels, un VIP pressé doit rappeler deux fois dans la même fenêtre, qui part du 1ᵉʳ appel. Le compte repart de zéro si un réglage ou l'heure du téléphone change, si l'application est tuée pendant un appel, ou si un appel est décroché. Plus le seuil est haut, plus une alerte peut manquer.
- Proposition : 1, 2 ou 3 appels, pas plus ; avertissement au choix de 3 ; les deux modes actuels et leurs tests inchangés ; essais réels T2 et T6 refaits, puis les mêmes à 3 appels, avant toute fusion.
- À préciser : réglage général, VIP par VIP, ou les deux ; à faire avant ou après R37, qui touche au même compteur.

### R2. Un VIP n'alerte pas au maximum — constat, 31/12/2026
La décision du 18/12 dit : un VIP déclenche toujours le maximum. Or la montée progressive héritée de SOS Ring est active à l'installation et plafonne à **80 %**, en partant de 10 %. C'est le cas sur le S25. À décider : la désactiver par défaut, ou la faire monter à 100 %.

### R3. La relance ne sonne pas si le téléphone n'est pas en silencieux — constat, 31/12/2026
Si le téléphone est déjà audible, l'application n'ajoute pas de son. C'est voulu pour le message lui-même, que WhatsApp fait déjà sonner, mais pas pour les relances suivantes : elles vibrent sans son. Trouvé en lisant le code, à confirmer sur le téléphone.

### R33. Retoucher un raccourci arrête son laisser-passer — idée, 31/12/2026
Toucher un raccourci lance le laisser-passer, le retoucher l'arrête. Aujourd'hui, le retoucher **prolonge** : la nouvelle règle remplacerait celle-ci. À préciser : vaut-elle aussi pour le widget ; la prolongation reste-t-elle possible depuis le raccourci (appui long), ou seulement depuis « En cours » et la notification ?

### R34. Pas d'accumulation dans « Arrêtés ou expirés » — idée, 31/12/2026
Si deux laisser-passer finis se ressemblent, le nouveau remplace l'ancien : mêmes personnes, strictement même durée, départs séparés de quelques minutes au plus. But : supporter les touches répétées sur un raccourci (lancer, arrêter, lancer…), donc à faire avec R33. Déjà en place : relancer un raccourci efface le laisser-passer fini du même raccourci. À préciser : l'écart exact entre les départs (proposition : 5 min) ; faut-il aussi les mêmes réglages (vibre ou sonne, relance) ?

## Priorité moyenne

### R23. La montée progressive ne monte presque pas sur le S25 — constat, 31/12/2026
Au 2ᵉ appel de T2, réglée de 10 à 80 %, elle a commencé à un gain de 0,97, donc presque au niveau final. Un VIP sonne fort tout de suite, ce qui n'est pas gênant, mais le réglage ne tient pas sa promesse. Cause probable, à vérifier : les niveaux en décibels que le téléphone Samsung donne pour le volume d'alarme. À traiter avec R2.

### R40. Personne non reconnue dans WhatsApp si son nom diffère — constat, 31/12/2026
Un laisser-passer créé avec un autre nom que celui de la fiche contact (par exemple le nom raccourci d'un VIP) ne laisse pas passer ses messages WhatsApp, sans que rien ne le signale (T42). Proposition : quand le numéro est connu, accepter aussi le nom que le répertoire donne à ce numéro. C'est déjà le cas pour les appels WhatsApp. Même défaut pour une personne absente du répertoire : WhatsApp affiche son numéro, que l'application ne compare pas encore pour les messages.

### R38. Un SMS compté deux fois — constat, 31/12/2026
Pour un seul SMS, Google Messages publie la notification puis la met à jour avec un message de plus au compteur, et l'application y voit deux nouveaux messages (T42). Un seul son, mais peut-être deux vibrations, et une relance qui repart. Cause probable : l'empreinte d'un message contient le nombre de messages affichés. Proposition : ne garder que la conversation et l'heure du dernier message.

### R20. Un ancien message peut alerter — constat, 31/12/2026
Si une messagerie republie la notification d'un message arrivé **avant** l'activation d'un accès, il peut alerter comme un nouveau. Gênant surtout avec « Tout le monde ». Trouvé en lisant le code, à confirmer sur le téléphone.

### R21. Quitter SOS Ring pour notre propre application — idée, 31/12/2026
Un jour, peut-être, si notre spécification s'éloigne trop de la sienne. La raison d'avoir choisi SOS Ring comme base était son expérience : des VIP qui passent **vraiment** toutes les barrières d'Android et sonnent vraiment. C'est donc ce savoir-faire, consigné dans [l'architecture](ARCHITECTURE.md) et le [journal](JOURNAL_ESSAIS.md), qu'il faudrait emporter et réessayer sur le téléphone.

### R19. Groupes WhatsApp — idée, 31/12/2026
Les groupes sont ignorés aujourd'hui. « Tout le monde » pourrait légitimement les inclure. Mis de côté par Selrak ; à décider : inclus ou non dans « Tout le monde », et accès pour un groupe précis.

### R35. Groupe Telegram accepté comme un contact — idée, 31/12/2026
Pouvoir choisir un groupe Telegram dans un laisser-passer ou un raccourci ; Selrak en a un en tête. Aujourd'hui, tous les groupes sont ignorés et Telegram n'a jamais été essayé sur le téléphone. À vérifier d'abord : ce que contient la notification d'un groupe (nom, identifiant stable, auteur). À préciser : comment choisir le groupe, qui n'est pas dans le répertoire (proposition : parmi les groupes dont une notification est arrivée) ; tout message du groupe, ou seulement une mention ? À étudier avec R19.

### R32. Nommer un groupe de personnes — idée, 31/12/2026
Un nom donné à un ensemble de personnes, montré partout à la place de leurs noms : raccourcis, laisser-passer en cours et finis, notification, widget. Le renommer change l'affichage partout, y compris pour ce qui est déjà lancé ou arrêté. À préciser : le nom suit-il les mêmes personnes partout où elles sont réunies, ou seulement un raccourci et ce qu'il a lancé ? Ajouter une personne au groupe modifie-t-il les laisser-passer en cours ?

### R36. Boutons de la notification cachés jusqu'au toucher — idée, 31/12/2026
Demandé : tirer une ligne vers la droite pour révéler « +30 min » et « Arrêter ». Android ne transmet pas ce geste à l'application : il balaye toute la notification. Variante possible : un petit bouton « ⋯ » par ligne, qui montre ces boutons. La place gagnée irait aux noms et à un texte plus grand, au prix d'un toucher de plus.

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

## V1.0

Atteinte quand les priorités élevées sont closes, que la campagne finale du [journal](JOURNAL_ESSAIS.md) est passée et que l'application a servi plusieurs jours sans régression.
