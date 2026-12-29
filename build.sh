#!/bin/bash
export LC_ALL=C.UTF-8
# 简账 无 Gradle 构建：aapt -> javac -> d8 -> aapt -> zipalign -> apksigner
set -e
cd "$(dirname "$0")"
# 构建环境：优先用环境变量，未设置时回退到本机默认工具目录
if [ -z "$JAVA_HOME" ] && [ -d "$HOME/workspace/wenku/tools/jdk-17.0.21.1+2" ]; then
  JAVA_HOME=$HOME/workspace/wenku/tools/jdk-17.0.21.1+2
fi
export JAVA_HOME
export PATH=$JAVA_HOME/bin:$PATH
SDK=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/workspace/wenku/tools/android-sdk}}
BT=$SDK/build-tools/34.0.0
AJAR=$SDK/platforms/android-34/android.jar
KS=signing/wupinzhanghao.keystore
source signing/keystore.properties
rm -rf build/classes build/dex build/gen build/*.apk build/classes.dex
mkdir -p build/classes build/dex build/gen
echo "[1/6] aapt generate R"
$BT/aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I $AJAR
echo "[2/6] javac"
find src build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -cp $AJAR -d build/classes @build/sources.txt
echo "[3/6] d8"
$BT/d8 --lib $AJAR --min-api 26 --output build/dex $(find build/classes -name '*.class')
echo "[4/6] aapt package + add dex"
$BT/aapt package -f -M AndroidManifest.xml -S res -A assets -I $AJAR -F build/unsigned.apk
cp build/dex/classes.dex build/classes.dex
cd build && $BT/aapt add unsigned.apk classes.dex > /dev/null && cd ..
echo "[5/6] zipalign"
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
echo "[6/6] sign"
$BT/apksigner sign --ks $KS --ks-key-alias wupinzhanghao --ks-pass pass:$KS_PASS --key-pass pass:$KS_PASS \
  --out 简账-Android-v1.19.apk build/aligned.apk
$BT/apksigner verify -v 简账-Android-v1.19.apk
echo "BUILD OK"
ls -la *.apk
