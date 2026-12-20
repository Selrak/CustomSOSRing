# Plan d'implémentation — Appels urgents

Plan arrêté le 18/12/2026. Exigences : docs/FEUILLE_DE_ROUTE.md (CDC). Ordre conseillé : lot 1, 2, 3, 4, 5, 6.

## Règles communes

- Une branche et une PR par lot, vers `development`.
- CI à chaque commit : tests d'origine de SOS Ring, tests unitaires de la variante `custom`, APK `customDebug`. Aucun test existant ne doit casser.
- Test rapide sur le S25 après chaque installation (script ADB) : un appel VIP sonne ; état sonore et Ne pas déranger relevés avant et après ; échec si l'état d'après diffère de celui d'avant.
- Logique nouvelle écrite en fonctions pures (style des `*Policy` existants), testables sans téléphone.
- Les tests simulés ne remplacent jamais un test réel sur le S25.

## Outillage de test

- Appels : compte d'essai Twilio, un numéro d'appel Twilio par compte (dans `~/.config/twilio*.env`, hors du dépôt). Le compte d'essai refuse `Timeout` et `Twiml` : rejeter ou décrocher par ADB (`input keyevent ENDCALL` / `CALL`).
- WhatsApp : bac à sable Twilio relié au WhatsApp FR. L'API refuse tout envoi (modèle exigé, API des modèles fermée en essai). On écrit au numéro Twilio depuis WhatsApp sur le S25 (commande `whatsapp`), puis on quitte la conversation ; sa réponse automatique arrive comme message reçu (1 message gratuit consommé par réponse). Depuis WhatsApp sur le Mac, la réponse est lue sur le Mac et la notification du téléphone disparaît.
- Deux appelants : un compte Twilio par ligne (FR, DE), d'où « A puis B » sur deux lignes (T11) ; sur une même ligne (T11b), il faut un 2ᵉ téléphone.
- Non couvert par Twilio : RCS, WhatsApp d'un particulier. Utiliser l'A40 ou un proche.

## Lot 1 — Outil de test et V0.1 (sans code applicatif)

- `scripts/device-test/` : appel Twilio, rejet/décroché ADB, relevés `dumpsys audio`, Ne pas déranger, journaux de l'application, vérifications automatiques.
- `TEST_MATRIX.md`, d'après les scénarios A à J de la spec d'origine (Selrak/urgence-sonnerie, GEMINI.md §15).
- Tests réels : mode 2ᵉ appel (1ᵉʳ silencieux, 2ᵉ sonne ; décroché remet à zéro ; > 5 min ne déclenche pas) ; non-VIP ; écran verrouillé ; `am kill` ; redémarrage ; deux SIM (vérifier le numéro DE dans Twilio) ; WhatsApp VIP ; SMS VIP si le compte d'essai le permet.

## Lot 2 — Écarts du moteur

1. Un 2ᵉ appel à exactement 5 min déclenche. Tests unitaires 4:59, 5:00, 5:01 ; test réel à environ 4:50.
2. Numéros français : tests unitaires `06…`, `+336…`, `0033…`, espaces, tirets, points.
3. Appels re-présentés par le réseau (ligne DE, O2 en itinérance) : un appel refusé ou resté sans réponse revient ~1 s après et compte comme un 2ᵉ appel. Ignorer un nouvel appel du même numéro arrivé dans les ~2 s suivant la fin du précédent. Tests unitaires (0,5 s, 1,9 s, 2,1 s) ; test réel : T10 et T11 sur la ligne DE.
4. Messages des VIP : ne plus déclencher d'alerte pour un SMS ou un WhatsApp d'un VIP (seules les autorisations temporaires alertent sur les messages). Tests unitaires ; test réel : SMS et WhatsApp du VIP Twilio, aucune alerte (T13 et T14 deviennent « pas d'alerte »).
5. Restauration prudente : ne restaurer que si le téléphone est encore dans l'état imposé ; sinon garder le choix de l'utilisateur et le signaler. Tests unitaires ; test réel : modifier Ne pas déranger pendant une alerte.

## Lot 3 — V0.2, vibration et sortie audio

- Vibration à l'amplitude maximale (255) avec un usage sonnerie/alarme au lieu de média. Mesure `dumpsys vibrator_manager` et ressenti, avant/après.
- Volume de l'alerte dans les écouteurs Bluetooth (le haut-parleur et les écouteurs sonnent déjà tous les deux). Test réel écouteurs connectés.
- Son avant le premier déverrouillage : remplacer les bips provisoires (jugés horribles le 20/12/2026). Copie dynamique dans le stockage lisible avant déverrouillage : la sonnerie par défaut de l'utilisateur et les sonneries propres aux VIP (décision du 20/12/2026), recopiées à chaque changement (surveillance du réglage) et à chaque démarrage du service normal, donc aussi au premier déverrouillage après un redémarrage. Les bips intégrés ne servent plus que de secours, remplacés par un son plus agréable. À vérifier sur le S25 : lecture des sonneries issues de la bibliothèque musicale sans autorisation supplémentaire. Test courant : redémarrage sans déverrouiller, appel VIP, son habituel entendu (sonnerie par défaut, puis sonnerie propre à un VIP).
- Optimisation de batterie Samsung : plusieurs heures au repos, puis appel VIP.
- Avant le premier déverrouillage (T9b en échec) : étudier le « direct boot » (service et récepteur de démarrage `directBootAware`, liste des VIP et réglages dans le stockage protégé de l'appareil), comme le prévoyait la spec d'origine (§12.1). Test : redémarrage sans déverrouiller, appel VIP.

## Lot 4 — V0.4, autorisations temporaires

1. Modèle et stockage : contact, applications (SMS, WhatsApp), début/fin ou sans fin, option appels, révocation. Tests : bornes, expiration, sans fin, révocation, redémarrage pendant une fenêtre.
2. Reconnaissance WhatsApp par le nom affiché, puis mémorisation de l'identifiant `@lid`. Tests : accents, casse, homonymes autorisés (alerte avec les réglages les plus insistants), contact inconnu, groupes ignorés.
3. Alerte modérée : son de notification et vibration normaux. Tests : un contact VIP et temporaire garde le comportement VIP ; aucun effet sur le compteur d'appels.
4. Option « Appels pendant la fenêtre » : sonnerie + vibration normales, ou vibration seule.
5. Relance croissante jusqu'à lecture (option par autorisation) : 1ʳᵉ alerte normale puis alertes de plus en plus fortes jusqu'à 100 % ; réglages durée jusqu'à 100 % et fréquence, nombre d'alertes affiché ; arrêt à la lecture (notification retirée), à l'ouverture de la conversation, par « Arrêter » ou à la fin de la fenêtre ; option après 100 % (continuer au maximum ou s'arrêter, défaut : continuer pour un contact aussi VIP, s'arrêter sinon) ; option balayage = lecture si le texte était visible (téléphone déverrouillé, ou écran de verrouillage qui montre le contenu et notification non masquée ; option active par défaut, réglage à exposer au lot 7) ; réveils programmés (autorisation d'alarmes exactes, repli si refusée). Tests unitaires : calendrier et volumes, nombre d'alertes, comportement après 100 % et ses valeurs par défaut, chaque condition d'arrêt, fenêtre expirée pendant la relance, redémarrage pendant une relance. Test réel : réponse WhatsApp Twilio non lue, durée 6 min et fréquence 2 min, puis lecture qui arrête la relance.
6. Écran : liste, création (30 min à 4 h, sans fin, ou « Custom » avec date et heure de début et de fin ; une autorisation à venir s'affiche « From … until … » et reste révocable), révocation ; les cartes révoquées ou terminées ont une petite icône poubelle pour les supprimer (décision du 20/12/2026), sinon elles disparaissent seules après 24 h. Ajout : même parcours que l'ajout d'un VIP de SOS Ring (« depuis les contacts » ou « saisie manuelle », numéros à cocher s'il y en a plusieurs ; une autorisation couvre tous les numéros cochés). Test réel : ajout depuis un contact à un numéro, puis à plusieurs numéros.
7. Créer une autorisation depuis WhatsApp sans modifier WhatsApp (patcher l'application est exclu : conditions d'utilisation, mises à jour, risque de blocage du compte) :
   - menu de partage Android (validé et réalisé le 20/12/2026) : depuis WhatsApp, « Exporter la discussion » (archive zip ; seul le sujet est lu, jamais la discussion) donne le nom, le numéro étant retrouvé dans le répertoire ; depuis Contacts, une fiche (vCard) donne nom et numéro. « Partager le contact » dans WhatsApp reste interne à WhatsApp ;
   - à évaluer à l'usage avant d'en faire une fonctionnalité définitive : notification propre à l'application quand un message arrive d'un contact non autorisé, avec une action « Faire vibrer pour ce contact pendant 30 min » (les notifications de WhatsApp elles-mêmes ne peuvent pas recevoir de bouton). À cadrer : ne pas notifier chaque message (fréquence, option désactivable).
   Tests : réception d'un partage WhatsApp (texte, contact) ; action de la notification qui crée l'autorisation ; aucune notification pour un contact déjà autorisé.
- Tests réels : +49 Twilio enregistré dans le répertoire (nom de test) et retiré des VIP, fenêtre de 10 min ; la première réponse WhatsApp alerte ; après expiration, plus rien ; appel Twilio pendant la fenêtre, option activée puis désactivée ; fenêtre sans fin puis révocation.

## Lot 5 — V0.5, veille des versions de SOS Ring

- Écran « Nouveautés » avec pastille de non-lus, workflow mensuel (docs/SOS_RING_UPSTREAM_WATCH.md).
- Tests unitaires : pagination, préversions, erreurs réseau, compteur de non-lus. Test réel en mode avion.

## Lot 7 — Interface (ajouté le 20/12/2026)

Jusqu'ici, les tests portent sur le cœur (appels, messages, restauration) ; aucun ne vérifie les écrans.

- Concision (règle de la feuille de route) : passer tous les écrans en revue, hérités de SOS Ring compris, et retirer ce que le contexte immédiat dit déjà ; appliquer la règle aussi à la traduction française.
- Traduction française (l'application n'existe qu'en anglais et en italien ; le S25 affiche l'anglais).
- Revue des écrans hérités de SOS Ring pour l'usage « Appels urgents » : accueil, liste des VIP, réglages ; retirer ou masquer ce qui ne sert pas (partage de position, Telegram, etc.) après décision.
- Réglages exposés : mode 2ᵉ appel et fenêtre, autorisations temporaires (lot 4) avec la relance croissante (durée, fréquence, nombre d'alertes affiché, comportement après 100 %), indication « messages des VIP : pas d'alerte ».
- État visible : surveillance active, autorisations manquantes, fonctionnement avant déverrouillage, optimisation de batterie.
- Barre du haut : l'écran des autorisations ouvert depuis un partage affiche « Appels urgents » au lieu de « Temporary access » (constaté le 20/12/2026).
- Exposer l'option « balayer la notification compte comme une lecture (si le texte était visible) », active par défaut.
- Formulaire des autorisations, après essai réel du partage depuis WhatsApp (20/12/2026) : le texte d'aide « Phone number (for SMS and calls) » est coupé et pris pour une valeur ; dire clairement que le numéro est facultatif pour WhatsApp ; montrer qu'il y a une suite à faire défiler.
- Formulaire des autorisations : étiquettes visibles sur les champs de relance (durée, fréquence), aujourd'hui seulement des textes d'aide qui disparaissent une fois remplis.
- Corriger la fausse alerte héritée « Android may pause SOS Ring… » : elle s'affiche dès que l'application n'est pas explicitement exclue (`isAutoRevokeWhitelisted`), alors que sur le S25 l'option « Gérer l'appli si inutilisée » est désactivée et grisée (application exemptée d'office, accès aux notifications et à Ne pas déranger). N'avertir que si l'option est réellement active.
- Tests d'interface : tests instrumentés (Espresso) sur les écrans principaux, et un parcours ADB/uiautomator scripté sur le S25 (ajouter un VIP, changer le mode, créer et révoquer une autorisation).

## À traiter avant une diffusion (constaté le 20/12/2026)

- Alignement 16 Ko : Android signale que `libmaplibre.so` (carte du partage de position) et `libimage_processing_util_jni.so` (appareil photo, lecture des QR codes) ne sont pas alignées sur des pages de 16 Ko, exigence des Android récents. Mettre à jour ces bibliothèques, ou les retirer de la variante « Appels urgents » si le partage de position y est masqué.

## Points relevés à la relecture des lots 1 à 4 (20/12/2026)

- Ne pas déranger : la restauration suit la règle « seulement si le filtre vaut encore TOUT ». Deux cas rares se trompent : un horaire de Ne pas déranger qui commence pendant l'alerte est bien gardé, mais la notification dit que l'utilisateur l'a changé ; un Ne pas déranger qui finit seul pendant l'alerte est remis à tort. Cette notification d'information passe aussi par le canal d'alerte (importance haute) : la déplacer sur un canal discret.
- Avant déverrouillage, sonnerie : la copie lit le fichier de la sonnerie sans `READ_MEDIA_AUDIO`. Les sonneries du téléphone se copient ; une sonnerie ajoutée par l'utilisateur ou propre à un contact peut échouer, et seul le journal le dit (le son intégré joue alors). À vérifier sur le S25, puis avertir l'utilisateur si la copie échoue.
- Avant déverrouillage, sonnerie d'un contact changée dans Contacts : la copie n'est refaite qu'au changement de la liste des VIP, de la sonnerie par défaut, ou au redémarrage du service.
- Relance : une seule à la fois. Un message de B remplace la relance du message de A, même non lu (choix assumé, à revoir à l'usage).
- Relance d'un contact en « vibration seule » : elle sonne quand même (40 à 100 %). Le mode « vibration seule » ne concerne que les appels ; à confirmer.
- Partage : la recherche du numéro dans le répertoire se fait sur le fil principal ; l'écran rouvre le formulaire prérempli si Android a tué l'application entre-temps.
- Test manquant : rien ne vérifie que `RepeatCallStore.onIdle` transmet l'heure de fin au moteur, dont dépend la garde contre les appels renvoyés.

## Lot 6 — V1.0

- Toute la matrice de tests sur le S25, puis un usage réel sur plusieurs jours.
- T20, homonymes autorisés : deux autorisations actives au même nom, une réponse WhatsApp, alerte avec les réglages les plus insistants.
- Test long, fait une seule fois ici (décision du 20/12/2026) : changer la sonnerie, redémarrer aussitôt, appel VIP avant déverrouillage (ancienne sonnerie) ; déverrouiller, redémarrer, appel VIP avant déverrouillage (nouvelle sonnerie).
