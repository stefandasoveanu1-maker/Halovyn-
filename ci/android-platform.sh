#!/bin/sh
# Instalează platforma Android cerută de compileSdk din app/build.gradle,
# oricum ar fi numit pachetul (android-37, android-37.0 etc.).
set -eu
API=$(sed -n 's/^ *compileSdk = \([0-9]*\).*/\1/p' app/build.gradle | head -1)
LIST=$(sdkmanager --list 2>/dev/null || true)
echo "$LIST" | grep -o "platforms;android-$API[^ |]*" | sort -u || true
PLAT=$(echo "$LIST" | grep -o "platforms;android-$API[^ |]*" | grep -v -- '-ext' | sort -u | head -1)
if [ -z "$PLAT" ]; then
  echo "Nu găsesc platforma Android $API" >&2
  echo "$LIST" | grep -o "platforms;android-[^ |]*" | sort -u | tail -10 >&2
  exit 1
fi
echo "Platformă: $PLAT"
sdkmanager --install "$PLAT" "$@"
