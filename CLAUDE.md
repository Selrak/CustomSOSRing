# Appels urgents (fork de SOS Ring)

Répondre en français. Dépôt public : ni secret, ni numéro réel, ni donnée personnelle, tests et docs compris.

## Quatre documents, à tenir à jour à chaque changement ou demande

| Document | Contenu | Quand le modifier |
|---|---|---|
| `docs/SPECIFICATION.md` | Ce que fait l'application aujourd'hui, vu par l'utilisateur | Tout changement de comportement |
| `docs/ARCHITECTURE.md` | Pourquoi le code est fait ainsi | Tout choix technique nouveau ou abandonné |
| `docs/ROADMAP.md` | Idées et défauts à traiter, priorité élevée, moyenne ou basse | Toute idée de l'utilisateur, tout défaut trouvé |
| `docs/JOURNAL_ESSAIS.md` | Essais, trouvailles, conclusions, essais à faire | Tout essai, réussi ou non |

- Une entrée de roadmap réalisée en **disparaît** et passe dans la spec et l'architecture, dans le même commit que le code.
- Une idée de l'utilisateur entre dans la roadmap même s'il n'en demande pas la réalisation. Priorité proposée si elle n'est pas donnée.
- Ne pas répéter une information dans deux documents : mettre un lien. Ne pas créer d'autre document de suivi.
- **La roadmap n'est pas une spécification** : ses entrées sont volontairement incomplètes. Avant d'écrire dans la spec ou de coder, poser à l'utilisateur toutes les questions nécessaires (conflits, cas particuliers qui se produisent vraiment), avec une réponse proposée pour chacune. Ne pas trancher seul, ne pas inventer de cas théoriques.
- Séparer le moteur (règles, sans écran) et l'interface : une passe de questions, de spec et de code pour chacun.
- Les numéros (R… pour la roadmap, T… pour les essais) ne sont jamais réutilisés.

## Vocabulaire

Dans les messages de l'utilisateur, LP, PD et AT désignent un laisser-passer (accès temporaire), et VOS « vibre ou sonne ». Toujours écrire ces termes en toutes lettres. Définitions : `docs/SPECIFICATION.md` § 1.

## Travail

- Partir de `development`, une branche et une PR par sujet, toujours vers `Selrak/CustomSOSRing`, jamais vers l'amont.
- Décisions en fonctions pures (`*Policy`), avec tests unitaires.
- Vérifier sur le Mac : `sh ./gradlew testFdroidDebugUnitTest assembleCustomDebug`. Ne compiler sur GitHub (branche `build-apk`) que si l'utilisateur travaille depuis son téléphone, sans le Mac.
- Avant une PR qui touche les appels, les messages ou l'alerte : `python3 -I scripts/device-test/emulator.py` (émulateur à part, rien ne sonne). Mac écran ouvert.
- Avant un essai qui fait sonner le téléphone, annoncer en gras la ligne, le nombre d'appels et le niveau sonore.
