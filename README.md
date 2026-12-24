# Skywire 2 pour Android

Portage Android natif de *Skywire 2*, le jeu Flash de [Nitrome](https://www.nitrome.com) : une télécabine, trois passagers, et un câble plein de bestioles à esquiver jusqu'à l'arrivée.

Le jeu est réécrit en Kotlin, sans émulateur Flash. Les graphismes, animations, niveaux et sons sont ceux du jeu original, convertis depuis le SWF.

## Contenu

- Les 30 niveaux de Skywire 2, dont un boss tous les 10 niveaux
- 20 niveaux du premier Skywire, débloqués en terminant les 30 premiers
- Un ou deux joueurs sur le même écran
- Progression, choix des cabines, options et scores enregistrés sur l'appareil (le classement en ligne de Nitrome n'existe plus)

## Commandes

| | Écran tactile | Clavier |
|---|---|---|
| Un joueur | flèche bas à gauche, flèche haut à droite | ↑ / ↓ |
| Deux joueurs, joueur 1 | les deux flèches de droite | ↑ / ↓ |
| Deux joueurs, joueur 2 | les deux flèches de gauche | W / S (Z / S en AZERTY) |

Les menus se touchent directement. Le bouton retour met le niveau en pause, puis le reprend ; dans les menus, il remonte à l'écran précédent.

## Compiler

Il faut un JDK (17 ou plus) et le SDK Android, plateforme 37.2. Indiquer l'emplacement du SDK avec `ANDROID_HOME`, ou `sdk.dir` dans `local.properties`.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug         # installe sur l'appareil branché
./gradlew testDebugUnitTest    # tests, sans appareil
```

L'application demande Android 9 (API 28) ou plus.

## Organisation du code

Dans `app/src/main/java/fr/jerem/skywire2` :

- `platform/` : lecteur d'animations façon Flash (clips, timelines, boutons, texte), sans dépendance à Android
- `game/` : règles du jeu, cabines, créatures, niveaux, écrans et sauvegarde
- `android/` : activité, boucle de jeu, rendu, son et commandes tactiles

Les données converties sont dans `app/src/main/assets`.

## Droits

Projet de fan non officiel, sans lien avec Nitrome. *Skywire 2*, ses graphismes, ses musiques et ses niveaux appartiennent à leurs auteurs. Crédits du jeu original : Heather Stancliffe (programmation), Mat Annal (graphismes), Lee Nicklen (musique).
