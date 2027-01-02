# Spécification fonctionnelle

Ce que fait l'application **aujourd'hui**, vu par l'utilisateur. Rien de prévu ici : les idées et les écarts à corriger sont dans la [roadmap](ROADMAP.md), le pourquoi technique dans [l'architecture](ARCHITECTURE.md), les preuves dans le [journal des essais](JOURNAL_ESSAIS.md).

## 1. But

« Appels urgents » laisse passer certaines personnes quand le téléphone est en silencieux, en vibreur ou en Ne pas déranger. Le reste du temps, elle ne change rien aux réglages du téléphone.

Deux mécanismes distincts :

| | VIP | Accès temporaire |
|---|---|---|
| Pour qui | Quelques proches, en permanence | N'importe quel contact, pour un temps |
| Ce qui passe | Appels seulement | Appels et messages, chacun pouvant être coupé |
| Force de l'alerte | Alerte d'urgence | Alerte modérée, avec relance croissante en option |

### Principe : une personne, un appel, un message

- **Une personne** reste la même, qu'on la reconnaisse à son numéro, à sa fiche de contact ou à son nom dans WhatsApp ou Telegram. Tous les numéros de sa fiche sont les siens, même ajoutés plus tard. Exception : un numéro présent sur les fiches de plusieurs personnes, comme un fixe familial, ne rattache pas l'une à l'autre.
- **Un appel** est un appel : ordinaire, WhatsApp, Telegram ou autre, sur l'une ou l'autre carte SIM. Les gens s'en servent indifféremment.
- **Un message** est un message : SMS, RCS, WhatsApp, Telegram ou autre, sur l'une ou l'autre carte SIM.

Aucun réglage ne distingue donc les applications. Là où l'application n'y arrive pas encore, c'est dit plus bas, et à faire dans la [roadmap](ROADMAP.md) (R37).

### Vocabulaire

- **Laisser-passer**, **passe-droit**, **accès temporaire** : la même chose, une règle « Untel fait vibrer *ou* sonner jusqu'à telle heure *ou* tel jour ».
- Selrak écrit aussi LP, PD ou AT pour la désigner, et VOS pour « vibre ou sonne ». Ces sigles lui sont réservés : ni l'application, ni les documents, ni Claude ne les emploient.

## 2. VIP

### 2.1 Quand un appel alerte

- **Dès le 1ᵉʳ appel**, ou **au 2ᵉ appel** de la même personne dans une fenêtre de 3, 5 ou 10 min (5 par défaut). Réglage général, modifiable VIP par VIP. À l'installation : dès le 1ᵉʳ appel.
- La fenêtre part du premier appel et ne glisse pas. Un 2ᵉ appel à exactement 5 min compte encore.
- Un appel refusé ou sans réponse compte. Un appel décroché remet cette personne à zéro.
- Seuls comptent les appels de la même personne, **quel que soit son numéro** : A puis B ne déclenche rien. Un appel d'un fixe commun à plusieurs personnes vaut pour le VIP parmi elles, le premier de la liste s'il y en a plusieurs. Un double appel pendant une communication ne compte pas en plus.
- Un appel que le réseau renvoie dans les 2 s suivant la fin du précédent est le même appel, pas un 2ᵉ.
- Changer un réglage d'appel ou la liste des VIP remet les compteurs à zéro. Un redémarrage aussi. La pause, non.
- **Un appel WhatsApp, vocal ou vidéo, compte comme un appel ordinaire** : un appel WhatsApp puis un appel ordinaire de la même personne font deux appels. De même pour les accès temporaires (§ 3.3). Exception : les appels de groupe (§ 3.11).
- **Un appel vers le compte WhatsApp inactif du téléphone** suit les mêmes règles, avec trois différences :
  - l'alerte s'arrête quand WhatsApp retire sa notification, environ 29 s après le début de l'appel même si l'appelant a raccroché, et au bout de 60 s dans tous les cas ;
  - il compte comme un appel sans réponse, et le journal ne dit pas s'il a été décroché ;
  - si l'appelant n'est pas reconnu, seul un laisser-passer « Tout le monde » alerte. Le journal note l'appel.
- Les appels Telegram ne comptent pas.

### 2.2 L'alerte

- **Son** : sonnerie propre au contact, sinon sonnerie du téléphone (ou son de notification, au choix), jouée comme une alarme. Volume réglable de 25 à 100 %.
- **Montée progressive** (active à l'installation) : de 10 à 100 % en 10 s, bornes réglables. Quand elle est active, elle remplace le volume ci-dessus.
- **Doublement du volume** à chaque appel suivant (option, désactivée par défaut, volume de base inférieur à 50 %).
- **Vibration** : amplitude maximale, en boucle, dès le début.
- **Couper / Reprendre** depuis la notification ou avec les touches de volume.
- Fin de l'alerte au décroché ou à la fin de la sonnerie. Volume d'alarme et Ne pas déranger sont alors remis comme avant. Si l'utilisateur a changé Ne pas déranger pendant l'alerte, son choix est gardé et une notification le dit.
- Si le téléphone sonne déjà normalement, l'application n'ajoute rien.

### 2.3 Messages d'un VIP

Ils n'alertent **jamais**. Pour laisser passer les messages d'un VIP, lui créer un accès temporaire, éventuellement sans fin.

### 2.4 Ajouter un VIP

Sur l'accueil, toucher la ligne « VIP » la déplie. « Ajouter » → depuis les contacts, ou saisie manuelle. Toucher un VIP : le modifier, changer sa règle d'appel, le supprimer. Un VIP occupe une seule ligne et garde tous ses numéros, sans choix à faire ; la ligne en donne alors le nombre. Les numéros partagés avec d'autres personnes sont laissés de côté, sauf s'il n'en a pas d'autre. Deux VIP enregistrés séparément pour une même personne, avant cette règle, restent deux VIP : en supprimer un suffit.

### 2.5 Après un redémarrage, avant le premier déverrouillage

Les appels des VIP alertent, de n'importe lequel de leurs numéros (un numéro ajouté à une fiche est connu après le démarrage suivant de la surveillance), avec la sonnerie habituelle (carillon intégré si elle n'a pas pu être copiée), le volume réglé et sans montée progressive. La pause ne les concerne pas (§ 4). Les accès temporaires ne fonctionnent qu'après le déverrouillage.

## 3. Accès temporaires

### 3.1 Contenu d'un accès

| Réglage | Valeurs (en gras : proposé d'abord) |
|---|---|
| Qui | Une ou plusieurs personnes, ou **tout le monde** seul |
| Durée | 30 min, **1 h**, 2 h, 4 h, jusqu'à ce soir, jusqu'à…, sans fin |
| Alerte | **Vibre**, Sonne, ou les deux ; le même choix pour appels et messages |
| Appels, Messages | **Autorisés** ; chacun peut être coupé. « Messages » réunit WhatsApp, SMS/RCS et Telegram |
| Relance jusqu'à lecture | **Désactivée**, ou durée jusqu'à 100 % + fréquence ; le nombre d'alertes s'affiche |
| Début | **Maintenant**, ou date et heure |

- **Jusqu'à…** : un jour du calendrier et une heure, dimanche 23:00 proposé, « Sauf la nuit » coché d'avance.
- **Jusqu'à ce soir** : jusqu'au prochain début de la nuit (§ 4.2).
- **Tout le monde** : tout numéro, connu ou non, masqué compris, pour les appels téléphoniques et les messages.
- **Sauf la nuit** : cet accès, et lui seul, se tait la nuit. Le suivant s'applique alors, s'il y en a un. Un message reçu la nuit n'alerte pas non plus le matin ; une relance s'arrête.
- Un numéro est nécessaire pour reconnaître les SMS et les appels, pas pour WhatsApp.

### 3.2 Créer, modifier, arrêter

- **Accueil** : « Ajouter » sous « En cours » ouvre le panneau. Il propose d'abord les personnes déjà utilisées dans un accès ou un raccourci, puis les plus appelées et les favoris, huit au plus ; s'y ajoutent les **trois dernières personnes au téléphone**, appels entrants, sortants ou manqués, numéros inconnus et appels WhatsApp reçus compris ; Sous les pastilles, à part et toujours à la même place, trois boutons pour chercher quelqu'un d'autre : « Contact… » ouvre le répertoire, « Groupe… » la liste des groupes de discussion (§ 3.11), « Numéro… » la saisie d'un numéro. « Garder en raccourci » crée aussi le raccourci.
- **Par partage** : une fiche de l'application Contacts donne nom et numéro. Dans WhatsApp, « Exporter la discussion » donne le nom exact ; le numéro est cherché dans le répertoire. La discussion n'est jamais lue. Le panneau s'ouvre prérempli ; rien n'est activé sans l'utilisateur.
- **Liste « En cours »** : d'abord les accès actifs en conflit, puis les autres actifs, puis les accès prévus. Seuls les accès **en conflit** sont numérotés : le plus petit numéro l'emporte. Ils sont réunis par groupe, avec une seule numérotation pour toute la liste. Deux accès sont en conflit s'ils concernent une même personne (« tout le monde » compris) et la traiteraient différemment, pour les appels ou pour les messages : vibre ou sonne, avec ou sans relance. Sur chaque ligne, une prolongation (« +1 jour » pour un « jusqu'à… », sinon « +30 min ») et « Arrêter ». Toucher la ligne ouvre le panneau, avec « +30 min », « +1 h » et « +1 jour » tout en bas.
- **Modifier ou prolonger** un accès actif ou prévu ne change pas sa priorité. « +1 jour » garde l'heure de fin.
- **« Annuler »** s'affiche quelques secondes après une prolongation, un arrêt ou une touche sur un raccourci.
- **Section « Arrêtés ou expirés »**, entre « En cours » et les VIP, absente si elle est vide. L'accès fini y reste en italique, avec sa fin prévue et la mention « expiré » ou « arrêté » (« vibre jusqu'à dim. 23:00 · arrêté »), quel que soit le moment de l'arrêt, pendant la **moitié de la durée qu'il avait** (24 h s'il était sans fin), puis disparaît. De deux accès finis semblables, seul le dernier reste : mêmes personnes, mêmes réglages, même durée ou même heure de fin, débuts séparés de 5 min au plus. Le prolonger le relance **à partir de maintenant** ; « +1 jour » garde l'heure d'un « jusqu'à… » : fini dimanche 23 h, prolongé lundi à 10 h, il finit mardi à 23 h.
- **Appui long** : modifier, garder en raccourci et, pour un accès fini, supprimer.

### 3.3 Reconnaître l'expéditeur

- **SMS et appels** : par le numéro de l'accès ou un autre numéro de la même fiche (§ 1), quel que soit son format (`06…`, `+33 6…`, `0033…`, `+33 (0)6…`), avec ou sans espaces, points ou tirets. De même pour les autres pays.
- **WhatsApp** : par le nom affiché, sans tenir compte des accents ni de la casse, dès le premier message. Si le numéro de la personne est dans l'accès, le nom que le répertoire donne à ce numéro convient aussi, de même que le numéro lui-même quand WhatsApp l'affiche.
- Une personne non autorisée qui porte exactement le même nom affiché alerte aussi. À l'inverse, sans numéro, un nom différent de celui de WhatsApp n'alerte pas.
- **Appels WhatsApp** : par le numéro si WhatsApp l'affiche ou si le nom affiché est dans le répertoire ; sinon par le nom affiché. Pour le compte inactif, le numéro ou le nom est lu dans la phrase de la notification, « Appel vocal de … ».
- Groupes de discussion : § 3.11.
- **Appel WhatsApp sans appelant connu**, quand les notifications de WhatsApp sont bloquées ou l'accès aux notifications retiré. Après 2 s d'attente :
  - il alerte comme le dernier laisser-passer activé, d'une durée d'un jour au plus, qui autorise les appels, quelle que soit la personne. Sans un tel laisser-passer, rien ;
  - il ne compte pas pour les VIP et ne les fait pas sonner. S'il existe un VIP, une notification et l'accueil avertissent que ses appels WhatsApp ne seront pas reconnus ; « Corriger » ouvre les réglages de notification de WhatsApp. L'avertissement disparaît au premier appel WhatsApp reconnu.

### 3.4 Plusieurs accès pour la même personne

- « Sam vibre jusqu'à dimanche » et « Sam sonne pendant 30 min » coexistent. **Le dernier activé s'applique**, puis l'autre reprend, même si le dernier est plus discret.
- Un accès ne compte que pour ce qu'il laisse passer à cet instant. S'il exclut les appels ou les messages, ou s'il n'a pas commencé, le suivant s'applique.
- Un accès prévu pour plus tard compte comme activé à son début.
- La règle vaut aussi pour deux personnes différentes de même nom sur WhatsApp, que l'application ne peut pas distinguer.
- Une relance se tait tant qu'un accès plus récent s'applique à la même personne, puis reprend si elle n'est pas finie.

### 3.5 Les alertes

- **Message** : son de notification une fois, à 40 % du volume d'alarme, vibration brève, ou les deux. Une fois par nouveau message.
- **Un message déjà reçu avant l'activation** de l'accès n'alerte pas, même si la messagerie republie sa notification. Envoyé avant mais arrivé après, il alerte.
- **Appel** : sonnerie à 50 %, vibration normale, ou les deux. N'avance jamais le compteur des VIP.
- Un VIP garde son alerte d'urgence, que l'accès temporaire ne peut ni affaiblir ni remplacer.
- Aucune alerte de message pendant un appel.

### 3.6 Relance jusqu'à lecture

- Première alerte à 40 %, puis de plus en plus fort jusqu'à 100 %, à la fréquence choisie.
- Les relances sonnent même si le téléphone n'est pas en silencieux. Seul le premier message, que la messagerie fait déjà sonner, n'est pas doublé.
- À 100 % : continuer ou s'arrêter. Par défaut, continuer si le contact est aussi VIP, s'arrêter sinon.
- S'arrête quand le message est lu, quand un appel de la même personne est décroché (appel ordinaire ou WhatsApp), quand l'accès finit ou est arrêté. Un appel décroché vers le compte WhatsApp inactif ne se voit pas et ne l'arrête donc pas. Balayer la notification compte comme une lecture si le texte était visible.
- Une seule relance à la fois : un nouveau message autorisé avec relance remplace la précédente.

### 3.7 Photos

- Une petite photo ronde précède le nom sur les raccourcis, les accès « En cours » et les VIP. Celle de la **fiche contact** d'abord ; à défaut, celle de **WhatsApp**, prise dans la notification d'un de ses messages ou de ses appels : elle n'apparaît donc qu'après son prochain message ou appel WhatsApp. La silhouette que WhatsApp montre quand la photo n'est pas visible est ignorée.
- **Deux à quatre personnes** partagent le rond : moitiés, tiers ou quarts. La part de qui n'a pas de photo reste vide.
- **Plus de quatre**, ou plusieurs sans aucune photo : une icône de groupe. **Tout le monde** : une petite terre.
- **Une personne sans photo** : rien. Dans une liste, sa place reste vide pour que les noms soient alignés ; si personne n'a de photo, la place disparaît.

### 3.8 Raccourcis

- Une seule liste, commune à l'accueil et au **widget** de l'écran d'accueil d'Android.
- **Une touche** démarre l'accès, qui devient prioritaire ; **la suivante l'arrête**, même si un autre accès passait devant. De même sur le widget, qui affiche brièvement le résultat. Deux touches en moins d'une seconde comptent pour une. Prolonger se fait depuis « En cours » ou la notification.
- **En cours**, un raccourci change de couleur et montre sa fin (« 1 h » devient « jusqu'à 15:30 »). « Jusqu'à ce soir » reste écrit ainsi : l'heure est dans « En cours ». Prolongé, il montre la nouvelle heure.
- **Fin en jours**, au choix dans le panneau d'un raccourci, à la place de « Jusqu'à… » :
  - « Plusieurs jours » : un nombre de jours et une heure de fin. Zéro jour : « jusqu'à 22:00 », le jour même, ou le lendemain si l'heure est passée.
  - « Jusqu'au prochain… » : un jour de la semaine et une heure. Touché ce jour-là, il finit le jour même si l'heure n'est pas passée, sinon la semaine suivante.
- « Garder en raccourci » un « jusqu'à dimanche » donne un raccourci « jusqu'à dim. 23:00 ». Si la fin est à une semaine ou plus, le jour serait trompeur : le raccourci prend alors le nombre de jours.
- « Ajouter » sous « Raccourcis » crée sans activer, sauf si « Activer aussi maintenant » est coché. Appui long : modifier ou supprimer. Modifier ou supprimer un raccourci ne touche pas l'accès qu'il a lancé.
- Widget : autant de raccourcis que sa hauteur le permet, sur deux colonnes, avec la fin de ceux qui sont en cours. Il indique la pause. Toucher le fond ouvre l'application.

### 3.9 Notification permanente

- **Une seule notification**, sans son : « 3 VIP · 2 laisser-passer » (laisser-passer : accès temporaire en cours). Pendant une pause : « 3 VIP · laisser-passer en pause jusqu'à 15:00 ». La toucher ouvre l'application.
- **Dépliée**, elle liste les accès en cours dans l'ordre de l'accueil, chacun avec un bouton « ⋯ ». Le toucher montre à sa place « +30 min » (ou « +1 jour ») et « Arrêter », pour une seule ligne à la fois ; ils se cachent après usage ou au bout de 10 secondes. Un double toucher sur « ⋯ » n'arrête rien. Toucher un nom ouvre l'accueil et fait clignoter l'accès ; si le panneau ouvert contient des modifications non enregistrées, l'application demande d'abord s'il faut les abandonner. Pas de liste pendant une pause.
- **Nom trop long pour la ligne**, dans cet ordre : tous les noms, « Camille DURAND, +2 », « C. DURAND, +2 », « Plusieurs contacts ». Pour une seule personne : « C. DURAND », coupé au besoin. Une date trop longue s'écrit « vibre · jeu. 14 janv. 23:00 ».
- Quatre lignes au plus ; au-delà, trois puis « et 2 autres ». Moins de lignes avec un grand texte.
- **Balayée**, elle revient au bout de 5 minutes s'il y a un accès en cours, et tout de suite si un accès démarre. Avec des VIP seulement, elle reste absente jusqu'au prochain accès ou redémarrage de la surveillance. La surveillance continue dans tous les cas.
- Si le téléphone masque le contenu sur l'écran verrouillé, seuls les nombres sont visibles, pas les noms.

### 3.10 Groupes

Un groupe est **un nom et des membres** : des personnes, des discussions WhatsApp ou Telegram (§ 3.11), ou les deux. « Famille » peut réunir Sam, Camille et la discussion « Famille ». Le choisir et le modifier directement dans « Groupe… » : à faire, [roadmap](ROADMAP.md), R52.

- **Ce qui passe** : une personne du groupe, pour ses appels et messages directs ; une discussion, pour ce qui y est écrit, avec son rythme.
- **Les laisser-passer et raccourcis qui l'utilisent suivent aussitôt ses changements**, même déjà lancés : une personne ajoutée passe, une personne retirée ne passe plus, et la relance de son message s'arrête.
- Un laisser-passer peut réunir des groupes et des personnes choisies à part. Quelqu'un choisi à part et déjà dans le groupe n'est compté qu'une fois, avec le groupe.
- **Supprimer un groupe** n'arrête rien : ses laisser-passer et raccourcis gardent ses membres, un par un.
- **Le nom remplace ceux des membres** partout : accueil, accès finis, notification, widget.
- **Créer un groupe de personnes** : à partir de **deux personnes**, le panneau propose un « Nom du groupe », facultatif. Les autres laisser-passer et raccourcis pour exactement les mêmes personnes y sont rattachés. Changer le nom renomme le groupe ; l'effacer le supprime ; ajouter ou retirer quelqu'un sans toucher au nom modifie le groupe ; donner un autre nom en même temps en crée un nouveau.
- **Un groupe n'est jamais VIP** : les VIP restent des personnes, une par une.
- **Journal** : le nom du groupe pour l'accès, toujours celui de la personne pour un appel ou un message. Un évènement déjà noté garde le nom du moment. Un groupe modifié note ses laisser-passer en cours comme modifiés.

### 3.11 Groupes de discussion

Groupes WhatsApp et Telegram. Reste à faire : [roadmap](ROADMAP.md), R19.

- **Choisir** : dans le panneau, « Groupe… » liste ceux vus dans une notification, le dernier d'abord ; « Saisir le nom » pour un autre. Un groupe choisi est une puce avec une icône. Ceux des autres accès et raccourcis sont proposés d'avance ; un nom saisi à la main, seulement une fois reconnu dans une notification. Le vrai nom remplace alors le nom saisi dans le panneau.
- **Sourdine** : dès qu'un groupe est concerné, le panneau rappelle qu'il ne doit pas être en sourdine dans sa messagerie ; l'application ne peut pas le savoir. Un nom saisi jamais vu est signalé aussi.
- **« Plus de réglages »** : « Tous les groupes de discussion », qui remplace les groupes choisis un par un ; « Aussi dans les groupes », s'il y a des personnes ; le rythme, dès qu'un groupe est concerné. Un champ vide retire sa limite ; les deux vides, chaque message alerte.

- Un accès peut contenir des **groupes choisis**, mêlés ou non à des personnes, ou **tous les groupes**. « Tout le monde » ne les inclut pas.
- **Rythme** : après une alerte, la suivante vient au premier message reçu après 5 minutes, ou au 10ᵉ message s'il arrive avant. Chaque limite se règle ou se retire. Lire le groupe ne remet pas le compte à zéro. Un message resté muet à cause d'une pause ou d'un appel ne compte pas comme une alerte.
- **Une personne de l'accès qui écrit dans un groupe** n'alerte pas, sauf option. Le rythme est alors compté sur ses messages à elle. L'option ne vaut pas pour les appels de groupe.
- **Appels de groupe WhatsApp** : comme un appel ordinaire, pour un accès qui contient ce groupe et autorise les appels. Ils ne concernent jamais les VIP.
- **Relance jusqu'à lecture** : comme pour une personne.
- **Nom saisi à la main** : la casse, les accents, les symboles et les émojis ne comptent pas, et une faute de frappe est admise dans un mot d'au moins cinq lettres. Jamais sur un chiffre ni un mot court : « Classe 6A » n'est pas « Classe 6B ». Si deux groupes connus sont aussi proches, aucun n'est retenu ; un nom exact l'emporte toujours.
- Les groupes vus dans une notification sont retenus un an, nom seul, sur le téléphone.
- **Journal** : seuls les messages de groupe couverts par un accès sont notés ; ceux que le rythme fait taire ne sont que dans « Tout ».

## 4. Pause et nuit

### 4.1 Pause

Elle ne concerne que les **accès temporaires : les VIP passent toujours**. La ligne d'état, en haut de l'accueil, dit « Actif » ou « En pause jusqu'à 15:00 » ; la toucher propose 1 h, 4 h, jusqu'à demain (fin de la nuit), jusqu'à ce que je la lève, ou reprendre. Une alerte d'accès temporaire en cours s'arrête. Les accès continuent de s'écouler pendant la pause.

Il n'y a pas d'interrupteur général : la surveillance démarre dès que les autorisations sont données.

### 4.2 Nuit

Réglable dans les préférences, 23 h à 7 h par défaut. Elle sert à « sauf la nuit », à « jusqu'à ce soir » et à la pause « jusqu'à demain ». Quand elle change, les accès « jusqu'à ce soir » en cours suivent, le même soir ; si la nouvelle heure est déjà passée, l'accès finit aussitôt. Ceux qui ont été prolongés à la main ne bougent pas.

## 5. Vie de l'application

- Redémarre seule après un redémarrage du téléphone, une mise à jour ou un arrêt par le système. Une notification permanente indique qu'elle surveille. Si Android refuse de la relancer, une notification « Surveillance arrêtée » le dit ; la toucher ouvre l'application, ce qui relance la surveillance.
- L'accueil signale une autorisation manquante, l'économie de batterie et le retrait automatique des autorisations, avec un bouton pour corriger.
- Sauvegarde et restauration chiffrées des réglages et des VIP. Les accès temporaires, les raccourcis, les noms de groupes, la nuit et le journal (§ 5.1) n'en font pas partie.
- S'installe à côté du SOS Ring officiel.
- Un seul écran d'accueil ; les préférences sont derrière la roue dentée. Français et anglais, selon la langue du téléphone. Thèmes clair et sombre, quatre palettes.
- Confidentialité : ni compte, ni publicité, ni suivi, **ni accès à Internet, à la position ou à l'appareil photo**. Le texte des messages n'est pas enregistré. La photo WhatsApp d'une personne présente dans un accès, un raccourci ou les VIP est gardée sur le téléphone, puis effacée quand la personne n'y est plus.

### 5.1 Journal des évènements

Dans les préférences, « Journal ». Du plus récent au plus ancien, jour par jour, **60 jours** gardés.

- **Une ligne** : l'heure, l'évènement et la personne, puis ce que l'application a fait et pourquoi. « Appel de Camille · a vibré · laisser-passer · non décroché », « Appel d'Alice (VIP) · sans alerte · 1ᵉʳ appel ». « Sans alerte » veut dire que l'application n'a rien ajouté : le téléphone a pu sonner normalement.
- **Ce qui est noté** : tous les appels entrants, même masqués, inconnus ou reçus avant le premier déverrouillage ; tous les messages WhatsApp, SMS/RCS et Telegram, avec la raison du silence ; les relances ; les laisser-passer créés, modifiés, prolongés, arrêtés ou expirés ; les VIP ajoutés ou retirés ; la pause ; la surveillance démarrée, arrêtée ou refusée ; l'accès aux notifications perdu ou revenu ; une autorisation manquante, au moment d'un appel. Pas les changements de préférences, ni les groupes, sauf § 3.11.
- **« Essentiel »**, affiché d'abord, laisse de côté les messages sans effet de personnes qui ne sont ni VIP ni en laisser-passer. **« Tout »** les ajoute.
- **Exporter** partage un fichier texte, toujours avec tout le journal. **Effacer** demande confirmation.
- **Un seul nom par personne**, quelle que soit l'application : celui donné dans Appels urgents (VIP d'abord, puis laisser-passer et raccourcis), sinon celui des contacts du téléphone, sinon celui que montre la messagerie.
- **L'origine est toujours écrite** : « Appel WhatsApp de Sam », « Appel de Sam » pour un appel ordinaire, « WhatsApp de Sam », « SMS / RCS de Sam », et de même pour une relance : « Relance à 70 %, message WhatsApp de Sam ».
- Les lignes écrites avant cette règle gardent leur ancien nom.
- Les noms sont gardés, **jamais les numéros ni le texte des messages** : une personne absente du répertoire est « un numéro inconnu », et un numéro contenu dans un nom est masqué. Le journal ne fait pas partie de la sauvegarde.

## 6. Hérité de SOS Ring, encore présent

- Les réglages d'alerte des messages de VIP restent dans la sauvegarde, sans écran et **sans effet** (§ 2.3).

## 7. Règles d'interface

- **Concision** : avant chaque libellé, vérifier si le contexte immédiat le dit déjà, et ne pas le répéter. Sous « jusqu'à 17:54 », écrire « Appels », pas « Appels pendant ce temps ». Un libellé long n'a sa place que pour expliquer un réglage.

## 8. Téléphone de référence

Galaxy S25 (SM-S931B), Android 17, One UI 9.0, deux SIM. Android 10 au minimum.
