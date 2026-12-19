#!/bin/sh
# Imită instalarea din Google Play: AAB împărțit în APK-uri (bundletool), FĂRĂ permisiuni acordate,
# pornire din lansator ca butonul „Deschide”, apoi actualizare peste instalare și o nouă pornire.
# Cu al treilea argument (AAB-ul ultimei versiuni lansate): întâi instalează versiunea veche, o deschide
# și trece prin ghid, apoi actualizează peste ea cu versiunea nouă, ca la o actualizare din Google Play,
# și verifică prima deschidere (ANR, hang.txt, cădere) și că setările nu s-au pierdut.
# Caută „Aplicația nu răspunde” (ANR) și salvează stiva firului principal când aplicația se blochează.
set -u
AAB="$1"
BUNDLETOOL="$2"
ANTERIOR="${3:-}"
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
OUT="ci/emulator-out/play"
mkdir -p "$OUT"
adb wait-for-device
adb root >/dev/null 2>&1 || true
sleep 3
adb wait-for-device
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "Android API $SDK"
# Asistentul de configurare din imaginea Google a emulatorului (com.google.android.sdksetup) poate da singur
# „nu răspunde” pe Android 12 și își pune fereastra peste aplicația testată. Telefonul e deja configurat,
# deci îl oprim; dacă pachetul nu există pe imagine, comanda nu face nimic. Aplicația nu e atinsă.
adb shell pm disable-user --user 0 com.google.android.sdksetup >/dev/null 2>&1 || true

# AAB-ul de depanare nu e semnat; bundletool semnează APK-urile cu cheia de depanare (ca Play cu cheia lui).
KS="${HOME}/.android/debug.keystore"
if [ ! -s "$KS" ]; then
  mkdir -p "${HOME}/.android"
  keytool -genkeypair -noprompt -keystore "$KS" -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
java -jar "$BUNDLETOOL" build-apks --bundle="$AAB" --output="$OUT/halovyn.apks" --connected-device --overwrite \
  --ks="$KS" --ks-pass=pass:android --ks-key-alias=androiddebugkey --key-pass=pass:android \
  || { echo "bundletool build-apks a eșuat"; exit 1; }

if [ -n "$ANTERIOR" ]; then
  [ -s "$ANTERIOR" ] || { echo "Lipsește AAB-ul versiunii lansate anterior: $ANTERIOR"; exit 1; }
  # Aceeași semnătură ca setul nou (cheia de depanare), ca actualizarea să fie acceptată de sistem.
  java -jar "$BUNDLETOOL" build-apks --bundle="$ANTERIOR" --output="$OUT/anterior.apks" --connected-device --overwrite \
    --ks="$KS" --ks-pass=pass:android --ks-key-alias=androiddebugkey --key-pass=pass:android \
    || { echo "bundletool build-apks a eșuat pentru versiunea anterioară"; exit 1; }
fi

instaleaza() {
  java -jar "$BUNDLETOOL" install-apks --apks="$OUT/${1:-halovyn}.apks" || { echo "Instalare eșuată"; exit 1; }
}

# Valoarea wizardDone din preferințe („true”, „false” sau gol dacă nu există încă).
ghid_gata() {
  adb shell "cat /data/data/$PKG/shared_prefs/halovyn.xml 2>/dev/null" | tr -d '\r' \
    | sed -n 's/.*name="wizardDone" value="\([a-z]*\)".*/\1/p' | head -1
}

RAU=0

# Stiva firului principal (SIGQUIT scrie în /data/anr), ca să vedem unde stă aplicația.
stiva() {
  pid=$(adb shell pidof "$PKG" | tr -d '\r')
  if [ -z "$pid" ]; then
    echo "($1: procesul nu rulează)"
    return
  fi
  adb shell "rm -f /data/anr/*" >/dev/null 2>&1 || true
  adb shell kill -3 "$pid" >/dev/null 2>&1 || true
  sleep 4
  adb shell "cat /data/anr/* 2>/dev/null" > "$OUT/stiva-$1.txt" 2>/dev/null || true
  if [ ! -s "$OUT/stiva-$1.txt" ]; then
    adb logcat -d -v threadtime | grep -A60 "\"main\"" > "$OUT/stiva-$1.txt" || true
  fi
  echo "--- Firul principal ($1) ---"
  awk '/^"main"/{p=1} p{print} p&&/^$/{exit}' "$OUT/stiva-$1.txt" | head -60
}

# Apasă un buton după id (uiautomator), ca un om. Întoarce 1 dacă butonul nu e pe ecran.
apasa() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  xy=$(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep "resource-id=\"$PKG:id/$1\"" | head -1 \
    | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p')
  [ -n "$xy" ] || return 1
  set -- $xy
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )) >/dev/null 2>&1
  echo "  apăsat"
  return 0
}

# Pornește ca din lansator, atinge ecranul ca un om și verifică dacă aplicația răspunde.
deschide() {
  eticheta="$1"
  fara_ghid="${2:-}"
  adb logcat -c
  adb logcat -b crash -c >/dev/null 2>&1 || true
  t0=$(date +%s)
  adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 4
  # După actualizare, ghidul de început nu are voie să reapară: ar însemna că setările s-au pierdut.
  if [ -n "$fara_ghid" ]; then
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    if adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q "resource-id=\"$PKG:id/wizard_go\""; then
      echo "[$eticheta] Ghidul de început a reapărut după actualizare: setările utilizatorului s-au pierdut"
      RAU=1
    fi
  fi
  # Ghidul de la prima deschidere: limba, apoi „Începe”; apoi butonul Play (cere permisiunea pentru muzică).
  for pas in wizard_go wizard_go play; do
    echo "  [$eticheta] butonul $pas"
    apasa "$pas" || echo "  (butonul $pas nu e pe ecran)"
    sleep 5
  done
  adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
  sleep 2
  w=$(adb shell wm size | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -1)
  x=$(echo "$w" | awk '{print int($1/2)}')
  y=$(echo "$w" | awk '{print int($2*0.85)}')
  i=0
  while [ "$i" -lt 6 ]; do
    adb shell input tap "$x" "$y" >/dev/null 2>&1 || true
    sleep 2
    i=$((i + 1))
  done
  sleep 10
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/ui.xml > "$OUT/ecran-$eticheta.xml" 2>/dev/null || true
  adb exec-out screencap -p > "$OUT/ecran-$eticheta.png" 2>/dev/null || true
  adb logcat -d -v threadtime > "$OUT/logcat-$eticheta.txt"
  adb logcat -b crash -d -v threadtime > "$OUT/crash-$eticheta.txt" 2>/dev/null || true
  # Limba: emulatorul e în engleză, iar ghidul alege limba telefonului. Niciun text de pe ecran nu
  # trebuie să rămână în română (ex. „Difuzor”, „Încarcă o piesă” venite din serviciul de redare).
  limba=$(adb shell getprop persist.sys.locale | tr -d '\r')
  [ -n "$limba" ] || limba=$(adb shell getprop ro.product.locale | tr -d '\r')
  case "$limba" in
    en*)
      ro=$(grep -o 'text="[^"]*"\|content-desc="[^"]*"' "$OUT/ecran-$eticheta.xml" 2>/dev/null \
        | grep -E 'ă|â|î|ș|ț|ş|ţ|Ă|Â|Î|Ș|Ț|Difuzor|Căști|Microfon' | sort -u)
      if [ -n "$ro" ]; then
        echo "[$eticheta] Texte în română pe un telefon în engleză ($limba):"
        echo "$ro"
        RAU=1
      fi
      ;;
  esac
  focus=$(adb shell dumpsys window | tr -d '\r' | grep -E "mCurrentFocus|mFocusedApp" | head -2)
  echo "[$eticheta] $(( $(date +%s) - t0 )) s; $focus"
  # Fereastra „nu răspunde” contează când e a aplicației (titlul ei poartă numele pachetului). O fereastră
  # ANR a altei aplicații din imaginea emulatorului (de ex. com.google.android.sdksetup pe Android 12) se
  # notează, dar nu e o blocare Halovyn: stiva firului principal, HangWatch și căderile tot se verifică.
  if echo "$focus" | grep -qiE "Application Not Responding|not responding" && ! echo "$focus" | grep -qF "$PKG"; then
    echo "[$eticheta] Notă: fereastra ANR e a altei aplicații, nu a $PKG"
  fi
  if grep -qE "ANR in $PKG|(Application is not responding|isn't responding).*$PKG" "$OUT/logcat-$eticheta.txt" \
    || echo "$focus" | grep -iE "Application Not Responding|not responding" | grep -qF "$PKG"; then
    echo "[$eticheta] ANR: aplicația nu răspunde"
    grep -A25 -E "ANR in $PKG" "$OUT/logcat-$eticheta.txt" | head -40
    stiva "$eticheta"
    RAU=1
  elif adb shell "cat /data/data/$PKG/files/hang.txt 2>/dev/null" > "$OUT/blocare-$eticheta.txt" 2>/dev/null && [ -s "$OUT/blocare-$eticheta.txt" ]; then
    # HangWatch: firul principal a stat pe loc peste 5 s, chiar dacă sistemul n-a arătat dialogul ANR.
    echo "[$eticheta] Firul principal s-a blocat (HangWatch):"
    head -60 "$OUT/blocare-$eticheta.txt"
    adb shell "rm -f /data/data/$PKG/files/hang.txt" >/dev/null 2>&1 || true
    RAU=1
  elif cadere "$OUT/crash-$eticheta.txt" "$OUT/logcat-$eticheta.txt"; then
    echo "[$eticheta] Aplicația a căzut"
    grep -A40 -E "FATAL EXCEPTION|HalovynCrash" "$OUT/crash-$eticheta.txt" "$OUT/logcat-$eticheta.txt" | head -60
    RAU=1
  else
    # Chiar fără ANR declarat: firul principal trebuie să fie liber (nu în cod Halovyn).
    stiva "$eticheta-ok"
  fi
  grep -E "ActivityTaskManager: Displayed $PKG|Choreographer.*Skipped|Halovyn|AndroidRuntime" "$OUT/logcat-$eticheta.txt" | tail -15
}

# Profilul de pornire (baseline-prof.txt) trebuie scris pe telefon după instalare și după actualizare,
# ca ART să compileze dinainte codul de pornire (pornire rapidă pe telefoanele lente pe 32 de biți).
# HalovynApp scrie rezultatul în jurnal: 1 = scris acum, 2 = deja la zi.
profil() {
  rez=$(grep -o "HalovynProfil: rezultat=[0-9]*" "$OUT/logcat-$1.txt" | tail -1 | sed 's/.*=//')
  case "$rez" in
    1|2) echo "[$1] Profilul de pornire e pe telefon (rezultat $rez)" ;;
    "") echo "[$1] Profilul de pornire nu a fost scris (niciun rezultat HalovynProfil în jurnal)"; RAU=1 ;;
    *) echo "[$1] Profilul de pornire nu a putut fi scris (rezultat $rez)"; RAU=1 ;;
  esac
}

if [ -n "$ANTERIOR" ]; then
  echo "== Actualizare din Google Play peste versiunea lansată anterior =="
  adb uninstall "$PKG" >/dev/null 2>&1 || true
  instaleaza anterior
  # Versiunea veche e deja lansată: problemele ei se arată în jurnal, dar nu pică testul versiunii noi.
  rau_inainte=$RAU
  deschide anterioara
  RAU=$rau_inainte
  adb shell "rm -f /data/data/$PKG/files/hang.txt" >/dev/null 2>&1 || true
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  ghid_vechi=$(ghid_gata)
  echo "[anterioara] wizardDone=$ghid_vechi"
  instaleaza
  if [ "$ghid_vechi" = "true" ]; then
    deschide din-anterioara fara-ghid
    ghid_nou=$(ghid_gata)
    if [ "$ghid_nou" != "true" ]; then
      echo "[din-anterioara] wizardDone=$ghid_nou după actualizare: setările utilizatorului s-au pierdut"
      RAU=1
    fi
  else
    deschide din-anterioara
  fi
  profil din-anterioara
  adb shell input keyevent KEYCODE_HOME
  sleep 2
fi

echo "== Instalare nouă din AAB (ca din Play), fără permisiuni =="
adb uninstall "$PKG" >/dev/null 2>&1 || true
instaleaza
deschide prima
profil prima
adb shell input keyevent KEYCODE_HOME
sleep 2

echo "== Actualizare peste instalare (aplicația rulează în fundal), apoi deschidere =="
instaleaza
deschide actualizare
profil actualizare
adb shell input keyevent KEYCODE_HOME
sleep 2

echo "== A doua deschidere după oprire forțată =="
adb shell am force-stop "$PKG"
deschide a-doua

if [ "$RAU" -ne 0 ]; then
  echo "Testul de instalare ca din Play a găsit blocări sau căderi"
  exit 1
fi
echo "Instalare ca din Play: fără blocări și fără căderi"
