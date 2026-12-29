#!/bin/sh
# Videoclipul de prezentare din pagina Halovyn din Google Play, în română și în engleză.
# Google Play primește doar un link YouTube (public sau nelistat, fără reclame, fără restricție de vârstă);
# recomandă imagini reale din aplicație în primele 10 secunde și funcțiile principale în primele 30 de secunde
# (doar atât pornește singur). De aceea: orizontal 1920×1080 (un video vertical devine „Short” pe YouTube),
# cam un minut, cu subtitrări pe ecran în limba aplicației și cu muzica de probă din ci/capturi-muzica.py
# (fără drepturi de autor ale altora). Rulează pe emulatorul din .github/workflows/video.yml.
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
TIMP=75

. ci/capturi-comun.sh

subtitrare() {
  # subtitrare <ro|en-US> <cheie>: textul de pe ecran pentru fiecare pas.
  case "$1:$2" in
    ro:inceput) echo "Muzica ta, desenată pe ecran" ;;
    ro:stil) echo "Bare, cerc sau inele" ;;
    ro:culori) echo "Culori și teme în degrade" ;;
    ro:urmatoarea) echo "Trecere lină la piesa următoare" ;;
    ro:lista) echo "Lista de redare, cu căutare" ;;
    ro:playlisturi) echo "Playlisturi salvate, import și export .m3u" ;;
    ro:egalizator) echo "Egalizator și setări pentru fiecare detaliu" ;;
    ro:final) echo "Halovyn · fără reclame · fără internet" ;;
    en-US:inceput) echo "Your music, drawn on screen" ;;
    en-US:stil) echo "Bars, circle or rings" ;;
    en-US:culori) echo "Colors and gradient themes" ;;
    en-US:urmatoarea) echo "Smooth crossfade to the next track" ;;
    en-US:lista) echo "The queue, with search" ;;
    en-US:playlisturi) echo "Saved playlists, .m3u import and export" ;;
    en-US:egalizator) echo "Equalizer and settings for every detail" ;;
    en-US:final) echo "Halovyn · no ads · no internet" ;;
  esac
}

marcheaza() {
  # marcheaza <cheie>: momentul (în secunde de la începutul înregistrării) în care începe pasul.
  acum=$(date +%s.%N)
  echo "$(awk "BEGIN { printf \"%.2f\", $acum - $START }") $1" >> "$OUT/$limba/pasi.txt"
}

pune_muzica

RAU=0
for limba in ro en-US; do
  pregateste_limba "$limba" || { RAU=1; continue; }
  mkdir -p "$OUT/$limba"
  : > "$OUT/$limba/pasi.txt"
  adb shell wm size 1920x1080
  adb shell wm density 288
  sleep 4
  ecran_principal
  demo
  sleep 3
  adb shell rm -f /sdcard/halovyn.mp4
  # screenrecord se oprește singur după --time-limit; îl pornim în fundal și facem pașii în timp ce înregistrează.
  adb shell screenrecord --size 1920x1080 --bit-rate 12000000 --time-limit "$TIMP" /sdcard/halovyn.mp4 &
  INREG=$!
  sleep 1
  START=$(date +%s.%N)
  marcheaza inceput
  sleep 7
  marcheaza stil
  atinge_text "$(text_din circle "$valori")" || true
  sleep 3.5
  atinge_text "$(text_din rings "$valori")" || true
  sleep 3.5
  atinge_text "$(text_din bars "$valori")" || true
  sleep 1
  marcheaza culori
  atinge_text "$(text_din theme_aurora "$valori")" || true
  sleep 3
  atinge_text "$(text_din theme_ocean "$valori")" || true
  sleep 3
  marcheaza urmatoarea
  adb shell input keyevent KEYCODE_MEDIA_NEXT
  sleep 6
  marcheaza lista
  adb shell am start -n "$PKG/.MainActivity" -a app.halovyn.visualizer.scurtatura.LISTA >/dev/null
  sleep 6
  marcheaza playlisturi
  ecran_principal
  adb shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_P >/dev/null 2>&1 || true
  sleep 6
  marcheaza egalizator
  ecran_principal
  adb shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_COMMA >/dev/null 2>&1 || true
  sleep 3
  atinge_text "$(text_din cat_eq "$valori")" || true
  sleep 5
  marcheaza final
  ecran_principal
  wait "$INREG" 2>/dev/null || true
  sleep 3
  adb pull /sdcard/halovyn.mp4 "$OUT/$limba/brut.mp4" >/dev/null || { echo "[$limba] Înregistrarea lipsește"; RAU=1; continue; }
  adb shell input keyevent KEYCODE_MEDIA_PAUSE

  # Subtitrările: câte un fișier de text pe pas (fără probleme de escape în ffmpeg), afișate de la începutul
  # pasului până la începutul celui următor, într-o bandă jos, peste aplicație.
  filtru=""
  n=0
  sort -n "$OUT/$limba/pasi.txt" > "$OUT/$limba/pasi-ordonate.txt"
  total=$(wc -l < "$OUT/$limba/pasi-ordonate.txt")
  while read -r t cheie; do
    n=$((n + 1))
    urm=$(sed -n "$((n + 1))p" "$OUT/$limba/pasi-ordonate.txt" | cut -d' ' -f1)
    [ -n "$urm" ] || urm=$TIMP
    subtitrare "$limba" "$cheie" > "$OUT/$limba/text-$n.txt"
    [ -n "$filtru" ] && filtru="$filtru,"
    filtru="${filtru}drawtext=fontfile=$FONT:textfile=$OUT/$limba/text-$n.txt:fontsize=58:fontcolor=white:box=1:boxcolor=black@0.62:boxborderw=26:x=(w-text_w)/2:y=h-text_h-90:enable='between(t,$t,$urm)'"
  done < "$OUT/$limba/pasi-ordonate.txt"
  [ "$total" -gt 0 ] || { echo "[$limba] Fără pași"; RAU=1; continue; }
  ffmpeg -loglevel error -y -i "$OUT/$limba/brut.mp4" -vf "$filtru,format=yuv420p" -an -c:v libx264 -preset slow -crf 20 \
    -r 30 -movflags +faststart "$OUT/$limba/fara-sunet.mp4" || { echo "[$limba] ffmpeg a eșuat"; RAU=1; continue; }
  # Numele pieselor au spații: le luăm pe primele două direct din glob, nu din ls.
  p1=""; p2=""
  for f in "$OUT"/muzica/*.wav; do
    [ -f "$f" ] || continue
    if [ -z "$p1" ]; then p1="$f"; elif [ -z "$p2" ]; then p2="$f"; fi
  done
  if [ -n "$p1" ] && [ -n "$p2" ] && ffmpeg -loglevel error -y -i "$OUT/$limba/fara-sunet.mp4" -i "$p1" -i "$p2" \
      -filter_complex "[1:a][2:a]concat=n=2:v=0:a=1,afade=t=in:d=1,afade=t=out:st=$((TIMP - 3)):d=3,apad[a]" \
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
