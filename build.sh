#!/bin/bash
# Сборка без Android Studio (Ubuntu): apt install aapt apksigner zipalign dalvik-exchange openjdk-21-jdk
# FRAMEWORK: android-all-10-robolectric-5803371.jar с Maven Central (классы Android 10)
#
# Получаются два файла:
#   build/VestaHome.apk        для Teyes: системная подпись, живая карта Навигатора. platform.pk8 и platform.x509.pem
#                              это публичный тестовый ключ AOSP, которым подписана и прошивка FYT/Teyes.
#   build/VestaHome-plain.apk  обычное приложение без живой карты, обновляет версии 1.x.
#
# Пароль своего ключа передаётся в переменной STORE_PASS. Если vesta.keystore ещё нет, он создаётся с этим паролем.
set -e
cd "$(dirname "$0")"
: "${STORE_PASS:?Задайте STORE_PASS, пароль для vesta.keystore}"; export STORE_PASS
for f in platform.pk8 platform.x509.pem; do
  [ -f $f ] || curl -fsSL -o $f https://raw.githubusercontent.com/aosp-mirror/platform_build/android10-release/target/product/security/$f
done
FRAMEWORK=${FRAMEWORK:-/tmp/dl/android-all-10-robolectric-5803371.jar}
rm -rf build; mkdir -p build/gen build/cls build/sys
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -A assets -I $FRAMEWORK -F build/plain.apk
javac -nowarn --release 8 -encoding UTF-8 -cp $FRAMEWORK -d build/cls $(find src build/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/cls

# Имя com.android.launcher* обязательно: только таким пакетам прошивка открывает окно Навигатора.
PERMS=""
for p in SYSTEM_ALERT_WINDOW MEDIA_CONTENT_CONTROL FORCE_STOP_PACKAGES MANAGE_ACTIVITY_STACKS MANAGE_ROLE_HOLDERS SET_PREFERRED_APPLICATIONS; do
  PERMS="$PERMS<uses-permission android:name=\"android.permission.$p\"/>"
done
sed -e 's| package="ru.airat.vestahome"| package="com.android.launcher.vesta" android:sharedUserId="android.uid.system"|' \
    -e "s|<!--SYSTEM-->|$PERMS|" AndroidManifest.xml > build/sys/AndroidManifest.xml
aapt package -f -M build/sys/AndroidManifest.xml -S res -A assets -I $FRAMEWORK -F build/system.apk

[ -f vesta.keystore ] || keytool -genkeypair -keystore vesta.keystore -storepass "$STORE_PASS" -keypass "$STORE_PASS" -alias vesta -keyalg RSA -keysize 2048 -validity 20000 -dname CN=VestaHome
for v in plain system; do
  (cd build && aapt add $v.apk classes.dex >/dev/null)
  zipalign -f 4 build/$v.apk build/$v-aligned.apk
done
apksigner sign --ks vesta.keystore --ks-pass env:STORE_PASS --out build/VestaHome-plain.apk build/plain-aligned.apk
apksigner sign --key platform.pk8 --cert platform.x509.pem --out build/VestaHome.apk build/system-aligned.apk
for f in VestaHome VestaHome-plain; do apksigner verify -v --min-sdk-version 26 build/$f.apk | head -4; done
