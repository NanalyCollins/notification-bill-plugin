#!/bin/sh
# 一键重建 coui-ui（本机配方见 COUI-KIT-USAGE.md）
set -e
cd "$(dirname "$0")"
export JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-arm64}
export PATH="$JAVA_HOME/bin:/workspace/项目/opt-gradle/gradle-9.5.0/bin:$PATH"
[ -e /usr/bin/qemu-x86_64-static ] || { echo "缺 qemu-user-static，先 apt-get install -y qemu-user-static"; exit 1; }
[ -e /lib64/ld-linux-x86-64.so.2 ] || ln -sf /lib/x86_64-linux-gnu/ld-linux-x86-64.so.2 /lib64/ld-linux-x86-64.so.2
[ -e /workspace/tools/aapt2 ] || { mkdir -p /workspace/tools; cat > /workspace/tools/aapt2 <<'EO'
#!/bin/sh
exec /usr/bin/qemu-x86_64-static -L / /workspace/android-sdk/sdk/build-tools/37.0.0/aapt2 "$@"
EO
chmod +x /workspace/tools/aapt2; }
gradle :app:assembleRelease --console=plain
echo "APK: app/build/outputs/apk/release/app-release.apk"