#!/usr/bin/env bash
SDK="C:/Android"
BIN="/c/Android/cmdline-tools/latest/bin/sdkmanager.bat"
echo "[1] licenses"
yes | "$BIN" --sdk_root="$SDK" --licenses > "$LOCALAPPDATA/Temp/sdk_licenses.log" 2>&1 || true
echo "[2] install packages"
"$BIN" --sdk_root="$SDK" \
  "platform-tools" \
  "platforms;android-36" \
  "build-tools;36.0.0" \
  "ndk;28.2.13676358" \
  "emulator" \
  "system-images;android-35;google_apis_ps16k;x86_64" 2>&1 | tail -20
echo "[3] done"
ls "$SDK" | head -20
