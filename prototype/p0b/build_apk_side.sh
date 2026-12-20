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
    t = t.replace("include ':ffmpeg-kit-next-android-lib'", "include ':ffmpeg-kit-next-android-lib'\ninclude ':app'")
    open(p, 'w').write(t)
p2 = 'build.gradle'
t2 = open(p2).read()
if 'compose-compiler-gradle-plugin' not in t2:
    t2 = t2.replace("classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21'", "classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21'\n        classpath 'org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.0.21'")
    open(p2, 'w').write(t2)
PY
PROPS_FILE=/mnt/c/android-keys/official_llm.properties
if [ -f "$PROPS_FILE" ]; then
  getp(){ grep "^$1=" "$PROPS_FILE" | head -1 | cut -d= -f2- | tr -d ''; }
  export ORG_GRADLE_PROJECT_officialLlmBase="$(getp officialLlmBase)"
  export ORG_GRADLE_PROJECT_officialLlmModel="$(getp officialLlmModel)"
  export ORG_GRADLE_PROJECT_officialLlmKey="$(getp officialLlmKey)"
fi
export ANDROID_SDK_ROOT=/opt/android
export ANDROID_HOME=/opt/android
chmod +x gradlew
./gradlew :app:assemblePlayRelease --no-daemon \
  -PembedModels -PembedModelsPath=/mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/ftl_assets \
  -PtestStore=/root/testkey.jks -PtestStorePass=testpass123 -PtestKeyAlias=testk 2>&1 | tail -25
mkdir -p /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/side_build
cp app/build/outputs/apk/play/release/app-play-release.apk /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/side_build/KTV_side_v1.1.0.apk && echo COPIED_SIDE_APK
ls -la /mnt/c/Users/user/Desktop/KTV_Master_v2/android_app/side_build/
