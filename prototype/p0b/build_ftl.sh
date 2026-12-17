#!/usr/bin/env bash
set -e
SRC=/mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/app
DST=/root/ffmpeg-kit-next/android/app
rm -rf "$DST"
cp -r "$SRC" "$DST"
cd /root/ffmpeg-kit-next/android
python3 - <<'PY'
p = 'settings.gradle'
t = open(p).read()
if "':app'" not in t:
    t = t.replace("include ':ffmpeg-kit-next-android-lib'",
                  "include ':ffmpeg-kit-next-android-lib'\ninclude ':app'")
    open(p, 'w').write(t)
p2 = 'build.gradle'
t2 = open(p2).read()
if 'compose-compiler-gradle-plugin' not in t2:
    t2 = t2.replace("classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21'",
                    "classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21'\n        classpath 'org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.0.21'")
    open(p2, 'w').write(t2)
print('compose classpath:', 'compose-compiler-gradle-plugin' in open(p2).read())
PY
export ANDROID_SDK_ROOT=/opt/android
export ANDROID_HOME=/opt/android
chmod +x gradlew
./gradlew :app:assemblePlayDebug :app:assemblePlayDebugAndroidTest --no-daemon \
  -PembedModels -PembedModelsPath=/mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/ftl_assets 2>&1 | tail -30
mkdir -p /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/ftl_build
cp app/build/outputs/apk/play/debug/app-play-debug.apk /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/ftl_build/
cp app/build/outputs/apk/androidTest/play/debug/app-play-debug-androidTest.apk /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/ftl_build/ 2>/dev/null || true
ls -la /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/ftl_build/
