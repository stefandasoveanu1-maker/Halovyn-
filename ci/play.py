#!/usr/bin/env python3
"""Încărcarea și promovarea lansărilor Halovyn în Google Play Console (Google Play Developer API v3).

Folosire (din fluxul „Lansare”):
  python3 ci/play.py publica --canal intern --cod 92 [--aab X.aab --mapping mapping.txt --simboluri native.zip]
  python3 ci/play.py nota     (doar verifică ci/nota-play.md)

Cheia contului de serviciu vine doar din variabila de mediu PLAY_SERVICE_ACCOUNT_JSON (secret GitHub) și nu se
afișează niciodată. Canalul „inchis” folosește pista de testare închisă „alpha”, dacă variabila PLAY_PISTA_INCHIS
nu numește alta (de exemplu o pistă închisă creată de proprietar).
"""
import argparse
import datetime
import json
import os
import re
import sys

PACHET = "app.halovyn.visualizer"
API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" + PACHET
UPLOAD = "https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/" + PACHET
NOTA = os.path.join(os.path.dirname(os.path.abspath(__file__)), "nota-play.md")
# Proprietarul: canalul public vine după 14 decembrie 2026.
PUBLIC_DE_LA = datetime.date(2026, 12, 15)
LIMBI = {"ro": "ro", "en-US": "en-US"}
LIMITA_NOTA = 500


def eroare(text):
    print("::error::" + text)
    sys.exit(1)


def pista(canal):
    if canal == "intern":
        return "internal"
    if canal == "inchis":
        return os.environ.get("PLAY_PISTA_INCHIS", "").strip() or "alpha"
    if canal == "public":
        if datetime.datetime.now(datetime.timezone.utc).date() < PUBLIC_DE_LA:
            eroare("Canalul public e permis abia de la " + PUBLIC_DE_LA.isoformat() + ".")
        return "production"
    eroare("Canal necunoscut: " + canal)


def citeste_nota(cale=NOTA):
    """Întoarce notele pentru Play ([{language, text}]) din etichetele <ro> și <en-US>; lipsă = listă goală."""
    try:
        with open(cale, encoding="utf-8") as f:
            text = f.read()
    except FileNotFoundError:
        return []
    note = []
    for eticheta, limba in LIMBI.items():
        m = re.search(r"<" + re.escape(eticheta) + r">\s*(.*?)\s*</" + re.escape(eticheta) + r">", text, re.S)
        if not m or not m.group(1).strip():
            continue
        continut = m.group(1).strip()
        if len(continut) > LIMITA_NOTA:
            eroare("Nota <%s> are %d caractere; Google Play acceptă cel mult %d." % (eticheta, len(continut), LIMITA_NOTA))
        note.append({"language": limba, "text": continut})
    return note


def sesiune():
    cheie = os.environ.get("PLAY_SERVICE_ACCOUNT_JSON", "")
    if not cheie.strip():
        eroare("Lipsește secretul PLAY_SERVICE_ACCOUNT_JSON.")
    try:
        info = json.loads(cheie)
    except ValueError:
        eroare("Secretul PLAY_SERVICE_ACCOUNT_JSON nu e un JSON valid (copiat incomplet?).")
    if info.get("type") != "service_account":
        eroare("Secretul PLAY_SERVICE_ACCOUNT_JSON nu e cheia unui cont de serviciu.")
    from google.oauth2 import service_account
    from google.auth.transport.requests import AuthorizedSession
    cred = service_account.Credentials.from_service_account_info(
        info, scopes=["https://www.googleapis.com/auth/androidpublisher"])
    return AuthorizedSession(cred)


def cere(s, metoda, url, **kw):
    kw.setdefault("timeout", 600)
    r = s.request(metoda, url, **kw)
    if r.status_code >= 400:
        try:
            mesaj = r.json().get("error", {}).get("message", "")
        except ValueError:
            mesaj = r.text[:500]
        if r.status_code in (401, 403):
            mesaj += (" — verifică în Play Console (Utilizatori și permisiuni) că adresa contului de serviciu are acces"
                      " la Halovyn și dreptul de a lansa pe acest canal, iar în Google Cloud că e activat"
                      " „Google Play Android Developer API”.")
        eroare("Google Play a răspuns %d la %s: %s" % (r.status_code, url.split(PACHET)[-1], mesaj))
    return r.json() if r.content else {}


def deschide(s):
    return cere(s, "POST", API + "/edits", json={})["id"]


def piste(s, edit):
    return cere(s, "GET", API + "/edits/%s/tracks" % edit).get("tracks", [])


def verifica_pista(s, edit, nume):
    existente = [p.get("track") for p in piste(s, edit)]
    if nume not in existente:
        eroare("Pista „%s” nu există în Play Console. Piste existente: %s. Pentru o pistă închisă cu alt nume,"
               " pune-i numele în variabila de depozit PLAY_PISTA_INCHIS." % (nume, ", ".join(existente) or "niciuna"))


def pune_pe_pista(s, edit, nume, cod, note):
    lansare = {"versionCodes": [str(cod)], "status": "completed"}
    if note:
        lansare["releaseNotes"] = note
    cere(s, "PUT", API + "/edits/%s/tracks/%s" % (edit, nume), json={"track": nume, "releases": [lansare]})


def publica(args):
    """Pune codul pe pista canalului. Dacă AAB-ul cu acest cod e deja în Google Play (încărcat de mână sau de o
    rulare anterioară), doar îl mută pe pistă; altfel îl încarcă, împreună cu mapping.txt și simbolurile native.
    Astfel o rulare repetată după o eroare nu se blochează la „codul a fost deja folosit”."""
    nume = pista(args.canal)
    s = sesiune()
    edit = deschide(s)
    verifica_pista(s, edit, nume)
    coduri = [int(b.get("versionCode", 0)) for b in cere(s, "GET", API + "/edits/%s/bundles" % edit).get("bundles", [])]
    note = []
    for p in piste(s, edit):
        for r in p.get("releases", []):
            if str(args.cod) in [str(c) for c in r.get("versionCodes", [])]:
                note = note or r.get("releaseNotes", [])
    note = note or citeste_nota()
    if args.cod in coduri:
        print("Codul %d e deja în Google Play: îl pun doar pe pista „%s”." % (args.cod, nume))
    else:
        if not args.aab or not os.path.isfile(args.aab):
            eroare("Codul %d nu e în Google Play și nu am AAB-ul lui de încărcat." % args.cod)
        with open(args.aab, "rb") as f:
            bundle = cere(s, "POST", UPLOAD + "/edits/%s/bundles?uploadType=media" % edit, data=f,
                          headers={"Content-Type": "application/octet-stream"})
        cod = int(bundle.get("versionCode", 0))
        if cod != args.cod:
            eroare("Google Play a citit codul %d din AAB, dar lansarea e pentru codul %d." % (cod, args.cod))
        for cale, tip in ((args.mapping, "proguard"), (args.simboluri, "nativeCode")):
            if cale and os.path.isfile(cale):
                with open(cale, "rb") as f:
                    # Calea din API trece prin „apks/{cod}” și pentru AAB-uri; fără ea Play răspunde 404.
                    cere(s, "POST", UPLOAD + "/edits/%s/apks/%d/deobfuscationFiles/%s?uploadType=media" % (edit, cod, tip),
                         data=f, headers={"Content-Type": "application/octet-stream"})
    pune_pe_pista(s, edit, nume, args.cod, note)
    cere(s, "POST", API + "/edits/%s:commit" % edit)
    print("Codul %d e acum în Google Play pe pista „%s”." % (args.cod, nume))


def main():
    p = argparse.ArgumentParser(description="Lansări Halovyn în Google Play")
    sub = p.add_subparsers(dest="actiune", required=True)
    a = sub.add_parser("publica")
    a.add_argument("--canal", required=True)
    a.add_argument("--cod", type=int, required=True)
    a.add_argument("--aab")
    a.add_argument("--mapping")
    a.add_argument("--simboluri")
    sub.add_parser("nota")
    args = p.parse_args()
    if args.actiune == "publica":
        publica(args)
    else:
        note = citeste_nota()
        print("Nota pentru Google Play: " + (", ".join("%s (%d caractere)" % (n["language"], len(n["text"])) for n in note) or "goală"))


if __name__ == "__main__":
    main()
