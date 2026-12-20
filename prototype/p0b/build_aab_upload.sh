#!/usr/bin/env bash
set -e
PROPS=/mnt/c/android-keys/keystore.properties
if [ ! -f "$PROPS" ]; then echo "MISSING $PROPS - create C:\android-keys\keystore.properties first"; exit 2; fi
SRC=/mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/app
DST=/root/ffmpeg-kit-next/android/app
rm -rf "$DST"
cp -r "$SRC" "$DST"
PK=/root/ffmpeg-kit-next/android/asset_pack
if [ ! -d "$PK/src/main/assets/models" ]; then
  rm -rf "$PK"
  mkdir -p "$PK/src/main/assets"
  cp /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/asset_pack/build.gradle "$PK/build.gradle"
  cp -r /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/ftl_assets/models "$PK/src/main/assets/models"
fi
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
PY
PROPS_FILE=/mnt/c/android-keys/official_llm.properties
if [ -f "$PROPS_FILE" ]; then
  getp(){ grep "^$1=" "$PROPS_FILE" | head -1 | cut -d= -f2- | tr -d '
'; }
  export ORG_GRADLE_PROJECT_officialLlmBase="$(getp officialLlmBase)"
  export ORG_GRADLE_PROJECT_officialLlmModel="$(getp officialLlmModel)"
  export ORG_GRADLE_PROJECT_officialLlmKey="$(getp officialLlmKey)"
fi
export ANDROID_SDK_ROOT=/opt/android
export ANDROID_HOME=/opt/android
chmod +x gradlew
./gradlew :app:bundlePlayRelease -PwithAssetPack --no-daemon \
  -PuploadProps="$PROPS" 2>&1 | tee /mnt/c/android-keys/upload_build_full.log | tail -25
cp app/build/outputs/bundle/playRelease/app-play-release.aab /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/aab_build/app-play-UPLOAD.aab && echo COPIED_UPLOAD_AAB
ls -la /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/aab_build/
