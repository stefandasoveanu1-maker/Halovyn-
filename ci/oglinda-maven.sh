#!/bin/sh
# Oglinda Google a Maven Central (fără „429 Too Many Requests”) e acum în settings.gradle, iar
# reîncercările în gradle.properties, deci se aplică peste tot: sesiuni Claude, CI, emulatoare,
# CodeQL, SonarCloud și construire locală.
#
# Acest script (rulat automat de .claude/hooks/session-start.sh, sau manual: sh ci/oglinda-maven.sh):
#   1. șterge din ~/.gradle ce scria varianta veche (init.d/oglinda-maven.gradle și blocul de
#      reîncercări), ca oglinda să nu fie adăugată de două ori;
#   2. verifică dacă oglinda răspunde și avertizează dacă nu (Gradle trece oricum la mavenCentral()).
set -eu

home="${GRADLE_USER_HOME:-$HOME/.gradle}"
rm -f "$home/init.d/oglinda-maven.gradle"
props="$home/gradle.properties"
if [ -f "$props" ] && grep -q '^# >>> oglinda-maven' "$props"; then
  tmp=$(mktemp)
  sed '/^# >>> oglinda-maven/,/^# <<< oglinda-maven/d' "$props" > "$tmp"
  mv "$tmp" "$props"
fi

url="https://maven-central.storage-download.googleapis.com/maven2/org/jetbrains/kotlin/kotlin-stdlib/maven-metadata.xml"
code=$(curl -s -o /dev/null -w '%{http_code}' --connect-timeout 20 --retry 3 "$url" || echo 000)
if [ "$code" = "200" ]; then
  echo "[oglinda-maven] oglinda răspunde (settings.gradle o folosește înaintea Maven Central)"
else
  echo "[oglinda-maven] AVERTISMENT: oglinda a răspuns $code; Gradle va folosi mavenCentral()" >&2
fi
