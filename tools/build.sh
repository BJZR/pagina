#!/usr/bin/env bash
# Compilación manual de Página sin Gradle.
# Requiere: JDK 17, SDK de Android (android.jar), kotlinc, aapt2, d8, apksigner, zip.
#
# Ejemplo:
#   JAVA_HOME=/ruta/jdk17 ANDROID_HOME=/ruta/sdk ./tools/build.sh
#
# Variables opcionales:
#   VERSION_NAME=1.0.0  VERSION_CODE=1
#   OUT=dist            PAGINA_KEYSTORE / PAGINA_STORE_PASSWORD
#   PAGINA_KEY_ALIAS / PAGINA_KEY_PASSWORD
set -euo pipefail

cd "$(dirname "$0")/.."

VERSION_NAME="${VERSION_NAME:-1.0.0}"
VERSION_CODE="${VERSION_CODE:-1}"
OUT="${OUT:-dist}"
BUILD="build/manual"

# --- localizar herramientas -------------------------------------------------
if [ -n "${JAVA_HOME:-}" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi
for tool in java javac keytool; do
  command -v "$tool" >/dev/null || {
    echo "Falta $tool. Define JAVA_HOME con un JDK 17." >&2
    exit 1
  }
done

ANDROID_JAR="${ANDROID_JAR:-}"
if [ -z "$ANDROID_JAR" ] && [ -n "${ANDROID_HOME:-}" ]; then
  ANDROID_JAR="$(ls -1 "$ANDROID_HOME"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)"
fi
[ -n "$ANDROID_JAR" ] && [ -f "$ANDROID_JAR" ] || {
  echo "No encuentro android.jar. Define ANDROID_JAR o ANDROID_HOME." >&2
  exit 1
}

KOTLINC="${KOTLINC:-$(command -v kotlinc || true)}"
[ -x "$KOTLINC" ] || { echo "Falta kotlinc." >&2; exit 1; }
for tool in aapt2 d8 apksigner zip; do
  command -v "$tool" >/dev/null || { echo "Falta $tool." >&2; exit 1; }
done

KOTLIN_STDLIB="$(dirname "$KOTLINC")/../lib/kotlin-stdlib.jar"
[ -f "$KOTLIN_STDLIB" ] || KOTLIN_STDLIB="$(find "$(dirname "$KOTLINC")/.." -name 'kotlin-stdlib.jar' | head -1)"

echo "· android.jar : $ANDROID_JAR"
echo "· kotlinc     : $KOTLINC"

# --- recursos ---------------------------------------------------------------
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/res" "$BUILD/classes" "$BUILD/dex" "$OUT"

echo "· compilando recursos"
aapt2 compile --dir app/src/main/res -o "$BUILD/res/compiled.zip"

# El manifiesto de Gradle usa ${applicationId}; aapt2 manual necesita package.
sed -e 's|<manifest |<manifest package="dev.pagina.html" |' \
    -e 's|\${applicationId}|dev.pagina.html|g' \
    app/src/main/AndroidManifest.xml > "$BUILD/AndroidManifest.xml"

echo "· enlazando recursos"
aapt2 link -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$BUILD/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --auto-add-overlay \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  "$BUILD/res/compiled.zip"

# --- código -----------------------------------------------------------------
echo "· compilando R.java"
javac -source 17 -target 17 -nowarn -classpath "$ANDROID_JAR" \
  -d "$BUILD/classes" "$BUILD/gen/dev/pagina/html/R.java"

echo "· compilando Kotlin"
# shellcheck disable=SC2046
"$KOTLINC" -no-stdlib -classpath "$ANDROID_JAR:$BUILD/classes" \
  -jvm-target 17 -d "$BUILD/classes" \
  $(find app/src/main/java -name '*.kt')

echo "· generando DEX"
d8 --min-api 26 --lib "$ANDROID_JAR" --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name '*.class') "$KOTLIN_STDLIB"

# --- empaquetar y firmar ----------------------------------------------------
cp "$BUILD/base.apk" "$BUILD/unsigned.apk"
( cd "$BUILD/dex" && zip -q ../unsigned.apk classes.dex )

KEYSTORE="${PAGINA_KEYSTORE:-$HOME/.pagina/debug.jks}"
STORE_PASS="${PAGINA_STORE_PASSWORD:-pagina-debug}"
KEY_ALIAS="${PAGINA_KEY_ALIAS:-pagina}"
KEY_PASS="${PAGINA_KEY_PASSWORD:-$STORE_PASS}"

if [ ! -f "$KEYSTORE" ]; then
  echo "· creando keystore de desarrollo en $KEYSTORE"
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" \
    -storepass "$STORE_PASS" -keypass "$KEY_PASS" \
    -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Pagina, OU=Android, O=Pagina, L=Local, ST=Local, C=ES" >/dev/null
fi

APK="$OUT/pagina-$VERSION_NAME.apk"
echo "· firmando"
apksigner sign --ks "$KEYSTORE" \
  --ks-pass "pass:$STORE_PASS" --key-pass "pass:$KEY_PASS" \
  --ks-key-alias "$KEY_ALIAS" \
  --out "$APK" "$BUILD/unsigned.apk"

apksigner verify "$APK"
echo
echo "APK: $APK ($(du -h "$APK" | cut -f1))"
