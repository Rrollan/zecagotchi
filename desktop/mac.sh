#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
./gradlew -p desktop bundle
OUT=${1:-desktop/build/mac}
mkdir -p "$OUT"
assets=desktop/build/Pip.iconset
mkdir -p "$assets"
for size in 16 32 128 256 512; do
    for scale in 1 2;do
        suffix=""
        if [ "$scale" = 2 ];then suffix="@2x";fi
        sips -Z "$((size*scale))" app/src/main/res/drawable-nodpi/cheeky_badge.png --out "$assets/icon_${size}x${size}$suffix.png" >/dev/null
    done
done
iconutil -c icns "$assets" -o desktop/build/Pip.icns
jpackage --type app-image --name "Zecagotchi" --app-version 1.6.2 --dest "$OUT" \
  --input desktop/build/bundle --main-jar pip-islands.jar --main-class com.solagotchi.DesktopKt \
  --icon desktop/build/Pip.icns --mac-package-identifier com.zecagotchi.islands \
  --java-options "-XstartOnFirstThread" --java-options "-Djava.awt.headless=true" \
  --add-modules java.base,java.desktop,java.logging,java.management,java.prefs,jdk.unsupported,java.naming,jdk.charsets
"$OUT/Zecagotchi.app/Contents/MacOS/Zecagotchi" --check
ditto -c -k --keepParent "$OUT/Zecagotchi.app" "$OUT/Zecagotchi-Mac.zip"
