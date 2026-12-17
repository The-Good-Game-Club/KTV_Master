#!/usr/bin/env bash
set -e
if [ ! -f /root/testkey.jks ]; then
  keytool -genkeypair -keystore /root/testkey.jks -alias testk -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass testpass123 -keypass testpass123 -dname "CN=test" -noprompt
fi
ls -la /root/testkey.jks
bash /mnt/c/Users/user/Desktop/KTV_Master_v2/prototype/p0b/build_aab_release.sh
