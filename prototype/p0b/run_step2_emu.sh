#!/usr/bin/env bash
set -e
ADB="C:/Android/platform-tools/adb.exe"
P0B="C:/Users/user/Desktop/KTV_Master_v2/prototype/p0b"
wsl -d Ubuntu-24.04 -u root -- bash -lc "bash /mnt/c/Users/user/Desktop/KTV_Master_v2/prototype/p0b/build_testapp.sh" | tail -3
"$ADB" install -r "$P0B/app-debug.apk" | tail -1
echo "=== meminfo before ==="
"$ADB" shell "grep -E 'MemTotal|MemAvailable' /proc/meminfo"
"$ADB" logcat -c
"$ADB" shell am force-stop com.ktv.p0b
"$ADB" shell am start -n com.ktv.p0b/.MainActivity --ei orch_mb 1500 --ei orch_sleep 20 | tail -1
sleep 5
echo "=== during 1 (t+5s) ==="
"$ADB" shell "ps -A -o PID,RSS,NAME | grep p0b"
"$ADB" shell "dumpsys meminfo com.ktv.p0b:worker | head -14"
sleep 8
echo "=== during 2 (t+13s) ==="
"$ADB" shell "ps -A -o PID,RSS,NAME | grep p0b"
echo "=== meminfo during ==="
"$ADB" shell "grep -E 'MemAvailable' /proc/meminfo"
sleep 20
echo "=== after (t+33s) pidof ==="
"$ADB" shell "pidof com.ktv.p0b:worker || echo worker-gone; pidof com.ktv.p0b || echo main-gone"
echo "=== meminfo after ==="
"$ADB" shell "grep -E 'MemAvailable' /proc/meminfo"
echo "=== logcat ==="
"$ADB" logcat -d -s KTVP0B_ORCH:* KTVP0B_WORKER:* KTVP0B:* | tail -45
