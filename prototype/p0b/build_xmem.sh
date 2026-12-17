#!/usr/bin/env bash
set -e
NDK=/opt/android/ndk/28.2.13676358
SRC=/mnt/c/Users/user/Desktop/KTV_Master_v2/prototype/p0b/testapp/app/src/main/cpp/xmem.c
OUT=/mnt/c/Users/user/Desktop/KTV_Master_v2/prototype/p0b/testapp/app/src/main/jniLibs
BIN=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
mkdir -p "$OUT/x86_64" "$OUT/arm64-v8a"
"$BIN/x86_64-linux-android29-clang" -shared -fPIC -O2 -o "$OUT/x86_64/libxmem.so" "$SRC"
"$BIN/aarch64-linux-android29-clang" -shared -fPIC -O2 -o "$OUT/arm64-v8a/libxmem.so" "$SRC"
ls -la "$OUT/x86_64/libxmem.so" "$OUT/arm64-v8a/libxmem.so"
