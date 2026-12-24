#!/data/user/0/ai.antigem/files/usr/bin/bash
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR="${ANDROID_JAR:-/data/user/0/ai.antigem/files/usr/tmp/android-33.jar}"
AAPT2="${AAPT2:-/data/user/0/ai.antigem/files/usr/bin/aapt2}"
JAVAC="${JAVAC:-/data/user/0/ai.antigem/files/usr/bin/javac}"
D8="${D8:-/data/user/0/ai.antigem/files/usr/bin/d8}"
APKSIGNER="${APKSIGNER:-/data/user/0/ai.antigem/files/usr/bin/apksigner}"
ZIPALIGN="${ZIPALIGN:-/data/user/0/ai.antigem/files/usr/bin/zipalign}"
KEYTOOL="${KEYTOOL:-/data/user/0/ai.antigem/files/usr/bin/keytool}"

BUILD=build
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/apk" "$BUILD/obj"

KS_PASS="linconsole2026"
KEY_PASS="linconsole2026"
KEY_ALIAS="linconsole"
KEYSTORE="keystore/linconsole-release.jks"
if [ ! -f "$KEYSTORE" ]; then
  echo "==> Generating release signing key"
  "$KEYTOOL" -genkeypair -v -keystore "$KEYSTORE" -alias "$KEY_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KEY_PASS" \
    -dname "CN=LinConsole, OU=Games, O=LinConsole, L=Local, S=Local, C=US" >/dev/null 2>&1
fi

echo "==> Compile Android resources"
"$AAPT2" compile --dir res -o "$BUILD/res.zip"

echo "==> Link resources and manifest"
"$AAPT2" link -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java "$BUILD/gen" \
  -o "$BUILD/apk/base.apk" \
  "$BUILD/res.zip"

echo "==> Compile Java"
find src "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
"$JAVAC" -source 1.8 -target 1.8 -classpath "$ANDROID_JAR" -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "==> Dex"
find "$BUILD/classes" -name "*.class" > "$BUILD/classes.txt"
"$D8" --lib "$ANDROID_JAR" --min-api 21 --output "$BUILD/apk" @"$BUILD/classes.txt"

echo "==> Package APK"
cp "$BUILD/apk/base.apk" "$BUILD/apk/linconsole-unaligned.apk"
(cd "$BUILD/apk" && zip -q -u linconsole-unaligned.apk classes.dex)

if [ -x "$ZIPALIGN" ]; then
  "$ZIPALIGN" -f 4 "$BUILD/apk/linconsole-unaligned.apk" "$BUILD/apk/linconsole-unsigned.apk"
else
  cp "$BUILD/apk/linconsole-unaligned.apk" "$BUILD/apk/linconsole-unsigned.apk"
fi

echo "==> Sign APK"
"$APKSIGNER" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KEY_PASS" --ks-key-alias "$KEY_ALIAS" \
  --out "$BUILD/LinConsole-Android.apk" "$BUILD/apk/linconsole-unsigned.apk"

"$APKSIGNER" verify --verbose "$BUILD/LinConsole-Android.apk" | head -8
cp "$BUILD/LinConsole-Android.apk" ../LinConsole-Android.apk
mkdir -p ../release
cp "$BUILD/LinConsole-Android.apk" ../release/LinConsole-Android.apk
echo "==> Done: $(pwd)/$BUILD/LinConsole-Android.apk"
ls -lh "$BUILD/LinConsole-Android.apk"
