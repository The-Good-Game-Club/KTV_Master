#!/usr/bin/env bash
set -e
SRC=/mnt/c/Users/user/Desktop/KTV_Master_v2/prototype/p0b/testapp/app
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
print(open(p).read())
PY
export ANDROID_SDK_ROOT=/opt/android
export ANDROID_HOME=/opt/android
chmod +x gradlew
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon 2>&1 | tail -30
ls -la app/build/outputs/apk/debug/ app/build/outputs/apk/androidTest/debug/ 2>/dev/null
cp /root/ffmpeg-kit-next/android/app/build/outputs/apk/debug/app-debug.apk /mnt/c/Users/user/Desktop/KTV_Master_v2/prototype/p0b/ && cp /root/ffmpeg-kit-next/android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk /mnt/c/Users/user/Desktop/KTV_Master_v2/prototype/p0b/ && echo COPIED
