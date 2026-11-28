#!/usr/bin/env bash
# Signiert die Release-APK mit dem dauerhaften Schlüssel aus den GitHub-Secrets.
#
#   bash tools/sign-release.sh <unsignierte.apk> <ziel.apk>
#
# Mit Schlüsselrotation (APK Signature Scheme v3.1), wenn die ANDROID_OLD_*-Secrets gesetzt sind:
# Eine Lineage (Herkunftsnachweis) belegt, dass der alte Schlüssel den neuen bestätigt hat. So
# installiert Android das Update über die vorhandene App, ohne Deinstallieren. Ab Android 13 gilt
# danach nur noch der neue Schlüssel (Rollback-Recht bleibt aus); für ältere Android-Versionen
# signiert der alte Schlüssel weiter mit.
# Ohne ANDROID_OLD_*: einfache Signatur mit dem dauerhaften Schlüssel.
#
# Umgebungsvariablen (GitHub-Secrets, eingetragen mit tools/setup-android-signing.sh):
#   ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, ANDROID_KEY_PASSWORD
#   optional: ANDROID_OLD_KEYSTORE_BASE64, ANDROID_OLD_KEYSTORE_PASSWORD, ANDROID_OLD_KEY_ALIAS
# Passwörter werden nur aus der Umgebung gelesen; die Keystores liegen nur kurz in einem
# privaten Arbeitsordner und werden am Ende gelöscht.
set -euo pipefail

IN="${1:?Pfad zur unsignierten APK fehlt}"
OUT="${2:?Pfad zur signierten APK fehlt}"

fehlt() {
  echo "::error::Secret $1 fehlt. Einmalig tools/setup-android-signing.sh ausführen (siehe README, Abschnitt Signatur)."
  exit 1
}
for v in ANDROID_KEYSTORE_BASE64 ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_ALIAS ANDROID_KEY_PASSWORD; do
  [[ -n "${!v:-}" ]] || fehlt "$v"
done
ROTATION=false
if [[ -n "${ANDROID_OLD_KEYSTORE_BASE64:-}${ANDROID_OLD_KEYSTORE_PASSWORD:-}${ANDROID_OLD_KEY_ALIAS:-}" ]]; then
  for v in ANDROID_OLD_KEYSTORE_BASE64 ANDROID_OLD_KEYSTORE_PASSWORD ANDROID_OLD_KEY_ALIAS; do
    [[ -n "${!v:-}" ]] || fehlt "$v"
  done
  ROTATION=true
fi

BUILD_TOOLS="$(ls -d "${ANDROID_HOME:?ANDROID_HOME fehlt}"/build-tools/*/ | sort -V | tail -n 1)"
APKSIGNER="${BUILD_TOOLS}apksigner"
ZIPALIGN="${BUILD_TOOLS}zipalign"

umask 077
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
printf '%s' "$ANDROID_KEYSTORE_BASE64" | base64 -d > "$WORK/neu.jks"

"$ZIPALIGN" -f -p 4 "$IN" "$WORK/ausgerichtet.apk"

if [[ "$ROTATION" == true ]]; then
  printf '%s' "$ANDROID_OLD_KEYSTORE_BASE64" | base64 -d > "$WORK/alt.jks"
  # Lineage: der alte Schlüssel bestätigt den neuen. Rollback bleibt aus (Standard).
  "$APKSIGNER" rotate --out "$WORK/lineage" \
    --old-signer --ks "$WORK/alt.jks" --ks-key-alias "$ANDROID_OLD_KEY_ALIAS" \
      --ks-pass env:ANDROID_OLD_KEYSTORE_PASSWORD --key-pass env:ANDROID_OLD_KEYSTORE_PASSWORD \
    --new-signer --ks "$WORK/neu.jks" --ks-key-alias "$ANDROID_KEY_ALIAS" \
      --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD
  "$APKSIGNER" sign \
    --ks "$WORK/alt.jks" --ks-key-alias "$ANDROID_OLD_KEY_ALIAS" \
      --ks-pass env:ANDROID_OLD_KEYSTORE_PASSWORD --key-pass env:ANDROID_OLD_KEYSTORE_PASSWORD \
    --next-signer --ks "$WORK/neu.jks" --ks-key-alias "$ANDROID_KEY_ALIAS" \
      --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD \
    --lineage "$WORK/lineage" \
    --out "$OUT" "$WORK/ausgerichtet.apk"
else
  "$APKSIGNER" sign \
    --ks "$WORK/neu.jks" --ks-key-alias "$ANDROID_KEY_ALIAS" \
      --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD \
    --out "$OUT" "$WORK/ausgerichtet.apk"
fi

echo "Signiert: $OUT"
