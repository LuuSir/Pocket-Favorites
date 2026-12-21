#!/usr/bin/env bash
# Only receives the recipient's public X.509 certificate. Android signing has already finished.
set -euo pipefail
umask 077
: "${TRIAL_RECIPIENT:?Provide a Base64 DER certificate for the test recipient}"
[[ "$RELEASE_TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]
cert="$RUNNER_TEMP/trial-recipient.pem"
printf '%s' "$TRIAL_RECIPIENT" | base64 --decode | openssl x509 -inform DER -out "$cert"
openssl x509 -in "$cert" -noout -checkend 0
apk="PocketFavorites-$RELEASE_TAG.apk"
(cd signed && sha256sum --check "$apk.sha256" && zip -q -0 "$RUNNER_TEMP/trial.zip" "$apk" "$apk.sha256")
openssl cms -encrypt -binary -aes-256-gcm -in "$RUNNER_TEMP/trial.zip" -outform DER \
  -recip "$cert" -keyopt rsa_padding_mode:oaep -keyopt rsa_oaep_md:sha256 -out trial.cms
test -s trial.cms
