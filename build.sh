#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
tools=${BUILD_TOOLS:-${ANDROID_HOME:-}/build-tools/35.0.0}
platform=${ANDROID_JAR:-${ANDROID_HOME:-}/platforms/android-35/android.jar}
mkdir -p build
tmp=$(mktemp -d "$PWD/build/tmp.XXXXXXXX")
mkdir "$tmp/classes"
"$tools/aapt2" compile --dir android/res -o "$tmp/res.zip"
"$tools/aapt2" link --manifest android/AndroidManifest.xml -I "$platform" -A web -o "$tmp/base.apk" "$tmp/res.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -bootclasspath "$tools/core-lambda-stubs.jar:$platform" -d "$tmp/classes" android/*.java
"$tools/d8" --min-api 29 --lib "$platform" --output "$tmp" "$tmp"/classes/app/dualmind/personal/*.class
(cd "$tmp" && zip -q base.apk classes.dex)
"$tools/zipalign" -f 4 "$tmp/base.apk" "$tmp/aligned.apk"
key=${KEYSTORE:-build/debug.jks}
if [[ ! -f "$key" && "$key" == build/debug.jks ]]; then
  keytool -genkeypair -keystore "$key" -alias personal -keyalg RSA -keysize 3072 -validity 10000 -storepass android -dname "CN=DualMind Local Build"
fi
export KS_PASS=${KS_PASS:-android}
"$tools/apksigner" sign --ks "$key" --ks-pass env:KS_PASS --out build/DualMind.apk "$tmp/aligned.apk"
"$tools/apksigner" verify --verbose build/DualMind.apk
"$tools/aapt2" dump badging build/DualMind.apk | head -n 10 || true
