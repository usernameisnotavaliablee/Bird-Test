#!/usr/bin/env bash
# 喜鹊 · 最新版 2.6.454「觅Ta」魔改：去壳扁平化 + 掏门禁 + 首页入口按钮 + 签名绕过
# 前置：analysis/latest/unpacked/plain/classes*.dex（明文 dex）已就位
# 产物：patch/out/qx-454-mita.apk
set -euo pipefail

WS=/Users/mac/Documents/喜鹊
R8="${QX_R8:-}"
if [ -z "$R8" ]; then
  for cand in \
    "$WS/timetable/runs/offline-android/sdk/cmdline-tools/latest/lib/r8.jar" \
    /Users/mac/Desktop/kit_assistant/dsh-vm/sdk/cmdline-tools/latest/lib/r8.jar \
    /tmp/qx_build/r8.jar; do
    if [ -f "$cand" ]; then
      R8="$cand"
      break
    fi
  done
fi
if [ -n "${QX_JAVA_HOME:-}" ]; then
  export JAVA_HOME="$QX_JAVA_HOME"
elif [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ] || { [ -z "${QX_R8:-}" ] && "$JAVA_HOME/bin/javac" -version 2>&1 | grep -qE 'javac (2[1-9]|[3-9][0-9])\.'; }; then
  for cand in \
    /Library/Java/JavaVirtualMachines/amazon-corretto-17.jdk/Contents/Home \
    /Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home \
    /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
    /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home \
    /opt/homebrew/opt/openjdk \
    /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home; do
    if [ -x "$cand/bin/javac" ]; then
      export JAVA_HOME="$cand"
      break
    fi
  done
fi
[ -n "${JAVA_HOME:-}" ] && export PATH="$JAVA_HOME/bin:$PATH"

if [ -n "${QX_SDK:-}" ]; then
  SDK="$QX_SDK"
elif [ -d "$WS/timetable/runs/offline-android/sdk/build-tools" ]; then
  SDK="$WS/timetable/runs/offline-android/sdk"
else
  SDK="/tmp/qx_build/sdk2"
fi

PLAIN="$WS/analysis/latest/unpacked/plain"
TREE="${QX_TREE:-/tmp/qx_build/flat}"
BUILD="${QX_BUILD:-/tmp/qx_build/build-mita}"
APKTOOL_FW="${QX_APKTOOL_FW:-/tmp/qx_build/fw}"
OUT="${QX_OUT:-$WS/patch/out}"
MODSRC="$WS/analysis/modified/apktool"

BT=$(dirname "$(find "$SDK" -maxdepth 4 -name apksigner 2>/dev/null | head -1)")
AJAR=$(find "$SDK" -maxdepth 4 -name android.jar 2>/dev/null | head -1)
[ -n "$BT" ] && [ -x "$BT/apksigner" ] || { echo "!! build-tools/apksigner 未找到 (SDK=$SDK)"; exit 1; }
[ -n "$AJAR" ] || { echo "!! android.jar 未找到 (SDK=$SDK)"; exit 1; }
[ -x "$BT/zipalign" ] || { echo "!! build-tools/zipalign 未找到 (SDK=$SDK)"; exit 1; }
command -v apktool >/dev/null || { echo "!! apktool 未找到"; exit 1; }
command -v python3 >/dev/null || { echo "!! python3 未找到"; exit 1; }
[ -x "$JAVA_HOME/bin/javac" ] || { echo "!! javac 未找到 (JAVA_HOME=${JAVA_HOME:-unset})"; exit 1; }
if [ -z "$R8" ] && [ ! -x "$BT/d8" ]; then
  echo "!! r8.jar 与 build-tools/d8 均未找到"
  exit 1
fi
echo "== env: JAVA_HOME=$JAVA_HOME"
echo "== env: SDK=$SDK"
echo "== env: R8=${R8:-<build-tools/d8>}"
mkdir -p "$BUILD" "$APKTOOL_FW"

CLEAN="${QX_CLEAN:-1}"
case "$TREE" in
  ""|"/"|"$WS")
    echo "!! 拒绝清理不安全路径: $TREE"
    exit 1
    ;;
esac

if [ "$CLEAN" = "1" ] || [ ! -d "$TREE" ]; then
  echo "== 0/7 从 最新版.apk + plain dex 从零解包到 $TREE"
  rm -rf "$TREE"
  BASE_FLAT="$BUILD/base_flat.apk"
  python3 "$WS/patch/make_flat_base.py" "$WS/最新版.apk" "$PLAIN" "$BASE_FLAT"
  apktool d -f -p "$APKTOOL_FW" -o "$TREE" "$BASE_FLAT" > "$BUILD/apktool-d.log" 2>&1
fi
[ -f "$TREE/AndroidManifest.xml" ] && [ -d "$TREE/res" ] || {
  echo "!! apktool 解包树不完整: $TREE"
  exit 1
}

rm -rf "$TREE/smali_classes7"

echo "== 1/7 首页布局插「觅Ta」按钮 + 掏门禁"
python3 "$WS/patch/patch_layout.py" "$TREE/res/layout/home_page_grid.xml"
python3 "$WS/patch/patch_gates.py" "$TREE" | tail -3

echo "== 2/7 manifest：去壳桩 + 挂 provider"
python3 "$WS/patch/patch_manifest.py" "$TREE/AndroidManifest.xml" qx.Boot --flatten
python3 "$WS/patch/patch_manifest.py" "$TREE/AndroidManifest.xml" qx.Boot --flatten --check

echo "== 3/7 清掉壳层的 lib/资源"
rm -f "$TREE"/lib/*/libzprotect.so "$TREE"/assets/origin.apk "$TREE"/assets/libso.zip 2>/dev/null || true
ls "$TREE/assets/origin.apk" 2>/dev/null && echo "   !! assets/origin.apk 仍在" || echo "   已移除 libzprotect.so / assets/origin.apk"

echo "== 4/7 复用改版签名绕过 smali（bin/mt/signature + org/lsposed）"
rm -rf "$TREE/smali_classes6"
mkdir -p "$TREE/smali_classes6/bin/mt" "$TREE/smali_classes6/org"
cp -R "$MODSRC/smali_classes3/bin/mt/signature" "$TREE/smali_classes6/bin/mt/"
cp -R "$MODSRC/smali_classes3/org/lsposed" "$TREE/smali_classes6/org/"
echo "   $(find "$TREE/smali_classes6" -name '*.smali' | wc -l | tr -d ' ') smali"

echo "== 5/7 编译注入 dex（qx/*）"
SRC="$BUILD/classes"; rm -rf "$SRC" "$BUILD/dex"; mkdir -p "$SRC" "$BUILD/dex"
FLAT_SRC="$BUILD/qx-flat-source"; rm -rf "$FLAT_SRC"; mkdir -p "$FLAT_SRC/qx"
cp "$WS/patch/src/qx/Killer.java" "$WS/patch/src/qx/MitaEntry.java" "$FLAT_SRC/qx/"
sed '/ProbeHook\.install(ctx);/d' "$WS/patch/src/qx/Boot.java" > "$FLAT_SRC/qx/Boot.java"
javac -nowarn --release 8 -classpath "$AJAR" -d "$SRC" $(find "$FLAT_SRC" -name '*.java')
if [ -n "$R8" ] && [ -f "$R8" ]; then
  java -cp "$R8" com.android.tools.r8.D8 --min-api 21 --lib "$AJAR" --output "$BUILD/dex" \
    $(find "$SRC" -name '*.class') > "$BUILD/d8.log" 2>&1
else
  "$BT/d8" --min-api 21 --lib "$AJAR" --output "$BUILD/dex" \
    $(find "$SRC" -name '*.class') > "$BUILD/d8.log" 2>&1
fi
mv "$BUILD/dex/classes.dex" "$BUILD/classes7.dex"
"$BT/dexdump" -f "$BUILD/classes7.dex" > "$BUILD/classes7.header.txt"
if grep -a -q 'Lqx/ProbeHook;' "$BUILD/classes7.dex"; then
  echo "!! mita 构建误带 ProbeHook"
  exit 1
fi
echo "   $(wc -c < "$BUILD/classes7.dex") bytes"

echo "== 6/7 apktool 回编（几万 smali，慢）"
apktool b -p "$APKTOOL_FW" "$TREE" -o "$BUILD/unsigned.apk" > "$BUILD/apktool-b.log" 2>&1

echo "== 7/7 塞注入 dex（强制覆盖）+ 对齐 + 签名"
python3 - "$BUILD/unsigned.apk" "$BUILD/classes7.dex" "$BUILD/withdex.apk" <<'PY'
import sys, zipfile
src, dex, dst = sys.argv[1:4]
with open(dex, "rb") as stream:
    expected = stream.read()
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zout:
    for it in zin.infolist():
        if it.filename == "classes7.dex":
            continue
        zout.writestr(it, zin.read(it.filename))
    zout.write(dex, "classes7.dex")
with zipfile.ZipFile(dst) as z:
    names = z.namelist()
    dexes = sorted(n for n in names if n.startswith("classes") and n.endswith(".dex"))
    if names.count("classes7.dex") != 1 or z.read("classes7.dex") != expected:
        raise SystemExit("classes7.dex verification failed")
    print("   dex:", dexes, "| entries:", len(names))
PY
KS="$WS/patch/qx.keystore"
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -alias qx -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass qx123456 -keypass qx123456 -dname "CN=qx, OU=qx, O=qx, L=CN, S=CN, C=CN" >/dev/null 2>&1
mkdir -p "$OUT"
"$BT/zipalign" -f -p 4 "$BUILD/withdex.apk" "$BUILD/aligned.apk"
"$BT/zipalign" -c -p 4 "$BUILD/aligned.apk"
rm -f "$OUT/qx-454-mita.apk.idsig"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:qx123456 --key-pass pass:qx123456 \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT/qx-454-mita.apk" "$BUILD/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$OUT/qx-454-mita.apk" \
  > "$BUILD/apksigner-verify.txt"
head -8 "$BUILD/apksigner-verify.txt"
echo "== done: $OUT/qx-454-mita.apk $(wc -c < "$OUT/qx-454-mita.apk") bytes"
