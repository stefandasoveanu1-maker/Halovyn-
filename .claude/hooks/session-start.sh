#!/bin/bash
# Pregătește mediul pentru sesiunile Claude Code din cloud, ca build-ul, testele și analizele
# să meargă de la început, la fel ca în CI, și cât mai repede.
#
# Nimic nu e scris de mână aici: la fiecare pornire scriptul citește din proiect ce îi trebuie
# și instalează doar ce lipsește sau e prea vechi. Când proiectul cere ceva nou (altă versiune de
# Java/Gradle/Android, alt pachet SDK, o unealtă nouă în CI), scriptul o găsește singur:
#   - Java: cea mai mare versiune din fluxurile CI (java-version), jvmToolchain, JavaVersion, JvmTarget;
#   - Gradle: distributionUrl din gradle-wrapper.properties (dacă există), altfel gradle-version din CI;
#   - SDK Android: platforma după compileSdk/compileSdkMinor, buildToolsVersion, ndkVersion, CMake
#     și orice pachet „build-tools;…”, „ndk;…”, „cmake;…”, „platforms;…” din CI și din ci/*.sh;
#   - pachetele apt din CI și din ci/*.sh; bundletool și SpotBugs în versiunile din CI/ci/static.sh;
#   - dependențele npm (package.json) și pip (requirements*.txt), dacă apar în depozit;
#   - dependențele Gradle și o primă compilare, refăcute doar când se schimbă build-ul sau CI-ul.
# Fiecare pas e separat: dacă unul eșuează (ex. rețeaua), restul merge mai departe și pasul se
# reîncearcă automat (în sesiune după cel mult 30 de minute, sau la sesiunea următoare).
# Totul se instalează în /opt și ~/.gradle, deci rămâne salvat între sesiuni.
#
# Rulează automat:
#   - la începutul fiecărei sesiuni (SessionStart, și la reluare/compactare);
#   - după fiecare comandă sau editare din sesiune (PostToolUse, cu argumentul „verifica”): durează
#     câteva milisecunde și face pasul complet doar dacă s-au schimbat cerințele proiectului
#     (build, CI, ci/*.sh, acest script), dacă un pas a eșuat data trecută sau dacă au trecut 24 de ore.
# Java și Gradle se folosesc prin legăturile fixe /opt/java-curent și /opt/gradle-curent, deci o versiune
# nouă descărcată în mijlocul sesiunii e folosită imediat, fără repornire.
# Rulare manuală: CLAUDE_CODE_REMOTE=true .claude/hooks/session-start.sh
set -uo pipefail

if [ "${CLAUDE_CODE_REMOTE:-}" != "true" ]; then
  exit 0
fi

cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0
export LANG=C.UTF-8 LC_ALL=C.UTF-8
WF=.github/workflows
STATE="$HOME/.cache/halovyn-mediu"
mkdir -p "$STATE"
WARN=""
say() { echo "[mediu] $*" >&2; }
MODE="${1:-}"
STAMP="$STATE/cerinte.sha256"
FAILED="$STATE/esuat"

# Fișierele din care se citesc cerințele; amprenta lor arată dacă trebuie refăcut ceva.
req_files() {
  {
    echo .claude/hooks/session-start.sh
    find .github/workflows ci -maxdepth 1 -type f \( -name '*.yml' -o -name '*.sh' \) 2>/dev/null
    find . -maxdepth 3 -type f \( -name '*.gradle' -o -name '*.gradle.kts' -o -name 'gradle.properties' \
      -o -name 'libs.versions.toml' -o -name 'gradle-wrapper.properties' -o -name 'package.json' \
      -o -name 'package-lock.json' -o -name 'requirements*.txt' \) -not -path '*/node_modules/*' -not -path '*/build/*' 2>/dev/null
  } | sed 's|^\./||' | sort -u
}
fingerprint() { req_files | xargs sha256sum 2>/dev/null; }

# Modul rapid de după fiecare comandă: nu face nimic dacă nu s-a schimbat nimic.
if [ "$MODE" = "verifica" ]; then
  # Un pas eșuat (ex. fără rețea) se reîncearcă cel mult o dată la 30 de minute, nu după fiecare comandă.
  if { [ ! -f "$FAILED" ] || [ -z "$(find "$FAILED" -mmin +30 2>/dev/null)" ]; } \
     && [ -f "$STAMP" ] && [ -z "$(find "$STAMP" -mmin +1440 2>/dev/null)" ] \
     && [ "$(fingerprint)" = "$(cat "$STAMP")" ]; then
    exit 0
  fi
  say "cerințele proiectului s-au schimbat (sau e timpul de actualizare): verific uneltele"
fi

# O singură rulare odată (comenzile pot veni în paralel); în modul rapid nu așteptăm.
exec 9>"$STATE/lock"
if [ "$MODE" = "verifica" ]; then
  flock -n 9 || exit 0
else
  flock -w 900 9 || true
fi

# Rulează un pas izolat; la eroare notează avertismentul și continuă.
step() {
  local name="$1"
  shift
  # Subshell-ul rulează singur (nu în „if”, „||” sau „!”), altfel bash ignoră set -e în interior.
  # Scriptul principal nu are -e, deci o eroare aici nu-l oprește.
  local rc
  ( set -euo pipefail; "$@" )
  rc=$?
  if [ "$rc" -ne 0 ]; then
    WARN="$WARN\n  - $name"
    say "AVERTISMENT: pasul [$name] a eșuat; se reîncearcă automat"
  fi
}

# Textele în care căutăm cerințele: fluxurile CI, scripturile din ci/ și fișierele de build.
sources() { cat $WF/*.yml ci/*.sh 2>/dev/null || true; }
builds() { find . -maxdepth 3 -type f \( -name '*.gradle' -o -name '*.gradle.kts' -o -name 'gradle.properties' \) -not -path './build/*' -print0 2>/dev/null | xargs -0 cat 2>/dev/null || true; }
newest() { sort -V | grep -v '^$' | tail -1; }
fetch() { curl -fsSL --retry 5 --retry-delay 3 --retry-all-errors --connect-timeout 20 -o "$2" "$1"; }

APT_STAMP="$STATE/apt-update"
apt_install() {
  local need=()
  for pkg in "$@"; do
    dpkg -s "$pkg" >/dev/null 2>&1 || need+=("$pkg")
  done
  [ ${#need[@]} -eq 0 ] && return 0
  if [ ! -f "$APT_STAMP" ] || [ -n "$(find "$APT_STAMP" -mmin +360 2>/dev/null)" ]; then
    apt-get update -q >/dev/null && touch "$APT_STAMP"
  fi
  say "instalez cu apt: ${need[*]}"
  DEBIAN_FRONTEND=noninteractive apt-get install -y -q --no-install-recommends "${need[@]}" >/dev/null
}

# --- Unelte de bază -----------------------------------------------------------------------------
base_tools() {
  local need=()
  command -v curl >/dev/null || need+=(curl)
  command -v unzip >/dev/null || need+=(unzip)
  command -v python3 >/dev/null || need+=(python3)
  command -v git >/dev/null || need+=(git)
  command -v shellcheck >/dev/null || need+=(shellcheck)
  [ ${#need[@]} -eq 0 ] || apt_install "${need[@]}"
}
step "unelte de bază" base_tools

# --- Java ---------------------------------------------------------------------------------------
JAVA_VER=$( { sources | grep -oE 'java-version: *"?[0-9]+' | grep -oE '[0-9]+$'
              builds | grep -oE 'jvmToolchain\( *[0-9]+|VERSION_[0-9]+|JVM_[0-9]+' | grep -oE '[0-9]+$'; } | newest)
JAVA_VER=${JAVA_VER:-17}
find_java() {
  for dir in "/usr/lib/jvm/java-$JAVA_VER-openjdk-amd64" "/usr/lib/jvm/java-1.$JAVA_VER.0-openjdk-amd64" \
             "/usr/lib/jvm/openjdk-$JAVA_VER" "/opt/jdk-$JAVA_VER"; do
    if [ -x "$dir/bin/javac" ]; then
      echo "$dir"
      return 0
    fi
  done
  return 1
}
install_java() {
  find_java >/dev/null && return 0
  # Întâi pachetul sistemului; dacă nu există (versiune prea nouă), Temurin de la Adoptium.
  if ! apt_install "openjdk-$JAVA_VER-jdk-headless"; then
    say "descarc Java $JAVA_VER (Temurin)"
    local tmp
    tmp=$(mktemp -d)
    fetch "https://api.adoptium.net/v3/binary/latest/$JAVA_VER/ga/linux/x64/jdk/hotspot/normal/eclipse" "$tmp/jdk.tgz"
    tar -xzf "$tmp/jdk.tgz" -C "$tmp"
    rm -rf "/opt/jdk-$JAVA_VER"
    mv "$tmp"/jdk-* "/opt/jdk-$JAVA_VER"
    rm -rf "$tmp"
  fi
}
step "Java $JAVA_VER" install_java
JAVA_DIR=$(find_java || dirname "$(dirname "$(readlink -f "$(command -v javac || command -v java)")")")
# Legătură fixă spre versiunea cerută acum: PATH și JAVA_HOME din sesiune rămân valabile și după o schimbare.
ln -sfn "$JAVA_DIR" /opt/java-curent 2>/dev/null && JAVA_DIR=/opt/java-curent

# --- Gradle -------------------------------------------------------------------------------------
GRADLE_VER=""
if [ -f gradle/wrapper/gradle-wrapper.properties ]; then
  GRADLE_VER=$(sed -n 's/.*gradle-\([0-9][0-9.]*\)-\(bin\|all\)\.zip.*/\1/p' gradle/wrapper/gradle-wrapper.properties | head -1)
fi
if [ -z "$GRADLE_VER" ]; then
  GRADLE_VER=$(sources | grep -oE 'gradle-version: *"?[0-9][0-9.]*' | grep -oE '[0-9][0-9.]*$' | newest)
fi
GRADLE_VER=${GRADLE_VER:-9.1.0}
GRADLE_DIR="/opt/gradle-$GRADLE_VER"
install_gradle() {
  [ -x "$GRADLE_DIR/bin/gradle" ] && return 0
  say "descarc Gradle $GRADLE_VER"
  local tmp
  tmp=$(mktemp -d)
  fetch "https://services.gradle.org/distributions/gradle-$GRADLE_VER-bin.zip" "$tmp/gradle.zip"
  unzip -q "$tmp/gradle.zip" -d "$tmp"
  rm -rf "$GRADLE_DIR"
  mv "$tmp/gradle-$GRADLE_VER" "$GRADLE_DIR"
  rm -rf "$tmp"
}
step "Gradle $GRADLE_VER" install_gradle
if [ -x "$GRADLE_DIR/bin/gradle" ] && ln -sfn "$GRADLE_DIR" /opt/gradle-curent 2>/dev/null; then
  GRADLE_DIR=/opt/gradle-curent
fi

# --- SDK Android --------------------------------------------------------------------------------
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
export ANDROID_HOME="$SDK" ANDROID_SDK_ROOT="$SDK" JAVA_HOME="$JAVA_DIR"
export PATH="$GRADLE_DIR/bin:$SDK/cmdline-tools/latest/bin:$SDK/platform-tools:$JAVA_DIR/bin:$PATH"
API=$(sed -n 's/^ *compileSdk *=\? *\([0-9]*\).*/\1/p' app/build.gradle 2>/dev/null | head -1)
MINOR=$(sed -n 's/^ *compileSdkMinor *=\? *\([0-9]*\).*/\1/p' app/build.gradle 2>/dev/null | head -1)

install_cmdline_tools() {
  [ -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ] && return 0
  say "descarc uneltele SDK Android (cmdline-tools)"
  local tmp url
  url=$(curl -fsSL --retry 4 https://developer.android.com/studio | grep -oE 'https://dl\.google\.com/android/repository/commandlinetools-linux-[0-9]+_latest\.zip' | head -1)
  tmp=$(mktemp -d)
  fetch "$url" "$tmp/tools.zip"
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mkdir -p "$SDK/cmdline-tools"
  rm -rf "$SDK/cmdline-tools/latest"
  mv "$tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
  rm -rf "$tmp"
}
step "SDK Android: cmdline-tools" install_cmdline_tools

install_sdk_packages() {
  local wanted="" missing="" v pkg platform_ok=""
  v=$(builds | sed -n 's/^ *buildToolsVersion *=\? *"\([^"]*\)".*/\1/p' | newest); [ -z "$v" ] || wanted="$wanted build-tools;$v"
  v=$(builds | sed -n 's/^ *ndkVersion *=\? *"\([^"]*\)".*/\1/p' | newest); [ -z "$v" ] || wanted="$wanted ndk;$v"
  v=$(sed -n 's/^ *version *=\? *"\([0-9.]*\)".*/\1/p' app/build.gradle | newest); [ -z "$v" ] || wanted="$wanted cmake;$v"
  # Orice pachet SDK cerut de CI sau de scripturi (fără imaginile de emulator, care cer KVM).
  wanted="$wanted $(sources | grep -oE '(build-tools|ndk|cmake|platforms);[0-9][0-9A-Za-z.-]*' | grep -vE -- '-(rc|beta|preview|ext)' | sort -u | tr '\n' ' ')"
  wanted="$wanted platform-tools"
  for pkg in $(echo "$wanted" | tr ' ' '\n' | grep -v '^$' | sort -u); do
    [ -e "$SDK/${pkg//;//}" ] || missing="$missing $pkg"
  done
  for dir in "$SDK/platforms/android-$API${MINOR:+.$MINOR}" "$SDK/platforms/android-$API"; do
    [ -f "$dir/android.jar" ] && platform_ok=1
  done
  [ -z "$missing" ] && [ -n "$platform_ok" ] && return 0
  yes | sdkmanager --licenses >/dev/null 2>&1 || true
  if [ -z "$platform_ok" ]; then
    say "instalez din SDK: platforma Android $API${MINOR:+.$MINOR}$missing"
    # shellcheck disable=SC2086
    sh ci/android-platform.sh $missing >/dev/null
  else
    say "instalez din SDK:$missing"
    # shellcheck disable=SC2086
    sdkmanager --install $missing >/dev/null
  fi
}
step "SDK Android: pachete" install_sdk_packages

# O dată pe zi: actualizările de revizie pentru pachetele SDK deja instalate.
update_sdk() {
  local stamp="$STATE/sdk-update"
  [ -f "$stamp" ] && [ -z "$(find "$stamp" -mmin +1440 2>/dev/null)" ] && return 0
  say "verific actualizările SDK Android"
  yes | sdkmanager --licenses >/dev/null 2>&1 || true
  sdkmanager --update >/dev/null
  touch "$stamp"
}
step "SDK Android: actualizări" update_sdk
echo "sdk.dir=$SDK" > local.properties

# --- Pachete apt cerute de CI și de scripturi ---------------------------------------------------
ci_apt() {
  local pkgs
  pkgs=$(sources | grep -oE 'apt-get install [^&|;#]*' | sed 's/apt-get install//' | tr ' ' '\n' | grep -vE '^(-.*|\\)?$' | sort -u | tr '\n' ' ')
  [ -z "$pkgs" ] && return 0
  # shellcheck disable=SC2086
  apt_install $pkgs
}
step "pachete apt din CI" ci_apt

# --- bundletool (instalare ca din Google Play) --------------------------------------------------
BT_VER=$(sources | grep -oE 'bundletool-all-[0-9][0-9.]*[0-9]\.jar' | grep -oE '[0-9][0-9.]*[0-9]' | newest)
BT_JAR="/opt/bundletool-${BT_VER:-none}.jar"
install_bundletool() {
  [ -z "$BT_VER" ] || [ -s "$BT_JAR" ] && return 0
  say "descarc bundletool $BT_VER"
  fetch "https://github.com/google/bundletool/releases/download/$BT_VER/bundletool-all-$BT_VER.jar" "$BT_JAR.tmp"
  mv "$BT_JAR.tmp" "$BT_JAR"
}
step "bundletool" install_bundletool

# --- SpotBugs (ci/static.sh) --------------------------------------------------------------------
SB_VER=$(sed -n 's/^VER="\([0-9.]*\)".*/\1/p' ci/static.sh 2>/dev/null | head -1)
SB_DIR="/opt/spotbugs-${SB_VER:-none}"
install_spotbugs() {
  [ -z "$SB_VER" ] && return 0
  if [ ! -x "$SB_DIR/bin/spotbugs" ]; then
    say "descarc SpotBugs $SB_VER"
    local tmp
    tmp=$(mktemp -d)
    fetch "https://github.com/spotbugs/spotbugs/releases/download/$SB_VER/spotbugs-$SB_VER.tgz" "$tmp/sb.tgz"
    tar -xzf "$tmp/sb.tgz" -C "$tmp"
    rm -rf "$SB_DIR"
    mv "$tmp/spotbugs-$SB_VER" "$SB_DIR"
    rm -rf "$tmp"
  fi
  # ci/static.sh folosește ci/tools/spotbugs (ignorat de git); legătura arată mereu spre versiunea cerută.
  mkdir -p ci/tools
  if [ "$(readlink ci/tools/spotbugs 2>/dev/null)" != "$SB_DIR" ]; then
    rm -rf ci/tools/spotbugs
    ln -s "$SB_DIR" ci/tools/spotbugs
  fi
}
step "SpotBugs" install_spotbugs

# --- npm și pip, dacă proiectul le va folosi ----------------------------------------------------
node_deps() {
  local manifest dir
  while IFS= read -r manifest; do
    dir=$(dirname "$manifest")
    if ! sha256sum --check --status "$dir/node_modules/.session-start.sha256" 2>/dev/null; then
      say "instalez dependențele npm din $dir"
      rm -f "$dir/node_modules/.session-start.sha256"
      (cd "$dir" && npm install --no-audit --no-fund >/dev/null)
      (cd "$dir" && sha256sum package.json package-lock.json 2>/dev/null > node_modules/.session-start.sha256) || true
    fi
  done < <(find . -name package.json -not -path '*/node_modules/*' -not -path './build/*' -not -path '*/build/*' 2>/dev/null)
}
step "dependențe npm" node_deps

python_deps() {
  local files site
  files=$(find . -name 'requirements*.txt' -not -path '*/node_modules/*' -not -path '*/build/*' 2>/dev/null | sort)
  [ -z "$files" ] && return 0
  site="$(python3 -I -c 'import sysconfig; print(sysconfig.get_path("purelib"))')/.session-start.sha256"
  # shellcheck disable=SC2086
  if ! sha256sum --check --status "$site" 2>/dev/null; then
    say "instalez dependențele pip"
    rm -f "$site"
    for f in $files; do
      python3 -m pip install -q --break-system-packages -r "$f" 2>/dev/null || python3 -m pip install -q -r "$f"
    done
    # shellcheck disable=SC2086
    sha256sum $files > "$site" || rm -f "$site"
  fi
}
step "dependențe pip" python_deps

# --- Gradle rapid în sesiune --------------------------------------------------------------------
# Setări doar pentru acest mediu (~/.gradle), nu pentru depozit sau CI: daemon păstrat între comenzi,
# cache de build, compilare în paralel pe toate nucleele și memorie după RAM-ul mașinii.
tune_gradle() {
  local mem_gb cores heap kheap
  mem_gb=$(awk '/MemTotal/ {printf "%d", $2/1048576}' /proc/meminfo)
  cores=$(nproc)
  heap=$(( mem_gb / 4 )); [ "$heap" -lt 2 ] && heap=2; [ "$heap" -gt 8 ] && heap=8
  kheap=$(( heap / 2 )); [ "$kheap" -lt 1 ] && kheap=1
  mkdir -p "$HOME/.gradle"
  cat > "$HOME/.gradle/gradle.properties" <<PROPS
# Scris de .claude/hooks/session-start.sh pentru sesiunile Claude Code (${mem_gb} GB RAM, ${cores} nuclee).
org.gradle.daemon=true
org.gradle.caching=true
org.gradle.parallel=true
org.gradle.workers.max=${cores}
org.gradle.jvmargs=-Xmx${heap}g -XX:+UseParallelGC -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8
kotlin.daemon.jvmargs=-Xmx${kheap}g
kotlin.incremental=true
org.gradle.java.installations.paths=${JAVA_DIR}
org.gradle.java.installations.auto-download=false
PROPS
}
step "setări Gradle pentru viteză" tune_gradle
# Oglinda Google a Maven Central înaintea depozitelor din proiect, ca descărcările să nu mai cadă
# cu „429 Too Many Requests” (vezi ci/oglinda-maven.sh). Rulează după tune_gradle, care rescrie
# ~/.gradle/gradle.properties.
step "oglinda Maven Central" sh ci/oglinda-maven.sh

# --- Dependențele Gradle și prima compilare -----------------------------------------------------
# Refăcute doar când se schimbă build-ul, versiunile uneltelor sau acest script; după aceea
# compilările din sesiune pornesc cu tot ce trebuie deja descărcat și compilat o dată.
warm_gradle() {
  local hashes="$HOME/.gradle/.session-start.sha256"
  sha256sum --check --status "$hashes" 2>/dev/null && return 0
  rm -f "$hashes"
  say "descarc dependențele Gradle și compilez o dată proiectul"
  gradle -q :core:testClasses :app:compileDebugKotlin >/dev/null
  find .claude/hooks/session-start.sh $WF ci -maxdepth 1 -type f \( -name '*.sh' -o -name '*.yml' \) 2>/dev/null > "$STATE/hashed"
  find . -maxdepth 3 -type f \( -name '*.gradle' -o -name '*.gradle.kts' -o -name 'gradle.properties' -o -name 'libs.versions.toml' -o -name 'gradle-wrapper.properties' \) \
    -not -path './build/*' 2>/dev/null >> "$STATE/hashed"
  sort -u "$STATE/hashed" | xargs sha256sum > "$hashes" || rm -f "$hashes"
}
step "dependențe și prima compilare Gradle" warm_gradle

# --- Variabilele pentru restul sesiunii ---------------------------------------------------------
if [ -n "${CLAUDE_ENV_FILE:-}" ]; then
  {
    # UTF-8 peste tot, ca diacriticele din teste și mesaje să nu apară ca „?”.
    echo "export LANG=C.UTF-8"
    echo "export LC_ALL=C.UTF-8"
    echo "export JAVA_HOME=\"$JAVA_DIR\""
    echo "export ANDROID_HOME=\"$SDK\""
    echo "export ANDROID_SDK_ROOT=\"$SDK\""
    echo "export GRADLE=\"$GRADLE_DIR/bin/gradle\""
    [ -s "$BT_JAR" ] && echo "export BUNDLETOOL=\"$BT_JAR\""
    echo "export ADB=\"$SDK/platform-tools/adb\""
    echo "export PATH=\"$GRADLE_DIR/bin:$SDK/cmdline-tools/latest/bin:$SDK/platform-tools:$JAVA_DIR/bin:\$PATH\""
  } >> "$CLAUDE_ENV_FILE"
fi

summary="Java $JAVA_VER, Gradle $GRADLE_VER, Android $API${MINOR:+.$MINOR}${BT_VER:+, bundletool $BT_VER}${SB_VER:+, SpotBugs $SB_VER}"
[ -e /dev/kvm ] || summary="$summary (fără emulator: mașina nu are KVM; testele pe emulator rulează în CI)"
if [ -n "$WARN" ]; then
  # Un pas eșuat se reîncearcă la următoarea comandă din sesiune sau la sesiunea următoare.
  touch "$FAILED"
  say "gata, cu avertismente: $summary"
  echo -e "[mediu] Pași de reîncercat automat:$WARN" >&2
else
  rm -f "$FAILED"
  say "gata: $summary"
fi
fingerprint > "$STAMP" 2>/dev/null || rm -f "$STAMP"
exit 0
