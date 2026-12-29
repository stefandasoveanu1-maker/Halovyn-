#!/bin/sh
# Videoclipul de prezentare din pagina Halovyn din Google Play, în română și în engleză.
# Google Play primește doar un link YouTube (public sau nelistat, fără reclame, fără restricție de vârstă);
# recomandă imagini reale din aplicație în primele 10 secunde și funcțiile principale în primele 30 de secunde
# (doar atât pornește singur). De aceea: aplicația se înregistrează pe un ecran de telefon (1080×1920, unde se
# văd toate butoanele, ca în capturi) și se așază într-un cadru orizontal 1920×1080 (un video vertical devine
# „Short” pe YouTube), cu „Halovyn” și textul fiecărui pas în dreapta, cam un minut, cu muzica de probă din
# ci/capturi-muzica.py (fără drepturi de autor ale altora). Rulează pe emulatorul din .github/workflows/video.yml.
# Folosire: sh ci/video-play.sh <apk>
set -u
APK="$1"
PKG=app.halovyn.visualizer
OUT=ci/video-out
rm -rf "$OUT"
mkdir -p "$OUT/pasi"
PAS=0
FONT=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
# Durata înregistrării, în secunde (screenrecord se oprește singur).
TIMP=70
FUNDAL=0x07140E
ACCENT=0xD6F25A

. ci/capturi-comun.sh

subtitrare() {
  # subtitrare <ro|en-US> <cheie>: textul din dreapta pentru fiecare pas, pe cel mult două rânduri.
  case "$1:$2" in
    ro:inceput) printf 'Muzica ta,\ndesenată pe ecran' ;;
    ro:stil) printf 'Bare, cerc\nsau inele' ;;
    ro:culori) printf 'Culori și teme\nîn degrade' ;;
    ro:urmatoarea) printf 'Trecere lină\nla piesa următoare' ;;
    ro:lista) printf 'Lista de redare,\ncu căutare' ;;
    ro:playlisturi) printf 'Playlisturi salvate,\nimport și export .m3u' ;;
    ro:egalizator) printf 'Egalizator\npe benzi' ;;
    ro:final) printf 'Muzica ta rămâne\npe telefon' ;;
    en-US:inceput) printf 'Your music,\ndrawn on screen' ;;
    en-US:stil) printf 'Bars, circle\nor rings' ;;
    en-US:culori) printf 'Colors and\ngradient themes' ;;
    en-US:urmatoarea) printf 'Smooth crossfade\nto the next track' ;;
    en-US:lista) printf 'The queue,\nwith search' ;;
    en-US:playlisturi) printf 'Saved playlists,\n.m3u import and export' ;;
    en-US:egalizator) printf 'Band\nequalizer' ;;
    en-US:final) printf 'Your music stays\non your device' ;;
  esac
}

canta() {
  # Dacă butonul Play arată „Redare” (muzica e pe pauză), îl apasă: videoclipul începe cu muzica pornită.
  redare=$(text_din play "$valori")
  if ecran | grep "resource-id=\"$PKG:id/play\"" | grep -qF "text=\"$redare\""; then
    atinge_id "$PKG:id/play" || adb shell input keyevent KEYCODE_MEDIA_PLAY
    sleep 3
  fi
}

pozitie() {
  # pozitie <text>: centrul butonului cu acest text pe ecranul de acum („x y”), gol dacă nu se vede.
  ecran | grep -F "text=\"$1\"" | centru
}

pozitie_inceput() {
  # pozitie_inceput <text>: ca pozitie, pentru rânduri al căror text începe cu <text> (titlu și descriere
  # în același element, ca în Setări: „Egalizator” urmat de „Egalizatorul și benzile lui”).
  ecran | grep -F "text=\"$1" | centru
}

apasa() {
  # apasa <„x y”>: atingere imediată (fără să citim ecranul în timpul înregistrării).
  [ -n "$1" ] && adb shell input tap $1
  return 0
}

ceas() {
  # Ceasul emulatorului (secunde de la pornire): screenrecord scrie timpii cadrelor după el, iar pe o mașină
  # încărcată merge mai încet decât ceasul mașinii, deci textele se potrivesc doar după ceasul emulatorului.
  adb shell cat /proc/uptime | tr -d '\r' | cut -d' ' -f1
}

marcheaza() {
  # marcheaza <cheie>: momentul (în secunde de la începutul înregistrării) în care începe pasul.
  acum=$(ceas)
  # O atingere din script se vede pe ecran după 2–3 s: textul pasului apare cu 2 s mai târziu (nu și primul).
  intarziere=2
  [ "$1" = inceput ] && intarziere=0
  echo "$(awk "BEGIN { printf \"%.2f\", $acum - $START + $intarziere }") $1" >> "$OUT/$limba/pasi.txt"
}

pune_muzica

RAU=0
for limba in ro en-US; do
  pregateste_limba "$limba" || { RAU=1; continue; }
  mkdir -p "$OUT/$limba"
  : > "$OUT/$limba/pasi.txt"
  adb shell wm size 1080x1920
  adb shell wm density 420
  sleep 4
  ecran_principal
  demo
  # Pozițiile butoanelor, aflate acum: în timpul înregistrării fiecare atingere e imediată.
  XY_CERC=$(pozitie "$(text_din circle "$valori")")
  XY_INELE=$(pozitie "$(text_din rings "$valori")")
  XY_BARE=$(pozitie "$(text_din bars "$valori")")
  # Întâi Turcoaz (în stânga rândului, nu se mută), apoi Apus (temă în degrade): după o atingere rândul de
  # culori se poate derula, deci a doua poziție nu mai e sigură decât dacă e ultima atingere din rând.
  XY_TURCOAZ=$(pozitie "$(text_din color_teal "$valori")")
  XY_APUS=$(pozitie "$(text_din theme_sunset "$valori")")
  adb shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_COMMA >/dev/null 2>&1 || true
  XY_EQ=""
  j=0
  while [ "$j" -lt 5 ] && [ -z "$XY_EQ" ]; do
    sleep 2
    XY_EQ=$(pozitie_inceput "$(text_din cat_eq "$valori")")
    j=$((j + 1))
  done
  echo "[$limba] poziții: cerc=$XY_CERC inele=$XY_INELE bare=$XY_BARE turcoaz=$XY_TURCOAZ apus=$XY_APUS egalizator=$XY_EQ"
  ecran_principal
  canta
  sleep 2
  adb shell rm -f /sdcard/halovyn.mp4
  # screenrecord se oprește singur după --time-limit; îl pornim în fundal și facem pașii în timp ce înregistrează.
  adb shell screenrecord --size 1080x1920 --bit-rate 10000000 --time-limit "$TIMP" /sdcard/halovyn.mp4 &
  INREG=$!
  sleep 1
  START=$(ceas)
  marcheaza inceput
  sleep 6
  marcheaza stil
  apasa "$XY_CERC"
  sleep 3
  apasa "$XY_INELE"
  sleep 3
  apasa "$XY_BARE"
  marcheaza culori
  apasa "$XY_TURCOAZ"
  sleep 3
  apasa "$XY_APUS"
  sleep 3
  marcheaza urmatoarea
  adb shell input keyevent KEYCODE_MEDIA_NEXT
  sleep 6
  marcheaza lista
  adb shell am start -n "$PKG/.MainActivity" -a app.halovyn.visualizer.scurtatura.LISTA >/dev/null
  sleep 6
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  marcheaza playlisturi
  adb shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_P >/dev/null 2>&1 || true
  sleep 6
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  marcheaza egalizator
  adb shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_COMMA >/dev/null 2>&1 || true
  sleep 3
  apasa "$XY_EQ"
  sleep 6
  # Înapoi la ecranul principal: egalizator → Setări → ecranul principal (două „Înapoi”); „am start” nu
  # aducea ecranul principal în față. Dacă butonul Play tot nu se vede, ecran_principal mai încearcă.
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  marcheaza final
  sleep 2
  ecran | grep -q "resource-id=\"$PKG:id/play\"" || ecran_principal
  # 7 secunde pe ecranul principal (vizualizatorul se mișcă), măsurate cu ceasul emulatorului, apoi oprim
  # înregistrarea curat (SIGINT închide fișierul ca la --time-limit), ca finalul să fie în videoclip.
  j=0
  until [ "$j" -ge 30 ] || awk "BEGIN { exit !($(ceas) - $START >= $(tail -1 "$OUT/$limba/pasi.txt" | cut -d' ' -f1) + 7) }"; do
    sleep 1
    j=$((j + 1))
  done
  adb shell pkill -INT screenrecord >/dev/null 2>&1 || true
  wait "$INREG" 2>/dev/null || true
  sleep 3
  adb pull /sdcard/halovyn.mp4 "$OUT/$limba/brut.mp4" >/dev/null || { echo "[$limba] Înregistrarea lipsește"; RAU=1; continue; }
  echo "[$limba] înregistrarea brută: $(ffprobe -v error -show_entries format=duration -of csv=p=0 "$OUT/$limba/brut.mp4") s; $(ffmpeg -version | head -1)"
  adb shell input keyevent KEYCODE_MEDIA_PAUSE

  # Cadrul orizontal: telefonul (înalt de 1000 px) în stânga, pe fundalul aplicației; în dreapta „Halovyn” și
  # textul pasului, afișat de la începutul pasului până la începutul celui următor (câte un fișier de text pe
  # pas, fără probleme de escape în ffmpeg).
  sort -n "$OUT/$limba/pasi.txt" > "$OUT/$limba/pasi-ordonate.txt"
  total=$(wc -l < "$OUT/$limba/pasi-ordonate.txt")
  [ "$total" -gt 0 ] || { echo "[$limba] Fără pași"; RAU=1; continue; }
  # screenrecord scrie cadre doar când se schimbă ecranul: ultimul cadru se ține până la 7 s după „final”.
  sfarsit=$(awk '$2 == "final" { printf "%.2f", $1 + 7 }' "$OUT/$limba/pasi-ordonate.txt")
  [ -n "$sfarsit" ] || sfarsit=$TIMP
  filtru="[0:v]tpad=stop_mode=clone:stop_duration=15,trim=duration=$sfarsit,scale=-2:1000,setsar=1[tel];color=c=$FUNDAL:s=1920x1080:r=30[fond];[fond][tel]overlay=x=230:y=40:shortest=1"
  filtru="$filtru,drawtext=fontfile=$FONT:text=Halovyn:fontsize=96:fontcolor=$ACCENT:x=900:y=250"
  n=0
  while read -r t cheie; do
    n=$((n + 1))
    urm=$(sed -n "$((n + 1))p" "$OUT/$limba/pasi-ordonate.txt" | cut -d' ' -f1)
    [ -n "$urm" ] || urm=$sfarsit
    subtitrare "$limba" "$cheie" > "$OUT/$limba/text-$n.txt"
    # Fiecare rând se desenează separat: drawtext arată caracterul de rând nou ca un pătrățel.
    r=0
    while IFS= read -r rand || [ -n "$rand" ]; do
      r=$((r + 1))
      printf '%s' "$rand" > "$OUT/$limba/text-$n-$r.txt"
      filtru="$filtru,drawtext=fontfile=$FONT:textfile=$OUT/$limba/text-$n-$r.txt:fontsize=64:fontcolor=white:x=900:y=$((360 + r * 86)):enable='between(t,$t,$urm)'"
    done < "$OUT/$limba/text-$n.txt"
  done < "$OUT/$limba/pasi-ordonate.txt"
  ffmpeg -loglevel error -y -i "$OUT/$limba/brut.mp4" -filter_complex "$filtru,format=yuv420p[v]" -map "[v]" -an \
    -c:v libx264 -preset slow -crf 20 -r 30 -movflags +faststart "$OUT/$limba/fara-sunet.mp4" \
    || { echo "[$limba] ffmpeg a eșuat"; RAU=1; continue; }
  # Numele pieselor au spații: le luăm pe primele două direct din glob, nu din ls.
  p1=""; p2=""
  for f in "$OUT"/muzica/*.wav; do
    [ -f "$f" ] || continue
    if [ -z "$p1" ]; then p1="$f"; elif [ -z "$p2" ]; then p2="$f"; fi
  done
  if [ -n "$p1" ] && [ -n "$p2" ] && ffmpeg -loglevel error -y -i "$OUT/$limba/fara-sunet.mp4" -i "$p1" -i "$p2" \
      -filter_complex "[1:a][2:a]concat=n=2:v=0:a=1,afade=t=in:d=1,afade=t=out:st=$(awk "BEGIN { print $sfarsit - 3 }"):d=3,apad[a]" \
      -map 0:v -map "[a]" -c:v copy -c:a aac -b:a 160k -shortest "$OUT/Halovyn-$limba.mp4"; then
    :
  else
    echo "[$limba] Fără sunet (piesele de probă lipsesc sau ffmpeg a eșuat)"
    cp "$OUT/$limba/fara-sunet.mp4" "$OUT/Halovyn-$limba.mp4"
  fi
  ls -la "$OUT/Halovyn-$limba.mp4"
done
adb shell wm size reset
adb shell wm density reset
exit "$RAU"
