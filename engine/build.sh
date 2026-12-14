#!/bin/sh
# 构建 engine.dex（需要联网下载 R8）
# 用法：sh build.sh
set -e

WORKDIR=$(cd "$(dirname "$0")" && pwd)
MODULE_BIN="$WORKDIR/../module/bin"
R8_JAR="$WORKDIR/r8.jar"
R8_VERSION="9.6.1"
R8_URL="https://dl.google.com/dl/android/maven2/com/android/tools/r8/$R8_VERSION/r8-$R8_VERSION.jar"

mkdir -p "$WORKDIR/classes" "$WORKDIR/dex"

if [ ! -f "$R8_JAR" ]; then
  echo "downloading r8 $R8_VERSION ..."
  curl -fsSL -o "$R8_JAR" "$R8_URL"
fi

javac --release 8 -encoding UTF-8 -Xlint:-options -d "$WORKDIR/classes" "$WORKDIR/Engine.java"
java -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 33 --output "$WORKDIR/dex" "$WORKDIR/classes/com/turboims/engine/Engine.class"

cp -f "$WORKDIR/dex/classes.dex" "$MODULE_BIN/engine.dex"
echo "built: $MODULE_BIN/engine.dex"
