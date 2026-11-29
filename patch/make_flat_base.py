#!/usr/bin/env python3
"""Create the de-shelled base APK used by the real 2.6.454 build.

The official APK contributes resources, assets and native libraries. Its DEX
files, zprotect payload and old signatures are removed, then the recovered
plain DEX files are written in their place.

Usage:
    make_flat_base.py <official.apk> <plain-dir> <output.apk>
"""

import hashlib
import os
import re
import sys
import zipfile


DEX_NAME = re.compile(r"^classes(?:[2-9]|[1-9][0-9]+)?\.dex$")
PAYLOAD_PATHS = {
    "assets/origin.apk",
    "assets/libso.zip",
    "lib/arm64-v8a/libzprotect.so",
    "lib/armeabi-v7a/libzprotect.so",
    "lib/armeabi/libzprotect.so",
}
PLAIN_DEX = ("classes.dex", "classes2.dex", "classes3.dex", "classes4.dex", "classes5.dex")


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main(argv):
    if len(argv) != 4:
        raise SystemExit(__doc__)
    source, plain_dir, output = argv[1:]
    missing = [name for name in PLAIN_DEX if not os.path.isfile(os.path.join(plain_dir, name))]
    if missing:
        raise SystemExit("missing plain DEX: " + ", ".join(missing))

    with zipfile.ZipFile(source) as zin, zipfile.ZipFile(
        output, "w", zipfile.ZIP_DEFLATED
    ) as zout:
        for item in zin.infolist():
            name = item.filename
            if DEX_NAME.fullmatch(name) or name in PAYLOAD_PATHS or name.startswith("META-INF/"):
                continue
            zout.writestr(item, zin.read(name))

        for name in PLAIN_DEX:
            path = os.path.join(plain_dir, name)
            zout.write(path, name)
            print(f"plain {name}: {os.path.getsize(path)} bytes sha256={sha256(path)}")

    with zipfile.ZipFile(output) as check:
        names = check.namelist()
        duplicates = sorted({name for name in names if names.count(name) > 1})
        if duplicates:
            raise SystemExit("duplicate ZIP entries: " + ", ".join(duplicates))
        leaked = [
            string
            for string in names
            if string in PAYLOAD_PATHS or (DEX_NAME.fullmatch(string) and string not in PLAIN_DEX)
        ]
        if leaked:
            raise SystemExit("shell payload still present: " + ", ".join(sorted(leaked)))
        for name in PLAIN_DEX:
            with open(os.path.join(plain_dir, name), "rb") as stream:
                expected = stream.read()
            if check.read(name) != expected:
                raise SystemExit(f"{name} differs from the plain DEX source")

    print(f"flat base: {output} ({os.path.getsize(output)} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
