# Escarcelle — application Android

Application du budget partagé **homeOS** : saisie hors ligne, budgets à limites multiples,
objectifs, factures et abonnements, analyses, notifications. Elle se synchronise avec le
serveur Escarcelle du foyer dès qu'il est joignable (dépôt `homeos-escarcelle-server`).

> Documentation complète (spécifications, architecture, décisions) : dépôt `docs/`.

## Installer

- APK de debug : artefact `escarcelle-debug` du workflow **Android** (chaque push).
- APK release signé : attaché à la release GitHub de chaque tag `v*` (si le keystore est configuré).
  Le serveur du foyer le copie et le propose aux téléphones (**Réglages › Application**,
  ADR-047) ; un nouveau téléphone l'installe par le QR code du dashboard (Paramètres ›
  Application Android).

Android 10 (API 29) minimum. Première ouverture **sur le réseau de la maison** : l'app
s'appaire au serveur (QR code du dashboard, ou adresse + code à 6 chiffres) et récupère les
données du foyer. Ensuite, tout fonctionne hors ligne ; la synchronisation reprend seule.

## Architecture

| Dossier | Rôle |
|---|---|
| `core/` | Règles de calcul : miroir exact de `server/src/escarcelle/domain` (montants, périodes, quotes-parts, limites, équilibre, objectifs, échéances) |
| `data/model` | Objets au format de l'API du serveur (kotlinx.serialization) |
| `data/local` | Room : un document JSON par objet synchronisé, marqué « à envoyer » après une modification locale (ADR-036) |
| `data/sync` | Moteur de synchronisation (dernière modification gagnante) et WorkManager |
| `data/remote` | Client Retrofit de l'API |
| `notify/` | Notifications calculées sur le téléphone (alertes de budget, objectifs, résumé hebdomadaire) |
| `ui/` | Compose, écrans ; thèmes Nocturne clair / sombre et homeOS (`ui/theme/Theme.kt`) |
| `homeos/` | Copie de la charte graphique homeOS (jetons, polices woff2), posée par `sync.py` de `SmartHome/[prod] homeos_theme` : ne pas modifier ici |

Langues : `res/values` (anglais, langue de repli) et `res/values-fr` (français). Choix de la
langue dans les réglages de l'app ou d'Android.

## Développer

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Tests notables :

- `DomainVectorsTest` exécute les **vecteurs de test du serveur** (copie dans
  `app/src/test/resources/test_vectors`) : l'app doit calculer exactement comme le serveur.
  Après une modification côté serveur : `tools/sync_test_vectors.sh`, puis mettre à jour
  `EXPECTED_VERSIONS`.
- `SyncEngineTest` : règles de fusion de la synchronisation, serveur simulé.
- `ServerConvergenceTest` : deux téléphones simulés, hors ligne puis reconnectés, contre un
  **vrai serveur** ; ignoré sans `ESCARCELLE_TEST_SERVER` :

  ```bash
  # dans le dépôt serveur :
  ESCARCELLE_DATA_DIR=/tmp/esc-test ESCARCELLE_PORT=18100 uv run escarcelle serve
  # ici :
  ESCARCELLE_TEST_SERVER=http://127.0.0.1:18100 ./gradlew testDebugUnitTest
  ```

Thème homeOS (Réglages › Thème, à côté de Système / Clair / Sombre) : reprend la charte
« Cyberpunk-Neon » des services de la maison. Après une mise à jour de la charte (`sync.py`
dans `SmartHome/[prod] homeos_theme`) : `python3 tools/import_homeos_fonts.py` (woff2 → TTF
Android, nécessite `fonttools` et `brotli`), puis `HomeosThemeTest` indique les valeurs de
`HomeosTokens` à reporter.

Icônes : `python3 tools/import_icons.py` (liste dans le script). Police : sous-ensemble latin
d'Inter (variable). Voir [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Signature des releases

Secrets du dépôt GitHub : `ESC_KEYSTORE_BASE64` (keystore encodé en base64),
`ESC_KEYSTORE_PASSWORD`, `ESC_KEY_ALIAS`, `ESC_KEY_PASSWORD`. Sans eux, le tag produit
seulement l'APK de debug.

La clé est celle des APK déjà installés : `~/.android/debug.keystore` du poste de
développement (mot de passe `android`, alias `androiddebugkey`, ADR-047). La perdre oblige à
réinstaller l'app sur chaque téléphone : la sauvegarder hors du poste.

Publier une version : augmenter `versionCode` et `versionName`, puis `git tag vX.Y.Z` et
`git push --tags`. La CI vérifie que le tag correspond à `versionName` et publie
`escarcelle-vX.Y.Z.apk` et `escarcelle-vX.Y.Z.json` (version, sha256, taille).
