#!/usr/bin/env bash
set -e
SDK="/c/Android"
mkdir -p "$SDK/cmdline-tools"
cd "$LOCALAPPDATA/Temp"
echo "[1] download cmdline-tools"
curl -L -s -o cmdline-tools.zip "https://dl.google.com/android/repository/commandlinetools-win-13114758_latest.zip"
ls -la cmdline-tools.zip
echo "[2] unzip"
rm -rf cmdline-tools-tmp && mkdir cmdline-tools-tmp && cd cmdline-tools-tmp
unzip -q ../cmdline-tools.zip
ls
cp -r cmdline-tools "$SDK/cmdline-tools/latest"
ls "$SDK/cmdline-tools/latest/bin" | head
echo "[3] sdkmanager --list minimal"
"$SDK/cmdline-tools/latest/bin/sdkmanager.bat" --sdk_root="$SDK" --version 2>&1 | tail -3
