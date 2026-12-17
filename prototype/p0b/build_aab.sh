#!/usr/bin/env bash
set -e
SRC=/mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/app
DST=/root/ffmpeg-kit-next/android/app
rm -rf "$DST"
cp -r "$SRC" "$DST"
PK=/root/ffmpeg-kit-next/android/asset_pack
rm -rf "$PK"
mkdir -p "$PK/src/main/assets"
cp /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/asset_pack/build.gradle "$PK/build.gradle"
cp -r /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/ftl_assets/models "$PK/src/main/assets/models"
cd /root/ffmpeg-kit-next/android
python3 - <<'PY'
p = 'settings.gradle'
t = open(p).read()
if "':app'" not in t:
    t = t.replace("include ':ffmpeg-kit-next-android-lib'",
                  "include ':ffmpeg-kit-next-android-lib'\ninclude ':app'")
if "':asset_pack'" not in t:
    t = t.replace("include ':app'", "include ':app'\ninclude ':asset_pack'")
open(p, 'w').write(t)
p2 = 'build.gradle'
t2 = open(p2).read()
if 'compose-compiler-gradle-plugin' not in t2:
    t2 = t2.replace("classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21'",
                    "classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21'\n        classpath 'org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.0.21'")
    open(p2, 'w').write(t2)
print('settings has asset_pack:', ":asset_pack" in open(p).read())
PY
export ANDROID_SDK_ROOT=/opt/android
export ANDROID_HOME=/opt/android
chmod +x gradlew
./gradlew :app:bundlePlayDebug -PwithAssetPack --no-daemon 2>&1 | tail -25
mkdir -p /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/aab_build
cp app/build/outputs/bundle/playDebug/app-play-debug.aab /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/aab_build/ && echo COPIED_AAB
ls -la /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/aab_build/
