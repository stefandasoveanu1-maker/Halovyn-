# Funcții noi de făcut

Lista de idei pentru regula „FUNCȚII NOI LA FIECARE RULARE” din `ci/sarcina-programata.md`.
La fiecare rulare se alege una, se verifică în cod că nu există deja și se face completă (toate
telefoanele și tabletele, Android 7.0–17, mod întunecat, tastatură, TalkBack, texte în toate limbile).
Ce s-a unit în main se scoate; ideile noi se adaugă la sfârșit. Fără reclame, colectare de date,
servicii de internet sau permisiuni sensibile noi.

## În lucru
- Viteză de redare cu pași mici (0,05×, între 0,5× și 2×), cu tonul păstrat — codul 96 (unită).
- Butoane rapide „−0,05×” / „+0,05×” lângă viteză, cu revenire la 1× prin apăsare lungă — codul 96 (unită).
- „Anulează ordonarea” în Listă după sortare, inversare, amestecare sau mutare sus (buton în Coadă și în Setări, meniul „Ordine”, Ctrl+Z) — codul 96 (unită).
- Butonul de viteză pe ecranul principal („1×”, atingerea trece prin 0,75× / 1× / 1,25× / 1,5× / 2×, apăsarea lungă revine la 1×) — codul 96.
- Scurtături de tastatură pentru viteză: „[” / „]” pentru −0,05× / +0,05×, „\” pentru 1× — codul 96 (unită).
- Export și import de playlisturi ca fișier .m3u / .m3u8 (meniul „Playlisturi”, selectorul de sistem, fără permisiuni noi) — codul 96.

## De făcut
- Widget pe ecranul de pornire: piesa curentă, Redare/Pauză, Înainte/Înapoi (fără actualizări în buclă; RemoteViews ușor pentru telefoanele cu 1-2 GB RAM).
- Statistici de ascultare locale: piesele cele mai ascultate, timpul total (doar pe telefon, fără trimitere nicăieri).
- Sortarea Listei după album, durată sau data adăugării („Anulează ordonarea” există deja; metadatele se citesc în fundal, cu cache, ca să nu țină firul principal pe listele mari).
- Placă rapidă (Quick Settings tile, Android 7.0+) pentru Redare/Pauză.
- Mai multe teme de culori pentru vizualizator, cu previzualizare.
- Trecere lină configurabilă la pauză și la reluare (stingere/aprindere în 0–2 s).
- Ecran „Despre piesă”: format, frecvență, biți, mărime, locul fișierului.
- Placă rapidă: de verificat întâi pe telefon dacă Android 12+ permite pornirea redării în prim-plan din placă; altfel placa doar deschide aplicația.
- Anulare în mai mulți pași pentru Listă (ultimele 3–5 schimbări: ștergeri, mutări, ordonări), ținute doar în memorie.
- Scurtătură de tastatură pentru temporizatorul de oprire (de exemplu „T” trece prin 15 / 30 / 60 de minute și oprit).
- Exportul unui playlist salvat (nu doar al listei de acum) ca .m3u, direct din lista de playlisturi.
- Import .m3u și ca playlist salvat (cu numele fișierului), nu doar în coadă.
