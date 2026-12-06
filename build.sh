#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
: "${sdk:?Defina ANDROID_SDK_ROOT ou ANDROID_HOME}"
tools="${ANDROID_BUILD_TOOLS:-$sdk/build-tools/35.0.0}"
android_jar="${ANDROID_PLATFORM_JAR:-$sdk/platforms/android-35/android.jar}"
: "${APK_KEYSTORE:?Defina APK_KEYSTORE com o caminho do keystore}"
: "${APK_KEY_ALIAS:?Defina APK_KEY_ALIAS}"
: "${APK_STORE_PASSWORD:?Defina APK_STORE_PASSWORD}"
export APK_STORE_PASSWORD
export APK_KEY_PASSWORD="${APK_KEY_PASSWORD:-$APK_STORE_PASSWORD}"

mkdir -p build/classes build/dex build/generated
"$tools/aapt2" compile --dir app/src/main/res -o build/resources.zip
"$tools/aapt2" link -I "$android_jar" --manifest app/src/main/AndroidManifest.xml \
  --java build/generated -o build/resources.apk build/resources.zip
mapfile -t sources < <(find app/src/main/java build/generated -name '*.java' -type f)
javac --release 8 -encoding UTF-8 -cp "$android_jar" -d build/classes "${sources[@]}"
jar --create --file build/classes.jar -C build/classes .
"$tools/d8" --min-api 26 --lib "$android_jar" --output build/dex build/classes.jar
cp build/resources.apk build/unsigned.apk
zip -q -j build/unsigned.apk build/dex/classes.dex
"$tools/zipalign" -f -P 16 4 build/unsigned.apk build/aligned.apk
"$tools/apksigner" sign --ks "$APK_KEYSTORE" --ks-key-alias "$APK_KEY_ALIAS" \
  --ks-pass env:APK_STORE_PASSWORD --key-pass env:APK_KEY_PASSWORD \
  --out build/garagem-em-dia.apk build/aligned.apk
"$tools/apksigner" verify --verbose build/garagem-em-dia.apk
