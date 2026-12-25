#!/bin/bash
# Emulatorda to'liq sinov: ilova ochiladi, ruxsatlar beriladi, bot soxta o'yinda ishlaydi.
set -x
mkdir -p natija; A="adb shell"; P=uz.nurbek.nbplays; K=uz.nurbek.surfbot
$A wm size 1080x2340; $A wm density 450; $A settings put system screen_off_timeout 1800000
adb install -r -g app/build/outputs/apk/sinov/release/app-sinov-release.apk || exit 1
adb install -r soxta/build/outputs/apk/debug/soxta-debug.apk || exit 1
$A appops set $P SYSTEM_ALERT_WINDOW allow; $A appops set $P PROJECT_MEDIA allow
$A settings put secure enabled_accessibility_services $P/$K.GestureService; $A settings put secure accessibility_enabled 1; $A settings put secure immersive_mode_confirmations confirmed
adb logcat -c; sleep 3
$A am start -W -n $P/$K.MainActivity; sleep 6; $A screencap -p /sdcard/a.png; adb pull /sdcard/a.png natija/1_oyna.png
bos() { for k in 1 2 3 4; do $A uiautomator dump /sdcard/u.xml 2>&1 | grep -q "dumped to" && break; sleep 2; done; adb pull /sdcard/u.xml natija/u.xml >/dev/null
  python3 - "$1" <<'P'
import re,sys
m=re.search(r'text="[^"]*'+re.escape(sys.argv[1])+r'[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',open('natija/u.xml',encoding='utf-8').read())
open('natija/xy','w').write('%d %d'%((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else '')
P
  xy=$(cat natija/xy); [ -n "$xy" ] && $A input tap $xy; echo "bosildi: $1 -> $xy"; }
bos "Ishga tushirish"; sleep 12; $A screencap -p /sdcard/a.png; adb pull /sdcard/a.png natija/2_oyin.png
$A dumpsys activity activities | grep -m3 -i "ResumedActivity"; $A dumpsys window displays | grep -m3 -i "cur=\|mCurrentRotation"
for i in $(seq 1 30); do adb logcat -d -s SurfBot:V | grep -q "ko'z:" && break; sleep 4; done
sleep 8; $A input tap 2256 725; sleep 25; $A screencap -p /sdcard/a.png; adb pull /sdcard/a.png natija/3_bot.png
$A am start -n $P/$K.MainActivity; sleep 3; $A screencap -p /sdcard/a.png; adb pull /sdcard/a.png natija/4_holat.png
adb logcat -d -s SurfBot:V SOXTA:V AndroidRuntime:E python.stdout:V python.stderr:V SINOV:V > natija/log.txt; tail -150 natija/log.txt
exit 0
