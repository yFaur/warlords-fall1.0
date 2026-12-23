#!/bin/bash
# Prueba en un celular simulado: pone el APK de los amigos, apaga la música, actualiza a la versión de Play sin internet y mira que siga todo.
set -x
ADB=$(which adb); adb() { timeout 90 "$ADB" "$@"; }
P=ar.yoel.warlordsfall; mkdir -p fotos; foto() { adb exec-out screencap -p > fotos/$1.png; }
abrir() { adb shell am start -n $P/.MainActivity; sleep ${1:-40}; }
datos() { adb shell "su 0 sh -c 'cat /data/data/$P/app_webview/Default/Local\ Storage/leveldb/*.log /data/data/$P/app_webview/Default/Local\ Storage/leveldb/*.ldb'" 2>/dev/null | tr -c '[:print:]' '\n' | grep -c horde; }
adb shell wm size 1080x2216; adb shell settings put global window_animation_scale 0; adb shell settings put secure immersive_mode_confirmations confirmed
adb install amigos.apk; abrir 45; foto 1-apk-portada
adb shell input tap 540 1960; sleep 12; adb shell input tap 966 684; sleep 5; foto 2-apk-musica-apagada; datos
adb shell am force-stop $P
adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable; adb shell svc data disable; sleep 4; adb shell ping -c1 -W2 8.8.8.8
adb install -r play.apk || exit 1
adb logcat -c; abrir 40; foto 3-play-portada
adb shell input tap 540 1960; sleep 12; foto 4-play-menu; datos
adb shell input tap 540 1685; sleep 25; foto 5-play-partida
adb shell input keyevent BACK; sleep 5; foto 6-play-atras
adb shell dumpsys package $P | grep -E "versionCode|versionName|targetSdk|permission" ; adb logcat -d | grep -iE "chromium|AndroidRuntime|FATAL" | tail -30
adb shell pidof $P
