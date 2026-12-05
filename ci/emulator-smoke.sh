#!/bin/sh
# Instalează APK-ul pe emulator, pornește aplicația de două ori și caută căderi în jurnal.
set -u
APK="$1"
PKG="app.halovyn.visualizer"
OUT="ci/emulator-out"
mkdir -p "$OUT"
adb wait-for-device
adb install -r -g "$APK" || { echo "Instalare eșuată"; exit 1; }
adb logcat -c
adb logcat -b crash -c || true

start() {
  adb shell am start -W -n "$PKG/.MainActivity" | tee -a "$OUT/am.txt"
  sleep 25
}

start
adb shell input keyevent KEYCODE_BACK
sleep 3
adb shell am force-stop "$PKG"
sleep 2
start

adb logcat -d -v threadtime > "$OUT/logcat.txt"
adb logcat -b crash -d -v threadtime > "$OUT/crash.txt" || true
adb shell run-as "$PKG" cat files/crash.txt > "$OUT/raport-aplicatie.txt" 2>/dev/null || true
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" > "$OUT/activitate.txt" || true
cat "$OUT/activitate.txt"

if grep -qE "FATAL EXCEPTION|HalovynCrash" "$OUT/logcat.txt" "$OUT/crash.txt" 2>/dev/null || grep -q CrashActivity "$OUT/activitate.txt" || [ -s "$OUT/raport-aplicatie.txt" ]; then
  echo "Aplicația a căzut:"
  grep -A40 -E "FATAL EXCEPTION|HalovynCrash" "$OUT/crash.txt" "$OUT/logcat.txt" 2>/dev/null | head -120
  cat "$OUT/raport-aplicatie.txt" 2>/dev/null | head -60
  exit 1
fi
echo "Pornire: ok, fără căderi"
