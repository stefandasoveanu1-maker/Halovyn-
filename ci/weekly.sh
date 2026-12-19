#!/bin/sh
# Verificare săptămânală: teste, profil de performanță, apoi AAB dacă există cheia.
set -u
ROOT="$(CDPATH= cd -- "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
MODE="tot"
if [ "${1:-}" = "--teste" ]; then
  MODE="teste"
fi
STATUS="$ROOT/ci/last-status.txt"
mkdir -p "$ROOT/ci/out" "$(dirname "$STATUS")"
if [ -d /workspace/folder ]; then
  mkdir -p /workspace/folder
fi

note() {
  printf '%s\n' "$1" >> "$STATUS"
}

save() {
  [ -d /workspace/folder ] || return 0
  cp -f "$STATUS" /workspace/folder/status-saptamanal.txt
  cp -f "$STATUS" /workspace/folder/status-lunar.txt
}

: > "$STATUS"
note "Halovyn 1.12.0 cod 101"
note "Data: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
note "Mod: $MODE"
DAY=$(date -u +%d)
if [ "$DAY" = "01" ]; then
  note "Ritm: lunar și săptămânal"
else
  note "Ritm: săptămânal, lunar în ziua de 1"
fi

rm -rf "$ROOT/ci/out"
mkdir -p "$ROOT/ci/out"
if [ -d core/src/main/kotlin ]; then
  GRADLE_BIN="${GRADLE:-gradle}"
  if [ ! -x "$GRADLE_BIN" ] && [ -x /tmp/gradle-9.1.0/bin/gradle ]; then
    GRADLE_BIN=/tmp/gradle-9.1.0/bin/gradle
  fi
  if ! GRADLE="$GRADLE_BIN" sh "$ROOT/ci/gradle-retry.sh" :core:compileKotlin :core:compileTestKotlin :core:check --no-daemon; then
    note "Teste: eșuat la compilarea Kotlin"
    save
    exit 1
  fi
else
  find core/src/main/java core/src/test/java app/src/test/java -name '*.java' > "$ROOT/ci/sources.txt"
  if ! javac --release 17 -encoding UTF-8 -d "$ROOT/ci/out" @"$ROOT/ci/sources.txt"; then
    note "Teste: eșuat la compilare"
    save
    exit 1
  fi
fi

START=$(date +%s)
set --
if [ -f "$ROOT/ci/baseline.txt" ]; then
  # shellcheck disable=SC2046
  set -- $(cat "$ROOT/ci/baseline.txt")
fi
if [ -d core/src/main/kotlin ]; then
  if ! GRADLE="$GRADLE_BIN" sh "$ROOT/ci/gradle-retry.sh" :core:checkRules :app:checkQueueFilterTest :app:checkPaceContractTest :app:checkPlayFixTest --no-daemon > "$ROOT/ci/test.out" 2>&1; then
    note "Teste: eșuat"
    note "Detaliu: $(tail -n 1 "$ROOT/ci/test.out" 2>/dev/null || echo necunoscut)"
    save
    exit 1
  fi
elif ! java -cp "$ROOT/ci/out" app.halovyn.visualizer.QueueFilterTest "$@" > "$ROOT/ci/test.out" 2>&1; then
  note "Teste: eșuat"
  note "Detaliu: $(tail -n 1 "$ROOT/ci/test.out" 2>/dev/null || echo necunoscut)"
  save
  exit 1
fi
if grep -E "ACCESS_(FINE|COARSE|BACKGROUND)_LOCATION" "$ROOT/app/src/main/AndroidManifest.xml" >/dev/null; then
  note "GPS: permisiune găsită"
  save
  exit 1
fi
MIC_COUNT=$(grep -c "android.permission.RECORD_AUDIO" "$ROOT/app/src/main/AndroidManifest.xml" || true)
if [ "$MIC_COUNT" != 1 ] || grep -q "FOREGROUND_SERVICE_MICROPHONE" "$ROOT/app/src/main/AndroidManifest.xml"; then
  note "Microfon: permisiune greșită"
  save
  exit 1
fi
if grep -qE "LEANBACK|android:banner=|android.hardware.type.(automotive|television|pc)" "$ROOT/app/src/main/AndroidManifest.xml" || ! grep -q 'android.hardware.touchscreen" android:required="true"' "$ROOT/app/src/main/AndroidManifest.xml"; then
  note "Dispozitive: aplicația trebuie să rămână doar pentru telefoane și tablete"
  save
  exit 1
fi
END=$(date +%s)
note "Teste: ok"
PROF="$(grep '^Profil:' "$ROOT/ci/test.out" | tail -n 1 || true)"
VERDICT="$(grep '^Verdict:' "$ROOT/ci/test.out" | tail -n 1 || true)"
DELTA="$(grep '^Delta:' "$ROOT/ci/test.out" | tail -n 1 || true)"
BAT="$(grep '^Baterie:' "$ROOT/ci/test.out" | tail -n 1 || true)"
MIUI="$(grep '^MIUI:' "$ROOT/ci/test.out" | tail -n 1 || true)"
CURENT="$(grep '^Curent:' "$ROOT/ci/test.out" | tail -n 1 || true)"
ENERGIE="$(grep '^Energie:' "$ROOT/ci/test.out" | tail -n 1 || true)"
FUNDAL="$(grep '^Fundal:' "$ROOT/ci/test.out" | tail -n 1 || true)"
RAM="$(grep '^RAM:' "$ROOT/ci/test.out" | tail -n 1 || true)"
PERF="$(grep '^Performanță:' "$ROOT/ci/test.out" | tail -n 1 || true)"
CONSUM="$(grep '^Consum:' "$ROOT/ci/test.out" | tail -n 1 || true)"
ZI="$(grep '^Zi:' "$ROOT/ci/test.out" | tail -n 1 || true)"
LACAT="$(grep '^Lacăt:' "$ROOT/ci/test.out" | tail -n 1 || true)"
LOCATIE="$(grep '^Locație:' "$ROOT/ci/test.out" | tail -n 1 || true)"
CAPTURA="$(grep '^Captură:' "$ROOT/ci/test.out" | tail -n 1 || true)"
SENZOR="$(grep '^Senzor:' "$ROOT/ci/test.out" | tail -n 1 || true)"
MIC="$(grep '^Microfon:' "$ROOT/ci/test.out" | tail -n 1 || true)"
HEAP="$(grep '^Heap:' "$ROOT/ci/test.out" | tail -n 1 || true)"
TELEFON="$(grep '^Telefon:' "$ROOT/ci/test.out" | tail -n 1 || true)"
BASE="$(grep '^Baza:' "$ROOT/ci/test.out" | tail -n 1 || true)"
if [ -z "$PROF" ] || [ -z "$VERDICT" ] || [ -z "$DELTA" ] || [ -z "$BAT" ] || [ -z "$MIUI" ] || [ -z "$CURENT" ] || [ -z "$ENERGIE" ] || [ -z "$FUNDAL" ] || [ -z "$RAM" ] || [ -z "$PERF" ] || [ -z "$CONSUM" ] || [ -z "$ZI" ] || [ -z "$LACAT" ] || [ -z "$LOCATIE" ] || [ -z "$CAPTURA" ] || [ -z "$SENZOR" ] || [ -z "$MIC" ] || [ -z "$HEAP" ] || [ -z "$TELEFON" ]; then
  note "Profil: lipsă"
  save
  exit 1
fi
note "$PROF"
note "$VERDICT"
note "$DELTA"
note "$BAT"
note "$MIUI"
note "$CURENT"
note "$ENERGIE"
note "$FUNDAL"
note "$RAM"
note "$PERF"
note "$CONSUM"
note "$ZI"
note "$LACAT"
note "$LOCATIE"
note "$CAPTURA"
note "$SENZOR"
note "$MIC"
note "$HEAP"
note "$TELEFON"
note "Durată teste: $((END - START)) s"
if [ -d /workspace/folder ]; then
  {
    echo "Halovyn 1.12.0 cod 100"
    echo "Data: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "$BAT"
    echo "$CURENT"
    echo "$ENERGIE"
    echo "$FUNDAL"
    echo "$RAM"
    echo "$PERF"
    echo "$CONSUM"
    echo "$ZI"
    echo "$LACAT"
    echo "$LOCATIE"
    echo "$CAPTURA"
    echo "$SENZOR"
    echo "$MIC"
    echo "$HEAP"
    echo "$TELEFON"
    echo "$MIUI"
  } > /workspace/folder/raport-baterie.txt
fi
if [ -n "$BASE" ]; then
  printf '%s\n' "${BASE#Baza: }" > "$ROOT/ci/baseline.txt"
fi

if [ "$MODE" = "teste" ]; then
  note "Build: sărit (doar teste)"
  save
  cat "$STATUS"
  exit 0
fi

GRADLE="${GRADLE:-/tmp/gradle-9.1.0/bin/gradle}"
export ANDROID_HOME="${ANDROID_HOME:-/tmp/android-sdk}"
export AURA_KEYSTORE="${AURA_KEYSTORE:-/workspace/artifacts/aura-upload.jks}"
if [ -z "${AURA_STORE_PASS:-}" ] && [ -f /workspace/artifacts/aura-upload-password.txt ]; then
  AURA_STORE_PASS="$(cat /workspace/artifacts/aura-upload-password.txt)"
  export AURA_STORE_PASS
  export AURA_KEY_PASS="$AURA_STORE_PASS"
fi

if [ ! -x "$GRADLE" ] || [ ! -f "$AURA_KEYSTORE" ]; then
  note "Build: sărit (lipsește Gradle sau cheia)"
  save
  cat "$STATUS"
  exit 0
fi

if ! "$GRADLE" :app:assembleRelease :app:bundleRelease --offline --no-daemon; then
  note "Build: eșuat"
  save
  exit 1
fi

APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
AAB="$ROOT/app/build/outputs/bundle/release/app-release.aab"
BT="$(find "$ANDROID_HOME/build-tools" -maxdepth 1 -type d 2>/dev/null | sort | tail -1)"
BADGE="necunoscut"
if [ -n "$BT" ] && [ -x "$BT/aapt2" ]; then
  BADGE="$("$BT/aapt2" dump badging "$APK" | head -1)"
fi
SIGN="lipsește"
if [ -n "$BT" ] && [ -x "$BT/apksigner" ]; then
  if "$BT/apksigner" verify --verbose "$APK" 2>&1 | grep -q "Verified using v2 scheme (APK Signature Scheme v2): true" \
    && "$BT/apksigner" verify --verbose "$APK" 2>&1 | grep -q "Verified using v3 scheme (APK Signature Scheme v3): true"; then
    SIGN="v2 și v3"
  else
    note "Build: semnare eșuată"
    save
    exit 1
  fi
fi
note "Build: ok"
note "Semnare: $SIGN"
note "Pachet: $BADGE"
note "APK: $(wc -c < "$APK" | tr -d ' ') octeți"
note "AAB: $(wc -c < "$AAB" | tr -d ' ') octeți"

if [ -d /workspace/folder ]; then
  cp -f "$APK" /workspace/folder/Halovyn-cod-100.apk
  cp -f "$AAB" /workspace/folder/Halovyn-cod-100.aab
  save
fi
cat "$STATUS"
