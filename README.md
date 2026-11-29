# Chess Review — Bilan de partie façon chess.com (Android)

Colle un PGN (ou partage-le depuis chess.com / Lichess), l'app analyse chaque coup avec
**Stockfish 17.1 directement sur le téléphone (hors ligne)** et donne :

- la classification de chaque coup : **Brillant !!, Très bon !, Meilleur, Excellent, Bon, Théorie,
  Forcé, Imprécision ?!, Erreur ?, Occasion manquée, Gaffe ??**
- la **précision** de chaque joueur (formule Lichess) et le nombre de coups par catégorie
- la courbe d'évaluation, la barre d'éval, la flèche du meilleur coup et la suite proposée
- le nom de l'ouverture (≈ 3 900 lignes, base lichess-org/chess-openings)

## Obtenir l'APK

**Sans PC (GitHub)** : crée un dépôt GitHub, envoie ce dossier dedans → onglet *Actions* →
le workflow « Build APK » se lance tout seul → télécharge l'artefact `ChessReview-apk`, dézippe,
installe l'APK sur ton téléphone.

**Avec Android Studio / Claude Code** : ouvre le dossier puis `./gradlew assembleRelease`.
L'APK sort dans `app/build/outputs/apk/release/`.

Au premier build, Gradle télécharge automatiquement le binaire officiel Stockfish Android
(≈ 80 Mo, réseau neuronal inclus) depuis GitHub. Téléphone **ARM 64 bits** requis (tous les
téléphones récents).

## Comment les coups sont classés

Chaque position est évaluée par Stockfish (MultiPV 2). L'éval est convertie en **% de chances de
gain** (courbe Lichess), puis on mesure ce que le coup joué fait perdre par rapport au meilleur :

| Perte de chances | Classe |
|---|---|
| coup du moteur | Meilleur |
| ≤ 2 % | Excellent |
| ≤ 5 % | Bon |
| ≤ 10 % | Imprécision |
| ≤ 20 % | Erreur |
| > 20 % | Gaffe |

- **Brillant** : sacrifice d'une pièce (≥ cavalier laissée en prise) qui reste le meilleur coup ou
  presque, sans être déjà écrasant, et qui ne laisse pas la position perdante.
- **Très bon coup** : le seul coup qui tient — la 2ᵉ meilleure option perd ≥ 20 % de chances.
- **Occasion manquée** : l'adversaire vient de faire une erreur/gaffe et tu ne l'as pas punie.
- **Théorie** : la position fait partie du livre d'ouvertures.

Testé sur la « partie du siècle » (Byrne – Fischer 1956) : 11…Na4, 15…Nxc3 et 17…Be6 sortent en
**Brillant**, 11.Bg5 en Gaffe et 18.Bxb6 en Erreur.

## Structure

- `core/` — logique pure Kotlin (testable sans Android) : PGN, Stockfish UCI, classification, précision
- `ui/` — écrans Jetpack Compose (accueil, analyse en cours, bilan, échiquier)
- `assets/openings.tsv` — livre d'ouvertures

Licences : Stockfish (GPLv3), chesslib (Apache 2.0, `app/libs`), chess-openings (CC0).

## Version web (sans installation)

Le dossier `docs/` contient une version web de l'app, publiée avec GitHub Pages :
**https://cod3xdecode.github.io/chess-review/**

Même logique d'analyse (portée en JavaScript depuis `core/`), avec **Stockfish 17.1 lite en
WebAssembly** qui tourne directement dans le navigateur : rien n'est envoyé à un serveur.
En plus : import des dernières parties d'un pseudo chess.com ou Lichess, lien de partie Lichess,
installation sur l'écran d'accueil (PWA) et fonctionnement hors ligne après la première visite.

- `docs/core.js` — PGN, classification, précision (équivalent de `core/*.kt`)
- `docs/engine.js` — pilote Stockfish (Web Worker, UCI)
- `docs/app.js` — interface
- `docs/engine/` — Stockfish 17.1 lite single-thread (npm `stockfish`, GPLv3)
- `docs/lib/chess.js` — règles des échecs (chess.js, BSD-2)

Pour tester en local : `cd docs && python3 -m http.server` puis http://localhost:8000
