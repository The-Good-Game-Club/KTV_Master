#!/usr/bin/env bash
set -e
export DEBIAN_FRONTEND=noninteractive
echo "[1] apt"
apt-get update -qq
apt-get install -y -qq curl unzip git build-essential autoconf automake libtool pkg-config yasm nasm cmake python3 >/dev/null 2>&1 || true
echo "[2] cmdline-tools"
mkdir -p /opt/android/cmdline-tools
curl -sL -o /tmp/ct.zip https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
rm -rf /tmp/ct && mkdir -p /tmp/ct && unzip -q /tmp/ct.zip -d /tmp/ct
mv /tmp/ct/cmdline-tools /opt/android/cmdline-tools/latest
export ANDROID_SDK_ROOT=/opt/android
echo "[3] sdkmanager licenses"
yes | /opt/android/cmdline-tools/latest/bin/sdkmanager --sdk_root=/opt/android --licenses > /tmp/lic.log 2>&1 || true
echo "[4] install ndk + platform"
/opt/android/cmdline-tools/latest/bin/sdkmanager --sdk_root=/opt/android "platforms;android-36" "build-tools;36.0.0" "ndk;28.2.13676358" 2>&1 | tail -3
echo "[5] clone ffmpeg-kit-next"
cd /root && rm -rf ffmpeg-kit-next && git clone --depth 1 https://github.com/arthenica/ffmpeg-kit-next.git 2>&1 | tail -2
cd ffmpeg-kit-next && ls | head -20
echo "[6] android.sh --help"
head -60 android.sh
