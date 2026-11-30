#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 ]]; then
    echo "Usage: bash mita-network/build.sh /path/to/android.jar /path/to/output.aar" >&2
    exit 2
fi

module="$(cd "$(dirname "$0")" && pwd)"
android_jar="$1"
output="$2"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/tests"

java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -Xlint:all,-options -Werror \
    -classpath "$android_jar" -d "$work/classes" "$module"/src/qx/mita/*.java
java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -Xlint:all,-options -Werror \
    -classpath "$work/classes" -d "$work/tests" "$module"/test/qx/mita/*.java
java -classpath "$work/classes:$work/tests" qx.mita.CourseNetworkSmoke

java -m jdk.jartool/sun.tools.jar.Main --create --file "$work/classes.jar" \
    -C "$work/classes" .
java -m jdk.jartool/sun.tools.jar.Main --create --file "$work/library.aar" --no-manifest \
    -C "$module" AndroidManifest.xml -C "$work" classes.jar
mkdir -p "$(dirname "$output")"
cp "$work/library.aar" "$output"
echo "$output"
