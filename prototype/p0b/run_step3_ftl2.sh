#!/usr/bin/env bash
P0B="C:/Users/user/Desktop/KTV_Master_v2/prototype/p0b"
C="C:/Users/user/AppData/Local/Google/Cloud SDK/google-cloud-sdk/bin/gcloud.cmd"
"$C" firebase test android run --type instrumentation \
  --app "$P0B/app-debug.apk" \
  --test "$P0B/app-debug-androidTest.apk" \
  --test-runner-class androidx.test.runner.AndroidJUnitRunner \
  --timeout 30m \
  --device model=Frogger,version=36,locale=en,orientation=portrait \
  --project ktv-p0b-20261216 --async 2>&1 | tail -12
