# Funcții noi de făcut

Lista de idei pentru regula „FUNCȚII NOI LA FIECARE RULARE” din `ci/sarcina-programata.md`.
La fiecare rulare se alege una, se verifică în cod că nu există deja și se face completă (toate
telefoanele și tabletele, Android 7.0–17, mod întunecat, tastatură, TalkBack, texte în toate limbile).
Ce s-a unit în main se scoate; ideile noi se adaugă la sfârșit. Fără reclame, colectare de date,
servicii de internet sau permisiuni sensibile noi.

## În lucru
- Scurtături de tastatură: Ctrl+R trece prin modurile de repetare, Ctrl+S comută amestecarea (PR pe codul 97).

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
- Import .m3u și ca playlist salvat (cu numele fișierului), nu doar în coadă.
- Scurtătura „Shift+Ctrl+M” sau un buton în Coadă pentru „Favorita anterioară”.
- Căutarea din Coadă: istoricul ultimelor 5 căutări, sub câmp (doar pe telefon).
- Exportul tuturor playlisturilor salvate odată, într-un dosar ales (câte un .m3u pentru fiecare).
- Adăugarea mai multor piese bifate din Coadă într-un playlist salvat, dintr-o singură alegere.
- Mutarea unei piese în sus sau în jos într-un playlist salvat, din același ecran cu scoaterea.
- Anularea în mai mulți pași a scoaterilor dintr-un playlist (ultimele 3–5 piese scoase, doar în memorie).
- Butonul „Scurtături de tastatură” să apară doar când e conectată o tastatură fizică (urmărind schimbarea configurației keyboard).
- Căutare după nume în lista de playlisturi când sunt multe (filtru deasupra listei).
- Durata totală a fiecărui playlist salvat lângă numărul de piese (verificat pe 18 decembrie 2026: nu există încă un cache de durate pentru piese; ar cere întâi un cache al duratelor, citit în fundal).
- Scurtăturile de tastatură să poată fi văzute și din meniul de pe ecranul principal (rândul „Scurtături de tastatură”), nu doar din Setări.
