# Spécification fonctionnelle

Ce que fait l'application **aujourd'hui**, vu par l'utilisateur. Rien de prévu ici : les idées et les écarts à corriger sont dans la [roadmap](ROADMAP.md), le pourquoi technique dans [l'architecture](ARCHITECTURE.md), les preuves dans le [journal des essais](JOURNAL_ESSAIS.md).

## 1. But

« Appels urgents » laisse passer certaines personnes quand le téléphone est en silencieux, en vibreur ou en Ne pas déranger. Le reste du temps, elle ne change rien aux réglages du téléphone.

Deux mécanismes distincts :

| | VIP | Accès temporaire |
|---|---|---|
| Pour qui | Quelques proches, en permanence | N'importe quel contact, pour un temps |
| Ce qui passe | Appels cellulaires seulement | Messages, et appels en option |
| Force de l'alerte | Alerte d'urgence | Alerte modérée, avec relance croissante en option |

## 2. VIP

### 2.1 Quand un appel alerte

- **Dès le 1ᵉʳ appel**, ou **au 2ᵉ appel** du même numéro dans une fenêtre de 3, 5 ou 10 min (5 par défaut). Réglage général, modifiable VIP par VIP. À l'installation : dès le 1ᵉʳ appel.
- La fenêtre part du premier appel et ne glisse pas. Un 2ᵉ appel à exactement 5 min compte encore.
- Un appel refusé ou sans réponse compte. Un appel décroché remet ce numéro à zéro.
- Seuls comptent les appels du même numéro : A puis B ne déclenche rien. Un double appel pendant une communication ne compte pas en plus.
- Un appel que le réseau renvoie dans les 2 s suivant la fin du précédent est le même appel, pas un 2ᵉ.
- Changer un réglage d'appel, mettre en pause ou entrer en heures calmes remet les compteurs à zéro. Un redémarrage aussi.
- Les appels WhatsApp ou Telegram ne comptent pas.

### 2.2 L'alerte

- **Son** : sonnerie propre au contact, sinon sonnerie du téléphone (ou son de notification, au choix), jouée comme une alarme. Volume réglable de 25 à 100 %.
- **Montée progressive** (active à l'installation) : de 10 à 80 % en 10 s, bornes réglables. Quand elle est active, elle remplace le volume ci-dessus.
- **Doublement du volume** à chaque appel suivant (option, désactivée par défaut, volume de base inférieur à 50 %).
- **Vibration** : amplitude maximale, en boucle, dès le début.
- **Couper / Reprendre** depuis la notification ou avec les touches de volume.
- Fin de l'alerte au décroché ou à la fin de la sonnerie. Volume d'alarme et Ne pas déranger sont alors remis comme avant. Si l'utilisateur a changé Ne pas déranger pendant l'alerte, son choix est gardé et une notification le dit.
- Si le téléphone sonne déjà normalement, l'application n'ajoute rien.

### 2.3 Messages d'un VIP

Ils n'alertent **jamais**. Pour laisser passer les messages d'un VIP, lui créer un accès temporaire, éventuellement sans fin.

### 2.4 Ajouter un VIP

« Ajouter » → depuis les contacts, ou saisie manuelle. Un seul numéro : il est pris. Plusieurs : on coche ceux à inclure.

### 2.5 Après un redémarrage, avant le premier déverrouillage

Les appels des VIP alertent, avec la sonnerie habituelle (carillon intégré si elle n'a pas pu être copiée), le volume réglé et sans montée progressive. La pause et les heures calmes sont respectées. Les accès temporaires ne fonctionnent qu'après le déverrouillage.

## 3. Accès temporaires

### 3.1 Contenu d'un accès

| Réglage | Valeurs |
|---|---|
| Contact | Un nom, un ou plusieurs numéros |
| Durée | 30 min, 1 h, 2 h, 4 h, sans fin, ou dates et heures choisies (début possible dans le futur) |
| Messages | WhatsApp, SMS/RCS, ou aucun ; son et vibration, ou vibration seule |
| Appels | Inchangés (défaut), sonnerie et vibration, ou vibration seule |
| Relance jusqu'à lecture | Désactivée, ou durée jusqu'à 100 % + fréquence ; le nombre d'alertes s'affiche |

Réglages proposés à l'ouverture du formulaire : 30 min, WhatsApp, son et vibration, appels inchangés, pas de relance.

Un numéro est nécessaire pour les SMS et les appels, facultatif pour WhatsApp.

### 3.2 Créer, révoquer, supprimer

- **Depuis l'application** : menu → « Temporary access » → « Add », puis le même parcours que pour un VIP, puis le formulaire.
- **Par partage** : une fiche de l'application Contacts donne nom et numéro. Dans WhatsApp, « Exporter la discussion » donne le nom exact ; le numéro est cherché dans le répertoire. La discussion n'est jamais lue.
- Un accès en cours ou à venir peut être révoqué. Il ne peut **pas** être modifié ni prolongé.
- Un accès terminé ou révoqué se supprime avec la poubelle ; sinon il disparaît de lui-même : 24 h après sa fin s'il est terminé, 24 h après son début s'il est révoqué.

### 3.3 Reconnaître l'expéditeur

- **SMS et appels** : par le numéro, quel que soit son format (`06…`, `+33 6…`, `0033…`, `+33 (0)6…`).
- **WhatsApp** : par le nom affiché, sans tenir compte des accents ni de la casse, dès le premier message.
- Une personne non autorisée qui porte exactement le même nom affiché alerte aussi. À l'inverse, un nom différent de celui de WhatsApp n'alerte pas.
- Les groupes sont ignorés.

### 3.4 Plusieurs accès pour la même personne

- « Sam vibre jusqu'à dimanche » et « Sam sonne pendant 30 min » coexistent. **Le dernier activé s'applique**, puis l'autre reprend, même si le dernier est plus discret.
- Un accès ne compte que pour ce qu'il laisse passer à cet instant. S'il exclut les appels ou les messages, ou s'il n'a pas commencé, le suivant s'applique.
- Un accès prévu pour plus tard compte comme activé à son début.
- La règle vaut aussi pour deux personnes différentes de même nom sur WhatsApp, que l'application ne peut pas distinguer.
- Une relance se tait tant qu'un accès plus récent s'applique à la même personne, puis reprend si elle n'est pas finie.

### 3.5 Les alertes

- **Message** : son de notification une fois, à 40 % du volume d'alarme, et vibration brève. Une fois par nouveau message.
- **Appel** : sonnerie à 50 % et vibration normale, ou vibration seule. N'avance jamais le compteur des VIP.
- Un VIP garde son alerte d'urgence, que l'accès temporaire ne peut ni affaiblir ni remplacer.
- Aucune alerte de message pendant un appel.

### 3.6 Relance jusqu'à lecture

- Première alerte à 40 %, puis de plus en plus fort jusqu'à 100 %, à la fréquence choisie.
- À 100 % : continuer ou s'arrêter. Par défaut, continuer si le contact est aussi VIP, s'arrêter sinon.
- S'arrête quand le message est lu, quand l'accès finit ou est révoqué. Balayer la notification compte comme une lecture si le texte était visible.
- Une seule relance à la fois : un nouveau message autorisé avec relance remplace la précédente.

### 3.7 Règles prêtes, sans écran pour l'instant

Le moteur les applique déjà ; les commandes arrivent avec la refonte de l'interface (R1 de la [roadmap](ROADMAP.md)).

- **Plusieurs personnes** dans un même accès.
- **Tout le monde** : tout numéro, connu ou non, masqué compris, pour les appels téléphoniques et les messages WhatsApp, SMS et Telegram. Même ordre de priorité que les autres accès : si « Tout le monde sonne » est activé après « Sam vibre », Sam sonne.
- **Prolonger** : de quelques minutes, ou d'un ou plusieurs jours en gardant la même heure. Proposé d'abord : +30 min, ou +1 jour pour un accès « jusqu'à tel jour ». L'ordre de priorité ne change pas.
- **Sauf la nuit** : cet accès, et lui seul, se tait pendant la nuit (23 h à 7 h par défaut). Le suivant s'applique alors, s'il y en a un. Un message reçu la nuit n'alerte pas non plus le matin ; une relance s'arrête.
- **Raccourcis** : une touche démarre l'accès. S'il est déjà en cours, il est prolongé de la même durée (ou d'un jour) ; dans les deux cas, il passe en premier. « Jusqu'à dimanche » vise toujours le prochain dimanche.

## 4. Suspendre l'application

S'applique aux VIP comme aux accès temporaires.

- **Interrupteur** de surveillance sur l'accueil.
- **Pause** de 1 à 12 h.
- **Heures calmes** : jours et plages horaires, y compris à cheval sur minuit.

## 5. Vie de l'application

- Redémarre seule après un redémarrage du téléphone, une mise à jour ou un arrêt par le système. Une notification permanente indique qu'elle surveille.
- Avertit si une autorisation manque ou si l'optimisation de batterie peut l'arrêter.
- Sauvegarde et restauration chiffrées des réglages et des VIP. Les accès temporaires n'en font pas partie.
- S'installe à côté du SOS Ring officiel.
- Interface en anglais et en italien ; les écrans des accès temporaires n'existent qu'en anglais. Thèmes clair et sombre, quatre palettes.
- Confidentialité : ni compte, ni publicité, ni suivi. Le texte des messages n'est pas enregistré.

## 6. Hérité de SOS Ring, encore présent

- Partage de position entre proches, chiffré, et suivi en direct sur une carte. Facultatif et désactivé par défaut.
- Association d'une conversation WhatsApp, SMS ou Telegram à un VIP, et réglages de son des messages : **sans effet** depuis que les messages des VIP n'alertent plus (§ 2.3).

## 7. Règles d'interface

- **Concision** : avant chaque libellé, vérifier si le contexte immédiat le dit déjà, et ne pas le répéter. Sous « Until 17:54 », écrire « Calls : … », pas « Calls during this time : … ». Un libellé long n'a sa place que pour expliquer un réglage.

## 8. Téléphone de référence

Galaxy S25 (SM-S931B), Android 17, One UI 9.0, deux SIM. Android 10 au minimum.
