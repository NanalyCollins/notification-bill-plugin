#!/bin/sh
# 原子组件 · LSPosed 入口 构建脚本（aarch64 宿主）
# 资源用 x86-64 的 aapt2 + qemu-user 编译（Debian 自带 aapt2 太旧，读不了 android-36 的资源表）
set -e
cd "$(dirname "$0")"

SDK=/workspace/android-sdk/sdk
JAR=$SDK/platforms/android-36/android.jar
AAPT2=/workspace/项目/merged-sdk/build-tools/36.0.0/aapt2
QEMU=/usr/bin/qemu-x86_64
D8JAR=$SDK/build-tools/36.0.0/lib/d8.jar
OUT=out
KEY=keystore.jks
ALIAS=gw
PASS=gw123456

rm -rf $OUT build
mkdir -p $OUT/classes $OUT/stub build/dex

# 1. 资源：aapt2 compile + link（manifest + res + assets）
"$AAPT2" compile --dir res -o build/res.zip
"$AAPT2" link -o $OUT/base.apk \
  -I "$JAR" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 29 \
  --target-sdk-version 36 \
  -A assets \
  --auto-add-overlay \
  build/res.zip

# 2. 编译 Xposed stub（仅编译期使用，不进 APK）
javac -nowarn -source 8 -target 8 -cp "$JAR" -d $OUT/stub $(find stub -name "*.java") 2>/dev/null \
  || javac -nowarn -cp "$JAR" -d $OUT/stub $(find stub -name "*.java")
jar cf $OUT/stub.jar -C $OUT/stub .

# 3. 编译模块源码
javac -nowarn -source 8 -target 8 -cp "$JAR:$OUT/stub.jar" -d $OUT/classes $(find src -name "*.java") 2>/dev/null \
  || javac -nowarn -cp "$JAR:$OUT/stub.jar" -d $OUT/classes $(find src -name "*.java")

# 4. dex
java -cp "$D8JAR" com.android.tools.r8.D8 --min-api 29 --lib "$JAR" \
  --output build/dex $(find $OUT/classes -name "*.class")

# 5. 打包
cp $OUT/base.apk build/app.apk
(cd build/dex && zip -q ../app.apk classes.dex)

# 6. 对齐 + 签名
zipalign -f 4 build/app.apk build/aligned.apk
if [ ! -f $KEY ]; then
  keytool -genkeypair -keystore $KEY -alias $ALIAS -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass $PASS -keypass $PASS -dname "CN=BalBar" >/dev/null 2>&1
fi
apksigner sign --ks $KEY --ks-key-alias $ALIAS --ks-pass pass:$PASS --key-pass pass:$PASS \
  --min-sdk-version 29 --out out/BalBar.apk build/aligned.apk
apksigner verify --print-certs out/BalBar.apk | head -3
ls -l out/BalBar.apk
