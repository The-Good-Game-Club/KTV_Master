#!/bin/bash
set -e
B=/opt/android/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin
SRC=/mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/native/pitch_jni.cpp
INC1=/mnt/c/Users/user/AppData/Local/Temp/signalsmith-stretch/include
INC2=/mnt/c/Users/user/AppData/Local/Temp/signalsmith-linear/include
OUTD=/mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/jniLibs
"$B/aarch64-linux-android29-clang++" -shared -fPIC -O2 -std=c++14 -I"$INC1" -I"$INC2" "$SRC" -o "$OUTD/arm64-v8a/libpitch.so"
"$B/x86_64-linux-android29-clang++" -shared -fPIC -O2 -std=c++14 -I"$INC1" -I"$INC2" "$SRC" -o "$OUTD/x86_64/libpitch.so"
ls -la "$OUTD/arm64-v8a/libpitch.so" "$OUTD/x86_64/libpitch.so"
file "$OUTD/arm64-v8a/libpitch.so" "$OUTD/x86_64/libpitch.so"
