#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP="$ROOT/app"
BUILD="$APP/build"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/usr/lib/android-sdk}}"
BT="${BUILD_TOOLS:-$SDK/build-tools/29.0.3}"
KEYS="${ADB_KEYS_DIR:-$ROOT/.kilo/adb}"
SIGN="${SIGNING_PROPERTIES:-$ROOT/.kilo/signing.properties}"
KS_PASS="${KS_PASS_FILE:-$ROOT/.kilo/ks_pass}"
KEY_PASS="${KEY_PASS_FILE:-$ROOT/.kilo/key_pass}"

if [ -z "${ANDROID_JAR:-}" ]; then
    PLATFORM="$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 || true)"
else
    PLATFORM="$ANDROID_JAR"
fi
if [ -z "$PLATFORM" ] || [ ! -f "$PLATFORM" ]; then
    echo "android.jar not found under $SDK/platforms" >&2
    exit 1
fi
for tool in javac zip unzip; do
    command -v "$tool" >/dev/null 2>&1 || { echo "missing tool: $tool" >&2; exit 1; }
done
for f in "$BT/aapt2" "$BT/dx" "$BT/zipalign" "$BT/apksigner"; do
    [ -x "$f" ] || { echo "missing build-tool: $f" >&2; exit 1; }
done

STAGE="$(mktemp -d "${TMPDIR:-/tmp}/f515gtweaks-build.XXXXXX")"
cleanup() {
    rm -rf "$STAGE"
}
trap cleanup EXIT

rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$STAGE/assets"

cp "$APP/assets/tweak.sh" "$APP/assets/cover.js" "$APP/assets/gt-coverhook64.so" "$APP/assets/gt-coverhook32.so" "$STAGE/assets/"
cp "$KEYS/adbkey" "$KEYS/adbkey.pub" "$STAGE/assets/"
chmod 600 "$STAGE/assets/adbkey"
chmod 644 "$STAGE/assets/tweak.sh" "$STAGE/assets/cover.js" "$STAGE/assets/gt-coverhook64.so" "$STAGE/assets/gt-coverhook32.so" "$STAGE/assets/adbkey.pub"

mkdir -p "$STAGE/agent-classes" "$STAGE/engine-classes"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$PLATFORM" -d "$STAGE/agent-classes" "$APP/agent/GtListener.java"
"$BT/dx" --dex --output="$STAGE/assets/listener.dex" "$STAGE/agent-classes"
chmod 644 "$STAGE/assets/listener.dex"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$PLATFORM" -d "$STAGE/engine-classes" "$APP/agent/GtEngine.java" "$APP/src/su/dsr/f515gtweaks/EngineGaugeView.java"
"$BT/dx" --dex --output="$STAGE/assets/engine.dex" "$STAGE/engine-classes"
chmod 644 "$STAGE/assets/engine.dex"

"$BT/aapt2" compile --dir "$APP/res" -o "$STAGE/res.zip"

find "$APP/src" -name '*.java' | sort > "$STAGE/sources.txt"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$PLATFORM" -d "$BUILD/classes" @"$STAGE/sources.txt"
"$BT/dx" --dex --output="$BUILD/classes.dex" "$BUILD/classes"

"$BT/aapt2" link \
    -I "$PLATFORM" \
    --manifest "$APP/AndroidManifest.xml" \
    -A "$STAGE/assets" \
    "$STAGE/res.zip" \
    -o "$STAGE/unsigned.apk"

(cd "$STAGE" && cp "$BUILD/classes.dex" . && zip -q -X unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$STAGE/unsigned.apk" "$STAGE/aligned.apk"

# shellcheck disable=SC1090
source "$SIGN"
OUT="$BUILD/F515GTweaks.apk"
"$BT/apksigner" sign \
    --ks "$KS" --ks-key-alias "$ALIAS" \
    --ks-pass "file:$KS_PASS" --key-pass "file:$KEY_PASS" \
    --out "$OUT" "$STAGE/aligned.apk"

"$BT/apksigner" verify "$OUT" >/dev/null

LIST="$(unzip -Z1 "$OUT")"
for entry in classes.dex resources.arsc assets/listener.dex assets/engine.dex assets/tweak.sh assets/cover.js assets/gt-coverhook64.so assets/gt-coverhook32.so assets/adbkey assets/adbkey.pub AndroidManifest.xml; do
    grep -qxF "$entry" <<< "$LIST" || { echo "missing in APK: $entry" >&2; exit 1; }
done
if [ -n "$(find "$BUILD" \( -name adbkey -o -name adbkey.pub \) -print -quit)" ]; then
    echo "private key found in build dir" >&2
    exit 1
fi
echo "built: $OUT"
