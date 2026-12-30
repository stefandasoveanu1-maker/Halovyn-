#!/usr/bin/env python3
"""Încărcarea și promovarea lansărilor Halovyn în Google Play Console (Google Play Developer API v3).

Folosire (din fluxul „Lansare”):
  python3 ci/play.py publica --canal intern|inchis|deschis|public --cod 92 [--aab X.aab --mapping mapping.txt --simboluri native.zip]
  python3 ci/play.py nota     (doar verifică ci/nota-play.md)
  python3 ci/play.py magazin --mod verifica|aplica   (pagina din magazin, vezi ci/magazin/pagina.json)
  python3 ci/play.py extinde --procent 50            (lansarea treptată de pe pista publică)
  python3 ci/play.py stare --iesire ci/stare-play.json [--anterior stare-veche.json]
                                                     (doar citește: ce cod e pe fiecare pistă, pentru site)

Cheia contului de serviciu vine doar din variabila de mediu PLAY_SERVICE_ACCOUNT_JSON (secret GitHub) și nu se
afișează niciodată. Canalul „inchis” folosește pista de testare închisă „alpha”, dacă variabila PLAY_PISTA_INCHIS
nu numește alta (de exemplu o pistă închisă creată de proprietar). Canalul „deschis” folosește pista de testare
deschisă „beta”, dacă variabila PLAY_PISTA_DESCHIS nu numește alta.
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
PAGINA = os.path.join(os.path.dirname(os.path.abspath(__file__)), "magazin", "pagina.json")
# Capturile de tabletă făcute de ci/capturi-tableta.sh: capturi/<limba>/tableta7|tableta10/<n>.png.
CAPTURI = os.path.join(os.path.dirname(os.path.abspath(__file__)), "magazin", "capturi")
TIPURI_CAPTURI = {"telefon": "phoneScreenshots", "tableta7": "sevenInchScreenshots", "tableta10": "tenInchScreenshots"}
# Google Play: cel mult 8 capturi de fiecare tip; pentru telefon recomandă cel puțin 4.
MAX_CAPTURI = 8
MIN_TELEFON = 4
# Prima lansare publică a unui cod ajunge treptat la utilizatori (20%), ca o problemă văzută în Android Vitals
# să poată fi oprită înainte să ajungă la toți; se extinde cu „extinde --procent”.
PROCENT_PUBLIC = 20
LIMITE_PAGINA = {"title": 30, "shortDescription": 80, "fullDescription": 4000}
IMAGINI = (("icon", "iconiță 512×512", 1), ("featureGraphic", "imagine grafică 1024×500", 1),
           ("phoneScreenshots", "capturi telefon", 2), ("sevenInchScreenshots", "capturi tabletă 7\"", 1),
           ("tenInchScreenshots", "capturi tabletă 10\"", 1))


class EditareStearsa(Exception):
    """Play a șters editarea deschisă: altă editare a fost deschisă între timp (alt flux, de exemplu „Site”,
    care citește starea pistelor, sau Play Console). Comanda se reia de la capăt cu o editare nouă."""


def repeta(actiune, args, incercari=4):
    import time
    for i in range(incercari):
        try:
            return actiune(args)
        except EditareStearsa as e:
            if i == incercari - 1:
                eroare("Google Play a șters de %d ori editarea deschisă (altă editare a început între timp): %s" % (incercari, e))
            print("::notice::Editarea a fost ștearsă de Google Play (altă editare a început între timp); reiau peste %d s." % (20 * (i + 1)))
            time.sleep(20 * (i + 1))


def eroare(text):
    print("::error::" + text)
    sys.exit(1)


def pista(canal):
    if canal == "intern":
        return "internal"
    if canal == "inchis":
        return os.environ.get("PLAY_PISTA_INCHIS", "").strip() or "alpha"
    if canal == "deschis":
        return os.environ.get("PLAY_PISTA_DESCHIS", "").strip() or "beta"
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
        if r.status_code == 400 and "Edit has been deleted" in mesaj:
            raise EditareStearsa(mesaj)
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
    if nume == "production":
        lansare["status"] = "inProgress"
        lansare["userFraction"] = PROCENT_PUBLIC / 100.0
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
    if nume == "production":
        print("Lansare treptată: %d%% dintre utilizatori. Extinde cu fluxul „Magazin Google Play”, modul „extinde”."
              % PROCENT_PUBLIC)


def raport(text):
    """Scrie în jurnal și în rezumatul rulării GitHub (GITHUB_STEP_SUMMARY), dacă există."""
    print(text)
    cale = os.environ.get("GITHUB_STEP_SUMMARY", "")
    if cale:
        with open(cale, "a", encoding="utf-8") as f:
            f.write(text + "\n")


def citeste_pagina(cale=PAGINA):
    with open(cale, encoding="utf-8") as f:
        date = json.load(f)
    for limba, pagina in date.get("pagini", {}).items():
        for camp, limita in LIMITE_PAGINA.items():
            text = pagina.get(camp, "")
            if not text.strip():
                eroare("Pagina %s nu are „%s”." % (limba, camp))
            if len(text) > limita:
                eroare("Pagina %s: „%s” are %d caractere; Google Play acceptă cel mult %d." % (limba, camp, len(text), limita))
        # Google Play primește un singur videoclip YouTube (nu playlist, canal sau „Short”), fără parametri.
        video = pagina.get("video", "")
        if video and not re.match(r"^https://(www\.youtube\.com/watch\?v=|youtu\.be/)[A-Za-z0-9_-]{11}$", video):
            eroare("Pagina %s: „video” trebuie să fie linkul unui singur videoclip YouTube "
                   "(https://www.youtube.com/watch?v=… sau https://youtu.be/…), fără alți parametri." % limba)
    if date.get("limba_implicita") not in date.get("pagini", {}):
        eroare("Limba implicită din pagina.json nu are pagină.")
    return date


def urca_capturi(s, edit, pagini):
    """Urcă din ci/magazin/capturi capturile pentru limbile cu pagină în Play. Tabletă: doar dacă nu e încă
    nicio captură de acel tip. Telefon: dacă sunt mai puțin de MIN_TELEFON, le adaugă pe ale noastre după cele
    existente, până la MAX_CAPTURI. Ce a pus proprietarul de mână nu se șterge și nu se înlocuiește, iar după o
    urcare sunt destule capturi, deci rulările următoare nu le mai pun o dată."""
    urcate = []
    if not os.path.isdir(CAPTURI):
        return urcate
    for limba in sorted(os.listdir(CAPTURI)):
        if limba not in pagini:
            continue
        for dosar, tip in TIPURI_CAPTURI.items():
            cale = os.path.join(CAPTURI, limba, dosar)
            if not os.path.isdir(cale):
                continue
            existente = cere(s, "GET", API + "/edits/%s/listings/%s/%s" % (edit, limba, tip)).get("images", [])
            prag = MIN_TELEFON if tip == "phoneScreenshots" else 1
            if len(existente) >= prag:
                continue
            fisiere = sorted(f for f in os.listdir(cale) if f.endswith(".png"))[:MAX_CAPTURI - len(existente)]
            for nume in fisiere:
                with open(os.path.join(cale, nume), "rb") as f:
                    cere(s, "POST", UPLOAD + "/edits/%s/listings/%s/%s?uploadType=media" % (edit, limba, tip),
                         data=f, headers={"Content-Type": "image/png"})
            if fisiere:
                urcate.append("%s %s (%d)" % (limba, dosar, len(fisiere)))
    return urcate


def magazin(args):
    """verifica: doar citește din Play Console și scrie ce e făcut și ce lipsește (nu schimbă nimic).
    aplica: adaugă textele din ci/magazin/pagina.json (titlu, descrieri) doar pentru limbile care nu au încă
    pagină și pune site-ul de contact dacă lipsește; ce a scris proprietarul (pagini, e-mail, imagini) rămâne.
    actualizeaza: ca aplica, dar textele (titlu, descriere scurtă și completă) din pagina.json înlocuiesc și
    paginile care există deja în Play (pagina.json e sursa textelor); imaginile și capturile nu se ating."""
    date = citeste_pagina()
    s = sesiune()
    edit = deschide(s)
    try:
        detalii = cere(s, "GET", API + "/edits/%s/details" % edit)
        pagini = {p.get("language"): p for p in cere(s, "GET", API + "/edits/%s/listings" % edit).get("listings", [])}
        if args.mod in ("aplica", "actualizeaza"):
            puse = []
            for limba, pagina in date["pagini"].items():
                # aplica: paginile deja scrise în Play Console nu se înlocuiesc, se adaugă doar limbile lipsă.
                # actualizeaza: se înlocuiesc doar textele, dacă diferă (imaginile țin de limbă, nu de text).
                campuri = list(LIMITE_PAGINA) + (["video"] if pagina.get("video") else [])
                if limba in pagini and (args.mod == "aplica" or all(
                        pagini[limba].get(camp, "") == pagina[camp] for camp in campuri)):
                    continue
                puse.append(limba)
                # Se păstrează ce mai are pagina din Play (de ex. linkul spre videoclip); se schimbă doar textele.
                corp = dict(pagini.get(limba, {}))
                corp.update(pagina)
                corp["language"] = limba
                cere(s, "PUT", API + "/edits/%s/listings/%s" % (edit, limba), json=corp)
                pagini[limba] = corp
            corp = {"contactWebsite": detalii.get("contactWebsite") or date["site"],
                    "defaultLanguage": detalii.get("defaultLanguage") or date["limba_implicita"]}
            if detalii.get("contactEmail"):
                corp["contactEmail"] = detalii["contactEmail"]
            if detalii.get("contactPhone"):
                corp["contactPhone"] = detalii["contactPhone"]
            detalii = cere(s, "PUT", API + "/edits/%s/details" % edit, json=corp)
            urcate = urca_capturi(s, edit, pagini)
            cere(s, "POST", API + "/edits/%s:commit" % edit)
            raport("Capturi urcate: " + (", ".join(urcate) or "niciuna (Play le avea deja)"))
            edit = None
            raport("Pagini puse sau aduse la zi în Play Console: " + (", ".join(puse) or "niciuna (toate erau la zi)"))
            edit = deschide(s)
        lipsuri = []
        raport("## Pagina din magazin")
        raport("- Limba implicită: %s" % (detalii.get("defaultLanguage") or "—"))
        raport("- E-mail de contact: %s" % ("pus" if detalii.get("contactEmail") else "LIPSEȘTE (se pune în Play Console)"))
        raport("- Site: %s" % (detalii.get("contactWebsite") or "—"))
        if not detalii.get("contactEmail"):
            lipsuri.append("e-mailul de contact")
        raport("- Limbi cu pagină: %d (%s)" % (len(pagini), ", ".join(sorted(pagini)) or "niciuna"))
        for limba in date["pagini"]:
            if limba not in pagini:
                lipsuri.append("pagina în " + limba)
        raport("")
        raport("## Imagini (limba implicită)")
        implicita = detalii.get("defaultLanguage") or date["limba_implicita"]
        for tip, nume, minim in IMAGINI:
            imagini = cere(s, "GET", API + "/edits/%s/listings/%s/%s" % (edit, implicita, tip)).get("images", [])
            raport("- %s: %d%s" % (nume, len(imagini), "" if len(imagini) >= minim else " — LIPSESC"))
            if len(imagini) < minim:
                lipsuri.append(nume)
        raport("")
        raport("## Piste")
        for p in piste(s, edit):
            tip = (p.get("track") or "").split(":")[0] if ":" in (p.get("track") or "") else ""
            # Un tip de dispozitiv (ex. android_xr) cu piste dedicate e în regulă cât timp pistele lui sunt goale:
            # cu piste dedicate, lansările de pe pistele de telefon nu ajung pe el, deci Halovyn nu se publică acolo.
            # Se cere ceva doar dacă pe o astfel de pistă apare o lansare (Halovyn e doar pentru telefoane și tablete).
            if tip and p.get("releases") and not any(("„%s”" % tip) in l for l in lipsuri):
                lipsuri.append("scoaterea lansării de pe pista „%s” (Halovyn e doar pentru telefoane și tablete)"
                               % p["track"])
            lansari = ["cod %s: %s%s" % (",".join(r.get("versionCodes", []) or ["—"]), r.get("status", "?"),
                       (" %d%%" % round(r["userFraction"] * 100)) if r.get("userFraction") else "")
                       for r in p.get("releases", [])]
            raport("- %s: %s" % (p.get("track"), "; ".join(lansari) or "goală"))
        # Testarea deschisă e vizibilă în Google Play doar în țările alese pentru ea (Testare > Testare deschisă >
        # Țări/regiuni); fără țări, nimeni nu o poate instala. Pista se citește doar când are o lansare.
        deschisa = pista("deschis")
        if any(p.get("track") == deschisa and p.get("releases") for p in piste(s, edit)):
            try:
                tari = cere(s, "GET", API + "/edits/%s/countryAvailability/%s" % (edit, deschisa))
                numar = len(tari.get("countries", []))
                raport("- Țări pe testarea deschisă: %s" % ("toate (și cele noi)" if tari.get("restOfWorld") else str(numar)))
                if numar == 0 and not tari.get("restOfWorld"):
                    lipsuri.append("țările testării deschise (Testare > Testare deschisă > Țări/regiuni)")
            except SystemExit:
                raport("- Țări pe testarea deschisă: nu se pot citi")
        try:
            tari = cere(s, "GET", API + "/edits/%s/countryAvailability/production" % edit)
            numar = len(tari.get("countries", []))
            raport("- Țări pe producție: %s" % ("toate (și cele noi)" if tari.get("restOfWorld") else str(numar)))
            if not tari.get("restOfWorld"):
                lipsuri.append("toate țările pe producție (acum %d)" % numar)
        except SystemExit:
            # Pista publică nu are încă nicio lansare: Play nu dă țările până atunci.
            raport("- Țări pe producție: nu se pot citi încă (pista publică nu are lansări)")
        raport("")
        raport("## De pus de mână în Play Console (nu au API)")
        for rand in ("Politica de confidențialitate (link): " + date["politica"],
                     "Siguranța datelor: nu se colectează și nu se partajează date",
                     "Serviciu în prim-plan „Redare media”: declarația și videoclipul cu notificarea",
                     "Clasificarea conținutului, publicul țintă (13+), reclame: nu",
                     "Rapoartele dinainte de lansare și alertele Android Vitals",
                     "Tipuri de dispozitive: doar telefon și tabletă",
                     "Testarea deschisă: țările/regiunile și, opțional, numărul maxim de testeri"):
            raport("- " + rand)
        raport("")
        raport("**Lipsesc:** " + (", ".join(lipsuri) if lipsuri else "nimic din ce se poate verifica prin API"))
    finally:
        if edit:
            try:
                cere(s, "DELETE", API + "/edits/%s" % edit)
            except SystemExit:
                pass


def extinde(args):
    """Mărește procentul lansării treptate de pe pista publică (100 = toți utilizatorii)."""
    pista("public")
    if not 1 <= args.procent <= 100:
        eroare("Procentul trebuie să fie între 1 și 100.")
    s = sesiune()
    edit = deschide(s)
    p = cere(s, "GET", API + "/edits/%s/tracks/production" % edit)
    lansari = p.get("releases", [])
    activa = [r for r in lansari if r.get("status") == "inProgress"]
    if not activa:
        cere(s, "DELETE", API + "/edits/%s" % edit)
        eroare("Nu există o lansare treptată pe pista publică.")
    r = activa[0]
    if args.procent >= 100:
        r["status"] = "completed"
        r.pop("userFraction", None)
    else:
        r["userFraction"] = args.procent / 100.0
    cere(s, "PUT", API + "/edits/%s/tracks/production" % edit, json={"track": "production", "releases": lansari})
    cere(s, "POST", API + "/edits/%s:commit" % edit)
    print("Lansarea publică a codului %s ajunge acum la %d%% dintre utilizatori." % (",".join(r.get("versionCodes", [])), args.procent))


CANALE_STARE = ("intern", "inchis", "deschis", "public")


def stare(args):
    """Citește (fără nicio schimbare: editarea deschisă se șterge) ce cod e acum pe fiecare pistă din Play și
    scrie un JSON pentru site (categoria „Versiuni”). Cu --anterior (starea publicată pe site), păstrează data
    ultimei schimbări dacă nimic nu s-a mișcat, iar pentru fiecare canal data de când are codul de acum."""
    s = sesiune()
    edit = deschide(s)
    try:
        toate = {p.get("track"): p for p in piste(s, edit)}
    finally:
        try:
            cere(s, "DELETE", API + "/edits/%s" % edit)
        except SystemExit:
            pass
    nume_piste = {"intern": "internal", "inchis": pista("inchis"), "deschis": pista("deschis"), "public": "production"}
    rezultat = {}
    for canal in CANALE_STARE:
        lansari = []
        for r in toate.get(nume_piste[canal], {}).get("releases", []) or []:
            coduri = [int(c) for c in (r.get("versionCodes") or []) if str(c).isdigit()]
            if not coduri:
                continue
            note = {n.get("language"): n.get("text", "") for n in (r.get("releaseNotes") or [])}
            lansari.append({
                "cod": max(coduri),
                "nume": r.get("name", ""),
                "stare": r.get("status", ""),
                "procent": round(r["userFraction"] * 100) if r.get("userFraction") else None,
                "nota_ro": note.get("ro", ""),
                "nota_en": note.get("en-US", ""),
            })
        lansari.sort(key=lambda x: -x["cod"])
        rezultat[canal] = lansari
    acum = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%MZ")
    vechi = {}
    if args.anterior:
        try:
            with open(args.anterior, encoding="utf-8") as f:
                vechi = json.load(f)
        except (OSError, ValueError):
            vechi = {}
    piste_vechi = vechi.get("piste", {}) if isinstance(vechi, dict) else {}
    de_la_vechi = vechi.get("de_la", {}) if isinstance(vechi, dict) else {}
    schimbat = piste_vechi != rezultat
    de_la = {}
    for canal in CANALE_STARE:
        cod_acum = rezultat[canal][0]["cod"] if rezultat[canal] else None
        lista_veche = piste_vechi.get(canal) or []
        cod_vechi = lista_veche[0].get("cod") if lista_veche and isinstance(lista_veche[0], dict) else None
        de_la[canal] = de_la_vechi.get(canal) if (cod_acum == cod_vechi and de_la_vechi.get(canal)) else (acum if cod_acum else None)
    iesire = {
        "sursa": "play",
        "schimbat": acum if (schimbat or not vechi.get("schimbat")) else vechi["schimbat"],
        "de_la": de_la,
        "piste": rezultat,
    }
    with open(args.iesire, "w", encoding="utf-8") as f:
        json.dump(iesire, f, ensure_ascii=False, indent=1, sort_keys=True)
        f.write("\n")
    for canal in CANALE_STARE:
        print("%s: %s" % (canal, ", ".join("cod %d (%s%s)" % (l["cod"], l["stare"], (" %d%%" % l["procent"]) if l["procent"] else "")
                                           for l in rezultat[canal]) or "nimic"))
    print("Schimbat față de site: " + ("da" if schimbat else "nu"))
    iesire_gh = os.environ.get("GITHUB_OUTPUT")
    if iesire_gh:
        with open(iesire_gh, "a", encoding="utf-8") as f:
            f.write("schimbat=%s\n" % ("true" if schimbat else "false"))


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
    m = sub.add_parser("magazin")
    m.add_argument("--mod", choices=("verifica", "aplica", "actualizeaza"), default="verifica")
    e = sub.add_parser("extinde")
    e.add_argument("--procent", type=int, required=True)
    st = sub.add_parser("stare")
    st.add_argument("--iesire", required=True)
    st.add_argument("--anterior")
    args = p.parse_args()
    if args.actiune == "publica":
        repeta(publica, args)
    elif args.actiune == "magazin":
        repeta(magazin, args)
    elif args.actiune == "extinde":
        repeta(extinde, args)
    elif args.actiune == "stare":
        repeta(stare, args)
    else:
        note = citeste_nota()
        print("Nota pentru Google Play: " + (", ".join("%s (%d caractere)" % (n["language"], len(n["text"])) for n in note) or "goală"))


if __name__ == "__main__":
    main()
