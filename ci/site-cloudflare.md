# halovyn.ro prin Cloudflare (redirecționări fără să mutăm site-ul)

Site-ul rămâne pe GitHub Pages și se publică la fel (`.github/workflows/site.yml`). În fața lui
stă Cloudflare (planul gratuit), doar pentru ce GitHub Pages nu poate face: redirecționări
permanente (301). Adresele paginilor nu se schimbă.

De ce: Search Console raporta „Pagină alternativă cu etichetă canonică corespunzătoare” pentru
`/index.html` și `/en/index.html`, copii ale paginilor `/` și `/en/`. GitHub Pages servește mereu
aceste fișiere și nu are redirecționări pe server, deci validarea nu putea trece. Cu Cloudflare,
ele trimit cu 301 spre `/` și `/en/`.

Starea DNS dinainte (Hostico, 29 decembrie 2026), care trebuie să rămână la fel în Cloudflare:

| Tip   | Nume | Valoare                                  |
|-------|------|------------------------------------------|
| A     | @    | 185.199.108.153                          |
| A     | @    | 185.199.109.153                          |
| A     | @    | 185.199.110.153                          |
| A     | @    | 185.199.111.153                          |
| CNAME | www  | stefandasoveanu1-maker.github.io         |
| TXT   | @    | google-site-verification=… (Search Console, se copiază exact) |

Fără MX (nu e e-mail pe domeniu) și fără DNSSEC.

## Pașii (îi face proprietarul, o singură dată)

1. **Cont Cloudflare:** https://dash.cloudflare.com/sign-up (gratuit).
2. **Adaugă domeniul:** „Add a domain” → `halovyn.ro` → „Quick scan for DNS records” → planul **Free**.
3. **Verifică înregistrările importate** (DNS → Records), să fie exact cele din tabel:
   - cele 4 `A` și `CNAME www`: **Proxied** (norișor portocaliu);
   - `TXT google-site-verification`: trebuie să existe, altfel Search Console pierde domeniul.
     Dacă lipsește, adaug-o cu valoarea exactă de la Hostico.
4. **SSL/TLS → Overview:** modul **Full** (nu „Flexible”, nu „Full (strict)”). „Full” merge și
   când GitHub își reînnoiește certificatul.
5. **SSL/TLS → Edge Certificates:** „Always Use HTTPS” **oprit** (GitHub Pages face deja
   http → https și are nevoie de http pentru reînnoirea certificatului). „Automatic HTTPS
   Rewrites” poate rămâne pornit.
6. **Rules → Redirect Rules → Create rule** (de două ori, „Single Redirect”):
   - Nume `index-ro`: „Custom filter expression” → câmpul `URI Path`, `equals`, `/index.html`
     → Then: `Static`, URL `https://halovyn.ro/`, cod **301**, „Preserve query string” oprit.
   - Nume `index-en`: `URI Path` `equals` `/en/index.html` → `Static`, `https://halovyn.ro/en/`,
     **301**.
7. **Fără statistici și scripturi adăugate** (site-ul nu are urmărire, vezi CONFIDENTIALITATE.md):
   - în pagina domeniului: Speed → **Real user monitoring** → trebuie să scrie „RUM is currently disabled” (nu apăsa „Enable”); altfel Cloudflare pune `static.cloudflareinsights.com/beacon.min.js` în fiecare pagină (doar pentru browsere, cu `Accept: text/html`);
   - Speed → Optimization: „Rocket Loader” **oprit**;
   - Scrape Shield: „Email Address Obfuscation” **oprit**.
8. **Schimbă serverele de nume la Hostico:** Cloudflare arată două nume (de forma
   `xxx.ns.cloudflare.com`). În contul Hostico → Domenii → halovyn.ro → Nameservere → „Folosește
   nameservere personalizate” → pune cele două nume Cloudflare în locul `nsa…nsd.hostico.ro` →
   Salvează. Pentru `.ro` durează de la câteva minute la câteva ore.
9. **Nu schimba nimic în GitHub** (Settings → Pages: domeniul `halovyn.ro` și „Enforce HTTPS”
   rămân cum sunt).
10. **După ce Cloudflare scrie „Active”:** în Search Console, la „Pagină alternativă cu etichetă
    canonică corespunzătoare” → „Validează remedierea”.

## Starea (29 decembrie 2026)

Făcut de proprietar: domeniul e activ în Cloudflare (`morgan.ns.cloudflare.com`, `paislee.ns.cloudflare.com`), SSL „Full”, „Always Use HTTPS” oprit, cele două reguli 301 și RUM oprit. Verificat cu `ci/site-online.py`: 301 pe `/index.html` și `/en/index.html`, 200 pe toate paginile, fără scripturi adăugate.

## Verificarea

`python3 ci/site-online.py` (doar citire, fără chei) verifică site-ul public: paginile din
sitemap cu 200, `/index.html` și `/en/index.html` cu 301 spre `/` și `/en/`, `assetlinks.json`,
`robots.txt`, `favicon.ico` și că în pagini nu a apărut niciun script adăugat de altcineva
(de exemplu statisticile Cloudflare).

Dacă trebuie să ne întoarcem: la Hostico se pun înapoi `nsa.hostico.ro` … `nsd.hostico.ro`;
verifică întâi că înregistrările din tabelul de mai sus sunt încă în zona DNS de la Hostico.
