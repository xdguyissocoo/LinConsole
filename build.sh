#!/data/user/0/ai.antigem/files/usr/bin/bash
set -euo pipefail
cd "$(dirname "$0")"

JAVAC="${JAVAC:-/data/user/0/ai.antigem/files/usr/bin/javac}"
JAR="${JAR:-/data/user/0/ai.antigem/files/usr/bin/jar}"
ZIP="${ZIP:-/data/user/0/ai.antigem/files/usr/bin/zip}"

echo "==> Building shared core + Linux desktop console"
rm -rf core/build desktop/build/classes
mkdir -p desktop/build/classes desktop/dist release
find core/src desktop/src -name "*.java" > desktop/build/sources.txt
"$JAVAC" -source 1.8 -target 1.8 -d desktop/build/classes @desktop/build/sources.txt
cp desktop/manifest.mf desktop/build/manifest.mf
"$JAR" cfm desktop/dist/LinConsole-Desktop.jar desktop/build/manifest.mf -C desktop/build/classes .
cp desktop/dist/LinConsole-Desktop.jar release/LinConsole-Desktop.jar

echo "==> Building native Android controller APK (LinConsole Remote)"
(cd android && bash build.sh)

echo "==> Building native phone-only game APK (LinConsole Mobile)"
(cd mobile && bash build.sh)

echo "==> Packaging Linux release ZIP"
STAGE=/data/user/0/ai.antigem/files/usr/tmp/linconsole-stage
rm -rf "$STAGE"
mkdir -p "$STAGE"
cp desktop/dist/LinConsole-Desktop.jar "$STAGE/"
cp desktop/run-linconsole.sh "$STAGE/"
cp desktop/LinConsole.desktop "$STAGE/"
cp desktop/README-Linux.txt "$STAGE/"
cp LinConsole-Android.apk "$STAGE/"
cp LinConsole-Mobile.apk "$STAGE/"
cp INSTALL.md "$STAGE/"
chmod +x "$STAGE/run-linconsole.sh"
rm -f LinConsole-Linux.zip
(cd "$STAGE" && "$ZIP" -q -r "$OLDPWD/LinConsole-Linux.zip" .)
cp LinConsole-Linux.zip release/LinConsole-Linux.zip

echo "==> Packaging source archive"
SRCSTAGE=/data/user/0/ai.antigem/files/usr/tmp/linconsole-src
rm -rf "$SRCSTAGE"
mkdir -p "$SRCSTAGE/desktop" "$SRCSTAGE/android" "$SRCSTAGE/mobile"
cp -r core "$SRCSTAGE/"
cp -r desktop/src desktop/manifest.mf desktop/run-linconsole.sh desktop/LinConsole.desktop desktop/README-Linux.txt "$SRCSTAGE/desktop/"
cp -r android/src android/res android/AndroidManifest.xml android/build.sh "$SRCSTAGE/android/"
cp -r mobile/src mobile/res mobile/AndroidManifest.xml mobile/build.sh "$SRCSTAGE/mobile/"
cp build.sh README.md INSTALL.md LICENSE "$SRCSTAGE/"
rm -f release/LinConsole-Source.zip
(cd "$SRCSTAGE" && "$ZIP" -q -r "$OLDPWD/release/LinConsole-Source.zip" .)

echo "==> Release files"
ls -lh release/
