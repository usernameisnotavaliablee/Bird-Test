#!/usr/bin/env python3
"""幂等修补 AndroidManifest.xml（属性顺序无关、自动去重）：
  - 始终保证 qx.<Provider>（authorities=com.kingosoft.activity_kb_common.qxdump）唯一存在；
  - --flatten：将壳入口 com.nesun.stub.ZAP 改为 com.kingosoft.activity_kb_common.BaseApplication；
  - --probe：保证 qx.ProbeActivity 唯一声明（exported=false）；
  - --offline-timetable：保证 qx.OfflineTimetableActivity 唯一声明（exported=true, singleTop）
    并在启动页 LogoImageActivity 内唯一注入 android.app.shortcuts -> @xml/shortcuts。

用法:
    patch_manifest.py <AndroidManifest.xml> [provider_cls] [--flatten] [--probe] [--offline-timetable] [--check]
"""
import re
import sys

AUTHORITY = "com.kingosoft.activity_kb_common.qxdump"
ZAP_CLS = "com.nesun.stub.ZAP"
BASE_APP = "com.kingosoft.activity_kb_common.BaseApplication"
LOGO_CLS = "com.kingosoft.activity_kb_common.LogoImageActivity"

PROVIDER_TMPL = (
    '        <provider android:name="{cls}" '
    'android:authorities="' + AUTHORITY + '" '
    'android:exported="false" />\n'
)
PROBE_ACT = (
    '        <activity android:name="qx.ProbeActivity" '
    'android:exported="false" android:excludeFromRecents="true" '
    'android:theme="@android:style/Theme.DeviceDefault.Dialog" />\n'
)
OFFLINE_ACT = (
    '        <activity android:name="qx.OfflineTimetableActivity" '
    'android:exported="true" android:launchMode="singleTop" '
    'android:theme="@android:style/Theme.DeviceDefault.Light.NoActionBar" />\n'
)
SHORTCUT_META = (
    '            <meta-data android:name="android.app.shortcuts" '
    'android:resource="@xml/shortcuts" />\n'
)

PROVIDER_PAT = re.compile(
    r'[ \t]*<provider\b[^>]*?(?:/>|>.*?</provider>)[ \t]*(?:\r?\n)?',
    re.S,
)
ATTR_PAT = re.compile(r'\b(android:name|android:authorities)\s*=\s*"([^"]*)"')


def find_qx_providers(text):
    """按属性语义查找 qx provider，不依赖 apktool 的属性排序。"""
    found = []
    for m in PROVIDER_PAT.finditer(text):
        opening = re.search(r"<provider\b[^>]*>", m.group(0), re.S)
        if not opening:
            continue
        attrs = dict(ATTR_PAT.findall(opening.group(0)))
        name = attrs.get("android:name", "")
        authority = attrs.get("android:authorities", "")
        if authority == AUTHORITY or name.startswith("qx."):
            found.append((m, name, authority))
    return found


def strip_qx_providers(text):
    """删除全部语义匹配的 qx provider，避免属性排序变化后重复声明。"""
    found = find_qx_providers(text)
    for m, _, _ in reversed(found):
        text = text[:m.start()] + text[m.end():]
    return text, len(found)


def strip_activity(text, cls_name):
    pat = re.compile(
        r'[ \t]*<activity\b[^>]*android:name="' + re.escape(cls_name)
        + r'"[^>]*(?:/>|>.*?</activity>)[ \t]*(?:\r?\n)?',
        re.S,
    )
    return pat.sub("", text), len(pat.findall(text))


def insert_before_app_end(text, snippet):
    m = re.search(r"^([ \t]*)</application>", text, re.M)
    if not m:
        raise SystemExit("manifest: </application> not found")
    return text[:m.start()] + snippet + text[m.start():]


def ensure_logo_shortcut_meta(text):
    logo_pat = re.compile(
        r'(<activity\b[^>]*android:name="' + re.escape(LOGO_CLS) + r'"[^>]*>)(.*?)(</activity>)',
        re.S,
    )
    m = logo_pat.search(text)
    if not m:
        raise SystemExit(f"manifest: {LOGO_CLS} block not found")
    body = re.sub(
        r'[ \t]*<meta-data\b[^>]*android:name="android\.app\.shortcuts"[^>]*(?:/>|>.*?</meta-data>)[ \t]*(?:\r?\n)?',
        "",
        m.group(2),
        flags=re.S,
    )
    body = body.rstrip(" \t\r\n") + "\n"
    body += SHORTCUT_META + "        "
    return text[:m.start()] + m.group(1) + body + m.group(3) + text[m.end():]


def main(argv):
    flags = {a for a in argv[1:] if a.startswith("--")}
    pos = [a for a in argv[1:] if not a.startswith("--")]
    if not pos or len(pos) > 2:
        raise SystemExit(__doc__)

    path = pos[0]
    provider_cls = pos[1] if len(pos) > 1 else "qx.Boot"
    flatten = "--flatten" in flags
    probe = "--probe" in flags
    offline = "--offline-timetable" in flags
    check = "--check" in flags

    with open(path, encoding="utf-8") as f:
        s = f.read()

    if check:
        prov_matches = find_qx_providers(s)
        ok = (
            len(prov_matches) == 1
            and prov_matches[0][1] == provider_cls
            and prov_matches[0][2] == AUTHORITY
        )
        if flatten:
            ok = ok and (ZAP_CLS not in s) and (f'android:name="{BASE_APP}"' in s)
        if probe:
            _, cnt = strip_activity(s, "qx.ProbeActivity")
            ok = ok and cnt == 1
        if offline:
            _, cnt = strip_activity(s, "qx.OfflineTimetableActivity")
            m = re.search(
                r'<activity\b[^>]*android:name="' + re.escape(LOGO_CLS) + r'"[^>]*>(.*?)</activity>',
                s,
                re.S,
            )
            meta_cnt = len(re.findall(r'android:name="android\.app\.shortcuts"', m.group(1))) if m else 0
            ok = ok and cnt == 1 and meta_cnt == 1
        print(("OK" if ok else "INVALID") + ": " + path)
        return 0 if ok else 1

    if flatten and ZAP_CLS in s:
        s = s.replace(f'android:name="{ZAP_CLS}"', f'android:name="{BASE_APP}"')
        print("manifest: application ->", BASE_APP)

    s, removed = strip_qx_providers(s)
    s = insert_before_app_end(s, PROVIDER_TMPL.format(cls=provider_cls))
    print(f"manifest: provider -> {provider_cls} (replaced {removed})")

    if probe:
        s, _ = strip_activity(s, "qx.ProbeActivity")
        s = insert_before_app_end(s, PROBE_ACT)
        print("manifest: activity -> qx.ProbeActivity")

    if offline:
        s, _ = strip_activity(s, "qx.OfflineTimetableActivity")
        s = insert_before_app_end(s, OFFLINE_ACT)
        s = ensure_logo_shortcut_meta(s)
        print("manifest: activity -> qx.OfflineTimetableActivity + @xml/shortcuts")

    with open(path, "w", encoding="utf-8") as f:
        f.write(s)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
