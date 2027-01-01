#!/usr/bin/env bash
# Manual build without Gradle: aapt2 + javac + d8 + zipalign + apksigner.
#
# Requirements:
#   - A JDK (javac + keytool) on PATH, or JAVA_HOME set.
#   - The Android SDK with build-tools 34.0.0 and platform android-34.
#     Point ANDROID_HOME (or ANDROID_SDK_ROOT) at your SDK, e.g.:
#       ANDROID_HOME=$HOME/Android/Sdk ./build.sh
#
# The APK is written to build/volumes-v1-4.apk and signed with a local
# debug keystore (debug.keystore, generated on first run if missing).
# Everyone signs with their own key: a debug-signed APK is for personal
# testing, not for the Play Store. Keep the same keystore if you want to
# install a later build over an earlier one.
set -euo pipefail
cd "$(dirname "$0")"

if [ -n "${JAVA_HOME:-}" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  echo "error: set ANDROID_HOME (or ANDROID_SDK_ROOT) to your Android SDK path" >&2
  echo "  example: ANDROID_HOME=\$HOME/Android/Sdk ./build.sh" >&2
  exit 1
fi
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
if [ ! -x "$BT/aapt2" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "error: need build-tools 34.0.0 and platform android-34 under $SDK" >&2
  exit 1
fi

APP="$PWD/app/src/main"
BUILD="$PWD/build"
OUT_APK="$BUILD/volumes-v1-4.apk"
KEYSTORE="$PWD/debug.keystore"

if [ ! -f "$KEYSTORE" ]; then
  echo "== generating local debug keystore =="
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android -keypass android \
    -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi

rm -rf "$BUILD"
mkdir -p "$BUILD/compiled" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir "$APP/res" -o "$BUILD/compiled/res.zip"

echo "== aapt2 link =="
"$BT/aapt2" link -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code 5 \
  --version-name 1.4 \
  "$BUILD/compiled/res.zip"

echo "== javac =="
find "$APP/java" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 \
  -bootclasspath "$ANDROID_JAR" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.txt"

echo "== d8 =="
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$BUILD/dex" @"$BUILD/classes.txt"

echo "== assembling =="
cp "$BUILD/base.apk" "$BUILD/unsigned.apk"
(cd "$BUILD/dex" && zip -q "$BUILD/unsigned.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

echo "== signing =="
"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --out "$OUT_APK" \
  "$BUILD/aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --verbose "$OUT_APK"
"$BT/aapt2" dump badging "$OUT_APK" | awk 'NR <= 8'
ls -lh "$OUT_APK"
echo "APK ready: $OUT_APK"
