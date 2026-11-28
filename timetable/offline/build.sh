#!/usr/bin/env bash
set -euo pipefail

source_dir=$(cd "$(dirname "$0")" && pwd)
work_dir="$source_dir/../runs/offline-android"
sdk="${QX_SDK:-$work_dir/sdk}"
tools="$sdk/build-tools/33.0.2"
platform="$sdk/platforms/android-33/android.jar"

for tool in javac jar keytool zip; do
    command -v "$tool" >/dev/null || { echo "缺少 $tool" >&2; exit 1; }
done
for tool in aapt2 d8 zipalign apksigner; do
    test -x "$tools/$tool" || { echo "缺少 Build Tools 33.0.2：$tools/$tool" >&2; exit 1; }
done
test -f "$platform" || { echo "缺少 Android 33：$platform" >&2; exit 1; }

mkdir -p "$work_dir"
work_dir=$(cd "$work_dir" && pwd)
build=$(mktemp -d "$work_dir/build.XXXXXXXX")
trap 'rm -rf -- "$build"' EXIT
mkdir -p "$build/classes" "$build/dex"

"$tools/aapt2" compile --dir "$source_dir/res" -o "$build/res.zip"
"$tools/aapt2" link -I "$platform" --manifest "$source_dir/AndroidManifest.xml" \
    -o "$build/resources.apk" "$build/res.zip"
javac --release 8 -encoding UTF-8 -cp "$platform" -d "$build/classes" "$source_dir"/src/qx/offline/*.java
jar cf "$build/classes.jar" -C "$build/classes" .
"$tools/d8" --lib "$platform" --min-api 26 --output "$build/dex" "$build/classes.jar"
(cd "$build/dex" && zip -q "$build/resources.apk" classes.dex)
"$tools/zipalign" -f 4 "$build/resources.apk" "$build/aligned.apk"

keystore="$work_dir/debug.keystore"
if [[ ! -f "$keystore" ]]; then
    keytool -genkeypair -keystore "$keystore" -storetype JKS -storepass android \
        -alias offline-debug -keypass android -dname 'CN=Offline Timetable Debug' \
        -keyalg RSA -keysize 2048 -validity 10000
fi
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias offline-debug \
    --ks-pass pass:android --key-pass pass:android --out "$build/offline-timetable.apk" "$build/aligned.apk"
"$tools/apksigner" verify "$build/offline-timetable.apk"
mv "$build/offline-timetable.apk" "$work_dir/offline-timetable.apk"
printf '%s\n' "$work_dir/offline-timetable.apk"
