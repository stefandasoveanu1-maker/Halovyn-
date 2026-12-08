#!/bin/sh
# Pasul 1 al sarcinii programate: pornește ramura de lucru de la ultima versiune din main, fără
# `git reset --hard` (comanda e refuzată de modul automat, pentru că șterge schimbările nesalvate).
# - Schimbările locale necomise nu se pierd: se pun deoparte cu `git stash`.
# - Dacă ramura de pe GitHub are commit-uri care nu sunt în main (un PR încă neunit), se continuă
#   de pe ea, nu de pe main, ca lucrul din PR să nu se piardă.
# Folosire: sh ci/pornire-main.sh [ramura]
set -eu

ramura="${1:-$(git rev-parse --abbrev-ref HEAD)}"
if [ -z "$ramura" ] || [ "$ramura" = "HEAD" ] || [ "$ramura" = "main" ]; then
    echo "Dă numele ramurii de lucru (nu main): sh ci/pornire-main.sh <ramura>" >&2
    exit 2
fi

aduce() {
    i=0
    while [ "$i" -lt 4 ]; do
        if git fetch -q origin "$@"; then
            return 0
        fi
        i=$((i + 1))
        sleep $((i * 2))
    done
    return 1
}

aduce main || { echo "Nu pot aduce main de pe GitHub." >&2; exit 1; }

if ! git diff --quiet || ! git diff --cached --quiet || [ -n "$(git ls-files --others --exclude-standard)" ]; then
    git stash push -u -q -m "pornire-main $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "Schimbările locale necomise au fost puse deoparte (git stash list)."
fi

baza="origin/main"
if git ls-remote --exit-code --heads origin "$ramura" >/dev/null 2>&1 && aduce "$ramura"; then
    peste=$(git rev-list --count "origin/main..origin/$ramura")
    if [ "$peste" -gt 0 ]; then
        baza="origin/$ramura"
        echo "Ramura $ramura are $peste commit-uri care nu sunt în main: continui de pe ea."
    fi
fi

git checkout -q -B "$ramura" "$baza"
echo "Ramura $ramura pornește de la $baza ($(git log --oneline -1))."
grep -n "versionCode" app/build.gradle | head -1
