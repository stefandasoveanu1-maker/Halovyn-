#!/bin/bash
# Pregătește mediul pentru sesiunile Claude Code din cloud: Gradle, Java 17 și SDK-ul Android
# în versiunile cerute de proiect, ca build-ul și testele să meargă de la început.
# Versiunile se citesc din proiect (fluxul CI și app/build.gradle), nu sunt scrise de mână aici.
set -euo pipefail

if [ "${CLAUDE_CODE_REMOTE:-}" != "true" ]; then
  exit 0
fi

cd "${CLAUDE_PROJECT_DIR:-.}"

# Java 17, ca în CI (setup-java java-version "17").
JAVA17=""
for dir in /usr/lib/jvm/java-17-openjdk-amd64 /usr/lib/jvm/java-1.17.0-openjdk-amd64; do
  if [ -x "$dir/bin/java" ]; then
    JAVA17="$dir"
    break
  fi
done
if [ -z "$JAVA17" ]; then
  apt-get update -q
  apt-get install -y -q openjdk-17-jdk-headless
  JAVA17=/usr/lib/jvm/java-17-openjdk-amd64
fi

# Gradle: aceeași versiune ca în CI (.github/workflows/kotlin.yml), cerută de AGP.
GRADLE_VER=$(sed -n 's/.*gradle-version: *"\([0-9.]*\)".*/\1/p' .github/workflows/kotlin.yml | head -1)
GRADLE_VER=${GRADLE_VER:-9.1.0}
GRADLE_DIR="/opt/gradle-$GRADLE_VER"
if [ ! -x "$GRADLE_DIR/bin/gradle" ]; then
  tmp=$(mktemp -d)
  curl -fsSL --retry 4 --retry-delay 3 -o "$tmp/gradle.zip" "https://services.gradle.org/distributions/gradle-$GRADLE_VER-bin.zip"
  unzip -q "$tmp/gradle.zip" -d "$tmp"
  rm -rf "$GRADLE_DIR"
  mv "$tmp/gradle-$GRADLE_VER" "$GRADLE_DIR"
  rm -rf "$tmp"
fi

# SDK-ul Android: platforma după compileSdk/compileSdkMinor, plus build-tools, NDK și CMake din app/build.gradle.
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
export ANDROID_HOME="$SDK" ANDROID_SDK_ROOT="$SDK" JAVA_HOME="$JAVA17"
export PATH="$GRADLE_DIR/bin:$SDK/cmdline-tools/latest/bin:$SDK/platform-tools:$JAVA17/bin:$PATH"
API=$(sed -n 's/^ *compileSdk = \([0-9]*\).*/\1/p' app/build.gradle | head -1)
MINOR=$(sed -n 's/^ *compileSdkMinor = \([0-9]*\).*/\1/p' app/build.gradle | head -1)
TOOLS=$(sed -n 's/^ *buildToolsVersion = "\([^"]*\)".*/\1/p' app/build.gradle | head -1)
NDK=$(sed -n 's/^ *ndkVersion = "\([^"]*\)".*/\1/p' app/build.gradle | head -1)
CMAKE=$(sed -n 's/^ *version *=\? *"\([0-9.]*\)".*/\1/p' app/build.gradle | head -1)
CMAKE=${CMAKE:-3.31.6}
missing=""
if [ -z "$(ls -d "$SDK/platforms/android-$API"* 2>/dev/null | grep -E "android-$API(\.${MINOR:-0})?$" || true)" ]; then
  missing="platforma"
fi
[ -n "$TOOLS" ] && [ ! -d "$SDK/build-tools/$TOOLS" ] && missing="$missing build-tools;$TOOLS"
[ -n "$NDK" ] && [ ! -d "$SDK/ndk/$NDK" ] && missing="$missing ndk;$NDK"
[ ! -d "$SDK/cmake/$CMAKE" ] && missing="$missing cmake;$CMAKE"
if [ -n "$missing" ]; then
  yes | sdkmanager --licenses >/dev/null 2>&1 || true
  extra=""
  [ -n "$TOOLS" ] && extra="$extra build-tools;$TOOLS"
  [ -n "$NDK" ] && extra="$extra ndk;$NDK"
  extra="$extra cmake;$CMAKE"
  # shellcheck disable=SC2086
  sh ci/android-platform.sh $extra
fi
echo "sdk.dir=$SDK" > local.properties

# Dependențele Gradle (pluginuri, biblioteci) se descarcă o singură dată, până se schimbă fișierele de build.
hashes="$HOME/.gradle/.session-start.sha256"
if ! sha256sum --check --status "$hashes" 2>/dev/null; then
  rm -f "$hashes"
  gradle --no-daemon -q :core:testClasses :app:dependencies --configuration releaseRuntimeClasspath >/dev/null
  mkdir -p "$HOME/.gradle"
  sha256sum .claude/hooks/session-start.sh settings.gradle build.gradle gradle.properties app/build.gradle core/build.gradle .github/workflows/kotlin.yml > "$hashes" || rm -f "$hashes"
fi

# Variabilele pentru restul sesiunii.
if [ -n "${CLAUDE_ENV_FILE:-}" ]; then
  {
    echo "export JAVA_HOME=\"$JAVA17\""
    echo "export ANDROID_HOME=\"$SDK\""
    echo "export ANDROID_SDK_ROOT=\"$SDK\""
    echo "export PATH=\"$GRADLE_DIR/bin:$SDK/cmdline-tools/latest/bin:$SDK/platform-tools:$JAVA17/bin:\$PATH\""
  } >> "$CLAUDE_ENV_FILE"
fi
