#!/usr/bin/env bash
# 喜鹊 · 2.6.454「榨干Ta + 离线课表」探测整合版：
#   从 官方最新版.apk + analysis/latest/unpacked/plain/classes{,2,3,4,5}.dex 从零构建（或复用 QX_TREE）
#   + 掏觅Ta门禁（patch_gates.py）
#   + Ta的课表课程详情复用同学列表（patch_roster.py）
#   + 原生首页/周课表缓存与零等待冷启（patch_smali.py，必需）
#   + 首页「觅Ta」入口按钮（patch_layout.py）
#   + qx/* 注入层（ProbeActivity / ProbeHook / TimetableHooks / OwnTimetableStore）
# 产物：patch/out/qx-454-probe-roster.apk（同步输出至 patch/out/qx-454-probe.apk）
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
  # build-tools 33.0.2 d8 (R8 3.3.20) 对 JDK 21 编译匿名内部类生成的 MethodParameters 会 NPE，优先选用 JDK 17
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

TREE="${QX_TREE:-/tmp/qx_build/flat}"
BUILD="${QX_BUILD:-/tmp/qx_build/build-probe}"
APKTOOL_FW="${QX_APKTOOL_FW:-/tmp/qx_build/fw}"
OUT="${QX_OUT:-$WS/patch/out}"
MODSRC="$WS/analysis/modified/apktool"
PLAIN="$WS/analysis/latest/unpacked/plain"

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
for required in \
  "$WS/patch/patch_gates.py" \
  "$WS/patch/patch_roster.py" \
  "$WS/patch/patch_layout.py" \
  "$WS/patch/patch_manifest.py" \
  "$WS/patch/patch_smali.py" \
  "$WS/patch/src/qx/TimetableHooks.java" \
  "$WS/patch/src/qx/MitaNetworkActivity.java" \
  "$WS/mita-network/src/qx/mita/CourseNetwork.java" \
  "$WS/mita-network/src/qx/mita/MitaNetworkView.java"; do
  [ -f "$required" ] || { echo "!! 缺少构建必需文件: $required"; exit 1; }
done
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
  echo "== 0/8 从 最新版.apk + plain dex 从零解包到 $TREE"
  rm -rf "$TREE"
  BASE_FLAT="$BUILD/base_flat.apk"
  python3 "$WS/patch/make_flat_base.py" "$WS/最新版.apk" "$PLAIN" "$BASE_FLAT"
  apktool d -f -p "$APKTOOL_FW" -o "$TREE" "$BASE_FLAT" > "$BUILD/apktool-d.log" 2>&1
fi
[ -f "$TREE/AndroidManifest.xml" ] && [ -d "$TREE/res" ] || {
  echo "!! apktool 解包树不完整: $TREE"
  exit 1
}

# 防止重编已有 tree 时 apktool 把旧 smali_classes7 编进 apk 导致覆盖失败
rm -rf "$TREE/smali_classes7"

echo "== 1/8 smali 补丁 + 布局/资源（幂等）"
python3 "$WS/patch/patch_layout.py" "$TREE/res/layout/home_page_grid.xml"
python3 "$WS/patch/patch_gates.py" "$TREE" | tail -3
python3 "$WS/patch/patch_roster.py" "$TREE"
python3 "$WS/patch/patch_smali.py" "$TREE"
python3 "$WS/patch/patch_roster.py" --check "$TREE"

echo "== 2/8 manifest：Application + provider + ProbeActivity"
python3 "$WS/patch/patch_manifest.py" "$TREE/AndroidManifest.xml" qx.Boot \
  --flatten --probe
python3 "$WS/patch/patch_manifest.py" "$TREE/AndroidManifest.xml" qx.Boot \
  --flatten --probe --check

# 仅调试：把觅Ta 查找页临时置为 exported，好在非 root 的模拟器上用 shell 直起（QX_DEBUG_EXPORT=1）
if [ "${QX_DEBUG_EXPORT:-0}" = "1" ]; then
  python3 - "$TREE/AndroidManifest.xml" <<'PYEOF'
import io, re, sys

path = sys.argv[1]
name = "com.kingosoft.activity_kb_common.ui.activity.new_wdjx.new_kebiao.MitaNew2Activity"
text = io.open(path, encoding="utf-8").read()
pattern = re.compile(r'<activity\b[^>]*?android:name="' + re.escape(name) + r'"[^>]*?>', re.S)


def flip(match):
    block = match.group(0)
    if 'android:exported="false"' in block:
        return block.replace('android:exported="false"', 'android:exported="true"', 1)
    if 'android:exported=' not in block:
        return block.replace("<activity", '<activity android:exported="true"', 1)
    return block


text, count = pattern.subn(flip, text)
io.open(path, "w", encoding="utf-8").write(text)
print("   debug: MitaNew2Activity exported=true (matches=%d)" % count)
PYEOF
fi

echo "== 3/8 清壳层 lib/资源"
rm -f "$TREE"/lib/*/libzprotect.so "$TREE"/assets/origin.apk "$TREE"/assets/libso.zip 2>/dev/null || true

echo "== 4/8 复用改版签名绕过 smali"
rm -rf "$TREE/smali_classes6"
mkdir -p "$TREE/smali_classes6/bin/mt" "$TREE/smali_classes6/org"
cp -R "$MODSRC/smali_classes3/bin/mt/signature" "$TREE/smali_classes6/bin/mt/"
cp -R "$MODSRC/smali_classes3/org/lsposed" "$TREE/smali_classes6/org/"
echo "   $(find "$TREE/smali_classes6" -name '*.smali' | wc -l | tr -d ' ') smali"

echo "== 5/8 编译桩（javac 读不了 dex，仅编译期用）"
STUB="$BUILD/stubs"; rm -rf "$STUB"; mkdir -p "$STUB"
javac -nowarn --release 8 -classpath "$AJAR" -d "$STUB" $(find "$WS/patch/stubs" -name '*.java')

echo "== 6/8 编译注入 dex（qx/* + qx/mita/*）"
SRC="$BUILD/classes"; rm -rf "$SRC" "$BUILD/dex"; mkdir -p "$SRC" "$BUILD/dex"
javac -nowarn --release 8 -classpath "$AJAR:$STUB" -d "$SRC" \
  $(find "$WS/patch/src/qx" -name '*.java' | grep -v -e '/BootDump.java' -e '/Dumper.java' -e '/Smoke.java') \
  $(find "$WS/mita-network/src/qx/mita" -name '*.java')
if [ -n "$R8" ] && [ -f "$R8" ]; then
  java -cp "$R8" com.android.tools.r8.D8 --min-api 21 --lib "$AJAR" --output "$BUILD/dex" \
    --classpath "$STUB" $(find "$SRC" -name '*.class') > "$BUILD/d8.log" 2>&1
else
  "$BT/d8" --min-api 21 --lib "$AJAR" --output "$BUILD/dex" \
    --classpath "$STUB" $(find "$SRC" -name '*.class') > "$BUILD/d8.log" 2>&1
fi
mv "$BUILD/dex/classes.dex" "$BUILD/classes7.dex"
"$BT/dexdump" -f "$BUILD/classes7.dex" > "$BUILD/classes7.header.txt"
grep -a -q 'Lqx/TimetableHooks;' "$BUILD/classes7.dex" || {
  echo "!! classes7.dex 未包含 qx.TimetableHooks"
  exit 1
}
grep -a -q 'Lqx/MitaNetworkActivity;' "$BUILD/classes7.dex" || {
  echo "!! classes7.dex 未包含 qx.MitaNetworkActivity"
  exit 1
}
grep -a -q 'Lqx/mita/MitaNetworkView;' "$BUILD/classes7.dex" || {
  echo "!! classes7.dex 未包含 qx.mita.MitaNetworkView"
  exit 1
}
echo "   classes7.dex $(wc -c < "$BUILD/classes7.dex") bytes"

echo "== 7/8 apktool 回编（慢）"
apktool b -p "$APKTOOL_FW" "$TREE" -o "$BUILD/unsigned.apk" > "$BUILD/apktool-b.log" 2>&1

echo "== 8/8 塞注入 dex（强制覆盖）+ 对齐 + 签名"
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
rm -f "$OUT/qx-454-probe-roster.apk.idsig" "$OUT/qx-454-probe.apk.idsig"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:qx123456 --key-pass pass:qx123456 \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT/qx-454-probe-roster.apk" "$BUILD/aligned.apk"
cp -f "$OUT/qx-454-probe-roster.apk" "$OUT/qx-454-probe.apk"
[ -f "$OUT/qx-454-probe-roster.apk.idsig" ] && cp -f "$OUT/qx-454-probe-roster.apk.idsig" "$OUT/qx-454-probe.apk.idsig" || true
"$BT/apksigner" verify --verbose --print-certs "$OUT/qx-454-probe-roster.apk" \
  > "$BUILD/apksigner-verify.txt"
head -8 "$BUILD/apksigner-verify.txt"
echo "== done: $OUT/qx-454-probe-roster.apk $(wc -c < "$OUT/qx-454-probe-roster.apk") bytes"
