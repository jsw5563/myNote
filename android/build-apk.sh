#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
APP_MAIN="$SCRIPT_DIR/app/src/main"
BUILD_DIR="$SCRIPT_DIR/build"
OUT_APK="$BUILD_DIR/MyNote.apk"

ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
PLATFORM_JAR=""
for api in 35 34 36; do
  if [ -f "$ANDROID_SDK/platforms/android-$api/android.jar" ]; then
    PLATFORM_JAR="$ANDROID_SDK/platforms/android-$api/android.jar"
    break
  fi
done
if [ -z "$PLATFORM_JAR" ]; then
  PLATFORM_JAR="$(find "$ANDROID_SDK/platforms" -maxdepth 2 -name android.jar | sort -V | tail -n 1)"
fi

BUILD_TOOLS_DIR="$(find "$ANDROID_SDK/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"
if [ -z "$PLATFORM_JAR" ] || [ -z "$BUILD_TOOLS_DIR" ]; then
  echo "Android SDK platform or build-tools not found under $ANDROID_SDK" >&2
  exit 1
fi

AAPT2="$BUILD_TOOLS_DIR/aapt2"
D8="$BUILD_TOOLS_DIR/d8"
ZIPALIGN="$BUILD_TOOLS_DIR/zipalign"
APKSIGNER="$BUILD_TOOLS_DIR/apksigner"

echo "Using Android platform: $PLATFORM_JAR"
echo "Using Build Tools: $BUILD_TOOLS_DIR"

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/compiled_res" "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$BUILD_DIR/assets/www"

# Sync latest root web app assets into APK assets/www/
for f in index.html manifest.json icon-192.png icon-512.png favicon.png apple-touch-icon.png; do
  if [ -f "$ROOT_DIR/$f" ]; then
    cp "$ROOT_DIR/$f" "$BUILD_DIR/assets/www/$f"
  fi
done

# 1. Compile resources with aapt2
"$AAPT2" compile --dir "$APP_MAIN/res" -o "$BUILD_DIR/res.zip"

# 2. Link resources & generate R.java + base APK with assets
"$AAPT2" link \
  -I "$PLATFORM_JAR" \
  --manifest "$APP_MAIN/AndroidManifest.xml" \
  -A "$BUILD_DIR/assets" \
  -R "$BUILD_DIR/res.zip" \
  --java "$BUILD_DIR/gen" \
  --auto-add-overlay \
  -o "$BUILD_DIR/unaligned.apk"

# 3. Compile Java sources (App + generated R.java)
JAVA_FILES=()
while IFS= read -r jf; do
  JAVA_FILES+=("$jf")
done < <(find "$APP_MAIN/java" "$BUILD_DIR/gen" -name "*.java")

javac \
  --release 11 \
  -encoding UTF-8 \
  -classpath "$PLATFORM_JAR" \
  -d "$BUILD_DIR/classes" \
  "${JAVA_FILES[@]}"

# 4. Convert .class files to classes.dex with d8
CLASS_FILES=()
while IFS= read -r cf; do
  CLASS_FILES+=("$cf")
done < <(find "$BUILD_DIR/classes" -name "*.class")

"$D8" \
  --min-api 26 \
  --lib "$PLATFORM_JAR" \
  --output "$BUILD_DIR/dex" \
  "${CLASS_FILES[@]}"

# 5. Add classes.dex into APK
(cd "$BUILD_DIR/dex" && zip -q -u "$BUILD_DIR/unaligned.apk" classes.dex)

# 6. Align APK
"$ZIPALIGN" -f -p 4 "$BUILD_DIR/unaligned.apk" "$BUILD_DIR/aligned.apk"

# 7. Sign APK with consistent debug keystore so updates preserve user data
KEYSTORE="$SCRIPT_DIR/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android \
    -alias androiddebugkey \
    -keypass android \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=MyNote Debug,O=MyNote,C=KR"
fi

"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias androiddebugkey \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$OUT_APK" \
  "$BUILD_DIR/aligned.apk"

"$APKSIGNER" verify "$OUT_APK"
echo "Built and verified APK: $OUT_APK ($(stat -c%s "$OUT_APK") bytes)"
