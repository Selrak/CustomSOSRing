# Matrice de tests sur appareil

Appareil : Galaxy S25 SM-S931B, Android 17, One UI 9.0, deux SIM. APK : variante `customDebug`
(`fr.selrak.appelsurgents` 2.25.1-custom). Appelant : numéro d'essai Twilio +49 1588 8620 339,
déclaré VIP. État de départ de tous les tests : sonnerie en silencieux, Ne pas déranger en mode
prioritaire (`zen_mode=1`, filtre 2), volume d'alarme 11/15, écouteurs Bluetooth connectés.

Outil : `scripts/device-test/devtest.py` (voir son en-tête). « État restauré » signifie que
`zen_mode`, le filtre Ne pas déranger, le mode de sonnerie et le volume d'alarme sont identiques
avant et après l'appel.

| ID | Scénario (spec d'origine) | Commande | Attendu | Observé | Date | Statut |
|----|---------------------------|----------|---------|---------|------|--------|
| T1 | Mode 1ᵉʳ appel, silencieux + Ne pas déranger | `scenario first-call` (manuel le 18/12) | Sonnerie et vibration, puis état restauré | Alerte 0,2 s après la sonnerie, alarme 12/15, vibration, restauration à l'identique | 18/12/2026 | OK |
| T2 | A — 2ᵉ appel dans les 5 min | `scenario second-call` | 1ᵉʳ appel silencieux, 2ᵉ alerte, état restauré | Conforme | 18/12/2026 | OK |
| T3 | Appel décroché remet à zéro | `scenario answered-resets` | 2ᵉ appel silencieux | Conforme (1ᵉʳ décroché 4 s) | 18/12/2026 | OK |
| T4 | E — 2ᵉ appel après la fenêtre | `scenario window-expired` (fenêtre 3 min, écart 3 min 10) | 2ᵉ appel silencieux | Conforme | 18/12/2026 | OK |
| T5 | C — numéro non autorisé | `scenario non-vip` | Aucun changement | Conforme, VIP rétabli ensuite | 18/12/2026 | OK |
| T6 | F — écran éteint et verrouillé | `scenario second-call --lock` | Comme T2 | Conforme | 18/12/2026 | OK |
| T7 | G — processus tué par le système | `scenario second-call --kill --lock` | Service relancé, comme T2 | Service revenu en 1 s, conforme | 18/12/2026 | OK |
| T8 | Sortie audio avec écouteurs Bluetooth | relevé ADB pendant T1, puis usage réel | Alerte audible | Haut-parleur + écouteurs (SCO) simultanément ; l'utilisateur a bien entendu une alerte dans ses écouteurs (constat du 20/12) | 20/12/2026 | OK |
| T18 | Repos prolongé simulé (lot 3) | écran éteint, `dumpsys battery unplug`, `am set-standby-bucket … restricted`, `dumpsys deviceidle force-idle`, puis `call` ; état normal rétabli ensuite | Alerte malgré Doze profond et application bridée | Doze profond IDLE, catégorie 45 (restricted), application non exemptée d'optimisation de batterie : alerte, vibration, état restauré | 20/12/2026 | OK |
| T19 | Repos réel de nuit (lot 3) | `ring-only` à 04:00 lancé par le Mac (sans ADB), mode 2ᵉ appel donc silencieux ; le matin, `attempts` | L'application a vu l'appel après des heures de repos | — | 21/12/2026 | Programmé (journal : ~/.config/appelsurgents/night-check.log) |
| T9a | Redémarrage puis déverrouillage | `adb reboot`, puis `call` | Service relancé seul, alerte | Service relancé, alerte, état restauré | 18/12/2026 | OK |
| T9b | Redémarrage, avant le premier déverrouillage | `adb reboot`, puis `call` (ADB Wi-Fi) | Alerte souhaitée | 18/12 : application non démarrée, aucune alerte. 20/12 (lot 3) : service « téléphone verrouillé » démarré (2 VIP), alerte 0,03 s après la sonnerie avec le son intégré et la vibration, état restauré ; au déverrouillage, passation au service normal | 20/12/2026 | OK (son intégré remplacé, voir T9c) |
| T10 | H — deux SIM : 2ᵉ appel sur la ligne DE | `--account de scenario second-call` (appelant « Twilio B » …3971, 2ᵉ VIP) | 1ᵉʳ silencieux, 2ᵉ alerte | L'appel DE est bien vu et déclenche l'alerte ; mais le réseau DE re-présente un appel rejeté 1 s après : le 1ᵉʳ appel compte double et alerte tout de suite. Outil corrigé (rejet des re-présentations) | 20/12/2026 | Partiel, à refaire |
| T11 | D — A puis B, deux VIP sur deux lignes | `scenario a-then-b` (A : compte FR → ligne FR, refusé ; B : compte DE → ligne DE, non refusé) | Pas de déclenchement | A et la 1ʳᵉ présentation de B silencieux (logique OK) ; puis le réseau DE re-présente l'appel de B après 46 s sans réponse : compté comme 2ᵉ appel de B, alerte | 20/12/2026 | Logique OK, alerte parasite (re-présentation) |
| T11b | D — A puis B, deux VIP sur la même ligne | — | Pas de déclenchement | — | — | À faire (2ᵉ téléphone : les comptes d'essai Twilio n'appellent chacun qu'une ligne) |
| T12 | J — changement manuel pendant l'alerte | lot 2 : `config --mode FIRST`, `call`, et `cmd notification set_dnd priority` pendant l'alerte | Choix de l'utilisateur conservé, signalé | Ne pas déranger laissé en prioritaire, notification « your new setting was kept », volume d'alarme restauré à 11 | 20/12/2026 | OK |
| T10b | H — 2ᵉ appel sur la ligne DE, build du lot 2 | `--account de scenario second-call` | 1ᵉʳ silencieux, 2ᵉ alerte | Conforme ; aucune re-présentation par le réseau ce jour-là (parade couverte par les tests unitaires seulement) | 20/12/2026 | OK |
| T13b | WhatsApp d'un VIP, build du lot 2 (messages de VIP sans alerte) | `whatsapp` depuis le compte WhatsApp FR | Pas d'alerte | Réponse Twilio reçue, « Message from paired VIP: no alert », état inchangé | 20/12/2026 | OK |
| T16 | Contrôle récurrent, en début de chaque séance de test : appel sans réponse sur la ligne DE | `scenario de-redelivery` | Si le réseau renvoie l'appel : aucune alerte (parade du lot 2) | Appel renvoyé par le réseau ; aucune alerte, ni pour l'appel ni pour son retour | 20/12/2026 | OK (parade vérifiée en réel) |
| T9c | Avant le premier déverrouillage, avec la copie de la sonnerie (lot 3) | copie vérifiée (`files/ringtones/default`, 214 Ko), `adb reboot`, `call` (ADB Wi-Fi) | Sonnerie habituelle au lieu du son intégré | « alert started (default, alarm stream) », état restauré | 20/12/2026 | OK |
| T17 | Vibration de l'alerte (lot 3) | `config --mode FIRST`, `call`, `dumpsys vibrator_manager` pendant l'alerte | Amplitude maximale, usage alarme | Amplitude 1.0, motif 500/400/900/400 ms, usage ALARM | 20/12/2026 | OK |
| T15 | Limite de fenêtre : 2ᵉ appel à ~4 min 50 | `scenario window-edge` (fenêtre 5 min) | 2ᵉ appel alerte | 2ᵉ appel 293,7 s après le 1ᵉʳ : alerte, état restauré | 20/12/2026 | OK |
| T13 | WhatsApp d'un VIP (conversation appairée), téléphone verrouillé | `whatsapp` (envoi depuis le S25, réponse automatique Twilio) | Alerte de message, état restauré | Son de notification sur le canal d'alarme à 15/15 pendant 2,4 s, Ne pas déranger levé puis restauré ; pas de vibration | 18/12/2026 | OK |
| T14 | SMS d'un VIP (ligne DE) | fortuit : SMS reçu du numéro « Twilio B » après un appel tombé sur la messagerie | Alerte de message | Conversation SMS appairée automatiquement (numéro de l'expéditeur = VIP), son de notification sur le canal d'alarme à 15/15 pendant 2,4 s, état restauré | 20/12/2026 | OK |

## Constats

- L'appel Twilio arrive sur la 2ᵉ SIM (« Phone Id 1 ») : l'état d'appel doit être lu sur tous les emplacements.
- Les appels de test en mode 1ᵉʳ appel comptent dans l'historique : un changement de réglage remet les séquences à zéro (l'outil le fait à chaque `config`).
- Après un arrêt forcé, Android relance aussitôt le service d'écoute des notifications ; une écriture de réglages concurrente a effacé une fois la liste des VIP. L'outil écrit désormais deux fois, vérifie après relance et garde une sauvegarde (`~/.config/appelsurgents/prefs-backup.xml`).
- Compte d'essai Twilio : `Timeout` et `Twiml` refusés ; on rejette ou décroche par ADB.
- WhatsApp : envoyer depuis WhatsApp sur le Mac, conversation ouverte, fait lire la réponse sur le Mac et WhatsApp retire aussitôt la notification du téléphone : rien n'arrive à l'application. Envoyer depuis le S25 (commande `whatsapp`), puis quitter la conversation.
- Appairage WhatsApp existant : la première réponse sert d'appairage, sans alerte (comportement d'origine, à remplacer pour les contacts temporaires, lot 4).
- Identifiant WhatsApp observé en clair dans le journal Android : `…@lid`, différent du numéro de l'expéditeur.
- Les alertes de message VIP ne vibrent pas (sans objet depuis le lot 2 : les messages de VIP n'alertent plus).
- WhatsApp peut contenir plusieurs comptes : seul le compte FR est relié au bac à sable Twilio. La commande `whatsapp` refuse d'envoyer si la conversation ne contient pas la réponse automatique de Twilio (le 20/12, un message est parti par erreur du compte DE, sans effet).
- Ligne DE (2ᵉ SIM) : un appel rejeté est re-présenté par le réseau environ 1 s plus tard, comme un nouvel appel (2 entrées « rejeté » au journal, un seul appel côté Twilio). En mode 2ᵉ appel, rejeter une fois un VIP sur cette ligne suffit donc à déclencher l'alerte. Non observé sur la ligne FR. Reproduit à chaque refus le 20/12 (S25 en itinérance en France). Aucun renvoi d'appel configuré sur la SIM DE (`*#67#` et menu Transfert d'appel : aucun). Trace Android : le réseau clôt lui-même l'appel (SIP 408 « CC_TERM_NOREPLY_TMR_EXPIRED ») puis envoie une nouvelle invitation 1 s après. Écartés : SOS Ring officiel (aucun rôle sur les appels), Multicard (une seule SIM), renvois d'appel (aucun), appels Wi-Fi (le retour persiste avec les appels Wi-Fi d'O2 coupés, réglage rétabli ensuite). Hypothèse restante : comportement du réseau O2 en itinérance VoLTE ; VoLTE coupée sur la SIM DE (20/12) : en itinérance sur Free (208-15, 4G seule), la ligne DE devient injoignable, l'appel part sur la messagerie O2 : test non concluant, réglage rétabli. Reste : ligne DE en Allemagne. Le 20/12, T11 montre aussi une re-présentation après un appel resté 46 s sans réponse (non refusé). Un seul appel d'un VIP sur la ligne DE déclenche donc l'alerte en mode 2ᵉ appel. Parade prévue au lot 2 : ignorer un nouvel appel du même numéro arrivé dans les ~2 s suivant la fin du précédent.
- Twilio en essai attribue un numéro appelant par destinataire vérifié : compte FR → ligne FR depuis …0339 ; compte DE → ligne DE depuis …3971. Un couple numéro d'essai + destinataire semble ne pouvoir exister que dans un seul compte.
- Outil : la remise à zéro de l'historique par `config` n'est pas toujours effective (le processus relancé par Android réécrit son ancien historique). Sans gravité tant que les scénarios espacent les appels de plus d'une fenêtre ; à fiabiliser (attendre l'arrêt effectif du processus, ou une commande de remise à zéro dans la version de test).
- Avant le premier déverrouillage après un redémarrage, l'application ne démarre pas (pas de « direct boot ») : aucune alerte VIP. Cas réel : redémarrage nocturne après mise à jour.
- Avant le premier déverrouillage, Android coupe les données USB : seul ADB en Wi-Fi répond (port annoncé en mDNS, `adb mdns services`, puis `adb connect`). Le débogage sans fil survit au redémarrage, sur un nouveau port.
