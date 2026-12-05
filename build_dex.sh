#!/bin/sh
# 只重编 dex 并复用现有 APK 资源（环境缺 aapt2/qemu 时的应急构建）
set -e
cd "$(dirname "$0")"

SDK=/workspace/android-sdk/sdk
JAR=$SDK/platforms/android-36/android.jar
D8JAR=$SDK/build-tools/36.0.0/lib/d8.jar
APKSIGNER_JAR=$SDK/build-tools/36.0.0/lib/apksigner.jar
KEY=keystore.jks
OUT=out_dex

rm -rf $OUT
mkdir -p $OUT/classes $OUT/stub $OUT/dex

javac -nowarn -source 8 -target 8 -cp "$JAR" -d $OUT/stub $(find stub -name "*.java") 2>/dev/null \
  || javac -nowarn -cp "$JAR" -d $OUT/stub $(find stub -name "*.java")
jar cf $OUT/stub.jar -C $OUT/stub .

javac -nowarn -source 8 -target 8 -cp "$JAR:$OUT/stub.jar" -d $OUT/classes $(find src -name "*.java") 2>/dev/null \
  || javac -nowarn -cp "$JAR:$OUT/stub.jar" -d $OUT/classes $(find src -name "*.java")

java -cp "$D8JAR" com.android.tools.r8.D8 --min-api 29 --lib "$JAR" \
  --output $OUT/dex $(find $OUT/classes -name "*.class")

# 以现有 APK 为底（保留资源/manifest），只替换 classes.dex
cp /data/local/tmp/balbar_base.apk $OUT/app.apk
(cd $OUT/dex && zip -q ../app.apk classes.dex)

java -jar "$APKSIGNER_JAR" sign --ks $KEY --ks-key-alias gw \
  --ks-pass pass:gw123456 --key-pass pass:gw123456 \
  --min-sdk-version 29 --out $OUT/BalBar-dex.apk $OUT/app.apk
ls -l $OUT/BalBar-dex.apk
