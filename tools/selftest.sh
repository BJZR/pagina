#!/usr/bin/env bash
# Prueba el núcleo (servidor, inspector, MIME, ZIP) en la JVM, sin emulador.
set -euo pipefail

cd "$(dirname "$0")/.."

if [ -n "${JAVA_HOME:-}" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi

ANDROID_JAR="${ANDROID_JAR:-}"
if [ -z "$ANDROID_JAR" ] && [ -n "${ANDROID_HOME:-}" ]; then
  ANDROID_JAR="$(ls -1 "$ANDROID_HOME"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)"
fi
[ -n "$ANDROID_JAR" ] || { echo "Define ANDROID_JAR o ANDROID_HOME." >&2; exit 1; }

KOTLINC="${KOTLINC:-$(command -v kotlinc || true)}"
KOTLIN_STDLIB="$(dirname "$KOTLINC")/../lib/kotlin-stdlib.jar"
[ -f "$KOTLIN_STDLIB" ] || KOTLIN_STDLIB="$(find "$(dirname "$KOTLINC")/.." -name 'kotlin-stdlib.jar' | head -1)"

OUT=build/selftest
rm -rf "$OUT"
mkdir -p "$OUT/classes"

"$KOTLINC" -classpath "$ANDROID_JAR" -d "$OUT/classes" \
  app/src/main/java/dev/pagina/html/core/Archives.kt \
  app/src/main/java/dev/pagina/html/core/Inspector.kt \
  app/src/main/java/dev/pagina/html/core/LocalServer.kt \
  app/src/main/java/dev/pagina/html/core/Mime.kt \
  app/src/main/java/dev/pagina/html/core/WebRoot.kt \
  tools/selftest/SelfTest.kt

java -cp "$OUT/classes:$KOTLIN_STDLIB:$ANDROID_JAR" selftest.SelfTestKt
