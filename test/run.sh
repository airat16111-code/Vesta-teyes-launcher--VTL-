#!/bin/bash
set -e
cd "$(dirname "$0")"; R=/tmp/dl; mkdir -p $R/deps $R/out $R/t; cp --update=none $R/aa.jar $R/deps/android-all-instrumented-10-robolectric-5803371-i7.jar
mkdir -p ../build/testgen; aapt package -f -m -J ../build/testgen -M ../AndroidManifest.xml -S res -S ../res --auto-add-overlay -A ../assets -I $R/android-all-10-robolectric-5803371.jar -F ../build/test.apk
CP=$(ls $R/robo/*.jar | tr '\n' ':'); rm -rf $R/t/*
javac -nowarn -encoding UTF-8 -cp $CP:$R/android-all-10-robolectric-5803371.jar -d $R/t $(find stubs src ../src ../build/testgen -name '*.java') 2>&1 | grep -E 'error|\.java' | grep -v Note || true
cd $R; java -Xmx4g -Dout=$R/out -Drobolectric.offline=true -Drobolectric.dependency.dir=$R/deps -cp /home/user/vesta/test/cfg:$R/t:$CP:$R/android-all-10-robolectric-5803371.jar org.junit.runner.JUnitCore ru.airat.vestahome.ShotTest 2>&1 | grep -vE 'JAVA_|^\s+at (org.junit|java|jdk|org.robolectric)' | grep -vE '^\s+at |CloseGuard|Throwable|logW|^$' | head -60
