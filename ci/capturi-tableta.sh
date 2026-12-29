#!/bin/sh
# Capturi de ecran pentru pagina Halovyn din Google Play, pe telefon și pe tablete de 7" și 10" (în română și în engleză).
# Rulează pe emulatorul din .github/workflows/capturi.yml, cu APK-ul semnat al ultimei lansări (aplicația
# exact ca din Play) și cu piesele de probă din ci/capturi-muzica.py. Bara de sus e în modul demonstrativ
# (ora 12:00, baterie plină, fără notificări), ca în capturile obișnuite din magazin.
# Folosire: sh ci/capturi-tableta.sh <apk>
set -u
APK="$1"
PKG=app.halovyn.visualizer
OUT=ci/capturi-out
rm -rf "$OUT"
mkdir -p "$OUT/pasi"
PAS=0

text_din() {
  # text_din <cheie> <values|values-en>: textul exact din strings.xml (fără ghilimele și escape-uri).
  sed -n "s:.*<string name=\"$1\">\(.*\)</string>.*:\1:p" "app/src/main/res/$2/strings.xml" | head -1 | sed "s/\\\\'/'/g"
}

ecran() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n'
}

centru() {
  sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p' | head -1 \
    | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'
}

atinge_id() {
  xy=$(ecran | grep "resource-id=\"$1\"" | centru)
  [ -n "$xy" ] || return 1
  adb shell input tap $xy
}

atinge_text() {
  xy=$(ecran | grep -F "text=\"$1\"" | centru)
  [ -n "$xy" ] || return 1
  adb shell input tap $xy
}

pas() {
  # Captură de lucru pentru fiecare pas (în artefact), ca să se vadă unde s-a oprit scriptul.
  PAS=$((PAS + 1))
  adb exec-out screencap -p > "$OUT/pasi/$(printf %02d "$PAS")-$1.png" 2>/dev/null || true
}

captura() {
  # Fără bara de aplicații a tabletei de jos (60dp = 108 px la densitatea 288), tăiată la final în Python.
  mkdir -p "$OUT/$1"
  adb exec-out screencap -p > "$OUT/$1/$2.png"
  echo "  captură $1/$2"
}

ecran_principal() {
  # Închide paginile deschise (Listă, Setări, meniuri) până se vede butonul Play al ecranului principal.
  adb shell am start -n "$PKG/.MainActivity" -f 0x24000000 >/dev/null
  sleep 3
  j=0
  while [ "$j" -lt 4 ] && ! ecran | grep -q "resource-id=\"$PKG:id/play\""; do
    adb shell input keyevent KEYCODE_BACK
    sleep 2
    j=$((j + 1))
  done
}

demo() {
  adb shell settings put global sysui_demo_allowed 1
  adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1200 >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e mobile hide >/dev/null
  adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
}

asteapta_pornirea() {
  i=0
  until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && adb shell pm path android >/dev/null 2>&1; do
    i=$((i + 1)); [ "$i" -gt 120 ] && { echo "Emulatorul nu a repornit"; exit 1; }
    sleep 2
  done
  sleep 15
}

limba_telefon() {
  # Limba sistemului (emulatorul google_apis permite adb root); ghidul aplicației o alege singur.
  adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
  adb shell "setprop persist.sys.locale $1; setprop ctl.restart zygote"
  sleep 10
  adb wait-for-device
  asteapta_pornirea
}

echo "Piesele de probă"
python3 ci/capturi-muzica.py "$OUT/muzica" >/dev/null
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
adb shell mkdir -p /sdcard/Music
for f in "$OUT"/muzica/*.wav; do
  adb push "$f" "/sdcard/Music/$(basename "$f")" >/dev/null
done
adb shell content call --method scan_volume --uri content://media --arg external_primary >/dev/null 2>&1 || true
for f in "$OUT"/muzica/*.wav; do
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Music/$(basename "$f" | sed 's/ /%20/g')" >/dev/null 2>&1 || true
done
sleep 10
adb shell content query --uri content://media/external/audio/media --projection _display_name:duration | tr -d '\r' | head

RAU=0
for limba in ro en-US; do
  if [ "$limba" = ro ]; then valori=values; loc=ro-RO; else valori=values-en; loc=en-US; fi
  echo "=== Limba $limba"
  limba_telefon "$loc"
  demo
  adb uninstall "$PKG" >/dev/null 2>&1 || true
  adb install -r "$APK" || { echo "Instalarea a eșuat"; exit 1; }
    # Ca un om care a apăsat „Permite”: muzica, notificările și microfonul (vizualizatorul desenează sunetul).
  for perm in android.permission.READ_MEDIA_AUDIO android.permission.READ_EXTERNAL_STORAGE android.permission.POST_NOTIFICATIONS android.permission.RECORD_AUDIO; do
    adb shell pm grant "$PKG" "$perm" >/dev/null 2>&1 || true
  done
  # Ecranul de tabletă de 7" pentru primii pași (ghidul și biblioteca).
  adb shell wm size 1920x1080
  adb shell wm density 288
  adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 8
  pas "$limba-pornire"
  i=0
  while [ "$i" -lt 5 ] && atinge_id "$PKG:id/wizard_go"; do
    i=$((i + 1)); sleep 4; pas "$limba-ghid-$i"
  done
  # Lista e goală: scurtătura „Redare” deschide biblioteca, de unde alegem toate piesele.
  adb shell am start -n "$PKG/.MainActivity" -a app.halovyn.visualizer.scurtatura.REDARE >/dev/null
  sleep 5
  pas "$limba-biblioteca"
  toate=$(text_din library_all "$valori")
  biblioteca=$(text_din library "$valori")
  incarca=$(text_din load "$valori")
  gasit=0
  for incercare in 1 2 3 4 5; do
    if atinge_text "$toate"; then gasit=1; break; fi
    atinge_text "$biblioteca" || atinge_id "android:id/button1" || atinge_text "$incarca" || true
    sleep 4
    pas "$limba-biblioteca-$incercare"
  done
  [ "$gasit" = 1 ] || { echo "[$limba] Nu am găsit „$toate”"; ecran > "$OUT/ecran-$limba.txt"; RAU=1; continue; }
  sleep 6
  pas "$limba-adaugate"
  # Pornim muzica din butonul Play (lista are acum piesele de probă).
  atinge_id "$PKG:id/play" || adb shell input keyevent KEYCODE_MEDIA_PLAY
  sleep 8
  # Telefon (1080×1920, 420 dpi, 9:16 cum cere Google Play) și tablete de 7" și 10", pe orizontală și pe verticală.
  for marime in telefon:1080x1920:420 7:1920x1080:288 7p:1080x1920:288 10:2560x1440:288 10p:1440x2560:288; do
    inch=${marime%%:*}
    rest=${marime#*:}
    rez=${rest%%:*}
    dens=${rest#*:}
    if [ "$inch" = telefon ]; then dosar="$limba/telefon"; else dosar="$limba/tableta$inch"; fi
    adb shell wm size "$rez"
    adb shell wm density "$dens"
    sleep 6
    ecran_principal
    sleep 4
    demo
    captura "$dosar" 1-redare
    adb shell input keyevent KEYCODE_MEDIA_NEXT
    sleep 7
    captura "$dosar" 2-urmatoarea
    adb shell am start -n "$PKG/.MainActivity" -a app.halovyn.visualizer.scurtatura.LISTA >/dev/null
    sleep 5
    captura "$dosar" 3-lista
    ecran_principal
    adb shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_P >/dev/null 2>&1 || true
    sleep 5
    captura "$dosar" 4-playlisturi
    ecran_principal
    adb shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_COMMA >/dev/null 2>&1 || true
    sleep 5
    captura "$dosar" 5-setari
    ecran_principal
  done
  adb shell input keyevent KEYCODE_MEDIA_PAUSE
done
adb shell wm size reset
adb shell wm density reset
adb logcat -d -v threadtime > "$OUT/logcat.txt" 2>/dev/null || true
# Taie bara de aplicații de jos (108 px) din fiecare captură finală.
python3 - "$OUT" <<'PY'
import os, sys
from PIL import Image
for dosar, _, fisiere in os.walk(sys.argv[1]):
    if "pasi" in dosar or "muzica" in dosar:
        continue
    for nume in fisiere:
        if nume.endswith(".png"):
            cale = os.path.join(dosar, nume)
            img = Image.open(cale).convert("RGB")
            # Telefon: bara de navigare de 48dp (126 px la 420 dpi); tabletă: bara de aplicații de 60dp (108 px la 288 dpi).
            jos = 126 if os.path.basename(dosar) == "telefon" else 108
            img.crop((0, 0, img.width, img.height - jos)).save(cale, optimize=True)
PY
ls -R "$OUT" | grep -v '\.wav$'
exit "$RAU"
