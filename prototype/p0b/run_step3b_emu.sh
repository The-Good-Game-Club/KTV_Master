#!/usr/bin/env bash
set -e
ADB="C:/Android/platform-tools/adb.exe"
P0B="C:/Users/user/Desktop/KTV_Master_v2/prototype/p0b"
D=/sdcard/Android/data/com.ktv.p0b/files/ktvtest/pipe
"$ADB" push "$P0B/pipe_inputs/input.mp4" "$P0B/pipe_inputs/lyrics.txt" "$P0B/pipe_inputs/trans.txt" "$P0B/pipe_inputs/threads.txt" "$D/" 2>&1 | tail -1
wsl -d Ubuntu-24.04 -u root -- bash -lc "bash /mnt/c/Users/user/Desktop/KTV_Master_v2/prototype/p0b/build_testapp.sh" | tail -3
"$ADB" install -r "$P0B/app-debug.apk" | tail -1
"$ADB" shell "chmod -R 777 /sdcard/Android/data/com.ktv.p0b/files/ktvtest"
"$ADB" logcat -c
"$ADB" shell am force-stop com.ktv.p0b
sleep 1
"$ADB" shell am start -n com.ktv.p0b/.MainActivity --ei pipe 1 | tail -1
for i in $(seq 1 60); do
  sleep 10
  if "$ADB" logcat -d -s KTVP0B_PIPE:* | grep -q "PIPE END"; then break; fi
done
echo "=== PIPE logcat ==="
"$ADB" logcat -d -s KTVP0B_PIPE:* KTVP0B_WORKER:* KTVP0B_ORCH:* AndroidRuntime:E | grep -v "^---------" | tail -60
