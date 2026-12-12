#!/bin/sh
# Instalează APK-ul pe emulator, pornește aplicația de două ori și caută căderi în jurnal.
set -u
APK="$1"
PKG="app.halovyn.visualizer"
# Căderea contează doar dacă procesul căzut e Halovyn (și procesul „:crash”): pe emulatoarele cu Google Play,
# Google Play Services (com.google.android.gms.persistent) cade uneori singur, fără legătură cu aplicația, iar
# testul pica degeaba. Pe lângă excepțiile Java se prind și căderile native ale aplicației (>>> pachet <<<).
cadere() {
  if grep -h -A2 "FATAL EXCEPTION" "$@" 2>/dev/null | grep -qE "Process: $PKG(:[a-z]+)?, PID"; then
    return 0
  fi
  grep -qhE "HalovynCrash|>>> $PKG(:[a-z]+)? <<<" "$@" 2>/dev/null
}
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

# Doar deschisă, fără muzică, aplicația nu trebuie să pună serviciul de redare în prim-plan
# (notificare media și card în centrul de control la fiecare deschidere, greu pe HyperOS/MIUI).
PRIMPLAN=ok
adb shell dumpsys activity services "$PKG" | tr -d '\r' > "$OUT/servicii-pornire.txt" 2>/dev/null || true
if grep -q "isForeground=true" "$OUT/servicii-pornire.txt"; then
  echo "Pornire: serviciul de redare e în prim-plan fără muzică"
  grep -B3 -A3 "isForeground=true" "$OUT/servicii-pornire.txt" | head -20
  PRIMPLAN=rau
else
  echo "Pornire: serviciul de redare nu e în prim-plan fără muzică (ok)"
fi

# Schimbări de configurație cu aplicația deschisă: mărimea fontului din Setări și lățimea ecranului
# (ca la rotire, ferestre multiple, pliabile sau tablete). Resursele aplicației trebuie să urmeze
# telefonul, nu să rămână la valorile de la deschidere. APK-ul debug scrie în jurnal (HalovynConfig)
# resursele lângă configurația sistemului, la fiecare schimbare și la fiecare fereastră nouă (pe
# Android 7.x fereastra se reface o dată după schimbarea fontului). După fiecare schimbare, ultima
# linie trebuie să aibă aceleași valori în resurse și la sistem.
CONFIG=ok
linii_config() {
  adb logcat -d -s HalovynConfig:I | tr -d '\r' | grep "resurse " || true
}
# Ultima linie din fișierul $1 are resursele diferite de sistem?
diferita() {
  tail -n 1 "$1" | awk -F' [|] ' '{ a = $1; b = $2; sub(/.*resurse /, "", a); sub(/^sistem /, "", b); if (a != b) bad = 1 } END { exit bad ? 0 : 1 }'
}
MARIME=$(adb shell wm size | tr -d '\r' | sed -n 's/^Physical size: *\([0-9]*\)x\([0-9]*\).*/\1 \2/p' | head -n 1)
adb shell settings put system font_scale 1.3
sleep 8
linii_config > "$OUT/configuratie-font.txt"
if [ -n "$MARIME" ]; then
  set -- $MARIME
  adb shell wm size "$(($1 * 3 / 4))x$2"
  sleep 8
fi
linii_config > "$OUT/configuratie.txt"
adb shell settings put system font_scale 1.0
adb shell wm size reset
sleep 6
if [ ! -s "$OUT/configuratie.txt" ]; then
  echo "Configurație: schimbarea fontului și a ecranului nu a ajuns la aplicație (fără linii HalovynConfig)"
  if echo "$APK" | grep -q debug; then
    CONFIG=rau
  fi
elif { [ -s "$OUT/configuratie-font.txt" ] && diferita "$OUT/configuratie-font.txt"; } || diferita "$OUT/configuratie.txt"; then
  echo "Configurație: resursele au rămas la valorile vechi:"
  cat "$OUT/configuratie.txt"
  CONFIG=rau
else
  echo "Configurație: resursele urmează fontul și ecranul telefonului (ok)"
  cat "$OUT/configuratie.txt"
fi

# Starea sesiunii media a aplicației (3 = redă, 2 = pauză), din dumpsys media_session.
# Android vechi scrie „state=3”, cel nou „state=PLAYING(3)”.
stare() {
  adb shell dumpsys media_session | tr -d '\r' | awk -v p="package=$PKG" '
    index($0, p) { in_pkg = 1; next }
    in_pkg && /package=/ { in_pkg = 0 }
    in_pkg && match($0, /state=PlaybackState \{state=[A-Z_]*\(?[0-9]+/) {
      s = substr($0, RSTART, RLENGTH); sub(/.*\{state=/, "", s); gsub(/[^0-9]/, "", s); print s; exit
    }'
}

# Așteaptă până la $2 secunde starea $1.
asteapta() {
  i=0
  while [ "$i" -lt "$2" ]; do
    [ "$(stare)" = "$1" ] && return 0
    sleep 1
    i=$((i + 1))
  done
  return 1
}

REDARE=ok
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
python3 ci/proba-wav.py "$OUT/halovyn-proba.wav"
adb shell mkdir -p /sdcard/Music
adb push "$OUT/halovyn-proba.wav" /sdcard/Music/halovyn-proba.wav
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/halovyn-proba.wav >/dev/null 2>&1 || true
i=0
until adb shell content query --uri content://media/external/audio/media --projection _display_name 2>/dev/null | grep -q halovyn-proba; do
  i=$((i + 1))
  if [ "$i" -ge 60 ]; then
    echo "Piesa de probă nu a apărut în biblioteca media"
    REDARE=esuat
    break
  fi
  sleep 1
done
# Pe Android 11 (API 30), „adb push” lasă fișierul marcat permanent „în curs” (is_pending=1), iar
# Android ascunde de celelalte aplicații fișierele în curs. Pe un telefon real, descărcarea sau
# copierea terminată îl marchează gata; facem la fel aici (shell este proprietarul fișierului).
if [ "$REDARE" = ok ] && adb shell content query --uri content://media/external/audio/media --projection _display_name:is_pending 2>/dev/null | tr -d '\r' | grep halovyn-proba | grep -q "is_pending=1"; then
  echo "Piesa de probă era „în curs” (is_pending=1); o marchez gata, ca după o copiere terminată"
  # Android 11 refuză modificarea pe toată colecția; o facem pe adresa exactă a piesei.
  ID=$(adb shell content query --uri content://media/external/audio/media --projection _id:_display_name 2>/dev/null | tr -d '\r' | grep halovyn-proba | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | head -n 1)
  if [ -n "$ID" ]; then
    adb shell content update --uri "content://media/external/audio/media/$ID" --bind is_pending:i:0 || true
  fi
  sleep 2
  # Dacă tot e „în curs”, o copiem din nou printr-o copiere obișnuită (cp), care se închide normal.
  if adb shell content query --uri content://media/external/audio/media --projection _display_name:is_pending 2>/dev/null | tr -d '\r' | grep halovyn-proba | grep -q "is_pending=1"; then
    echo "Piesa e tot „în curs”; o copiez din nou cu cp"
    adb push "$OUT/halovyn-proba.wav" /data/local/tmp/halovyn-proba.wav >/dev/null
    adb shell rm -f /sdcard/Music/halovyn-proba.wav
    sleep 2
    adb shell cp /data/local/tmp/halovyn-proba.wav /sdcard/Music/halovyn-proba.wav
  fi
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/halovyn-proba.wav >/dev/null 2>&1 || true
  sleep 3
fi

# Pe Android 11+ fișierul copiat intră întâi în MediaStore fără scanare (fără durată, uneori „în
# curs” și văzut doar de shell). Așteptăm scanarea completă, ca aplicația să vadă piesa ca un
# utilizator care și-a copiat muzica pe telefon.
if [ "$REDARE" = ok ]; then
  i=0
  until adb shell content query --uri content://media/external/audio/media --projection _display_name --where "duration\>0" 2>/dev/null | grep -q halovyn-proba; do
    i=$((i + 1))
    if [ "$i" -ge 45 ]; then
      echo "Piesa de probă nu are încă durată în biblioteca media (continui)"
      break
    fi
    [ $((i % 10)) -eq 1 ] && adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/halovyn-proba.wav >/dev/null 2>&1
    sleep 1
  done
fi

# Coloanele piesei de probă din MediaStore, pentru diagnostic.
biblioteca() {
  adb shell content query --uri content://media/external/audio/media --projection _id:_display_name:mime_type:duration:is_music:is_pending:is_ringtone:is_notification:is_alarm 2>&1 | tr -d '\r' | grep halovyn-proba || echo "(rândul nu e vizibil pentru shell)"
}

if [ "$REDARE" = ok ]; then
  echo "Redare: pun piesa de probă în coadă"
  biblioteca
  PROBA=$(adb shell am start -W -n "$PKG/.ProbeActivity" 2>&1 | tr -d '\r')
  # Dacă biblioteca nu era încă gata, proba mai încearcă de două ori.
  for retry in 1 2; do
    sleep 3
    if adb logcat -d -s HalovynProbe:I 2>/dev/null | tr -d '\r' | tail -n 1 | grep -q "piese adăugate: 0"; then
      echo "Redare: proba n-a găsit piesa, reîncerc ($retry)"
      sleep 5
      adb shell am start -W -n "$PKG/.ProbeActivity" >/dev/null 2>&1
    else
      break
    fi
  done
  if echo "$PROBA" | grep -qiE "does not exist|Error type 3|unable to resolve" && ! echo "$APK" | grep -q debug; then
    # ProbeActivity există doar în APK-ul debug; APK-ul de lansare nu o are.
    # Redarea e verificată pe fiecare PR cu APK-ul debug; aici verificăm doar pornirea și căderile.
    echo "Redare: APK fără ProbeActivity (APK de lansare); testul de redare rulează doar cu APK-ul debug"
    REDARE=sarit
  elif asteapta 3 30; then
    echo "Redare: piesa rulează"
  else
    echo "Redare: piesa nu a pornit (stare: $(stare))"
    biblioteca
    REDARE=esuat
  fi
fi

if [ "$REDARE" = ok ]; then
  sleep 5
  adb shell input keyevent KEYCODE_MEDIA_PAUSE
  if asteapta 2 10; then
    echo "Redare: pauză ok"
  else
    echo "Redare: pauza nu a mers (stare: $(stare))"
    REDARE=esuat
  fi
fi

if [ "$REDARE" = ok ]; then
  # Aplicația în fundal, cu serviciul scos din prim-plan după pauză; de la Android 8
  # sistemul o face „inactivă”, ca după o pauză lungă cu telefonul blocat.
  adb shell input keyevent KEYCODE_HOME
  sleep 5
  if [ "$SDK" -ge 26 ]; then
    adb shell am make-uid-idle "$PKG" || true
  fi
  sleep 2
  adb shell input keyevent KEYCODE_MEDIA_PLAY
  if asteapta 3 15; then
    echo "Redare: reluare din fundal ok"
  else
    echo "Redare: reluarea din fundal nu a mers (stare: $(stare))"
    REDARE=esuat
  fi
  sleep 3
  adb shell input keyevent KEYCODE_MEDIA_PAUSE
fi
adb shell dumpsys media_session > "$OUT/media-session.txt" 2>/dev/null || true

adb logcat -d -v threadtime > "$OUT/logcat.txt"
adb logcat -b crash -d -v threadtime > "$OUT/crash.txt" || true
adb shell run-as "$PKG" cat files/crash.txt > "$OUT/raport-aplicatie.txt" 2>/dev/null || true
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" > "$OUT/activitate.txt" || true
cat "$OUT/activitate.txt"

if cadere "$OUT/logcat.txt" "$OUT/crash.txt" || grep -q CrashActivity "$OUT/activitate.txt" || [ -s "$OUT/raport-aplicatie.txt" ]; then
  echo "Aplicația a căzut:"
  grep -A40 -E "FATAL EXCEPTION|HalovynCrash" "$OUT/crash.txt" "$OUT/logcat.txt" 2>/dev/null | head -120
  cat "$OUT/raport-aplicatie.txt" 2>/dev/null | head -60
  exit 1
fi
# Blocări la redare, pauză sau reluarea din fundal: ANR declarat de sistem sau raportul HangWatch
# (firul principal stat pe loc peste 5 s), la fel ca în ci/emulator-play.sh.
if grep -qE "ANR in $PKG|(not responding|isn't responding).*$PKG" "$OUT/logcat.txt" 2>/dev/null; then
  echo "ANR: aplicația nu a răspuns în timpul testului de pornire și redare"
  grep -A25 -E "ANR in $PKG" "$OUT/logcat.txt" | head -40
  exit 1
fi
adb shell "run-as $PKG cat files/hang.txt 2>/dev/null" > "$OUT/blocare.txt" 2>/dev/null || true
if [ -s "$OUT/blocare.txt" ]; then
  echo "Firul principal s-a blocat (HangWatch):"
  head -60 "$OUT/blocare.txt"
  exit 1
fi
if [ "$PRIMPLAN" = rau ]; then
  echo "Testul de pornire a eșuat: notificare de redare în prim-plan fără muzică"
  exit 1
fi
if [ "$CONFIG" = rau ]; then
  echo "Testul de configurație a eșuat: resursele nu urmează fontul sau ecranul telefonului"
  exit 1
fi
if [ "$REDARE" = esuat ]; then
  echo "Testul de redare a eșuat; jurnalul aplicației:"
  grep -E "HalovynProbe|Halovyn|MediaPlayer|AudioTrack" "$OUT/logcat.txt" | tail -60
  exit 1
fi
if [ "$REDARE" = sarit ]; then
  echo "Pornire: ok, fără căderi (redarea se verifică pe PR-uri cu APK-ul debug)"
else
  echo "Pornire și redare: ok, fără căderi"
fi
