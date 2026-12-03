#!/bin/sh
# Copie les vecteurs de test du serveur (référence, ADR-012/ADR-025) dans l'app.
#   tools/sync_test_vectors.sh [chemin du dépôt serveur]   (défaut : ../server)
# Après copie, mettre à jour EXPECTED_VERSIONS dans DomainVectorsTest si une version a changé.
set -eu
SERVER="${1:-$(dirname "$0")/../../server}"
DEST="$(dirname "$0")/../app/src/test/resources/test_vectors"
mkdir -p "$DEST"
cp "$SERVER"/tests/test_vectors/*.json "$SERVER"/tests/test_vectors/README.md "$DEST"/
grep -H '"version"' "$DEST"/*.json
