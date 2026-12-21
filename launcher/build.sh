#!/usr/bin/env bash
# Builds quiet.apk with the Android SDK command-line tools only. No Gradle, no dependencies.
# Usage: ANDROID_SDK=/path/to/sdk KEYSTORE=/path/to/keystore ./build.sh
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_SDK:-$HOME/.local/opt/android-sdk}"
BT="$SDK/build-tools/${BUILD_TOOLS:-34.0.0}"
JAR="$SDK/platforms/${PLATFORM:-android-34}/android.jar"
KS="${KEYSTORE:-$HOME/.config/quiet-launcher/release.keystore}"
PASS="${KEYSTORE_PASS:-quietlauncher}"
rm -rf build && mkdir -p build/gen build/classes build/dex
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storepass "$PASS" -keypass "$PASS" -alias quiet \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Quiet Launcher" >/dev/null
fi
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml --java build/gen \
  --min-sdk-version 25 --target-sdk-version 29 --version-code "${VERSION_CODE:-1}" --version-name "${VERSION_NAME:-0.1}" build/res.zip
javac -nowarn -source 8 -target 8 -classpath "$JAR" -d build/classes $(find src build/gen -name '*.java') > build/javac.log 2>&1 \
  || { grep -v "bootstrap class path" build/javac.log; echo "BUILD FAILED: compile errors" >&2; exit 1; }
"$BT/d8" --lib "$JAR" --min-api 25 --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q ../base.apk classes.dex)
"$BT/zipalign" -f 4 build/base.apk build/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$PASS" --ks-key-alias quiet --out build/quiet.apk build/aligned.apk
ls -l build/quiet.apk
