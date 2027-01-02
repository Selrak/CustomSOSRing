# Journal des essais

Essais sur le vrai téléphone, leurs trouvailles et leurs conclusions, du plus récent au plus ancien. Un essai garde son numéro (T1, T2…) quand on le refait. Les tests simulés ne remplacent jamais un essai réel.

Téléphone : Galaxy S25 SM-S931B, Android 17, One UI 9.0, une ligne française (FR) et une allemande (DE). « État restauré » : mode de sonnerie, volume d'alarme et Ne pas déranger identiques avant et après.

## À faire

| N° | Essai | Pourquoi |
|----|-------|----------|
| T19 | Repos réel d'une nuit : `night-call --at 04:00`, puis `attempts` et `idle-proof --at 04:00` le matin | Deux tentatives sans appel, voir les 21 et 22/12. Mac **sur secteur, capot ouvert**, téléphone débranché |
| T9b, T9c, T28 | À refaire avec les correctifs de relecture | Vérifiés par les tests unitaires seulement ; l'APK du S25 date d'avant (20/12, 17:56) |
| T30 | Relance, téléphone en sonnerie normale | Elle sonne, à un niveau croissant (corrigé, vu sur l'émulateur seulement : T53) |
| T53 | VIP au 2ᵉ appel, sonnerie laissée 10 s au moins | Montée réelle de 10 à 100 % : départ bas voulu, maximum bien atteint à 10 s ? |
| T55 | SMS et WhatsApp réels sous un laisser-passer dont le nom diffère du répertoire | Une seule vibration par message ; imité sur l'émulateur seulement |
| T60 | Message normal dans un groupe Telegram, puis le groupe figure-t-il dans la liste ? | Jamais observé : nom, identifiant, auteur |
| T61 | Mention dans un groupe WhatsApp, puis Telegram | Rien ne dit encore à quoi elle se reconnaît ; « mentions seulement » en dépend |
| T62 | Appel de groupe WhatsApp, avec un laisser-passer pour ce groupe | Le nom du groupe est-il bien le titre de la notification ? Supposé seulement |
| T63 | Message dans un groupe mis en sourdine, WhatsApp et Telegram | Publie-t-il une notification ? |
| T69 | Message direct vers le compte WhatsApp inactif, avec un laisser-passer pour l'expéditeur | Jamais observé : seuls les appels l'ont été |
| T70 | Une personne à deux numéros, en VIP puis en laisser-passer : un appel de chacun ; un appel décroché pendant une relance | Vu sur l'émulateur seulement |
| T20 | Deux accès au même nom, une réponse WhatsApp | Campagne finale. Attendu : le dernier activé s'applique |
| T11b | A puis B sur la même ligne | Campagne finale. Demande un 2ᵉ téléphone |
| T31 | Changer la sonnerie, redémarrer, appel VIP avant déverrouillage (ancienne sonnerie) ; déverrouiller, redémarrer, rappeler (nouvelle) | Campagne finale, une seule fois |
| T32 | Accès « vibre » puis accès « sonne » de 30 min pour le même contact : message, appel, puis de nouveau à la fin du second | Le dernier activé s'applique, l'autre reprend |
| T33 | Appel masqué avec un accès « Tout le monde » | Android transmet-il bien l'appel sans numéro ? |
| T34 | Accueil et panneau sur le S25 : autorisations, choix d'un contact, calendrier, raccourci, « Annuler », accès fini | Dessinés sur le Mac seulement |
| T35 | Widget : pose, touche, agrandissement, fin d'un accès, pause | Jamais posé sur un vrai écran d'accueil |
| T36 | En pause : appel VIP (alerte attendue), puis appel d'un contact en accès temporaire (silence attendu) | Nouvelle règle de la pause |
| T38 | Garder un « jusqu'à dimanche » en raccourci, le toucher (lancé), le toucher encore (arrêté), le passer en « Plusieurs jours » ; deux accès en conflit et un sans conflit dans la liste | Raccourcis en jours et numéros des conflits : tests unitaires et dessin sur le Mac seulement |
| T41 | Notification permanente, suite : largeur des noms courts, retour 5 min après un balayage, écran verrouillé, thème sombre ; question avant d'abandonner des modifications | Voir l'essai du 31/12 |
| T42b | SMS d'un vrai numéro de mobile, sous un laisser-passer | Twilio remplace son numéro par un numéro court en France |
| T44b | Appel WhatsApp : laisser-passer « sonne » ; un appel WhatsApp puis un appel ordinaire d'un VIP ; un vrai proche avec photo visible | « Vibre » et VIP deux fois par WhatsApp sont essayés |
| T50 | Compte WhatsApp inactif : un VIP du répertoire (son nom est-il dans le texte ?) ; appel vidéo ; appel décroché | Deux appels d'un VIP absent du répertoire : essayés |
| T46 | Laisser-passer « Sonne » seul (aucune vibration), puis « Vibre » + « Sonne » : un appel et un message chacun | Tests unitaires seulement |
| T45b | Appel ordinaire masqué, puis appel Telegram : le secours des appels WhatsApp non identifiés ne doit pas se déclencher | Tests unitaires seulement |
| T47 | Journal des évènements en réel : un appel et un message de chaque sorte, exporter, effacer ; appel d'un VIP avant déverrouillage | Simulé sur le Mac ; sur le S25, seule l'écriture au démarrage est vérifiée |
| T43 | Message Telegram d'une personne en laisser-passer | Telegram jamais essayé ; Twilio ne le propose pas |
| — | RCS ; WhatsApp d'un vrai proche ; ligne DE en Allemagne | Non couvert par Twilio |

**Campagne finale (V1.0)** : tous les essais de ce journal, puis plusieurs jours d'usage réel.

**À chaque séance** : commencer par T16. Après chaque installation, vérifier qu'un appel VIP sonne et que l'état est restauré.

## 02/01/2027 — Moteur des groupes (R52), sur l'émulateur

Groupe d'essais `groups` (nouveau) : un ancien nom est repris au raccourci et au laisser-passer ; un groupe mêlant une personne et une discussion laisse passer les deux ; retirés du groupe, ils ne passent plus. Compté sur le S25, sans rien y changer : trois groupes de deux personnes, chacun utilisé une fois, donc repris sans ambiguïté. Suite complète : 157 contrôles réussis ; le Mac a dormi 4 min pendant `oneperson`, refait seul ensuite, 16 sur 16.

## 02/01/2027 — Journal : un seul nom, l'origine toujours écrite (R58), sur l'émulateur

Une personne nommée autrement dans ses contacts et dans son laisser-passer : message WhatsApp, appel WhatsApp puis appel ordinaire portent tous le nom du laisser-passer, et chacun son origine. Trouvé au passage : les relances ne disaient pas de quelle application venait le message. Suite complète : 150 sur 150 ; texte des relances lu à l’écran.

## 02/01/2027 — Une personne, tous ses numéros (R51, R57), sur l'émulateur

Groupes `oneperson` (nouveau) et `boot` : un appel de chaque numéro d'un VIP fait deux appels, aussi par WhatsApp et avant déverrouillage ; l'autre numéro d'une fiche passe par appel et SMS ; un fixe familial ne mélange pas deux personnes ; un appel décroché de la personne arrête la relance, pas celui d'un autre. Trouvé à la relecture et corrigé avant l'essai : un appel masqué ne passait plus avec « Tout le monde ». Suite complète : 147 sur 147 ; 303 tests unitaires.

## 02/01/2027 — Revue « une personne, un appel, un message »

Lecture du code et comptage sur le S25, sans essai. Conforme : appels ordinaires et WhatsApp comptés ensemble, cartes SIM indifférentes, messages de toutes les applications autorisés dans tous les accès et raccourcis du S25. Écarts : R51 (élargi), R57, R58 ; déjà connus : R37, R45, R55. Sur le S25, 4 VIP d'un seul numéro chacun ; 8 fiches sur 278 ont plusieurs numéros, aucune parmi les VIP ni les accès.

Selrak confirme sur le S25 la correction de T67.

## 01/01/2027 — « Contact… », « Groupe… », « Numéro… » à part (T68)

Sur l'émulateur, à l'écran : trois boutons avec une icône sous les pastilles, au lieu de trois pastilles de plus. Regardé aussi en français et en caractères agrandis de 30 %.

## 01/01/2027 — Pastilles de contacts lentes (T67)

Signalé par Selrak sur le S25. Introduit par T66 : tout le répertoire était relu pour chacun des 300 derniers appels. Invisible sur l'émulateur, qui n'avait qu'un contact. Avec 278 contacts et 300 appels : **2,5 à 3,1 s avant ; affichage immédiat après**, relecture en 0,05 à 0,13 s. Leçon : essayer les listes avec autant de données que le S25.

Le même jour, un premier groupe WhatsApp a été reconnu sur le S25, hors émulateur.

## 01/01/2027 — Trois dernières personnes au téléphone (T66)

Sur le S25, lecture seule : le journal d'appels d'Android contient 4 appels WhatsApp, tous manqués, et aucun de ceux reçus le 31/12, que notre journal d'évènements a notés. D'où le croisement des deux.

Sur l'émulateur, à l'écran : un numéro inconnu puis un contact par WhatsApp appellent ; les deux sont proposés dans le panneau.

## 01/01/2027 — « Numéro… » à part des contacts (T65)

Sur l'émulateur, à l'écran : « Autre contact… » ouvre directement le répertoire ; un numéro saisi par « Numéro… » est enregistré et son appel alerte.

## 01/01/2027 — Groupes de discussion dans le panneau (T64)

Sur l'émulateur, à l'écran, 17 contrôles sur 17 : groupe choisi dans la liste, autre groupe saisi avec une faute, rappel sur la sourdine, rythme, enregistrement, puis alertes pour ces deux groupes et pas pour un troisième. Le vrai nom remplace ensuite le nom saisi. Corrigé au passage : les deux noms côte à côte, l'icône de groupe absente.

Dans la suite complète, 10 échecs sur 123 : le panneau ne s'ouvrait pas. Cause hors de l'application : pendant qu'un bandeau de notification se retire, Android garde les touchers pour lui. L'outil d'essai attend désormais sa disparition.

## 01/01/2027 — Moteur des groupes de discussion (T59)

Sur l'émulateur, 13 contrôles sur 13 : groupe choisi ou non, rythme (messages puis minutes), personne autorisée dans les groupes, appel de groupe, « Tout le monde » avec et sans les groupes, journal. Messages WhatsApp imités d'après ceux du S25 ; l'appel de groupe l'est d'après une supposition. Telegram non essayé.

Sur le S25, en lecture seule : deux notifications de groupe WhatsApp dans le journal technique, marquées comme groupe, avec identifiant et messages séparés.

## 01/01/2027 — Ancien message après l'activation d'un accès (T58)

Sur l'émulateur, WhatsApp imité. Avant la correction, un message reçu sans accès puis republié après l'activation vibrait. Après : silence. Le message suivant vibre, et un message envoyé avant l'activation mais arrivé après aussi.

## 01/01/2027 — Libellé « jusqu'à ce soir » (T57)

Sur l'émulateur, à l'accueil : le raccourci garde « jusqu'à ce soir » une fois touché, l'heure est dans « En cours » ; après « +30 min », il donne la nouvelle heure. Le widget utilise le même texte, non regardé.

## 01/01/2027 — Nommer un groupe (T56)

Sur l'émulateur, à l'écran : groupe nommé depuis un laisser-passer en cours. Le nom apparaît aussi sur le raccourci des mêmes personnes, puis reste des deux côtés après l'ajout de quelqu'un au laisser-passer. Les appels passent toujours ; le journal donne le groupe pour l'accès, la personne pour l'appel. Sur le S25, Selrak l'a essayé le 01/01/2027 : le nommage fonctionne. Notification dépliée et widget : non précisés.

## 01/01/2027 — Reconnaître l'expéditeur WhatsApp, message compté deux fois (T55)

Sur l'émulateur, avec un contact fictif dans le répertoire. Avant la correction, 3 contrôles sur 7 ; après, 7 sur 7.

| Cas | Avant | Après |
|---|---|---|
| WhatsApp affiche le nom du répertoire, l'accès en porte un autre | silence | vibre |
| Personne absente du répertoire, affichée par son numéro | silence | vibre |
| Même message republié, un de plus au compteur | vibre encore, noté deux fois | silence, noté une fois |

## 01/01/2027 — Raccourcis : lancer, arrêter (T54)

Sur l'émulateur, chaque étape vérifiée par un appel : une touche sur le widget lance (l'appel vibre), la suivante arrête (silence), une double touche compte pour une, et l'arrêt fonctionne aussi depuis l'accueil. La touche du widget est imitée par l'ordre que sa tuile envoie : le widget lui-même n'a pas été posé (T35). Remplacement des accès finis semblables : tests unitaires seulement.

## 31/12/2026 — Volume des VIP et relances, sur l'émulateur (T53)

| Contrôle | Avant | Après |
|---|---|---|
| VIP, volume d'alarme demandé | 5 sur 7 | 7 sur 7 |
| Relance, téléphone non silencieux | vibre sans sonner | sonne |
| Premier message, téléphone non silencieux | non doublé | non doublé |

- **Pourquoi la montée ne montait pas sur le S25** : pour chaque cran du volume d'alarme, il donne une amplitude (de 0,0035 à 1) là où Android documente des décibels. Lu sans rien faire sonner. Le calcul redonne le gain de départ de 0,97 mesuré à T2. L'application reconnaît maintenant les deux réponses.
- **À vérifier sur le S25** : la montée part désormais vraiment de très bas (gain d'environ 0,005 au début, 0,09 après 5 s). Départ bas voulu ([architecture](ARCHITECTURE.md)) ; vérifier à l'oreille que le maximum est atteint à 10 s.

## 31/12/2026 — Scénarios automatisés sur l'émulateur (T52)

`python3 -I scripts/device-test/emulator.py`. Relevé dans Android (son, vibration, volume d'alarme), pas dans les traces de l'application.

| Groupe | Résultat |
|---|---|
| VIP : 8 contrôles | OK |
| Laisser-passer et pause : 13 | OK |
| SMS et relances : 10 | OK |
| WhatsApp imité, compte actif et inactif : 14 | OK |
| Horloge changée, application tuée : 3 | OK |
| Redémarrage, avant déverrouillage : 6 | OK |

- **Défaut trouvé et corrigé** : un appelant WhatsApp connu qui raccroche environ 2 s après le début pouvait passer pour « sans appelant connu », avec avertissement et alerte du secours. WhatsApp retire sa notification juste avant le signal d'Android.
- **Défaut trouvé et corrigé** : l'application SMS par défaut, illisible juste après un démarrage, restait notée « inconnue » pendant 1 min ; les SMS des laisser-passer étaient ignorés pendant ce temps. Ne concerne que les applications SMS absentes de la liste connue de l'application. Vu seulement sur un émulateur démarré à neuf : ne pas conclure d'un passage avec `--keep`.
- Un appel qui commence pendant la seconde où l'application redémarre après avoir été tuée n'est pas vu. Très rare, laissé tel quel.
- Un appel d'application ne change pas l'état de la ligne téléphonique (`mCallState` reste à 0), seulement celui de `dumpsys telecom`.
- L'application Messages de l'image d'Android est trop ancienne : Android jette ses notifications. D'où la petite application SMS d'essai.
- **Mac écran rabattu** : il s'endort et fausse les essais. L'outil le signale ; refaire écran ouvert.

## 31/12/2026 — Premier essai sur un émulateur (T51)

Émulateur Android 17 à part, sans fenêtre ni son, 2 Go de mémoire ; numéros fictifs, appels simulés par `adb emu gsm`. Démarrage en 8 s environ, quatre scénarios en 72 s.

| Scénario | Résultat |
|---|---|
| VIP, deux appels (comme T2) | 1ᵉʳ silencieux, 2ᵉ alerte et vibration, état remis : comme sur le S25 |
| Même VIP en `06…` puis en `+33 6…` | Comptés ensemble, alerte au 2ᵉ |
| 1ᵉʳ appel décroché, puis un 2ᵉ | Pas d'alerte |
| Deux appels d'un inconnu | Pas d'alerte |
| Deux appels, écran éteint avant chacun, volume d'alarme à 2 sur 7 | Alerte au 2ᵉ, volume monté à 80 % puis remis |

Piège : le volume d'alarme de l'émulateur va jusqu'à 7 et 80 % y valent 5. Partir d'une autre valeur, sinon la hausse est invisible.

## 31/12/2026 — Un VIP appelle deux fois le compte WhatsApp inactif (T50, première partie)

VIP absent du répertoire, 16 s entre les deux appels, téléphone en silencieux ; il avait aussi un laisser-passer « vibre ».

- 1ᵉʳ appel : vibration du laisser-passer. 2ᵉ appel : alerte d'urgence. Appelant reconnu les deux fois, confirmé par Selrak. État remis.
- **Trop long** : l'alerte a continué après le raccroché, 29 s en tout, puis s'est arrêtée seule. Selrak a cru qu'elle ne s'arrêtait pas.
- La notification dure **environ 29 s à chaque appel** (quatre mesures), quel que soit le raccroché. L'« appel manqué » n'arrive qu'à ce moment-là : rien ne signale la fin réelle de l'appel.
- Décision de Selrak : ne pas raccourcir l'alerte, 60 s au plus. 15 s proposées, non retenues.

## 31/12/2026 — Appel vers le compte WhatsApp inactif : l'appelant est dans le texte (T49)

Un appel d'un VIP absent du répertoire, vers le compte inactif du S25. Pendant la sonnerie :

- titre : le numéro du compte appelé, entre crochets ; **texte : « Appel vocal de » suivi du numéro de l'appelant**, reconnu comme celui du VIP ;
- `category=call`, canal `critical_app_alerts`, balise contenant `ringing_call`, mais **pas de `callType`** : c'est pourquoi l'application l'ignore ;
- Android ne signale toujours aucun appel.
- La notification a duré 29 s. Au premier essai du jour, celle du 1ᵉʳ appel était encore là quand le 2ᵉ est arrivé, 19 s après : elle semble survivre au raccroché, jusqu'à environ 30 s.

Pas encore vu : le texte pour un appelant du répertoire (sans doute son nom) et pour un appel vidéo ou de groupe.

## 31/12/2026 — VIP qui appelle par WhatsApp (T44b, première partie)

Quatre vrais appels WhatsApp d'un VIP, téléphone en silencieux. L'appelant avait aussi un laisser-passer « vibre ».

**Compte appelé inactif dans WhatsApp (18:23:17 et 18:23:36) : aucune alerte**, limite connue ([spécification](SPECIFICATION.md), § 2.1). WhatsApp a bien affiché une notification d'appel à chaque fois, mais Android n'a signalé aucun appel, et ces deux appels ne sont ni comptés, ni écrits dans le journal de l'application. Leur texte n'a pas été relevé (T49).

**Compte appelé actif (18:24:03 et 18:24:17) : réussi.**

- 1ᵉʳ appel : pas d'alerte d'urgence ; vibration normale, due au laisser-passer.
- 2ᵉ appel : alerte d'urgence, son à 80 % et vibration forte ; tout est remis à la fin de l'appel.
- Le journal de l'application montre les deux appels comme 1ᵉʳ et 2ᵉ appel d'un VIP.

## 31/12/2026 — VIP au 2ᵉ appel, après les changements du code des appels (T2)

Version complète : appels WhatsApp, journal, bouton « ⋯ ». Deux appels Twilio sur la ligne française, 26 s entre les deux sonneries, téléphone en silencieux. 1ᵉʳ appel sans alerte ; 2ᵉ : son à 80 %, vibration, puis volume d'alarme et Ne pas déranger remis. Les deux lignes du journal sont justes (« 1ᵉʳ appel », puis « a vibré et sonné · 2ᵉ appel »), sans numéro dans le fichier.

## 31/12/2026 — Bouton « ⋯ » de la notification (T48)

Installé sur le S25 et approuvé par Selrak, qui trouve seulement l'ouverture et la fermeture un peu sèches ([R44](ROADMAP.md)). Délai de 10 s et double toucher vérifiés en simulation seulement.

## 31/12/2026 — Journal des évènements, sans téléphone

Service, écran et fichier simulés sur le Mac (Robolectric) : VIP au 1ᵉʳ puis au 2ᵉ appel, laisser-passer, appel masqué, inconnu, WhatsApp, pause, téléphone audible, export, effacement. Chaque ligne donne la bonne raison ; aucun numéro dans le fichier. Installé sur le S25, surveillance relancée.

## 31/12/2026 — Appel WhatsApp sans appelant connu (T45)

Accès aux notifications retiré à l'application par ADB, remis aussitôt après. Laisser-passer « vibre » court actif, téléphone en silencieux.

- Premier essai nul : l'APK n'avait pas été installé. Depuis, comparer l'empreinte du fichier installé avec celle du Mac.
- Second essai : vibration 2,3 s après le début de la sonnerie, arrêt à la fin de l'appel, avertissement affiché, état inchangé. Confirmé par Selrak.

## 31/12/2026 — Alerte sur un appel WhatsApp (T44)

Compte actif, téléphone en silencieux, laisser-passer « vibre », appelant absent du répertoire.

| Essai | Résultat |
|---|---|
| Deux appels, avant la création du laisser-passer | Reconnus, aucune alerte |
| Appel manqué | Vibre 0,3 s après le début de la sonnerie, s'arrête à la fin |
| Appel décroché | Vibre, s'arrête au décroché ; Android signale bien le décroché |

Photo prise dans un appel suivant : c'était la silhouette par défaut de WhatsApp, pas une photo ; elle est ignorée depuis.

État final inchangé, confirmé aussi par Selrak. Reste : un laisser-passer « sonne », un VIP, un vrai proche.

## 31/12/2026 — Notification d'un appel WhatsApp (T44, première partie)

Deux appels du compte FR (ordinateur) vers le compte DE du S25, alors **inactif** dans WhatsApp. Aucun décroché. L'application observait sans alerter.

- **Début et fin visibles** : notification de catégorie « appel » dès la sonnerie, retirée par WhatsApp à la fin (après 10 s et 29 s).
- Android ne signale pas l'appel : l'état téléphonique reste « au repos ».
- **L'écran ne s'allume pas** : pour un compte inactif, WhatsApp ne demande pas l'affichage plein écran.
- Le titre est le numéro du compte appelé, pas l'appelant. Après un appel manqué, une notification « Appels manqués » donne le nom de l'appelant dans son texte.

Puis un appel vers le même compte, devenu **actif** :

- Android signale l'appel, **sans numéro**, puis sa fin. La notification arrive 0,3 s après avec l'appelant dans le titre (ici son numéro, absent du répertoire).
- L'écran s'allume, par l'affichage plein écran de WhatsApp.
- Pas encore vu : un appel décroché, et le texte pendant la sonnerie pour un compte inactif.

## 31/12/2026 — Appel, SMS et WhatsApp par Twilio sur le nouveau moteur (T42)

Ligne FR, téléphone en silencieux ; verrouillé, sauf pour WhatsApp. État restauré à chaque fois.

| Essai | Résultat |
|---|---|
| Appel, laisser-passer « vibre » | Vibration seule |
| Appel, laisser-passer arrêté (plus de 5 min après le précédent) | Silence |
| SMS, laisser-passer « sonne » | Son à 40 %, puis volume et silencieux rétablis |
| SMS, laisser-passer arrêté | Silence |
| SMS d'un expéditeur sans laisser-passer | Silence |
| WhatsApp, laisser-passer « sonne » | Son à 40 %, puis volume et silencieux rétablis |
| WhatsApp, laisser-passer arrêté | Silence |
| WhatsApp, laisser-passer à un autre nom que celui affiché | Silence ; corrigé depuis (T55) |

- **Photos (T39)** : la notification WhatsApp porte bien la photo de l'expéditeur, l'application la trouve. Reste à la voir sur l'accueil pour un vrai proche.
- **SMS reconnu par le nom affiché** : en France, Twilio remplace son numéro par un numéro court à 5 chiffres. La reconnaissance par un numéro de mobile reste à essayer.
- **Un SMS compté deux fois** : corrigé depuis (T55).
- Un compte d'essai Twilio n'envoie que des textes prédéfinis (`Body=sms_internal_alerts`, etc.), sinon erreur 572006.
- `devtest.py temp-add` et `temp-clear` effaçaient les raccourcis et les heures de nuit : ils ne touchent plus que la liste, après une sauvegarde.

## 31/12/2026 — Notification dépliable sur le S25 (T41, première partie)

- Essai de l'utilisateur : « +30 min » et toucher un nom fonctionnent. Lignes lisibles mais petites, noms multiples coupés : texte agrandi et noms raccourcis ensuite.
- **Fond différent des autres** : luminosité mesurée au bord des lignes, 144 pour la nôtre, 160 à 171 pour ses voisines (sur 255). Refait avec le modèle standard d'Android : même fond que les voisines. Avec un contenu dessiné mais sans le cadre standard : fond différent. Le contenu dessiné par l'application est donc la cause.

## 31/12/2026 — Relance de la surveillance après une installation (T40)

| N° | Essai | Résultat | Conclusion |
|----|-------|----------|------------|
| T40 | Version d'essai qui ne reçoit pas l'ordre `MY_PACKAGE_REPLACED`, installée deux fois, téléphone déverrouillé | Surveillance relancée 2 fois sur 2 par la reconnexion de l'écoute des notifications, en moins de 0,1 s | Réussi. Pas essayé téléphone verrouillé. Refus d'Android et notification « Surveillance arrêtée » : simulés seulement |

## 31/12/2026 — Photos WhatsApp absentes, boutons qui se déplacent

- Photos WhatsApp absentes : aucun message WhatsApp reçu depuis l'installation, donc aucune photo à prendre. WhatsApp n'en fournit aucune dans le répertoire du S25. T39 reste à faire.
- Boutons du panneau : une sélection déplaçait les noms d'une ligne à l'autre à cause de la coche. Sans coche, aucun déplacement sur 23 sélections et désélections (écran dessiné sur le Mac).

## 31/12/2026 — Installation des photos sur le S25

Surveillance **non relancée** après `adb install -r` : ordre `MY_PACKAGE_REPLACED` marqué `SKIPPED` par Android, dans `dumpsys activity broadcasts history`. Relancée en ouvrant l'application ; corrigé, voir T40. Vérifier `isForeground=true` après chaque installation.

## 31/12/2026 — Installation du nouvel accueil sur le S25

| N° | Essai | Résultat | Conclusion |
|----|-------|----------|------------|
| T37 | `adb install -r` par-dessus l'APK du 20/12 | VIP, réglages, autorisations et accès aux notifications gardés ; surveillance relancée seule ; l'accueil s'ouvre sans erreur | OK |
| T2 | `--account fr scenario second-call`, téléphone en silencieux | 1ᵉʳ silencieux, 2ᵉ alerte, vibration, état restauré | OK, confirmé par Selrak |

L'avis « Android peut retirer ses autorisations… » s'affiche bien à tort sur le S25 (R6 de la [roadmap](ROADMAP.md)).

Trouvaille de T2 : la montée progressive part à un gain de 0,97 au lieu de monter depuis 10 % (R23).

Demande de Selrak pendant l'essai : un accès expiré ou arrêté affiche maintenant sa fin prévue.

## 31/12/2026 — Nouvel accueil, panneau et widget, sans téléphone

221 tests unitaires réussis, `assembleCustomDebug` compile. Écrans dessinés sur le Mac avec Robolectric 4.14.1 (test jetable, non gardé), en français, clair et sombre. Trouvé et corrigé ainsi : dernier raccourci invisible quand leur nombre est impair, « Annuler » absent après un arrêt puis encore affiché sur l'écran suivant, fin coupée sur le widget. Restent à essayer sur le téléphone : T34 à T36.

## 31/12/2026 — Moteur des accès, sans téléphone

405 tests unitaires réussis, `assembleCustomDebug` compile. Couvert : ordre de priorité, « Tout le monde », plusieurs personnes, nuit, changement d'heure, prolongation, raccourcis, lecture des anciens accès. **Rien n'est encore essayé sur le téléphone** : T32 et T33.

## 31/12/2026 — Relecture du code pour la spécification

Pas d'essai sur téléphone. Deux écarts trouvés : l'alerte VIP plafonne à 80 % (R2), la relance ne sonne pas si le téléphone est déjà audible (R3).

## 22/12/2026 — Nuit, 2ᵉ tentative

| N° | Résultat | Conclusion |
|----|----------|------------|
| T19 | **Pas d'appel.** Mac sur batterie toute la nuit, réveillé 51 min après l'heure | L'annulation en cas de retard fonctionne. Le secteur est indispensable |

## 21/12/2026 — Nuit, 1ʳᵉ tentative

| N° | Résultat | Conclusion |
|----|----------|------------|
| T19 | **Pas d'appel.** Le Mac avait dormi en soirée et la minuterie `sleep` ne compte pas ce temps | Remplacée par `night-call`, à l'heure de l'horloge |

Trouvaille : le téléphone entre bien en veille profonde (dès 23:27). À 03:21, l'écran s'est allumé seul 7 s sur les Paramètres, cause inconnue.

## 20/12/2026 — Relecture indépendante des lots 1 à 4

Rien de bloquant. Corrigé, avec tests unitaires (387 au total) : pause et heures calmes ignorées avant déverrouillage ; service d'avant déverrouillage qui pouvait survivre au déverrouillage ; partage de fiche vide sur Android 10 à 12 ; balayage d'une notification privée non reconnu comme lecture ; relance sans fin si le message disparaît pendant une coupure d'écoute ; dernière alerte sautée si elle arrive en retard. Le reste est dans la roadmap (R9, R12, R13, R16).

## 20/12/2026 — Accès temporaires

| N° | Essai | Résultat | Conclusion |
|----|-------|----------|------------|
| T21 | `temp-add … --escalation 4,2`, puis `whatsapp`, contact jamais associé | Reconnu par le nom au 1ᵉʳ message, 40 %, vibration brève, état restauré | OK |
| T22 | Appel, « vibration seule » | Vibration normale, ni son ni alerte d'urgence | OK |
| T23 | Relance non lue, contact non VIP | 40, 70, 100 % à 0, 2 et 4 min, puis arrêt | OK |
| T24 | Conversation ouverte pendant une relance | Relance arrêtée 7 s après l'alerte, plus rien ensuite | OK |
| T25 | Créer et révoquer depuis l'écran | Conforme, « 7 alerts » affiché en direct | OK |
| T26 | Partage depuis WhatsApp, puis fiche contact (simulée par ADB) | Export : nom seul. Fiche : nom et numéro | OK. « Partager le contact » reste interne à WhatsApp |
| T27 | Ajout par contact à un, puis plusieurs numéros | Numéros pris ou proposés à cocher | OK (essai de Selrak) |
| T28 | Notification balayée, téléphone verrouillé, texte visible | Relance arrêtée après 40 et 60 % | OK. Texte masqué : tests unitaires seulement |
| T29 | Dates personnalisées | « From 17:52 until 18:52 », révocable | OK (essai de Selrak) |

## 20/12/2026 — Vibration et avant déverrouillage

| N° | Essai | Résultat | Conclusion |
|----|-------|----------|------------|
| T17 | Vibration de l'alerte, `dumpsys vibrator_manager` | Amplitude 1.0, usage alarme | OK |
| T9b | `adb reboot`, appel sans déverrouiller | Alerte 0,03 s après la sonnerie, passage de relais au déverrouillage | OK. Le 18/12, aucune alerte : l'application ne démarrait pas |
| T9c | Idem, avec la sonnerie de l'utilisateur | Sonnerie habituelle, état restauré | OK |
| T18 | Repos simulé (`deviceidle force-idle`, catégorie `restricted`) | Alerte normale en veille profonde | OK. Ne remplace pas T19 |
| T8 | Écouteurs Bluetooth | Haut-parleur et écouteurs ensemble | OK, entendu en usage réel |

## 20/12/2026 — Moteur d'appels

| N° | Essai | Résultat | Conclusion |
|----|-------|----------|------------|
| T10 | `--account de scenario second-call` | Alerte dès le 1ᵉʳ appel : le réseau le renvoie 1 s après | A conduit à la garde de 2 s |
| T10b | Idem après correction | 1ᵉʳ silencieux, 2ᵉ alerte | OK |
| T11 | `scenario a-then-b`, deux lignes | Logique correcte ; alerte parasite due au même retour d'appel, ici après 46 s sans réponse | OK, cause traitée |
| T12 | Ne pas déranger changé pendant l'alerte | Choix gardé et signalé | OK |
| T13b | `whatsapp`, message d'un VIP | Pas d'alerte | OK, règle du 20/12 |
| T14 | SMS d'un VIP | Alertait | Comportement supprimé depuis |
| T15 | `scenario window-edge` | 2ᵉ appel à 293,7 s : alerte | OK |
| T16 | `scenario de-redelivery` | Appel renvoyé par le réseau, aucune alerte | OK, garde vérifiée en réel |

## 18/12/2026 — Application d'origine sur le S25

| N° | Essai | Résultat | Conclusion |
|----|-------|----------|------------|
| T1 | `scenario first-call` en silencieux et Ne pas déranger | Alerte en 0,2 s, alarme à 12/15, état restauré | OK. 12/15 = 80 %, voir R2 |
| T2 | `scenario second-call` | 1ᵉʳ silencieux, 2ᵉ alerte | OK |
| T3 | `scenario answered-resets` | 2ᵉ silencieux | OK |
| T4 | `scenario window-expired` | 2ᵉ silencieux | OK |
| T5 | `scenario non-vip` | Aucun changement | OK |
| T6 | T2 avec `--lock` | Comme T2 | OK |
| T7 | T2 avec `--kill --lock` | Service revenu en 1 s, comme T2 | OK |
| T9a | Redémarrage puis déverrouillage | Service relancé seul, alerte | OK |
| T13 | WhatsApp d'un VIP | Alertait | Comportement supprimé le 20/12 |

## Ce qu'on a appris

**Réseau DE (O2) en itinérance en France.** Un appel refusé ou sans réponse revient environ 1 s après, comme un nouvel appel. Android montre que le réseau clôt l'appel (SIP 408) puis en renvoie un. Écartés : SOS Ring officiel, Multicard, renvois d'appel, appels Wi-Fi. Sans VoLTE, la ligne devient injoignable en itinérance : essai non concluant. Jamais vu sur la ligne FR.

**WhatsApp.** Ne donne pas de numéro, seulement un identifiant `…@lid`. Si la conversation est ouverte sur le Mac, la réponse y est lue et la notification du téléphone disparaît.

**Android.** L'état d'appel se lit SIM par SIM. Avant le premier déverrouillage, l'USB est coupé : seul ADB par Wi-Fi répond, sur un nouveau port. Après un arrêt forcé, Android relance aussitôt l'écoute des notifications ; une écriture concurrente a une fois effacé les VIP.

## Mode d'emploi de l'outil

`python3 -I scripts/device-test/devtest.py …` ; `--help` donne les commandes. Il lit identifiants et numéros dans `~/.config/twilio.env` (FR) et `~/.config/twilio-de.env` (DE), hors du dépôt.

- **Prévenir avant de faire sonner** : quelle ligne, combien de fois, en silencieux ou en alerte complète.
- `config` écrit les réglages deux fois, relit, et garde des sauvegardes datées dans `~/.config/appelsurgents/prefs-backups/`. La remise à zéro du compteur n'est pas toujours effective : espacer les scénarios d'une fenêtre.
- **Appels** : un compte Twilio d'essai par ligne, qui n'appelle que cette ligne. `Timeout` et `Twiml` refusés : on refuse ou décroche par ADB.
- **WhatsApp** : la commande `whatsapp` écrit au bac à sable Twilio depuis le S25, qui répond tout seul. Seul le compte WhatsApp FR y est relié ; la commande refuse d'écrire si elle ne reconnaît pas la conversation.
