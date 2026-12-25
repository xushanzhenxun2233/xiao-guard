#!/bin/bash
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JDK=${JDK:-$ROOT/tools/jdk17/jdk-17.0.2}
BT=${BT:-$ROOT/tools/bt34/android-14}
AJ=${AJ:-$ROOT/tools/plat33/android-13/android.jar}
PRJ="$ROOT/xsim"
B=$PRJ/build
API=$PRJ/lib/api102/classes.jar
export JAVA_HOME=$JDK
export PATH=$JDK/bin:$PATH
rm -rf "$B/classes" "$B/dex" "$B/gen" "$B/base.apk" "$B/unsigned.apk" "$B/aligned.apk" "$B/res.zip"
mkdir -p "$B/classes" "$B/dex" "$B/gen"
"$BT/aapt2.exe" compile --dir "$PRJ/res" -o "$B/res.zip"
"$BT/aapt2.exe" link -o "$B/base.apk" -I "$AJ" --manifest "$PRJ/AndroidManifest.xml" --java "$B/gen" \
  --min-sdk-version 26 --target-sdk-version 33 --version-code 8 --version-name 1.7 "$B/res.zip"
# 编译期依赖：真实 libxposed api 102（框架运行时提供，不打进 APK）
"$JDK/bin/javac" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -cp "$API" \
  -d "$B/classes" $(find "$PRJ/src" "$B/gen" -name "*.java")
CLASSES=$(find "$B/classes" -name "*.class")
"$JDK/bin/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --lib "$AJ" --min-api 26 \
  --output "$B/dex" $CLASSES
python - "$B/base.apk" "$B/dex/classes.dex" "$PRJ/assets/xposed_init" "$PRJ/meta" "$B/unsigned.apk" <<'PY'
import sys, zipfile, os
base, dex, init, meta, out = sys.argv[1:6]
with zipfile.ZipFile(base,'r') as zin, zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as zout:
    for it in zin.infolist():
        if it.filename == 'classes.dex': continue
        zout.writestr(it, zin.read(it.filename))
    zout.write(dex, 'classes.dex')
    zout.write(init, 'assets/xposed_init')
    for fn in sorted(os.listdir(meta)):
        zout.write(os.path.join(meta, fn), 'META-INF/xposed/' + fn)
PY
"$BT/zipalign.exe" -f 4 "$B/unsigned.apk" "$B/aligned.apk"
if [ ! -f "$PRJ/xsim.jks" ]; then
  "$JDK/bin/keytool" -genkeypair -keystore "$PRJ/xsim.jks" -alias xsim -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass ${KS_PASS:-android} -keypass ${KS_PASS:-android} -dname "CN=XiaoSimUnlock,O=Xiao,C=CN" >/dev/null 2>&1
fi
"$JDK/bin/java" -jar "$BT/lib/apksigner.jar" sign --ks "$PRJ/xsim.jks" --ks-pass pass:${KS_PASS:-android} \
  --key-pass pass:${KS_PASS:-android} --out "$PRJ/XiaoSimUnlock.apk" "$B/aligned.apk"
ls -la "$PRJ/XiaoSimUnlock.apk"
echo "BUILD OK"
