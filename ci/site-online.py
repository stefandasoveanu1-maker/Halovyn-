#!/usr/bin/env python3
"""Verifică site-ul public https://halovyn.ro (doar citire, fără chei).

- paginile din sitemap.xml răspund cu 200, fără redirecționare;
- /index.html și /en/index.html trimit cu 301 spre / și /en/ (regula din Cloudflare,
  vezi ci/site-cloudflare.md);
- robots.txt, sitemap.xml, favicon.ico și .well-known/assetlinks.json răspund cu 200;
- http:// și www. trimit spre https://halovyn.ro/;
- în pagini nu apare niciun script în afară de JSON-LD (de ex. statisticile Cloudflare).

Ieșire 0 = totul în regulă; 1 = cel puțin o problemă (scrise pe ecran).
"""
import re
import sys
import urllib.error
import urllib.request

BAZA = "https://halovyn.ro/"
REDIRECTIONARI = {BAZA + "index.html": BAZA, BAZA + "en/index.html": BAZA + "en/",
                  "http://halovyn.ro/": BAZA, "https://www.halovyn.ro/": BAZA}
FISIERE = ["robots.txt", "sitemap.xml", "favicon.ico", ".well-known/assetlinks.json"]


class FaraRedirectionare(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


deschide = urllib.request.build_opener(FaraRedirectionare).open


def cere(adresa):
    """(cod, Location, corp) fără să urmeze redirecționările."""
    cerere = urllib.request.Request(adresa, headers={"User-Agent": "Mozilla/5.0 (Linux; Android 15) halovyn-verificare-site", "Accept": "text/html,application/xhtml+xml,*/*"})
    try:
        with deschide(cerere, timeout=20) as r:
            return r.status, r.headers.get("Location"), r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.headers.get("Location"), ""


def main():
    greseli = []
    cod, _, sitemap = cere(BAZA + "sitemap.xml")
    pagini = re.findall(r"<loc>([^<]+)</loc>", sitemap)
    if cod != 200 or not pagini:
        greseli.append(f"sitemap.xml: cod {cod}, {len(pagini)} pagini")
    for adresa in pagini:
        cod, unde, corp = cere(adresa)
        if cod != 200:
            greseli.append(f"{adresa}: cod {cod}" + (f" spre {unde}" if unde else ""))
            continue
        for tip in re.findall(r"<script([^>]*)>", corp):
            if 'type="application/ld+json"' not in tip:
                greseli.append(f"{adresa}: script adăugat în pagină ({tip.strip()[:80]})")
    for adresa, tinta in REDIRECTIONARI.items():
        cod, unde, _ = cere(adresa)
        if cod != 301 or unde != tinta:
            greseli.append(f"{adresa}: aștept 301 spre {tinta}, primesc {cod} spre {unde}")
    for f in FISIERE:
        cod, _, _ = cere(BAZA + f)
        if cod != 200:
            greseli.append(f"{BAZA + f}: cod {cod}")
    for g in greseli:
        print(g)
    print(f"{len(pagini)} pagini, {len(REDIRECTIONARI)} redirecționări, {len(FISIERE)} fișiere verificate, "
          f"{len(greseli)} probleme")
    return 1 if greseli else 0


if __name__ == "__main__":
    sys.exit(main())
