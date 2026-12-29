"""Verifică site-ul din dosarul dat (site/): fiecare legătură internă duce la un fișier existent,
fișierele .json și datele structurate JSON-LD sunt valide, fiecare pagină are titlu, limbă și meta viewport, și nu se încarcă
nimic de pe alte servere (fără scripturi, fonturi sau imagini externe: politica spune că nu se
colectează date). Folosire: python3 ci/site-verifica.py site"""
import json
import os
import re
import sys
from urllib.parse import urlparse

radacina = sys.argv[1] if len(sys.argv) > 1 else "site"
greseli = []
pagini = 0
for dosar, _, fisiere in os.walk(radacina):
    for nume in fisiere:
        cale = os.path.join(dosar, nume)
        if nume.endswith(".json"):
            try:
                json.load(open(cale, encoding="utf-8"))
            except ValueError as e:
                greseli.append(f"{cale}: JSON invalid ({e})")
        if not nume.endswith(".html"):
            continue
        pagini += 1
        text = open(cale, encoding="utf-8").read()
        for cerut, motiv in (("<title>", "fără <title>"), ('<html lang="', "fără limbă"), ('name="viewport"', "fără meta viewport")):
            if cerut not in text:
                greseli.append(f"{cale}: {motiv}")
        # Doar date structurate pentru Google (JSON-LD), valide; niciun script care rulează.
        for tip, continut in re.findall(r'<script([^>]*)>(.*?)</script>', text, re.S):
            if 'type="application/ld+json"' not in tip:
                greseli.append(f"{cale}: conține script")
                continue
            try:
                date = json.loads(continut)
            except ValueError as e:
                greseli.append(f"{cale}: JSON-LD invalid ({e})")
                continue
            # Search Console („Aplicații software”): SoftwareApplication cere obligatoriu aggregateRating
            # sau review; fără ele e eroare, iar note și recenzii nu se inventează.
            for obiect in (date.get("@graph", [date]) if isinstance(date, dict) else date):
                if isinstance(obiect, dict) and "Application" in str(obiect.get("@type", "")) \
                        and not ("aggregateRating" in obiect or "review" in obiect):
                    greseli.append(f"{cale}: {obiect['@type']} fără aggregateRating/review (eroare în Search Console)")
        if text.count("<script") != len(re.findall(r'<script[^>]*>.*?</script>', text, re.S)):
            greseli.append(f"{cale}: script neînchis")
        for atribut, tinta in re.findall(r'\b(href|src)="([^"]+)"', text):
            adresa = urlparse(tinta)
            # Search Console: /index.html și /en/index.html sunt copii ale adreselor canonice / și /en/
            # („Pagină alternativă cu etichetă canonică corespunzătoare”); legăturile interne merg la dosar.
            if atribut == "href" and adresa.netloc in ("", "halovyn.ro") and adresa.path.endswith("index.html"):
                greseli.append(f"{cale}: legătură spre index.html în loc de adresa canonică {tinta}")
            if adresa.scheme in ("http", "https", "mailto"):
                if atribut == "src" or (atribut == "href" and 'rel="stylesheet"' in text and tinta.endswith(".css")):
                    greseli.append(f"{cale}: resursă externă {tinta}")
                continue
            if not adresa.path:
                continue
            if adresa.path.startswith("/"):
                fisier = os.path.join(radacina, adresa.path.lstrip("/"))
            else:
                fisier = os.path.normpath(os.path.join(dosar, adresa.path))
            if adresa.path.endswith("/"):
                fisier = os.path.join(fisier, "index.html")
            if not os.path.isfile(fisier):
                greseli.append(f"{cale}: legătură ruptă {tinta}")
if pagini == 0:
    greseli.append("nicio pagină HTML")
for g in greseli:
    print(g)
print(f"{pagini} pagini verificate, {len(greseli)} greșeli")
sys.exit(1 if greseli else 0)
