#!/bin/bash
# Prueba en un celular simulado: pone el APK de los amigos, apaga la música, actualiza a la versión de Play sin internet y mira que siga todo.
set -x
ADB=$(which adb); adb() { timeout 90 "$ADB" "$@"; }
P=ar.yoel.warlordsfall; mkdir -p fotos; foto() { adb exec-out screencap -p > fotos/$1.png; }
abrir() { adb shell am start -n $P/.MainActivity; sleep ${1:-40}; }
datos() { adb shell "su 0 sh -c 'cat /data/data/$P/app_webview/Default/Local\ Storage/leveldb/*.log /data/data/$P/app_webview/Default/Local\ Storage/leveldb/*.ldb'" 2>/dev/null | tr -c '[:print:]' '\n' | grep -c horde; }
adb shell wm size 1080x2216; adb shell settings put global window_animation_scale 0; adb shell settings put secure immersive_mode_confirmations confirmed
foco() { adb shell dumpsys activity activities | grep -m1 topResumedActivity; }
errores() { adb logcat -d -b crash,main,system | grep -iE "FATAL|AndroidRuntime|tombstone|died|crash|Displayed|Force finish" | grep -iE "warlords|webview|chromium" | tail -${1:-15}; }
sleep 20; adb shell input keyevent HOME; adb install amigos.apk; abrir 40; foco; foto 1-apk-portada; errores
if ! foco | grep -q warlords; then abrir 30; foco; foto 1b-apk-portada; errores; fi
adb shell input tap 540 1960; sleep 10; adb shell input tap 966 655; sleep 4; foto 2-apk-musica-apagada; datos
adb shell input keyevent HOME; sleep 5; adb shell am force-stop $P
adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable; adb shell svc data disable; sleep 4; adb shell ping -c1 -W2 8.8.8.8
adb install -r play.apk || exit 1
adb logcat -c; abrir 25; foco; foto 3-play-portada
adb shell input tap 540 1960; sleep 10; foto 4-play-menu; datos
adb shell input keyevent BACK; sleep 3; foto 5-play-atras-en-menu; adb shell input keyevent BACK; sleep 3
adb shell input tap 540 1665; sleep 12; adb shell input tap 540 1370; sleep 12; foto 6-play-partida
adb shell input keyevent BACK; sleep 4; foto 7-play-atras-en-partida; foco
adb shell input keyevent HOME; sleep 2; adb shell input swipe 540 1700 540 400 300; sleep 4; foto 8-icono
adb shell dumpsys package $P | grep -E "versionCode|versionName|targetSdk|permission"; errores 30; adb shell pidof $P
