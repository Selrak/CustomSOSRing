# Roadmap

Ce qui n'existe pas encore. Une fois réalisée, une entrée **disparaît d'ici** et passe dans la [spécification](SPECIFICATION.md) et [l'architecture](ARCHITECTURE.md). Les essais à faire sont dans le [journal](JOURNAL_ESSAIS.md).

Rien ici n'est une spécification complète : les questions ouvertes sont posées à Selrak avant de passer dans la spec, puis dans le code.

Chaque entrée dit d'où elle vient : **idée** (demande de Selrak) ou **constat** (défaut ou limite relevé). Les priorités sont proposées par Claude, sauf celle de la refonte de l'interface ; à corriger librement.

## Priorité élevée

### R18. Moteur des accès temporaires, suite — idée, 31/12/2026
L'essentiel est fait ([spécification](SPECIFICATION.md), § 3.4 et 3.7). Reste :

- **R18.4 Heures de nuit reprises d'Android** : à notre connaissance le mode Coucher d'une autre application n'est pas lisible, mais le prochain réveil l'est. À vérifier sur le S25.
- **R18.6 « Tout le monde », appels des autres applications** : les appels WhatsApp et autres ne sont pas gérés et ne se voient que par leur notification. À étudier application par application, en dernier. Groupes : voir R19.

### R1. Refonte de l'interface — idée, 31/12/2026
Le moteur est prêt. Au stade des maquettes ; l'essentiel est validé par Selrak.

- **R1.1 Un seul écran d'accueil**, très compact, sans navigation complexe. On s'écarte des écrans de SOS Ring. De haut en bas : **raccourcis**, accès en cours, VIP repliés sur une ligne ; préférences derrière la roue dentée.
- **R1.2 Accès en cours** : fin affichée, prolonger, « Arrêter ». Un bouton « Ajouter » crée un accès, indépendamment des raccourcis. Les accès sont **numérotés dans l'ordre de priorité** : le n° 1 est le dernier activé. Toucher un accès ouvre son panneau pour le modifier.
- **R1.3 Raccourcis** en une touche : « Sam vibre pendant la prochaine heure ». Un bouton « Ajouter » distinct crée un raccourci sans activer l'accès, sauf demande. Appui long : modifier ou supprimer. Toucher un raccourci actif prolonge, avec « Annuler ».
- **R1.4 Panneau d'un accès**, à la place des 9 touches actuelles pour « Sam vibre pendant 1 h » : contacts fréquents ou probables d'emblée, plusieurs personnes, durées courantes ou « Jusqu'à… » avec calendrier, Vibre ou Sonne, case « Garder en raccourci ». Repliés : appels, messages, relance, début. Appels et messages autorisés par défaut. Pour un accès **déjà en place** seulement, tout en bas : « +30 min », « +1 h », « +1 jour »…
- **R1.6 Vibre ou Sonne** : un seul choix pour les appels et les messages, chacun pouvant être coupé dans « Plus de réglages ».
- **R1.7 Heures de nuit** réglables dans les préférences.
- **R1.8 Supprimer les heures calmes** héritées de SOS Ring, avec leur écran : elles coupent aussi les VIP. La pause manuelle reste.
- **R1.9 Ligne d'état** tout en haut : « Actif » ou « En pause jusqu'à 15:00 », à toucher pour changer. **La pause ne concerne que les accès temporaires : les VIP alertent toujours.** Aujourd'hui, la pause et l'interrupteur général coupent aussi les VIP, y compris avant le premier déverrouillage.
  - À confirmer : supprimer l'interrupteur général et ne garder que la pause, avec une durée « jusqu'à ce que je la lève ».
- **R1.10 Accès expirés** : ils restent en fin de liste « En cours », en italique, mention « expiré », pendant **la moitié de la durée qu'ils avaient** (30 min → 15 min, 4 jours → 2 jours). Modifiables dans le panneau. « +30 min » et les autres prolongations repartent alors **de maintenant**. Appui long : supprimer, et autres actions.
  - À confirmer : accès arrêté à la main, accès sans fin, heure de fin après « +1 jour ».
- **R1.11 Langues** : nouveaux écrans en français et en anglais, sans l'italien.
- **R1.12 VIP** : « Ajouter » dans la ligne dépliée, avec le parcours actuel.
- **R1.5 Widget** d'écran d'accueil Android, avec les mêmes raccourcis.

### R2. Un VIP n'alerte pas au maximum — constat, 31/12/2026
La décision du 18/12 dit : un VIP déclenche toujours le maximum. Or la montée progressive héritée de SOS Ring est active à l'installation et plafonne à **80 %**, en partant de 10 %. C'est le cas sur le S25. À décider : la désactiver par défaut, ou la faire monter à 100 %.

### R3. La relance ne sonne pas si le téléphone n'est pas en silencieux — constat, 31/12/2026
Si le téléphone est déjà audible, l'application n'ajoute pas de son. C'est voulu pour le message lui-même, que WhatsApp fait déjà sonner, mais pas pour les relances suivantes : elles vibrent sans son. Trouvé en lisant le code, à confirmer sur le téléphone.

## Priorité moyenne

### R20. Un ancien message peut alerter — constat, 31/12/2026
Si une messagerie republie la notification d'un message arrivé **avant** l'activation d'un accès, il peut alerter comme un nouveau. Gênant surtout avec « Tout le monde ». Trouvé en lisant le code, à confirmer sur le téléphone.

### R21. Quitter SOS Ring pour notre propre application — idée, 31/12/2026
Un jour, peut-être, si notre spécification s'éloigne trop de la sienne. La raison d'avoir choisi SOS Ring comme base était son expérience : des VIP qui passent **vraiment** toutes les barrières d'Android et sonnent vraiment. C'est donc ce savoir-faire, consigné dans [l'architecture](ARCHITECTURE.md) et le [journal](JOURNAL_ESSAIS.md), qu'il faudrait emporter et réessayer sur le téléphone.

### R19. Groupes WhatsApp — idée, 31/12/2026
Les groupes sont ignorés aujourd'hui. « Tout le monde » pourrait légitimement les inclure. Mis de côté par Selrak ; à décider : inclus ou non dans « Tout le monde », et accès pour un groupe précis.

### R4. Modifier un accès existant — idée
Changer durée, messages, appels ou relance sans révoquer puis recréer. À traiter avec R1.

### R5. Revue des écrans — idée, 20/12/2026
- Traduction française, avec la règle de concision.
- Passer tous les écrans en revue, hérités compris, et retirer ce que le contexte dit déjà.
- Décider du sort des fonctions héritées inutiles ici : Telegram, association de conversations et sons des messages de VIP (sans effet aujourd'hui).
- Dire clairement que les messages des VIP n'alertent pas.
- Montrer l'état : surveillance active, autorisations manquantes, optimisation de batterie, fonctionnement avant déverrouillage.

### R6. Défauts du formulaire et des écrans — constats, 20/12/2026
- L'aide du champ numéro est coupée et passe pour une valeur ; dire que le numéro est facultatif pour WhatsApp.
- Rien ne montre que le formulaire continue plus bas.
- Les champs de la relance n'ont pas d'étiquette une fois remplis.
- Ouvert par un partage, l'écran a pour titre « Appels urgents » au lieu de « Temporary access ».
- L'option « balayer compte comme une lecture » n'est pas réglable à l'écran.
- Fausse alerte héritée « Android may pause SOS Ring… », affichée alors que l'option est sans objet sur le S25.

### R7. Bouton « Arrêter » sur une relance — idée, 20/12/2026
Prévu dans la spec d'origine, jamais réalisé. Aujourd'hui il faut lire le message ou révoquer l'accès.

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
- Le formulaire prérempli se rouvre si Android a tué l'application entre-temps.
- Les listes de conversations reconnues grossissent sans limite.
- Les accès temporaires ne sont pas dans la sauvegarde.

### R17. Tests automatiques d'interface — constat, 20/12/2026
Aucun test ne couvre les écrans. À faire une fois la refonte stabilisée.

### R22. Partage de position — idée, 31/12/2026
Priorité très basse. Voir où se trouve un proche, comme dans SOS Ring. Retiré de l'application à la demande de Selrak ; le code reste dans l'historique git, avant la PR qui l'enlève.

## V1.0

Atteinte quand les priorités élevées sont closes, que la campagne finale du [journal](JOURNAL_ESSAIS.md) est passée et que l'application a servi plusieurs jours sans régression.
