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
pagina() { node play/pagina.js "$1"; }
LEER='JSON.stringify({version: document.getElementById("titleVer").textContent, moneda: save.coins, mapa1: (save.mapWins||{}).m1, musica: (save.set||{}).prueba, copias: await caches.keys(), sw: (await navigator.serviceWorker.getRegistrations()).length, red: await fetch("https://example.com/").then(r => r.status).catch(e => "sin red"), modo: state.mode, salir: !!document.getElementById("exitAsk")})'
sleep 20; adb shell input keyevent HOME; adb install amigos.apk; abrir 40; foco; foto 1-apk; errores
adb logcat -d -b crash | tail -40; adb logcat -d | grep -B3 -A3 -iE 'app died|has died|signal [0-9]+|lowmemory|Killing' | grep -i -A2 -B2 'warlords\|webview' | tail -30
foco | grep -q warlords || { abrir 30; foco; }
for i in 1 2 3 4 5 6 7 8; do pagina 'typeof save + document.getElementById("titleVer").textContent' | tee /tmp/v | grep -q v1 && break; sleep 8; done; cat /tmp/v
echo 'PROGRESO ANTES:'; pagina "(async () => { save.coins = 4321; save.mapWins = Object.assign(save.mapWins || {}, { m1: 7 }); save.set = Object.assign(save.set || {}, { prueba: 'ok' }); persist(); await new Promise(z => setTimeout(z, 1500)); return $LEER; })()"
sleep 8; adb shell input keyevent HOME; sleep 6; adb shell am force-stop $P
adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable; adb shell svc data disable; sleep 4; adb shell ping -c1 -W2 8.8.8.8
adb install -r play.apk || exit 1
adb logcat -c; abrir 30; foco; foto 2-play
for i in 1 2 3 4 5 6; do pagina 'typeof save + document.getElementById("titleVer").textContent' | grep -q v1 && break; sleep 8; done
echo "PROGRESO DESPUES:"; pagina "(async () => $LEER)()"
pagina 'document.getElementById("playBtn").click(), 1'; sleep 12; adb shell input keyevent BACK; sleep 4
echo "ATRAS EN EL MENU (salir debe ser true):"; pagina "(async () => $LEER)()"; adb shell input keyevent BACK; sleep 3; echo "ATRAS OTRA VEZ (false):"; pagina "(async () => $LEER)()"; foto 3-play-menu
pagina 'save.story = {m1:1}, save.tut = 1, startGame("warrior"), document.querySelectorAll(".overlay").forEach(o => o.classList.add("hidden")), 1'; sleep 15; foto 4-play-partida; adb shell input keyevent BACK; sleep 4
echo "ATRAS JUGANDO (modo paused):"; pagina "(async () => $LEER)()"; foto 5-play-pausa
adb shell input keyevent HOME; sleep 3; adb shell input swipe 540 1700 540 400 300; sleep 4; adb shell input swipe 540 1700 540 400 300; sleep 3; foto 6-icono
adb shell dumpsys package $P | grep -E "versionCode|versionName|targetSdk|permission"; errores 30; adb shell pidof $P
