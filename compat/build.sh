#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
build_tools="${ANDROID_HOME}/build-tools/35.0.0"
android_jar="${ANDROID_HOME}/platforms/android-35/android.jar"
mkdir -p build/stubs build/classes build/dex dist
find stubs -name '*.java' -print0 | xargs -0 javac --release 8 -d build/stubs
jar cf build/xposed-stubs.jar -C build/stubs .
javac --release 8 -cp "$android_jar:build/xposed-stubs.jar" -d build/classes src/dev/mix4/euicc/FallbackHook.java
"$build_tools/d8" --min-api 33 --lib "$android_jar" --classpath build/xposed-stubs.jar --output build/dex build/classes/dev/mix4/euicc/*.class
"$build_tools/aapt2" compile --dir res -o build/res.zip
"$build_tools/aapt2" link -I "$android_jar" --manifest AndroidManifest.xml -A assets -o build/unsigned.apk build/res.zip
(cd build/dex && zip -q -j ../unsigned.apk classes.dex)
"$build_tools/zipalign" -f 4 build/unsigned.apk build/aligned.apk
if [[ ! -f build/debug.jks ]]; then
  keytool -genkeypair -noprompt -keystore build/debug.jks -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=MIX4 EID CI debug'
fi
"$build_tools/apksigner" sign --ks build/debug.jks --ks-pass pass:android --key-pass pass:android \
  --out dist/MIX4-5ber-system-compat.apk build/aligned.apk
"$build_tools/apksigner" verify --verbose dist/MIX4-5ber-system-compat.apk
unzip -t dist/MIX4-5ber-system-compat.apk
