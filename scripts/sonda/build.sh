#!/usr/bin/env bash
# Builds sonda.apk with the SDK's own tools: no Gradle, no dependencies.
set -euo pipefail
cd "$(dirname "$0")"
tools=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1)
platform=$(find "$ANDROID_HOME/platforms" -name android.jar | grep -E 'android-[0-9]+/' | sort -V | tail -n 1)
rm -rf out && mkdir -p out/classes
"$tools/aapt2" link --manifest AndroidManifest.xml -I "$platform" --min-sdk-version 24 --target-sdk-version 35 -o out/base.apk
javac -source 8 -target 8 -nowarn -cp "$platform" -d out/classes Sonda.java
"$tools/d8" --min-api 24 --lib "$platform" --output out out/classes/test/sonda/*.class
(cd out && zip -q base.apk classes.dex)
"$tools/zipalign" -f 4 out/base.apk out/aligned.apk
keytool -genkeypair -keystore out/k.jks -storepass android -keypass android -alias a -dname CN=Test -keyalg RSA -validity 2
"$tools/apksigner" sign --ks out/k.jks --ks-pass pass:android --out ../../sonda.apk out/aligned.apk
