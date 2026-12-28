#!/bin/bash
# Сборка без Android Studio (Ubuntu): apt install aapt apksigner zipalign dalvik-exchange openjdk-21-jdk
# FRAMEWORK: android-all-10-robolectric-5803371.jar с Maven Central (классы Android 10)
set -e
cd "$(dirname "$0")"
FRAMEWORK=${FRAMEWORK:-/tmp/dl/android-all-10-robolectric-5803371.jar}
RES=$FRAMEWORK
rm -rf build; mkdir -p build/gen build/cls
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -A assets -I $RES -F build/raw.apk
javac -nowarn --release 8 -encoding UTF-8 -cp $FRAMEWORK -d build/cls $(find src build/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/cls
(cd build && aapt add raw.apk classes.dex >/dev/null)
zipalign -f 4 build/raw.apk build/aligned.apk
[ -f vesta.keystore ] || keytool -genkeypair -keystore vesta.keystore -storepass "$STORE_PASS" -keypass "$STORE_PASS" -alias vesta -keyalg RSA -keysize 2048 -validity 20000 -dname CN=VestaHome
apksigner sign --ks vesta.keystore --ks-pass env:STORE_PASS --out build/VestaHome.apk build/aligned.apk
apksigner verify -v --min-sdk-version 26 build/VestaHome.apk | head -4
