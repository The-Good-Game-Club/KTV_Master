#!/usr/bin/env bash
set -e
ABI=$1   # arm64-v8a or x86_64
SRC="C:/Users/user/Desktop/KTV_Master_v2/prototype/p0/demucs_cpp"
NDK="C:/Android/ndk/28.2.13676358"
OUT="C:/Users/user/Desktop/KTV_Master_v2/prototype/p0b/build_android_$ABI"
export PATH="/c/msys64/mingw64/bin:$PATH"
mkdir -p "$OUT"
cd "$OUT"
cmake -G "MinGW Makefiles" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI="$ABI" \
  -DANDROID_PLATFORM=android-29 \
  -DCMAKE_BUILD_TYPE=Release \
  -DUSE_OPENBLAS=OFF \
  -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
  -DCMAKE_C_FLAGS="-DHAVE___BUILTIN_CLZ" \
  "$SRC" 2>&1 | tail -5
mingw32-make -j6 2>&1 | tail -4
ls -la *.exe *.so 2>/dev/null | head
