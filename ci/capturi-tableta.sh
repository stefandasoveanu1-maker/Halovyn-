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

. ci/capturi-comun.sh

pune_muzica

RAU=0
for limba in ro en-US; do
  pregateste_limba "$limba" || { RAU=1; continue; }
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
