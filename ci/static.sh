#!/bin/sh
# SpotBugs pe nucleul Java, fără Android SDK. Pică doar la probleme grave.
set -u
ROOT="$(CDPATH= cd -- "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
VER="4.9.3"
TOOL="$ROOT/ci/tools/spotbugs"
OUT="$ROOT/ci/static-out"
REPORT="$ROOT/ci/spotbugs.xml"
SOURCES="$ROOT/ci/static-sources.txt"

if [ ! -x "$TOOL/bin/spotbugs" ]; then
  mkdir -p "$ROOT/ci/tools"
  ARCHIVE="$(mktemp)"
  if ! curl -fsSL -o "$ARCHIVE" "https://github.com/spotbugs/spotbugs/releases/download/${VER}/spotbugs-${VER}.tgz"; then
    echo "Analiză: nu am putut descărca SpotBugs ${VER}"
    rm -f "$ARCHIVE"
    exit 1
  fi
  tar -xzf "$ARCHIVE" -C "$ROOT/ci/tools"
  rm -rf "$TOOL"
  mv "$ROOT/ci/tools/spotbugs-${VER}" "$TOOL"
  rm -f "$ARCHIVE"
fi

rm -rf "$OUT"
mkdir -p "$OUT"
find core/src/main/java core/src/test/java app/src/test/java -name '*.java' > "$SOURCES"
if ! javac --release 17 -encoding UTF-8 -d "$OUT" @"$SOURCES"; then
  echo "Analiză: compilarea nucleului a eșuat"
  exit 1
fi

"$TOOL/bin/spotbugs" -textui -effort:max -low \
  -xml:withMessages -output "$REPORT" \
  -exclude "$ROOT/ci/spotbugs-exclude.xml" \
  "$OUT" >/dev/null 2>&1 || true

python3 - "$REPORT" << 'PY'
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
bugs = root.findall("BugInstance")
high = [b for b in bugs if b.get("priority") == "1"]
print(f"SpotBugs: {len(high)} grave, {len(bugs)} în total")
for bug in high:
    line = bug.find("SourceLine")
    where = ""
    if line is not None:
        where = f" {line.get('classname')}:{line.get('start')}"
    print(f"  {bug.get('type')}{where}")
sys.exit(1 if high else 0)
PY
