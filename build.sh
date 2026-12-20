#!/bin/bash
# 构建 极暗 · Root 调光 APK（无 Gradle）
# aapt2 compile -> aapt2 link -> javac -> d8 -> 打包 classes.dex -> zipalign -> apksigner
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
AJ="/root/android-sdk/platforms/android-34/android.jar"
AAPT2="/usr/bin/aapt2"
D8="/root/work/tools/bt37/android-37.0/d8"
APKSIGNER="/usr/bin/apksigner"
ZIPALIGN="/usr/bin/zipalign"

cd "$ROOT"
rm -rf build gen obj dexout
mkdir -p build gen obj dexout

echo "[1/7] aapt2 compile"
"$AAPT2" compile --dir res -o build/res.zip

echo "[2/7] aapt2 link"
"$AAPT2" link -o build/base.apk \
    -I "$AJ" \
    --manifest AndroidManifest.xml --auto-add-overlay \
    -R build/res.zip \
    --java gen \
    --min-sdk-version 26 --target-sdk-version 34 \
    --version-code 1 --version-name 1.0

echo "[3/7] javac"
find gen src -name '*.java' > build/sources.txt
javac -source 11 -target 11 -classpath "$AJ" -d obj @build/sources.txt

echo "[4/7] d8"
"$D8" --lib "$AJ" --min-api 26 --release --output dexout $(find obj -name '*.class')

echo "[5/7] 打入 classes.dex"
( cd dexout && jar uf ../build/base.apk classes.dex )

echo "[6/7] zipalign"
"$ZIPALIGN" -f 4 build/base.apk build/aligned.apk

echo "[7/7] 签名"
KS="$ROOT/superdim.jks"
if [ ! -f "$KS" ]; then
    keytool -genkeypair -keystore "$KS" -alias superdim -keyalg RSA -keysize 2048 \
        -validity 10000 -storepass android -keypass android \
        -dname "CN=superdim, OU=dev, O=dev, L=NA, ST=NA, C=CN" >/dev/null 2>&1
fi
"$APKSIGNER" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --out build/superdim.apk build/aligned.apk

echo "BUILD OK -> $ROOT/build/superdim.apk"
ls -l build/superdim.apk
