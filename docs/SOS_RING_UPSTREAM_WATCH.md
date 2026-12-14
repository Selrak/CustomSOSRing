# SOS Ring — veille amont et écran des nouveautés

Statut : infrastructure transférée dans le fork Selrak/CustomSOSRing, branche development. Le moteur téléphonique reste intact ; le workflow mensuel n'est pas encore actif sur la branche par défaut.

## Référence

- Amont : https://github.com/JackRushante/SOSRing
- Branche amont : `main`
- Version de référence initiale envisagée : `v2.25.1` (à remplacer si le fork part d'une autre version).
- Matériel cible : Galaxy S25 SM-S931B, Android 17 / One UI 9.0, double SIM.
- Ne pas modifier le moteur de détection / déduplication et comptabilisation des appels ni la fenêtre fixe sans justification et tests.
- Aucune mise à jour automatique du code ni de l'APK ; toute intégration est une décision explicite après analyse.

## Veille GitHub

Le workflow `.github/workflows/sosring-upstream-watch.yml` compare le tag de référence à la tête amont le 1er du mois à 08:17 UTC et sur déclenchement manuel. Il lit également les releases stables publiées après la référence. Les notes officielles sont citées sous forme d'extraits et de liens ; pas de synthèse par LLM.

Il crée une seule issue « SOS Ring — veille amont » si des évolutions sont constatées ; il actualise cette issue et ajoute un commentaire avec mention du compte configuré seulement en cas de changement du contenu surveillé. Le compteur de commits est cumulatif depuis la référence, et inclut les commits de releases : ne pas l'additionner au nombre de releases. En cas d'erreur API ou d'historique divergent, le workflow échoue plutôt que de produire une fausse absence de nouveauté.

À la création du véritable fork :
1. Copier le workflow dans sa branche par défaut, adapter UPSTREAM_BASE au tag effectivement intégré et NOTIFY_USER au compte destinataire.
2. Activer GitHub Actions et les exécutions planifiées (désactivées par défaut sur un fork public), vérifier que le jeton du workflow peut écrire dans les issues, activer les issues si nécessaire.
3. Déclencher manuellement le workflow et vérifier l'idempotence, le contenu de l'issue et la réception de la notification. Les workflows planifiés peuvent être désactivés après 60 jours sans activité sur un dépôt public : ne pas dépendre exclusivement de ce canal.
4. Mettre à jour la référence après intégration complète d'une release ; les cherry-picks partiels doivent être documentés séparément et ne font pas avancer la référence à eux seuls.

## Application : écran « Nouveautés de SOS Ring »

L'application interroge directement l'API publique GitHub (pas de clé, pas de jeton privé dans l'APK, pas d'appel LLM, pas de dépendance à l'issue privée) :

- GET https://api.github.com/repos/JackRushante/SOSRing/releases/tags/v2.25.1 (tag réellement intégré fourni par la configuration de build)
- GET https://api.github.com/repos/JackRushante/SOSRing/releases?per_page=100&page=1 (pagination si nécessaire)
- Facultatif : GET https://api.github.com/repos/JackRushante/SOSRing/compare/v2.25.1...main pour afficher séparément les commits en avance, sans les compter comme versions.

Afficher les releases stables non brouillons publiées après la release de référence, triées de la plus récente à la plus ancienne. Utiliser le champ id stable comme identifiant de lecture ; conserver le tag, le titre, la date de publication, le corps des notes et le lien html_url. Ne pas traiter les notes Markdown comme du HTML exécutable. Afficher l'extrait du changelog officiel et permettre de lire la note complète ou d'ouvrir la release dans le navigateur. Les préversions sont ignorées par défaut. Une release publiée n'est pas nécessairement une mise à jour à intégrer.

### Ergonomie

- Encart ou entrée « Nouveautés de SOS Ring » accessible depuis l'accueil / paramètres avec pastille numérique n.
- n = nombre de releases éligibles **non marquées comme lues**, et non le nombre de commits, ni le nombre de versions non intégrées.
- La pastille disparaît lorsque n = 0. La simple consultation de la liste ne marque pas toutes les releases comme lues.
- Actions explicites « Marquer comme lue », « Tout marquer comme lu » ; conserver l'état après redémarrage et mise à jour de l'APK. Une release lue reste consultable tant qu'elle est postérieure à la référence intégrée.
- Afficher la version de référence, la date de dernière vérification réussie, l'état hors ligne/erreur, et un bouton « Actualiser ».
- Action « Copier pour analyse » : dépôt, tag/SHA de référence si connu, release sélectionnée, lien et notes officielles ; permet de soumettre ici à ChatGPT la question de l'intégration. Aucun envoi automatique de données à un LLM, aucune fusion.
- Si une release est modifiée après lecture, ne pas réinitialiser automatiquement son statut (décision proposée pour éviter le bruit).
- Prévoir une vérification mensuelle via WorkManager avec contrainte réseau, et une actualisation à la demande ; si le cache est absent ou ancien, déclencher un rafraîchissement lors de l'ouverture de l'écran. Ne pas effectuer de requête à chaque affichage de l'accueil. Les tâches Android ne sont pas garanties à une date/heure précise.
- Cache persistant et ETag / If-None-Match si possible ; respecter les limites GitHub, gérer le réseau absent, 403/429, pagination, erreurs JSON, timeout et conserver le dernier état valide. Ne jamais afficher zéro par erreur de réseau.
- Fonction indépendante du service de surveillance des appels et des notifications. Ne jamais modifier les réglages audio ou de vibration pour cette veille.

### Tests d'acceptation

- Aucune nouveauté : pas de pastille.
- Deux releases nouvelles : pastille 2 ; marquer une lue : 1 ; redémarrer : 1 ; tout marquer lu : zéro.
- Nouvelle release après lecture : compteur 1 sans réarmer les précédentes.
- Échec de réseau : cache et compteur conservés, statut d'erreur visible.
- Mise à jour APK : état de lecture conservé ; une release intégrée sort de la liste, une release simplement lue reste visible.
- Préversions, doublons, pagination, notes vides ou très longues, release modifiée : pas de crash ni de double comptage.
- Veille amont : premier changement -> création issue ; même empreinte -> aucun commentaire ; changement suivant -> même issue actualisée.
- Aucun changement au moteur d'appels : compiler et exécuter les tests originaux de SOS Ring avant et après ajout de l'écran.

## Limites de cette préparation

Le fork existe ; l'écran Android reste à implémenter. Le workflow est préparé sur development. Le workflow n'est pas actif tant qu'il n'est pas sur sa branche par défaut avec Actions activées ; il n'a pas encore été exécuté sur GitHub.
