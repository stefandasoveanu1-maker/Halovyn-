#!/bin/sh
# SpotBugs pe clasele deja compilate de teste. Pică doar la probleme grave.
set -u
ROOT="$(CDPATH= cd -- "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
VER="4.9.3"
TOOL="$ROOT/ci/tools/spotbugs"
OUT="$ROOT/ci/out"
REPORT="$ROOT/ci/spotbugs.xml"
SOURCES="$ROOT/ci/sources.txt"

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

if [ -d core/src/main/kotlin ]; then
  GRADLE_BIN="${GRADLE:-gradle}"
  if [ ! -x "$GRADLE_BIN" ] && [ -x /tmp/gradle-9.1.0/bin/gradle ]; then
    GRADLE_BIN=/tmp/gradle-9.1.0/bin/gradle
  fi
  if ! GRADLE="$GRADLE_BIN" sh "$ROOT/ci/gradle-retry.sh" :core:classes --no-daemon; then
    echo "Analiză: compilarea nucleului Kotlin a eșuat"
    exit 1
  fi
  OUT="$ROOT/core/build/classes/kotlin/main"
elif [ ! -d "$OUT" ] || [ -z "$(find "$OUT" -name '*.class' -print -quit)" ]; then
  mkdir -p "$OUT"
  find core/src/main/java core/src/test/java app/src/test/java -name '*.java' > "$SOURCES"
  if ! javac --release 17 -encoding UTF-8 -d "$OUT" @"$SOURCES"; then
    echo "Analiză: compilarea nucleului a eșuat"
    exit 1
  fi
fi

# min găsește aceleași note ca max pe acest cod, fără a doua compilare.
"$TOOL/bin/spotbugs" -textui -effort:min -low \
  -xml -output "$REPORT" \
  -exclude "$ROOT/ci/spotbugs-exclude.xml" \
  "$OUT" >/dev/null 2>&1 || true

python3 - "$REPORT" << 'PY'
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
bugs = root.findall("BugInstance")
high = [b for b in bugs if b.get("priority") == "1"]
print(f"SpotBugs: {len(high)} grave, {len(bugs)} deschise")
print("Lăsate deoparte: Hue.wheel, comparație exactă pe canal; SoundCache, același buffer de redare")
for bug in bugs:
    line = bug.find("SourceLine")
    where = ""
    if line is not None:
        where = f" {line.get('classname')}:{line.get('start')}"
    print(f"  {bug.get('priority')} {bug.get('type')}{where}")
sys.exit(1 if high else 0)
PY
