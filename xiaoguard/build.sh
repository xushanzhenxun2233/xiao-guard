#!/bin/bash
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JDK=${JDK:-$ROOT/tools/jdk17/jdk-17.0.2}
BT=${BT:-$ROOT/tools/bt34/android-14}
AJ=${AJ:-$ROOT/tools/plat33/android-13/android.jar}
PRJ="$ROOT/xiaoguard"
B=$PRJ/build

export JAVA_HOME=$JDK
export PATH=$JDK/bin:$PATH

rm -rf "$B/classes" "$B/dex" "$B/gen" "$B/base.apk" "$B/unsigned.apk" "$B/aligned.apk" "$B/res.zip"
mkdir -p "$B/classes" "$B/dex" "$B/gen"

echo "[1/7] aapt2 compile"
"$BT/aapt2.exe" compile --dir "$PRJ/res" -o "$B/res.zip"

echo "[2/7] aapt2 link"
"$BT/aapt2.exe" link -o "$B/base.apk" -I "$AJ" --manifest "$PRJ/AndroidManifest.xml" --java "$B/gen" \
  --min-sdk-version 26 --target-sdk-version 33 --version-code 4 --version-name 1.3 "$B/res.zip"

echo "[3/7] javac"
SRCS=$(find "$PRJ/src" "$B/gen" -name "*.java")
"$JDK/bin/javac" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -d "$B/classes" $SRCS

echo "[4/7] d8"
CLASSES=$(find "$B/classes" -name "*.class")
"$JDK/bin/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --lib "$AJ" --min-api 26 --output "$B/dex" $CLASSES

echo "[5/7] package"
python "$PRJ/add_dex.py" "$B/base.apk" "$B/dex/classes.dex" "$B/unsigned.apk"

echo "[6/7] zipalign"
"$BT/zipalign.exe" -f 4 "$B/unsigned.apk" "$B/aligned.apk"

echo "[7/7] sign"
if [ ! -f "$PRJ/xiaoguard.jks" ]; then
  "$JDK/bin/keytool" -genkeypair -keystore "$PRJ/xiaoguard.jks" -alias xiaoguard -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass ${KS_PASS:-android} -keypass ${KS_PASS:-android} -dname "CN=XiaoGuard,O=Xiao,C=CN" >/dev/null 2>&1
fi
"$JDK/bin/java" -jar "$BT/lib/apksigner.jar" sign --ks "$PRJ/xiaoguard.jks" --ks-pass pass:${KS_PASS:-android} \
  --key-pass pass:${KS_PASS:-android} --out "$PRJ/XiaoGuard.apk" "$B/aligned.apk"
"$JDK/bin/java" -jar "$BT/lib/apksigner.jar" verify --print-certs "$PRJ/XiaoGuard.apk" | head -3
ls -la "$PRJ/XiaoGuard.apk"
echo "BUILD OK"
