#!/usr/bin/env bash
# Run only in the isolated signing job. Never expose the keystore to Gradle or cache it.
set -euo pipefail
: "${RESOURCETREE_SIGNING_STORE_BASE64:?Missing release environment keystore}"
: "${RESOURCETREE_SIGNING_STORE_PASSWORD:?Missing keystore password}"
: "${RESOURCETREE_SIGNING_ALIAS:?Missing key alias}"
: "${RESOURCETREE_SIGNING_KEY_PASSWORD:?Missing key password}"
[[ "$RELEASE_TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]
umask 077
keystore="$(mktemp "$RUNNER_TEMP/pocket-release.XXXXXXXX")"
trap 'rm -f -- "$keystore"' EXIT
printf '%s' "$RESOURCETREE_SIGNING_STORE_BASE64" | base64 --decode > "$keystore"
unset RESOURCETREE_SIGNING_STORE_BASE64
mkdir -p signed
"$ANDROID_HOME/build-tools/36.0.0/apksigner" sign \
  --ks "$keystore" --ks-key-alias "$RESOURCETREE_SIGNING_ALIAS" \
  --ks-pass env:RESOURCETREE_SIGNING_STORE_PASSWORD --key-pass env:RESOURCETREE_SIGNING_KEY_PASSWORD \
  --v4-signing-enabled false --out "signed/PocketFavorites-$RELEASE_TAG.apk" \
  unsigned/app-release-unsigned.apk
