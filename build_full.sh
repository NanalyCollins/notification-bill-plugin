#!/bin/sh
set -e
cd "$(dirname "$0")"
SDK=/workspace/android-sdk/sdk
JAR=$SDK/platforms/android-36/android.jar
D8JAR=$SDK/build-tools/36.0.0/lib/d8.jar
APKSIGNER_JAR=$SDK/build-tools/36.0.0/lib/apksigner.jar
OUT=out3
rm -rf $OUT; mkdir -p $OUT/classes $OUT/stub $OUT/dex $OUT/pkg
javac -nowarn -source 8 -target 8 -cp "$JAR" -d $OUT/stub $(find stub -name "*.java") 2>/dev/null || javac -nowarn -cp "$JAR" -d $OUT/stub $(find stub -name "*.java")
jar cf $OUT/stub.jar -C $OUT/stub .
javac -nowarn -source 8 -target 8 -cp "$JAR:$OUT/stub.jar" -d $OUT/classes $(find src -name "*.java") 2>/dev/null || javac -nowarn -cp "$JAR:$OUT/stub.jar" -d $OUT/classes $(find src -name "*.java")
java -cp "$D8JAR" com.android.tools.r8.D8 --min-api 29 --lib "$JAR" --output $OUT/dex $(find $OUT/classes -name "*.class")
cp base/base.apk $OUT/app.apk
cp base/AndroidManifest.new.xml $OUT/pkg/AndroidManifest.xml
cp $OUT/dex/classes.dex $OUT/pkg/classes.dex
(cd $OUT/pkg && zip -q ../app.apk AndroidManifest.xml classes.dex)
java -jar "$APKSIGNER_JAR" sign --ks keystore.jks --ks-key-alias gw --ks-pass pass:gw123456 --key-pass pass:gw123456 --min-sdk-version 34 --out $OUT/BalBar.apk $OUT/app.apk
java -jar "$APKSIGNER_JAR" verify --print-certs $OUT/BalBar.apk | head -3
unzip -l $OUT/BalBar.apk | grep -E "AndroidManifest.xml|classes.dex"
ls -l $OUT/BalBar.apk
