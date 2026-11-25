#!/bin/bash
# Builds build/yomerune.apk without Gradle: aapt2 -> javac -> d8 -> pack -> zipalign -> apksigner.
# Needs: tools/fetch.sh already run; apt packages aapt zipalign apksigner; a JDK.
set -e
D="$(cd "$(dirname "$0")/.." && pwd)"
if ls "$D"/src/io/github/zustuser/yomerune/*.kt > /dev/null 2>&1; then
  echo "This branch has Kotlin sources: build with Gradle instead (see docs/KOTLIN_PORT.md):" >&2
  echo "  JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64 ./gradlew :app:assembleDebug" >&2
  exit 1
fi
L="$D/lib"
B="$D/build"
VN="${VERSION_NAME:-0.6.2}"
VC="${VERSION_CODE:-20}"
KS="${KEYSTORE:-$HOME/.yomerune-debug.keystore}"
CP="$L/android.jar:$L/kuromoji-core-0.9.0.jar:$L/kuromoji-ipadic-0.9.0.jar"

rm -rf "$B/apk"
mkdir -p "$B/apk/classes" "$B/apk/dex"

aapt2 compile --dir "$D/res" -o "$B/apk/res.zip"
aapt2 link -o "$B/apk/base.apk" -I "$L/android.jar" --manifest "$D/AndroidManifest.xml" -A "$D/assets" \
  --min-sdk-version 31 --target-sdk-version 34 --version-code "$VC" --version-name "$VN" "$B/apk/res.zip"

javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$CP" -d "$B/apk/classes" $(find "$D/src" -name '*.java')
(cd "$B/apk/classes" && jar cf ../classes.jar .)
java -cp "$L/r8.jar" com.android.tools.r8.D8 --release --min-api 31 --lib "$L/android.jar" \
  --output "$B/apk/dex" "$B/apk/classes.jar" "$L/kuromoji-core-0.9.0.jar" "$L/kuromoji-ipadic-0.9.0.jar"
python3 -I "$D/tools/pack.py" "$B/apk/base.apk" "$B/apk/dex" "$L/kuromoji-core-0.9.0.jar" "$L/kuromoji-ipadic-0.9.0.jar"

if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias yomerune \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=LINE Furigana (personal debug key)"
fi
zipalign -p -f 4 "$B/apk/base.apk" "$B/apk/aligned.apk"
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out "$B/yomerune.apk" "$B/apk/aligned.apk"
apksigner verify --print-certs "$B/yomerune.apk" | head -3
ls -la "$B/yomerune.apk"
