#!/bin/sh
# Reia Gradle doar când depozitul răspunde 429. O eroare de cod se oprește imediat.
set -eu
bin="${GRADLE:-gradle}"
try=1
while [ "$try" -le 4 ]; do
  log=$(mktemp)
  set +e
  "$bin" "$@" >"$log" 2>&1
  code=$?
  set -e
  cat "$log"
  if [ "$code" -eq 0 ]; then
    rm -f "$log"
    exit 0
  fi
  if ! grep -Eq '429|Too Many Requests|Could not GET|Could not resolve' "$log"; then
    rm -f "$log"
    exit "$code"
  fi
  rm -f "$log"
  if [ "$try" -eq 4 ]; then
    exit "$code"
  fi
  echo "Depozitul a limitat descărcarea. Reiau în $((try * 20)) s."
  sleep $((try * 20))
  try=$((try + 1))
done
