#!/bin/bash
# Pregătește mediul pentru sesiunile Claude Code din cloud, ca build-ul, testele și analizele
# să meargă de la început, la fel ca în CI.
#
# Nimic nu e scris de mână aici: la fiecare pornire scriptul citește din proiect ce îi trebuie
# și instalează doar ce lipsește sau e prea vechi:
#   - Java: cea mai mare „java-version” din .github/workflows/*.yml;
#   - Gradle: cea mai mare „gradle-version” din .github/workflows/*.yml;
#   - SDK Android: platforma după compileSdk/compileSdkMinor, buildToolsVersion, ndkVersion și
#     CMake din app/build.gradle, plus orice pachet „x;y” cerut de fluxurile CI;
#   - pachetele apt instalate de fluxurile CI (ex. g++);
#   - SpotBugs în versiunea din ci/static.sh;
#   - dependențele Gradle, descărcate din nou doar când se schimbă fișierele de build.
# Ce se instalează rămâne salvat în mediul din cloud (în /opt și ~/.gradle) pentru sesiunile următoare.
set -euo pipefail

if [ "${CLAUDE_CODE_REMOTE:-}" != "true" ]; then
  exit 0
fi

cd "${CLAUDE_PROJECT_DIR:-.}"
WF=.github/workflows
say() { echo "[mediu] $*" >&2; }

# Cea mai mare versiune dintre cele găsite (sort -V).
newest() { grep -oE "$1" $WF/*.yml 2>/dev/null | grep -oE '[0-9][0-9.]*' | sort -V | tail -1; }

APT_READY=""
apt_install() {
  if [ -z "$APT_READY" ]; then
    apt-get update -q >/dev/null
    APT_READY=1
  fi
  say "instalez cu apt: $*"
  DEBIAN_FRONTEND=noninteractive apt-get install -y -q --no-install-recommends "$@" >/dev/null
}

# --- Java ---------------------------------------------------------------------------------------
JAVA_VER=$(newest 'java-version: *"?[0-9]+' || true)
JAVA_VER=${JAVA_VER:-17}
JAVA_DIR=""
for dir in "/usr/lib/jvm/java-$JAVA_VER-openjdk-amd64" "/usr/lib/jvm/java-1.$JAVA_VER.0-openjdk-amd64" "/usr/lib/jvm/openjdk-$JAVA_VER"; do
  if [ -x "$dir/bin/javac" ]; then
    JAVA_DIR="$dir"
    break
  fi
done
if [ -z "$JAVA_DIR" ]; then
  apt_install "openjdk-$JAVA_VER-jdk-headless"
  JAVA_DIR="/usr/lib/jvm/java-$JAVA_VER-openjdk-amd64"
fi

# --- Gradle -------------------------------------------------------------------------------------
GRADLE_VER=$(newest 'gradle-version: *"?[0-9][0-9.]*' || true)
GRADLE_VER=${GRADLE_VER:-9.1.0}
GRADLE_DIR="/opt/gradle-$GRADLE_VER"
if [ ! -x "$GRADLE_DIR/bin/gradle" ]; then
  say "descarc Gradle $GRADLE_VER"
  tmp=$(mktemp -d)
  curl -fsSL --retry 4 --retry-delay 3 -o "$tmp/gradle.zip" "https://services.gradle.org/distributions/gradle-$GRADLE_VER-bin.zip"
  unzip -q "$tmp/gradle.zip" -d "$tmp"
  rm -rf "$GRADLE_DIR"
  mv "$tmp/gradle-$GRADLE_VER" "$GRADLE_DIR"
  rm -rf "$tmp"
fi

# --- SDK Android --------------------------------------------------------------------------------
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
export ANDROID_HOME="$SDK" ANDROID_SDK_ROOT="$SDK" JAVA_HOME="$JAVA_DIR"
export PATH="$GRADLE_DIR/bin:$SDK/cmdline-tools/latest/bin:$SDK/platform-tools:$JAVA_DIR/bin:$PATH"
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  say "descarc uneltele SDK Android (cmdline-tools)"
  page=$(curl -fsSL --retry 4 https://developer.android.com/studio)
  url=$(echo "$page" | grep -oE 'https://dl\.google\.com/android/repository/commandlinetools-linux-[0-9]+_latest\.zip' | head -1)
  tmp=$(mktemp -d)
  curl -fsSL --retry 4 -o "$tmp/tools.zip" "$url"
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mkdir -p "$SDK/cmdline-tools"
  rm -rf "$SDK/cmdline-tools/latest"
  mv "$tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
  rm -rf "$tmp"
fi

API=$(sed -n 's/^ *compileSdk *=\? *\([0-9]*\).*/\1/p' app/build.gradle | head -1)
MINOR=$(sed -n 's/^ *compileSdkMinor *=\? *\([0-9]*\).*/\1/p' app/build.gradle | head -1)
wanted=""
v=$(sed -n 's/^ *buildToolsVersion *=\? *"\([^"]*\)".*/\1/p' app/build.gradle | head -1); [ -n "$v" ] && wanted="$wanted build-tools;$v"
v=$(sed -n 's/^ *ndkVersion *=\? *"\([^"]*\)".*/\1/p' app/build.gradle | head -1); [ -n "$v" ] && wanted="$wanted ndk;$v"
v=$(sed -n 's/^ *version *=\? *"\([0-9.]*\)".*/\1/p' app/build.gradle | head -1); [ -n "$v" ] && wanted="$wanted cmake;$v"
# Pachetele cerute de CI (argumentele lui ci/android-platform.sh și sdkmanager), fără imaginile de emulator.
wanted="$wanted $(grep -ohE '"(build-tools|ndk|cmake|platform-tools);[^"]+"' $WF/*.yml 2>/dev/null | tr -d '"' | sort -u | tr '\n' ' ')"
wanted="$wanted platform-tools"
missing=""
for pkg in $(echo "$wanted" | tr ' ' '\n' | grep -v '^$' | sort -u); do
  [ -e "$SDK/${pkg//;//}" ] || missing="$missing $pkg"
done
platform_ok=""
for dir in "$SDK/platforms/android-$API${MINOR:+.$MINOR}" "$SDK/platforms/android-$API"; do
  if [ -f "$dir/android.jar" ]; then
    platform_ok=1
  fi
done
if [ -n "$missing" ] || [ -z "$platform_ok" ]; then
  if [ -z "$platform_ok" ]; then
    say "instalez din SDK: platforma Android $API${MINOR:+.$MINOR}$missing"
  else
    say "instalez din SDK:$missing"
  fi
  yes | sdkmanager --licenses >/dev/null 2>&1 || true
  if [ -z "$platform_ok" ]; then
    # shellcheck disable=SC2086
    sh ci/android-platform.sh $missing >/dev/null
  else
    # shellcheck disable=SC2086
    sdkmanager --install $missing >/dev/null
  fi
fi
echo "sdk.dir=$SDK" > local.properties

# --- Pachete apt cerute de CI -------------------------------------------------------------------
for pkg in $(grep -ohE 'apt-get install [^&|;]*' $WF/*.yml 2>/dev/null | sed 's/apt-get install//' | tr ' ' '\n' | grep -vE '^(-.*)?$' | sort -u); do
  if ! dpkg -s "$pkg" >/dev/null 2>&1; then
    apt_install "$pkg"
  fi
done
for tool in python3 unzip curl; do
  command -v "$tool" >/dev/null || apt_install "$tool"
done

# --- SpotBugs (ci/static.sh) --------------------------------------------------------------------
SB_VER=$(sed -n 's/^VER="\([0-9.]*\)".*/\1/p' ci/static.sh 2>/dev/null | head -1)
SB_DIR="/opt/spotbugs-${SB_VER:-none}"
if [ -n "$SB_VER" ] && [ ! -x "$SB_DIR/bin/spotbugs" ]; then
  say "descarc SpotBugs $SB_VER"
  tmp=$(mktemp -d)
  curl -fsSL --retry 4 -o "$tmp/sb.tgz" "https://github.com/spotbugs/spotbugs/releases/download/$SB_VER/spotbugs-$SB_VER.tgz"
  tar -xzf "$tmp/sb.tgz" -C "$tmp"
  rm -rf "$SB_DIR"
  mv "$tmp/spotbugs-$SB_VER" "$SB_DIR"
  rm -rf "$tmp"
fi
if [ -n "$SB_VER" ] && [ -x "$SB_DIR/bin/spotbugs" ] && [ ! -e ci/tools/spotbugs ]; then
  mkdir -p ci/tools
  ln -sfn "$SB_DIR" ci/tools/spotbugs
fi

# --- Dependențele Gradle ------------------------------------------------------------------------
# Se descarcă din nou doar când se schimbă build-ul, versiunile uneltelor sau acest script.
hashes="$HOME/.gradle/.session-start.sha256"
if ! sha256sum --check --status "$hashes" 2>/dev/null; then
  rm -f "$hashes"
  say "descarc dependențele Gradle"
  gradle --no-daemon -q :core:testClasses :app:dependencies --configuration releaseRuntimeClasspath >/dev/null
  mkdir -p "$HOME/.gradle"
  find .claude/hooks/session-start.sh settings.gradle build.gradle gradle.properties app/build.gradle core/build.gradle \
    $WF ci/static.sh -type f 2>/dev/null | sort | xargs sha256sum > "$hashes" || rm -f "$hashes"
fi

# --- Variabilele pentru restul sesiunii ---------------------------------------------------------
if [ -n "${CLAUDE_ENV_FILE:-}" ]; then
  {
    echo "export JAVA_HOME=\"$JAVA_DIR\""
    echo "export ANDROID_HOME=\"$SDK\""
    echo "export ANDROID_SDK_ROOT=\"$SDK\""
    echo "export GRADLE=\"$GRADLE_DIR/bin/gradle\""
    echo "export PATH=\"$GRADLE_DIR/bin:$SDK/cmdline-tools/latest/bin:$SDK/platform-tools:$JAVA_DIR/bin:\$PATH\""
  } >> "$CLAUDE_ENV_FILE"
fi
say "gata: Java $JAVA_VER, Gradle $GRADLE_VER, Android $API${MINOR:+.$MINOR}${SB_VER:+, SpotBugs $SB_VER}"
