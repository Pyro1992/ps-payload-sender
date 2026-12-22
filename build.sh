#!/bin/bash
# Builds build/PayloadSender.apk without gradle.
# ANDROID_BUILD must contain jdk/ and sdk/ (build-tools 35.0.0, platform android-34).
# A signing key is created in KEY_DIR on the first run.
set -euo pipefail
cd "$(dirname "$0")"
ROOT=${ANDROID_BUILD:-~/android-build}
export JAVA_HOME=$ROOT/jdk PATH=$ROOT/jdk/bin:$PATH
BT=$ROOT/sdk/build-tools/35.0.0
JAR=$ROOT/sdk/platforms/android-34/android.jar
KEY_DIR=${KEY_DIR:-~/payload-sender-keys}
KEY=$KEY_DIR/key.jks
PASS=$KEY_DIR/pass
if [ ! -f "$KEY" ]; then
    mkdir -p "$KEY_DIR"
    [ -f "$PASS" ] || (umask 077; head -c 24 /dev/urandom | base64 | tr -d '\n' > "$PASS")
    keytool -genkeypair -keystore "$KEY" -storepass:file "$PASS" -alias key \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Payload Sender"
fi
rm -rf build; mkdir -p build/{gen,classes,dex}
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -I $JAR --manifest AndroidManifest.xml --java build/gen -o build/base.apk build/res.zip
javac -Xlint:-options -source 8 -target 8 -bootclasspath $JAR:$BT/core-lambda-stubs.jar -d build/classes $(find src build/gen -name '*.java')
$BT/d8 --release --min-api 26 --lib $JAR --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
python3 -c "import zipfile; zipfile.ZipFile('build/unsigned.apk','a',zipfile.ZIP_DEFLATED).write('build/dex/classes.dex','classes.dex')"
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
$BT/apksigner sign --ks "$KEY" --ks-pass file:"$PASS" --out build/PayloadSender.apk build/aligned.apk
$BT/apksigner verify --verbose build/PayloadSender.apk | head -5
