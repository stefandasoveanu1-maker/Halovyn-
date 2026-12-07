#!/bin/sh
# Ocolește limitarea „429 Too Many Requests” a Maven Central în sesiunile Claude Code (și oriunde
# e rulat de mână). Nu schimbă depozitul, build-ul sau CI-ul: scrie doar în GRADLE_USER_HOME (~/.gradle).
#
# Ce face:
#   1. init.d/oglinda-maven.gradle: pune oglinda oficială Google a Maven Central
#      (maven-central.storage-download.googleapis.com) ÎNAINTEA depozitelor din settings.gradle,
#      atât pentru pluginuri, cât și pentru dependențe. Oglinda e servită din Google Cloud Storage
#      și nu limitează cererile ca repo.maven.apache.org / repo1.maven.org. Pachetele Google
#      (androidx, com.android, com.google.android…) nu se caută acolo: vin direct din google().
#      Dacă oglinda nu are un fișier, Gradle trece singur la mavenCentral() din settings.gradle.
#   2. gradle.properties: mai multe reîncercări cu pauză crescătoare la erorile trecătoare de rețea.
#
# Rulat automat de .claude/hooks/session-start.sh la fiecare sesiune. Manual: sh ci/oglinda-maven.sh
# Oprire: OGLINDA_MAVEN=0 sh ci/oglinda-maven.sh (șterge scriptul de inițializare).
set -eu

home="${GRADLE_USER_HOME:-$HOME/.gradle}"
init="$home/init.d/oglinda-maven.gradle"
props="$home/gradle.properties"
mkdir -p "$home/init.d"

if [ "${OGLINDA_MAVEN:-1}" = "0" ]; then
  rm -f "$init"
  echo "[oglinda-maven] dezactivată"
  exit 0
fi

cat > "$init" <<'GRADLE'
// Scris de ci/oglinda-maven.sh. Oglinda Google a Maven Central, înaintea depozitelor din proiect.
def oglinda = 'https://maven-central.storage-download.googleapis.com/maven2/'
def doarCentral = { repos ->
    repos.maven {
        name = 'OglindaMavenCentral'
        url = oglinda
        content {
            // Acestea există doar în depozitul Google: nu pierdem cereri pe oglindă.
            excludeGroupByRegex 'androidx(\\..*)?'
            excludeGroupByRegex 'com\\.android(\\..*)?'
            excludeGroupByRegex 'com\\.google\\.android(\\..*)?'
            excludeGroupByRegex 'com\\.google\\.firebase(\\..*)?'
            excludeGroupByRegex 'com\\.google\\.gms(\\..*)?'
            excludeGroupByRegex 'com\\.google\\.testing\\.platform(\\..*)?'
            excludeGroupByRegex 'com\\.google\\.prefab(\\..*)?'
        }
    }
}
beforeSettings { settings ->
    doarCentral(settings.pluginManagement.repositories)
    doarCentral(settings.dependencyResolutionManagement.repositories)
}
GRADLE

# Reîncercări: blocul dintre marcaje se rescrie la fiecare rulare, restul fișierului rămâne neatins.
touch "$props"
tmp=$(mktemp)
sed '/^# >>> oglinda-maven/,/^# <<< oglinda-maven/d' "$props" > "$tmp"
cat >> "$tmp" <<'PROPS'
# >>> oglinda-maven (scris de ci/oglinda-maven.sh)
systemProp.org.gradle.internal.repository.max.retries=8
systemProp.org.gradle.internal.repository.initial.backoff=2000
systemProp.org.gradle.internal.http.connectionTimeout=60000
systemProp.org.gradle.internal.http.socketTimeout=120000
# <<< oglinda-maven
PROPS
mv "$tmp" "$props"
echo "[oglinda-maven] activă: $init"
