#!/bin/sh
# Instalează platforma Android cerută de compileSdk (și compileSdkMinor, dacă există)
# din app/build.gradle, oricum ar fi numit pachetul (android-37, android-37.0, android-37.2 etc.).
# Versiunile beta/preview și extensiile (-ext) nu sunt alese niciodată.
set -eu
API=$(sed -n 's/^ *compileSdk = \([0-9]*\).*/\1/p' app/build.gradle | head -1)
MINOR=$(sed -n 's/^ *compileSdkMinor = \([0-9]*\).*/\1/p' app/build.gradle | head -1)
LIST=$(sdkmanager --list 2>/dev/null || true)
STABLE=$(echo "$LIST" | grep -o "platforms;android-$API[^ |]*" | grep -vE -- '-ext|-beta|-rc|-preview' | sort -u || true)
echo "$STABLE"
PLAT=""
if [ -n "$MINOR" ]; then
  PLAT=$(echo "$STABLE" | grep -xE "platforms;android-$API\.$MINOR" | head -1 || true)
  if [ -z "$PLAT" ] && [ "$MINOR" = "0" ]; then
    PLAT=$(echo "$STABLE" | grep -xE "platforms;android-$API" | head -1 || true)
  fi
else
  PLAT=$(echo "$STABLE" | grep -xE "platforms;android-$API(\.0)?" | sort | head -1 || true)
fi
if [ -z "$PLAT" ]; then
  echo "Nu găsesc platforma Android $API${MINOR:+.$MINOR}" >&2
  echo "$LIST" | grep -o "platforms;android-[^ |]*" | sort -u | tail -10 >&2
  exit 1
fi
echo "Platformă: $PLAT"
sdkmanager --install "$PLAT" "$@"
