# Appels urgents — fork SOS Ring

## Référence et stratégie

Amont : JackRushante/SOSRing ; tag v2.25.1 ; commit f4b962ce25475a81cc7b3dc42059cc0fbee81241.
Dépôt du fork : https://github.com/Selrak/CustomSOSRing.
Branche main : conserver la référence amont au démarrage ; branche development : infrastructure puis développements propres. Aucun merge automatique. Respecter GPL-3.0-or-later et conserver les mentions de licence. Ne pas publier de secrets ni de données personnelles dans le fork public. Conserver intact l'ancien dépôt privé Selrak/urgence-sonnerie.

## CDC

- Seuls les numéros VIP explicitement autorisés ont une exception d'urgence : deuxième appel cellulaire dans la fenêtre fixe d'origine (3/5/10 min ; 5 min convient) ; sonnerie et vibration maximales effectives même en mode silencieux intégral ; aucune modification hors alerte. Conserver le moteur de comptabilisation, sa déduplication, son comportement en cas d'appel non décroché/rejeté et ses tests.
- Coordination ponctuelle : par contact, SMS/RCS et WhatsApp directs au minimum, vibration normale seule (ou son de notification normal selon règle) ; activation immédiate pour une durée, entre une date/heure de début et de fin, ou sans fin (jusqu'à révocation) ; révocation anticipée ; expiration indépendante. Pas d'interférence avec les VIP d'urgence.
  - Concerne n'importe quel contact (répertoire ou saisie manuelle), pas seulement les VIP : liste distincte de celle des VIP.
  - Réglage facultatif par contact, « Appels pendant la fenêtre » : désactivé par défaut (la fenêtre ne concerne alors que les messages). Activé, les appels cellulaires de ce contact pendant la même fenêtre temporaire produisent soit sonnerie + vibration normales (pas maximales), soit vibration seule, au choix. Expire avec la fenêtre.
  - Le premier et seul message d'une fenêtre doit alerter, même pour un contact qu'Appels urgents n'a encore jamais associé à une conversation WhatsApp (il peut s'agir d'une personne avec qui l'on échange depuis longtemps) : pas de message consommé par un appairage. WhatsApp n'expose pas le numéro (identifiant de conversation `…@lid` anonyme, constaté sur le S25 le 18/12/2026) : pour un contact temporaire, reconnaître la conversation par le nom affiché, comparé à celui du contact choisi dans le répertoire, puis mémoriser l'empreinte de son identifiant pour les fois suivantes. Homonymes parmi les autorisations actives (décision du 20/12/2026) : le message vient forcément d'un contact autorisé, il alerte avec les réglages les plus insistants (son plutôt que vibration seule, relance plutôt que sans, la plus longue, puis la fenêtre la plus longue). Risque résiduel inhérent à la reconnaissance par le nom : une personne non autorisée portant le même nom affiché qu'un contact autorisé déclenche l'alerte. Contact absent du répertoire : pas d'alerte, et proposer de désigner la conversation par un partage vers l'application. Les VIP d'urgence gardent l'appairage strict existant.
  - Saisie du contact (décision du 20/12/2026) : le champ du nom propose, à chaque lettre tapée, les contacts du répertoire qui correspondent (sans tenir compte de la casse, des accents ni des espaces ; d'abord ceux dont le nom commence par le texte, puis ceux dont un mot commence par lui, puis ceux qui le contiennent). Choisir un contact remplit le nom et le numéro ; s'il a plusieurs numéros, l'application demande lequel utiliser. Le numéro est aussi retrouvé dans le répertoire quand le nom vient d'un partage depuis WhatsApp. Saisie libre toujours possible.
  - Ces appels ne déclenchent jamais l'alerte d'urgence et n'avancent pas le compteur d'appels répétés. Un contact à la fois VIP et temporaire garde son comportement VIP, que la fenêtre ne peut ni affaiblir ni remplacer.
- Modes d'alerte (décision du 18/12/2026) : un VIP déclenche toujours le maximum, sonnerie + vibration maximales, sans réglage de niveau par VIP. Les niveaux modérés (sonnerie + vibration normales, vibration seule) sont portés par les autorisations temporaires, dont la fenêtre peut être sans fin. Contrôler amplitude réelle et limites Android/Samsung ; ne pas promettre un maximum non démontré.
- Messages des VIP (décision du 20/12/2026) : un VIP ne passe que par ses appels. Ses SMS et messages WhatsApp ne déclenchent plus d'alerte (comportement hérité de SOS Ring, qui sonnait au maximum dès le premier SMS). Pour laisser passer ses messages, créer une autorisation temporaire, éventuellement sans fin, avec son alerte modérée.
- Maintenir les réglages globaux du téléphone hors événements ; préserver les réglages et restaurer toute modification temporaire.
- Veille amont : workflow mensuel, écran de releases et pastille de non-lus ; voir docs/SOS_RING_UPSTREAM_WATCH.md.

## Feuille de route

- V0.0 : compilation sans changement de code Android ; tests originaux ; APK installable. Variante fdroidDebug, Java 17, Gradle wrapper d'origine, compileSdk et targetSdk d'origine. Même script local et CI. Ne pas modifier le targetSdk avant validation.
- V0.1 : valider sur Galaxy S25 SM-S931B / Android 17 / One UI 9.0. Vérifier les deux SIM, téléphone silencieux sans vibration, écran verrouillé, premier appel non décroché ou rejeté, deuxième appel immédiat, appels d'un non-VIP, appel décroché qui réinitialise, événements dupliqués, restauration et redémarrage service. Vérifier SMS/RCS et WhatsApp. Utiliser un appelant réel/Twilio si disponible.
- V0.2 : mesurer le comportement du vibreur (amplitude par défaut/255, attributs, réglages système, arrière-plan) ; vérifier les restrictions audio Android 17 ; traiter les limites avérées.
- V0.3 : supprimée (pas de niveaux par VIP, voir « Modes d'alerte »).
- V0.4 : autorisations temporaires individuelles (tout contact, fenêtre éventuellement sans fin), option de relance croissante jusqu'à lecture, édition, révocation, expiration ; option « Appels pendant la fenêtre » (sonnerie + vibration normales ou vibration seule) ; tests, dont l'absence d'effet sur le compteur et l'alerte des VIP.
- V0.5 : intégrer la veille mensuelle et l'écran des nouveautés ; tests.
- V1.0 : validation complète et absence de régression.
- Relance croissante jusqu'à lecture (décision du 20/12/2026, V1, dans la V0.4) : option des autorisations temporaires pour les messages (plus tard aussi pour les cas d'urgence incertaine). Un message reçu donne une 1ʳᵉ alerte normale, puis des alertes de plus en plus fortes jusqu'au maximum. Deux réglages : la durée pour atteindre 100 % et la fréquence des alertes ; l'interface affiche le nombre d'alertes qui en résulte (durée × fréquence). Arrêt dès que le message est lu (notification retirée), à l'ouverture de la conversation, par une action « Arrêter », ou à la fin de la fenêtre. Option : compter le balayage de la notification comme une lecture si elle montrait le texte du message. Aucune limite imposée : la durée relève de l'utilisateur. Une fois 100 % atteint, option « continuer au maximum jusqu'à lecture » ou « s'arrêter » ; par défaut, continuer si le contact est aussi VIP (ses messages passant par une autorisation temporaire), s'arrêter pour un contact temporaire non VIP.
- V2 (idée) : analyse sur l'appareil (LLM embarqué) du contenu des messages des contacts autorisés pour décider d'une alerte selon l'urgence. Complément seulement, jamais seul moyen de joindre en urgence ; risques à traiter : faux négatifs, manipulation par le texte, comportement imprévisible.

Détail des lots et des tests : docs/PLAN_IMPLEMENTATION.md.

## Build initial et sécurité

Depuis le checkout du fork, exécuter `bash scripts/build-baseline.sh` (JDK 17, SDK Android installé). Le workflow GitHub Actions utilise le même script. Les rapports de tests et l'APK debug sont publiés comme artifacts si les étapes réussissent.

La variante F-Droid n'embarque pas les secrets du backend interne de l'auteur. Son identifiant reste celui d'origine : une installation officielle déjà présente peut refuser l'APK signé avec une clé debug différente. Ne pas désinstaller une application existante sans sauvegarde/accord. Les clés debug de CI ne sont pas stables d'un runner à l'autre ; avant les mises à jour successives, mettre en place une signature de test persistante avec stockage sûr, et décider d'un identifiant de package distinct pour le fork. Aucun secret dans Git.

La compilation et l'installation ne sont validées qu'après réussite effective ; aucun résultat n'est présumé. En cas d'échec, limiter les correctifs à l'infrastructure et documenter les écarts.
