# Volumes

**Français** · [English](README.md)

Une application Android qui baisse temporairement le volume
Bluetooth/média à l'arrivée d'un message, pour que la lecture des
messages dans des lunettes connectées reste discrète.

**Version 1.4** : l'écran principal ne garde que les cinq curseurs de
volume, l'interrupteur de baisse automatique et son curseur. Tout le
reste — applications concernées, option Bluetooth, bouton de simulation,
autorisations, journal de diagnostic et conseils — passe derrière la
petite roue crantée en haut à droite. La langue est toujours automatique
(celle du téléphone, sans sélecteur) et l'interface est traduite en
48 langues : anglais, français, espagnol, portugais, allemand, italien, néerlandais, polonais, russe, ukrainien, turc, arabe, persan, hébreu, hindi, bengali, ourdou, tamoul, télougou, chinois simplifié, chinois traditionnel, japonais, coréen, vietnamien, thaï, indonésien, malais, tagalog, swahili, grec, tchèque, slovaque, hongrois, roumain, bulgare, serbe, croate, slovène, danois, suédois, norvégien, finnois, estonien, letton, lituanien, catalan, basque et galicien. Toute autre langue du téléphone retombe sur
l'anglais. Rien d'autre ne change : même détection, même baisse, même
restauration.

## Le problème

Avec des Ray-Ban Meta, écouter de la musique ou YouTube confortablement
demande un volume d'environ 60 %. Mais quand un SMS ou un WhatsApp
arrive, les lunettes le lisent à voix haute au même niveau — assez fort
pour que tout le monde autour entende le message. La voix de lecture est
générée par les lunettes elles-mêmes : le curseur « notifications » du
téléphone ne la contrôle donc pas. Sans cette application, il ne reste
qu'à jouer sans cesse avec les boutons de volume.

## La solution

Volumes fait deux choses :

1. **Des curseurs de volume séparés** pour les notifications, le média
   (musique/YouTube), la sonnerie, l'alarme et les appels, avec
   pourcentage et niveau/maximum. Les curseurs suivent la sortie active
   (haut-parleur ou appareil Bluetooth, dont le nom est affiché) et se
   resynchronisent quand la sortie change.
2. **Une baisse automatique à l'arrivée d'un message** : le volume
   média/Bluetooth descend au niveau choisi (25 % par défaut) pendant la
   lecture, puis revient exactement où il était — sans toucher à rien.
   La musique baisse aussi pendant ces quelques secondes ; c'est le prix
   du levier « volume absolu Bluetooth ».

Détails de la baisse :

- Le niveau d'origine est mémorisé puis restauré ; le volume n'est jamais
  monté pour atteindre la cible (si la musique est déjà plus basse, il ne
  se passe rien).
- La durée est estimée selon la longueur du message (~15 caractères par
  seconde, entre 8 et 37 secondes). Un nouveau message prolonge la baisse
  sans écraser le niveau d'origine.
- Si vous changez le volume à la main pendant la baisse, la restauration
  est abandonnée et votre niveau est gardé.
- La restauration fonctionne écran éteint : un minuteur dans le processus
  d'écoute plus un filet de sécurité `AlarmManager.setAndAllowWhileIdle`,
  état persisté.
- Option : ne baisser que si un appareil Bluetooth (les lunettes) est
  connecté. SMS, WhatsApp et Messenger s'activent individuellement.

## Détection des messages (le timing compte)

L'application du constructeur entend la même notification que nous et
peut commencer à parler avant qu'un écouteur de notifications réagisse.
Dans la première version, la baisse arrivait environ 2 secondes *après*
la fin de la lecture du SMS — inutile.

- **SMS** : Volumes réagit au broadcast `SMS_RECEIVED`, qui arrive *avant*
  que l'application SMS poste sa notification, donc avant que les
  lunettes commencent à lire. Mesuré sur un Redmi 15 5G (HyperOS) :
  baisse appliquée **75 ms** après l'arrivée du SMS, lecture discrète dès
  le premier mot. La notification qui suit prolonge la durée selon la
  longueur du message.
- **WhatsApp / Messenger** : aucun signal plus précoce que la
  notification, donc écouteur de notifications. L'application du
  constructeur part en même temps : la première partie de la lecture peut
  rester forte. C'est une limite connue, pas un bug corrigeable.
- **Messages RCS** (Google Messages entre téléphones Android) : pas de
  broadcast SMS, on retombe sur la notification, même limite que
  WhatsApp.

Un journal de diagnostic horodaté dans les réglages (roue crantée) note l'heure de
l'événement, sa réception par Volumes, l'application de la baisse et
l'écart en millisecondes — la preuve décisive sur votre téléphone.

## Confidentialité

Le contenu des messages n'est **jamais lu, stocké ni affiché**. Pour les
SMS, les PDUs du broadcast sont ignorés ; seul l'événement d'arrivée est
utilisé. Pour les notifications, seule la *longueur* du texte est lue,
pour estimer la durée de lecture. Le journal ne garde que les heures,
l'application source et les durées.

## Permissions, et pourquoi

- **Accès aux notifications** (accordé dans les réglages Android) :
  détecter les messages WhatsApp/Messenger et prolonger les baisses SMS.
- **`RECEIVE_SMS`** : réagir dès l'arrivée d'un SMS, avant le début de la
  lecture. Le contenu n'est jamais lu (voir Confidentialité).
- **`BLUETOOTH_CONNECT`** : uniquement pour afficher le nom de l'appareil
  Bluetooth connecté. Refusée, l'application marche pareil avec un
  libellé générique.

Régler les volumes système ne demande en soi aucune permission.

## Réglages du constructeur (important)

Les gestionnaires de batterie agressifs brident les écouteurs en
arrière-plan et peuvent retarder la baisse après la lecture. Sur
Xiaomi/HyperOS :

- Batterie : **« Sans restriction »** pour Volumes.
- **Démarrage automatique** : activé pour Volumes.
- Les applications installées hors Play Store peuvent heurter le blocage
  « paramètres restreints » d'Android en accordant l'accès aux
  notifications ou la permission SMS :
  **Paramètres → Applications → Volumes → ⋮ → Autoriser les paramètres
  restreints**, puis réessayer.

Des réglages équivalents existent chez les autres marques (batterie sans
restriction, activité en arrière-plan autorisée). Si la baisse arrive en
retard, regardez d'abord l'écart dans le journal : il montre où le temps
s'est perdu.

À essayer aussi côté lunettes : dans l'application Meta AI,
**Réglages → Alertes système → Sons système** baisse la voix des
annonces à la source. Volumes complète ce réglage, il ne le remplace pas.

## Compilation (sans Gradle)

Java pur, minSdk 26, targetSdk 34, compilation manuelle avec
aapt2 + javac + d8 + zipalign + apksigner.

Prérequis : un JDK (`javac`, `keytool`) et le SDK Android avec
build-tools 34.0.0 et la plateforme android-34.

```sh
ANDROID_HOME=$HOME/Android/Sdk bash build.sh
```

L'APK arrive dans `build/volumes-v1-4.apk`, signé avec un keystore debug
local généré au premier lancement (`debug.keystore`, mots de passe debug
standard). Chacun signe avec sa propre clé ; gardez le même keystore pour
installer les versions suivantes par-dessus. Un APK signé en debug est
pour les tests personnels, pas pour le Play Store.

Installez-le avec `adb install build/volumes-v1-4.apk`, ou copiez-le sur
le téléphone et ouvrez-le depuis le gestionnaire de fichiers (autoriser
l'installation depuis cette source ; un avertissement Play Protect est
normal pour une application installée hors store).

## Limites connues

- WhatsApp/Messenger/RCS : la première partie de la lecture peut rester
  forte (aucun signal plus précoce que la notification).
- La musique/vidéo baisse pendant la lecture ; un très long message peut
  dépasser la durée estimée (plafond 37 s) et sa fin revenir au volume
  fort.
- Certains constructeurs lient les volumes notifications et sonnerie ;
  aucune application ne peut alors les séparer. Les curseurs le révèlent
  après actualisation.
- Le volume absolu Bluetooth (AVRCP) synchronise le volume média avec
  celui des lunettes ; c'est exactement le levier utilisé par la baisse.
- Testé pour l'instant uniquement sur Redmi 15 5G (HyperOS) avec des
  Ray-Ban Meta Audio. Autres téléphones et lunettes : territoire inconnu.

## Aidez à tester et améliorer

Les retours d'autres téléphones et lunettes sont très bienvenus —
utilisez le modèle d'issue **Test report** et incluez l'écart du
journal. Idées sur la table :

- Le broadcast SMS gagne-t-il la course sur d'autres marques (Samsung,
  Pixel…) ?
- Un signal plus précoce pour WhatsApp, ou une parade plus maligne ?
- Niveaux de baisse par application ou par contact, plages horaires
  calmes, baisse seulement au-delà d'un seuil de volume média.
- Une compilation Gradle et un APK de release signé pour les
  non-développeurs.
- Autres traductions : l'interface couvre 48 langues depuis la 1.4 ;
  corrections et autres langues sont bienvenues.

## Licence

[MIT](LICENSE) © 2026 Julien Pialat
