#!/usr/bin/env python3
"""往解包树的 res/ 幂等写入离线课表快捷方式资源与字符串（不影响既有 17,454 个 R 常量）。

用法:
    patch_resources.py <res_dir>
    patch_resources.py --check <res_dir>
"""
import os
import re
import shutil
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
SHORTCUTS_SRC = os.path.join(SCRIPT_DIR, "res", "xml", "shortcuts.xml")

STRINGS = [
    ("offline_kb_short", "离线课表"),
    ("offline_kb_long", "离线课表（秒开）"),
]


def ensure_strings(strings_xml, check=False):
    with open(strings_xml, encoding="utf-8") as f:
        text = f.read()

    updated = text
    for name, value in STRINGS:
        item = f'    <string name="{name}">{value}</string>\n'
        pat = re.compile(rf'^[ \t]*<string\b[^>]*name="{re.escape(name)}"[^>]*>.*?</string>\s*\n?', re.M)
        if pat.search(updated):
            updated = pat.sub(item, updated, count=1)
        else:
            end = updated.rfind("</resources>")
            if end < 0:
                raise SystemExit(f"resources: </resources> not found in {strings_xml}")
            updated = updated[:end] + item + updated[end:]

    if check:
        return updated == text
    if updated != text:
        with open(strings_xml, "w", encoding="utf-8") as f:
            f.write(updated)
    return True


def main(argv):
    args = [a for a in argv[1:] if a != "--check"]
    check = len(args) != len(argv) - 1
    if len(args) != 1:
        raise SystemExit(__doc__)

    res_dir = args[0].rstrip("/")
    shortcuts_dst = os.path.join(res_dir, "xml", "shortcuts.xml")
    strings_xml = os.path.join(res_dir, "values", "strings.xml")

    if not os.path.exists(SHORTCUTS_SRC):
        raise SystemExit(f"missing template: {SHORTCUTS_SRC}")

    if check:
        ok_xml = (
            os.path.exists(shortcuts_dst)
            and open(shortcuts_dst, "rb").read() == open(SHORTCUTS_SRC, "rb").read()
        )
        ok_str = os.path.exists(strings_xml) and ensure_strings(strings_xml, check=True)
        print(("OK" if (ok_xml and ok_str) else "MISSING") + ": " + res_dir)
        return 0 if (ok_xml and ok_str) else 1

    os.makedirs(os.path.dirname(shortcuts_dst), exist_ok=True)
    shutil.copyfile(SHORTCUTS_SRC, shortcuts_dst)
    ensure_strings(strings_xml, check=False)
    print("resources: patched ->", res_dir)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
