#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
KEYS="$ROOT/.kilo/adb"
SIGN="$ROOT/.kilo/signing.properties"
KS="$ROOT/.kilo/f515gtweaks.jks"

command -v adb >/dev/null 2>&1 || { echo "adb not found (Android platform-tools)" >&2; exit 1; }
command -v keytool >/dev/null 2>&1 || { echo "keytool not found (JDK)" >&2; exit 1; }

mkdir -p "$KEYS"
chmod 700 "$ROOT/.kilo" "$KEYS" 2>/dev/null || true

if [ ! -f "$KEYS/adbkey" ]; then
    adb keygen "$KEYS/adbkey" >/dev/null
    chmod 600 "$KEYS/adbkey"
    chmod 644 "$KEYS/adbkey.pub"
    echo "generated adb key: $KEYS/adbkey"
fi

if [ ! -f "$KS" ]; then
    PW="$(tr -dc 'A-Za-z0-9' </dev/urandom | head -c 24)"
    keytool -genkeypair -keystore "$KS" -storetype PKCS12 \
        -alias f515gtweaks -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass "$PW" -keypass "$PW" \
        -dname "CN=F515 G-Tweaks, O=Evolute, C=RU" >/dev/null 2>&1
    printf 'KS=%s\nALIAS=f515gtweaks\n' "$KS" > "$SIGN"
    printf '%s' "$PW" > "$ROOT/.kilo/ks_pass"
    printf '%s' "$PW" > "$ROOT/.kilo/key_pass"
    chmod 600 "$KS" "$SIGN" "$ROOT/.kilo/ks_pass" "$ROOT/.kilo/key_pass"
    echo "generated signing key: $KS"
fi
