#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

: "${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to your Android SDK path}"
platform="$ANDROID_SDK_ROOT/platforms/android-36/android.jar"
tools="$ANDROID_SDK_ROOT/build-tools/36.0.0"
for file in "$platform" "$tools/aapt2" "$tools/d8" "$tools/zipalign" "$tools/apksigner"; do
  [[ -e "$file" ]] || { echo "Missing: $file" >&2; exit 1; }
done

work="app/build/manual"
out="app/build/outputs/apk/debug"
mkdir -p "$work/gen" "$work/classes" "$work/dex" "$out"
rm -rf "$work/gen" "$work/classes" "$work/dex"
mkdir -p "$work/gen" "$work/classes" "$work/dex"

"$tools/aapt2" link -o "$work/base.apk" -I "$platform" \
  --manifest app/src/main/AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 19 --version-name 0.16.0 \
  --java "$work/gen" -A app/src/main/assets

mapfile -t java_files < <(find app/src/main/java "$work/gen" -name '*.java' -type f | sort)
java --module jdk.compiler/com.sun.tools.javac.Main \
  -source 17 -target 17 -cp "$platform" -d "$work/classes" "${java_files[@]}"
mapfile -t class_files < <(find "$work/classes" -name '*.class' -type f | sort)
"$tools/d8" --min-api 26 --lib "$platform" --output "$work/dex" "${class_files[@]}"
cp "$work/base.apk" "$work/unsigned.apk"
(cd "$work/dex" && zip -q -u ../unsigned.apk classes.dex)
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"

keystore="$work/debug.keystore"
if [[ ! -f "$keystore" ]]; then
  keytool -genkeypair -keystore "$keystore" -alias foresthome-debug \
    -storepass android -keypass android -keyalg RSA -keysize 3072 -validity 3650 \
    -dname 'CN=ErdőOtthon Debug,O=Local Build,C=HU' >/dev/null 2>&1
fi
apk="$out/ErdoOtthon-0.16.0-debug.apk"
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias foresthome-debug \
  --ks-pass pass:android --key-pass pass:android --out "$apk" "$work/aligned.apk"
"$tools/apksigner" verify --verbose "$apk"
echo "APK: $apk"
