#!/bin/bash
# Emulatorda to'liq sinov: ilova ochiladi, ruxsatlar beriladi, bot soxta o'yinda ishlaydi.
set -x
mkdir -p natija; A="adb shell"; P=uz.nurbek.nbplays; K=uz.nurbek.surfbot
$A wm size 1080x2340; $A wm density 450; $A settings put system screen_off_timeout 1800000; $A settings put global hide_error_dialogs 1; sleep 45; $A am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null; $A input keyevent KEYCODE_HOME; sleep 5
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
# strim: telefondan kompyuterdagi sinov serveriga, keyin yozib olingan videoni tekshiramiz
timeout 60 ffmpeg -y -loglevel warning -listen 1 -i rtmp://127.0.0.1:1935/live/sinov -t 20 -c copy /tmp/strim.mkv > natija/ffmpeg.txt 2>&1 & F=$!
sleep 2; $A am start -n $P/$K.MainActivity --es sinov strim; sleep 2; $A am start -n $P/$K.MainActivity --es sinov yozuv; sleep 2; $A am start -n com.kiloo.subwaysurf/uz.nurbek.soxta.Oyin; sleep 25
$A screencap -p /sdcard/a.png; adb pull /sdcard/a.png natija/5_strim.png
$A am start -n $P/$K.MainActivity --es sinov stop; wait $F; sleep 3
ffprobe -v error -show_entries stream=codec_name,width,height,avg_frame_rate,sample_rate -show_entries format=duration -of compact /tmp/strim.mkv | tee natija/strim.txt; ffmpeg -y -v error -ss 8 -i /tmp/strim.mkv -frames:v 1 natija/6_strim_kadr.jpg
$A ls -la /sdcard/Movies/NBPlays | tee natija/yozuv.txt
$A am start -n $P/$K.MainActivity; sleep 3; $A screencap -p /sdcard/a.png; adb pull /sdcard/a.png natija/4_holat.png
adb logcat -d -s SurfBot:V SOXTA:V AndroidRuntime:E python.stdout:V python.stderr:V SINOV:V > natija/log.txt; tail -150 natija/log.txt
adb logcat -d --pid=$($A pidof $P) | tail -700 > natija/ilova.txt; exit 0
