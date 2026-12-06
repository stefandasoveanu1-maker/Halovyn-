#!/usr/bin/env python3
"""Rezumatul catalogului de dispozitive din Google Play Console (ci/dispozitive/catalog.csv).

Scrie ci/dispozitive/rezumat.md: grupele de telefoane pe care aplicația trebuie să meargă
(versiuni Android, producători, doar 32 de biți, memorie puțină, ecrane mici, tablete, TV,
Android Go etc.). Sarcina de fiecare seară îl citește ca listă de verificare.
Rulare: python3 ci/dispozitive/rezumat.py
"""
import collections
import csv
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
CATALOG = os.path.join(HERE, "catalog.csv")
OUT = os.path.join(HERE, "rezumat.md")

# Telefoanele raportate de proprietar (verificate cu prioritate).
RAPORTATE = [("sapphiren", "Redmi Note 13 4G, Android 15: blocare la prima deschidere după instalare/actualizare")]


def ram_min(text):
    nums = [int(n) for n in re.findall(r"(\d+)MB", text or "")]
    return min(nums) if nums else None


def sdks(text):
    return sorted(int(x) for x in (text or "").split(";") if x.strip().isdigit())


def screen_min(text):
    best = None
    for size in (text or "").split(";"):
        m = re.match(r"\s*(\d+)x(\d+)", size)
        if m:
            short = min(int(m.group(1)), int(m.group(2)))
            best = short if best is None else min(best, short)
    return best


def dens(text):
    vals = [int(x) for x in (text or "").split(";") if x.strip().isdigit()]
    return min(vals) if vals else None


def main():
    rows = list(csv.DictReader(open(CATALOG, encoding="utf-8")))
    form = collections.Counter(r["Form Factor"] or "necunoscut" for r in rows)
    maker = collections.Counter(r["Manufacturer"] or "necunoscut" for r in rows)
    sdk = collections.Counter()
    for r in rows:
        for v in sdks(r["Android SDK Versions"]):
            sdk[v] += 1
    only32 = [r for r in rows if r["ABIs"] and "arm64-v8a" not in r["ABIs"] and "x86_64" not in r["ABIs"]]
    lowram = [r for r in rows if (ram_min(r["RAM (TotalMem)"]) or 99999) <= 2048]
    tiny = [r for r in rows if (ram_min(r["RAM (TotalMem)"]) or 99999) <= 1024]
    smallscr = [r for r in rows if r["Form Factor"] == "Phone" and (screen_min(r["Screen Sizes"]) or 9999) < 540]
    lowdpi = [r for r in rows if (dens(r["Screen Densities"]) or 999) <= 160]
    gles2 = [r for r in rows if (r["OpenGL ES Versions"] or "").startswith("2.")]
    x86 = [r for r in rows if r["ABIs"] and "arm" not in r["ABIs"]]
    oldest = [r for r in rows if sdks(r["Android SDK Versions"]) and max(sdks(r["Android SDK Versions"])) <= 25]
    newest = max(sdk) if sdk else 0
    groups = {
        "Xiaomi / Redmi / POCO (HyperOS, MIUI)": lambda r: r["Manufacturer"].lower() in ("xiaomi", "redmi", "poco") or r["Brand"].lower() in ("xiaomi", "redmi", "poco"),
        "Samsung (One UI)": lambda r: r["Manufacturer"].lower() == "samsung",
        "Huawei / Honor (adesea fără Google)": lambda r: r["Manufacturer"].lower() in ("huawei", "honor"),
        "OPPO / realme / OnePlus (ColorOS)": lambda r: r["Manufacturer"].lower() in ("oppo", "realme", "oneplus"),
        "vivo / iQOO (Funtouch, OriginOS)": lambda r: r["Manufacturer"].lower() in ("vivo", "iqoo"),
        "Motorola": lambda r: r["Manufacturer"].lower() == "motorola",
        "Nokia / HMD": lambda r: r["Manufacturer"].lower() in ("nokia", "hmd global", "hmd"),
        "Tecno / Infinix / itel (HiOS, XOS)": lambda r: r["Manufacturer"].lower() in ("tecno", "infinix", "itel", "transsion"),
    }
    out = []
    out.append("# Dispozitive din Google Play Console\n")
    out.append("Generat de `ci/dispozitive/rezumat.py` din `ci/dispozitive/catalog.csv` (catalogul Play Console, fără date de instalare).\n")
    out.append("Aplicația trebuie să se deschidă, să nu cadă, să nu se blocheze și să redea muzică pe **toate** aceste dispozitive.\n")
    out.append("## Total\n")
    out.append("- Dispozitive în catalog: **%d**" % len(rows))
    for k, v in form.most_common():
        out.append("- %s: %d" % (k, v))
    out.append("\n## Versiuni Android (API → nr. de modele care o rulează)\n")
    for k in sorted(sdk):
        out.append("- API %d: %d" % (k, sdk[k]))
    out.append("\nCea mai nouă versiune din catalog: API %d.\n" % newest)
    out.append("## Grupe de risc (verificate la fiecare schimbare)\n")
    out.append("- Doar 32 de biți (fără arm64/x86_64): **%d** modele" % len(only32))
    out.append("- Memorie ≤ 2 GB: **%d** (≤ 1 GB, Android Go: **%d**)" % (len(lowram), len(tiny)))
    out.append("- Telefoane cu latura mică a ecranului < 540 px: **%d**" % len(smallscr))
    out.append("- Densitate ≤ 160 dpi (ldpi/mdpi): **%d**" % len(lowdpi))
    out.append("- Doar OpenGL ES 2.x: **%d**" % len(gles2))
    out.append("- Doar x86 (fără ARM, ex. Chromebook/PC): **%d**" % len(x86))
    out.append("- Rămase pe Android 7.x (API ≤ 25): **%d**" % len(oldest))
    out.append("- TV (fără ecran tactil, telecomandă): **%d**; Auto: **%d**; Desktop/PC: **%d**\n" % (form.get("TV", 0), form.get("Android Automotive", 0), form.get("Desktop", 0) + form.get("Google Play Games on PC", 0)))
    out.append("## Producători (cele mai multe modele)\n")
    for k, v in maker.most_common(40):
        out.append("- %s: %d" % (k, v))
    out.append("\n## Familii de interfață (modele)\n")
    for name, test in groups.items():
        out.append("- %s: %d" % (name, sum(1 for r in rows if test(r))))
    out.append("\n## Telefoane raportate de proprietar\n")
    for device, note in RAPORTATE:
        for r in rows:
            if r["Device"] == device:
                out.append("- `%s` %s %s — %s, %s, RAM %s, API %s, ABI %s. %s" % (
                    r["Device"], r["Brand"], r["Model Name"], r["System on Chip"], r["GPU"],
                    r["RAM (TotalMem)"], r["Android SDK Versions"], r["ABIs"], note))
    out.append("")
    open(OUT, "w", encoding="utf-8").write("\n".join(out))
    print("Scris " + OUT)


if __name__ == "__main__":
    main()
