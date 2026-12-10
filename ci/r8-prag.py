#!/usr/bin/env python3
"""Verifică optimizarea codului DEX (R8) din AAB-ul de lansare, ca în Google Play Console.

Play cere cel puțin 25% cod micșorat, optimizat și redenumit (tabloul „Optimizarea codului DEX”).
R8 scrie aceste procente în BUNDLE-METADATA/com.android.tools/r8.json, ca „no…Percentage”
(cât cod NU e micșorat / optimizat / redenumit). Testul pică dacă R8 e oprit, dacă lipsesc maparea
sau statisticile, ori dacă vreun procent necuprins trece de prag. Pragul e strict (cel mult 10%
necuprins, adică cel puțin 90% cuprins), mult peste cerința Play, ca o regulă de păstrare prea largă
(de ex. „-keep class ** { *; }” dintr-o bibliotecă nouă) să fie prinsă aici, nu în Play Console.

Folosire: python3 ci/r8-prag.py app/build/outputs/bundle/release/app-release.aab
"""
import json
import sys
import zipfile

PRAG_NECUPRINS = 10.0  # procente; Play cere cel mult 75 (adică cel puțin 25% cuprins)
CHEI = {
    "noShrinkingPercentage": "micșorare (cod mort scos)",
    "noOptimizationPercentage": "optimizare",
    "noObfuscationPercentage": "redenumire",
}
OPTIUNI = ("isShrinkingEnabled", "isOptimizationsEnabled", "isObfuscationEnabled")


def main(cale: str) -> int:
    greseli = []
    with zipfile.ZipFile(cale) as aab:
        nume = set(aab.namelist())
        if "BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map" not in nume:
            greseli.append("lipsește maparea R8 (proguard.map) din AAB: Play nu poate citi căderile")
        try:
            r8 = json.loads(aab.read("BUNDLE-METADATA/com.android.tools/r8.json"))
        except KeyError:
            print("EROARE: lipsește r8.json din AAB: R8 nu a rulat (minifyEnabled oprit?)")
            return 1
    optiuni = r8.get("options", {})
    for opt in OPTIUNI:
        if optiuni.get(opt) is not True:
            greseli.append(f"R8: {opt} nu e pornit")
    stats = r8.get("stats", {})
    for cheie, text in CHEI.items():
        val = stats.get(cheie)
        if not isinstance(val, (int, float)):
            greseli.append(f"lipsește {cheie} din r8.json")
            continue
        print(f"{text}: {100 - val:.2f}% cuprins ({val:.2f}% necuprins, prag {PRAG_NECUPRINS}%)")
        if val > PRAG_NECUPRINS:
            greseli.append(f"{text}: {val:.2f}% necuprins, peste pragul de {PRAG_NECUPRINS}%")
    if greseli:
        for g in greseli:
            print("EROARE: " + g)
        print("Caută regulile de păstrare prea largi: ./gradlew :app:minifyReleaseWithR8 cu -printconfiguration.")
        return 1
    print("R8 ok: codul DEX e optimizat peste pragul Google Play (25%)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "app/build/outputs/bundle/release/app-release.aab"))
