# Funcții noi de făcut

Lista de idei pentru regula „FUNCȚII NOI LA FIECARE RULARE” din `ci/sarcina-programata.md`.

Cum se alege (cerut de proprietar pe 18 decembrie 2026: „să nu mai rămână niciuna ultima”):
- Se ia ÎNTOTDEAUNA prima idee din „De făcut”, de sus în jos, fără sărituri. Nicio idee nu stă
  la coadă: lista merge ca o coadă de așteptare, deci fiecare ajunge pe rând în capul listei.
- Ideile noi se adaugă la SFÂRȘITUL listei, ca să nu le întreacă pe cele care așteaptă deja.
- Fiecare idee are zona ei în paranteză pătrată. Două rulări la rând nu lucrează în aceeași zonă
  (de exemplu nu scurtături de tastatură de două ori la rând): dacă prima idee e din zona rulării
  trecute, se ia următoarea dintr-o altă zonă, iar cea sărită rămâne prima pentru rularea următoare.
- O idee mare (widget, statistici, sortare cu metadate) se poate împărți în pași; pasul făcut se
  scrie la „În lucru”, iar restul rămâne PRIMUL în „De făcut” până e gata, nu se mută la coadă.
- Se verifică în cod că funcția nu există deja și se face completă (toate telefoanele și tabletele,
  Android 7.0–17, mod întunecat, tastatură, TalkBack, texte în toate limbile).
- Ce s-a unit în main se scoate. Fără reclame, colectare de date, servicii de internet sau
  permisiuni sensibile noi.

## În lucru
- [statistici] Pasul 1 (codul 98): „Cele mai ascultate” în Setări — primele 10 piese după redări, totalul redărilor și minutele ascultate, „Golește lista”; fișierul files/plays-top.txt, exclus din backup.
- [Listă] Pasul 1 (codul 99): „Ordonează după album” și „Ordonează după durată” în „Meniu ordine” și în Setări > Listă; cache-ul files/track-meta.txt (TrackFacts în :core), citit pe firul metaWork, exclus din backup.
- [statistici] Pasul 2 (codul 100): butonul „Redă-le” în „Cele mai ascultate” — primele 10 piese se așază după piesa curentă (cele lipsă intră în Listă) și pornește prima (PlaybackService.playTop).
- [Listă] Pasul 2 (codul 101): „Ordonează după dată” în „Meniu ordine” și butonul „Dată” în Setări > Listă — cele mai noi fișiere de pe telefon întâi (MediaStore DATE_ADDED, data documentului, data fișierului), o coloană nouă în files/track-meta.txt, citită și din rândurile vechi (TrackFacts.BY_DATE, TrackMeta.date).
- [statistici] Pasul 3 (codul 102): minutele ascultate pe fiecare piesă în „Cele mai ascultate” — coloana a patra din files/plays-top.txt (PlayTally.addSeconds), strânse în memorie de serviciu și scrise pe saveWork la schimbarea piesei, la pauză, la oprire sau la 2 minute.
- [redare] Codul 105: „Stingere lină la pauză și la reluare” în Setări > Ritm (PauseFade în :core, setarea pauseFade: 0, 1000 sau 2000 ms), aplicată prin fadeGain în ears() pentru toate motoarele.
- [vizualizator] Codul 104: temele în degrade Apus, Ocean, Aurora și Jar în rândul „Culoare” (WaveTheme în :core, setarea waveTheme), cu previzualizarea pe buton și desenul schimbat pe loc.
- [piesă] Codul 106: „Despre piesă” în Setări (TrackAbout în :core, TrackAboutRead în aplicație) — format, frecvență, biți, canale, debit, durată, mărime și dosarul piesei curente, citite pe fir de fundal.
- [playlisturi] Codul 107: „Importă ca playlist salvat (.m3u)” în meniul Playlisturi (PlaylistImport în :core, PlaybackService.importM3uSaved) — playlist nou cu numele fișierului, nume liber cu număr, fără să schimbe Lista.
- [Listă] Pasul 1 (codul 108): „Anulează ordonarea” în mai mulți pași — ultimele 5 ordonări (3 cu memorie puțină), anulate pe rând (OrderSteps în :core, lanț de amprente, golit la onTrimMemory).
- [playlisturi] Codul 109: „Exportă toate playlisturile (.m3u)” în meniul Playlisturi — dosar ales cu selectorul de sistem, câte un .m3u pentru fiecare playlist salvat (PlaylistFiles în :core pentru nume potrivite pe FAT, PlaybackService.exportAllPlaylists).
- [Listă] Pasul 2 (codul 110): ștergerile și mutările de mână (meniul piesei, piesele bifate, „Scoate titlurile repetate”) intră în aceeași stivă cu ordonările (OrderSteps.keepEdit, numele ținute în pas, OrderSteps.labelsFor la anulare).
- [Coadă] Codul 111: „Căutări recente” în Coadă — ultimele 5 căutări, alese cu o atingere, „Golește istoricul căutărilor” (SearchHistory în :core, cheia searchHistory, exclusă din backup prin PrefCarry).
- [playlisturi] Codul 112: „Adaugă bifatele într-un playlist” în „Meniu listă” — toate piesele bifate, odată, la capătul unui playlist salvat (PlaylistAdd.planMany în :core, PlaybackService.addKeysToPlaylist).
- [tastatură] Codul 113: butonul „Scurtături de tastatură” din Setări doar cu o tastatură fizică conectată (MainActivity.keyboardOn, syncKeysHelp din onConfigurationChanged, fără recreare).

## De făcut
- [playlisturi] Mutarea unei piese în sus sau în jos într-un playlist salvat, din același ecran cu scoaterea.
- [playlisturi] Căutare după nume în lista de playlisturi când sunt multe (filtru deasupra listei).
- [playlisturi] Anularea în mai mulți pași a scoaterilor dintr-un playlist (ultimele 3–5 piese scoase, doar în memorie).
- [playlisturi] Durata totală a fiecărui playlist salvat lângă numărul de piese (verificat pe 18 decembrie 2026: nu există încă un cache de durate pentru piese; ar cere întâi un cache al duratelor, citit în fundal).
- [tastatură] Scurtăturile de tastatură să poată fi văzute și din meniul de pe ecranul principal (rândul „Scurtături de tastatură”), nu doar din Setări.
- [tastatură] Scurtătura „Shift+Ctrl+M” sau un buton în Coadă pentru „Favorita anterioară”.
- [ecran de pornire] Widgetul, pasul 2: varianta mai mare (4×2) cu bara de poziție și butoanele Amestecă/Repetă, actualizată doar la schimbări.
- [playlisturi] Durata totală a playlisturilor folosind cache-ul files/track-meta.txt din codul 99 (ordonarea după durată), completat în fundal.
- [Coadă] Durata fiecărei piese lângă nume în Listă, din cache-ul files/track-meta.txt, doar pentru piesele deja citite.
- [statistici] „Cele mai ascultate” ca filă sau pagină proprie (cu atingere pe o piesă ca s-o pornești), nu doar ca dialog.
- [Listă] Ordonarea după ora la care fiecare piesă a intrat în Listă (diferită de data fișierului): ar cere ora ținută pentru fiecare loc din Listă, migrată pentru listele vechi; de făcut doar dacă se cere.
- [Listă] Alegerea sensului la ordonarea după dată sau durată (crescător/descrescător) direct din „Meniu ordine”, fără „Inversează” după.
- [statistici] Ordonarea clasamentului „Cele mai ascultate” după minutele ascultate, nu doar după redări (un buton în dialog).
- [sistem] Placa rapidă, pasul 2: o a doua placă pentru „Înainte” (piesa următoare), pe același drum ca butonul din widget.
- [sistem] Ținerea apăsată pe placa rapidă să deschidă direct Setările Halovyn (activitatea cu QS_TILE_PREFERENCES), nu doar aplicația.
- [vizualizator] Teme de culori alese de om: două culori proprii pentru degrade (început și sfârșit), dintr-o paletă simplă.
- [vizualizator] Tema „După copertă”: degradeul luat din culorile copertei piesei, calculat în fundal, din bitmap-ul deja micșorat.
- [redare] Stingerea lină și la „Înainte”/„Înapoi” apăsate de om (o scurtă stingere a piesei vechi înainte de saltul la cea nouă), cu aceeași setare.
- [redare] Aprinderea lină și după un apel sau după ce altă aplicație a luat sunetul pentru scurt timp (reluarea automată), opțional.
- [piesă] „Despre piesă” și din meniul unei piese din Coadă (nu doar pentru piesa care cântă).
- [piesă] Copierea datelor din „Despre piesă” cu un buton „Copiază”, pentru a le trimite cuiva.
- [playlisturi] Importul mai multor fișiere .m3u odată ca playlisturi salvate (alegere multiplă în selector), câte un playlist pentru fiecare fișier.
- [playlisturi] Deschiderea unui .m3u din altă aplicație („Deschide cu Halovyn”) cu alegerea „În coadă” sau „Ca playlist salvat”.
- [vizualizator] O temă în degrade aleasă de om: două culori din paleta existentă, cu previzualizare pe buton.
- [playlisturi] Exportul tuturor playlisturilor să țină minte ultimul dosar ales și să-l propună data viitoare (EXTRA_INITIAL_URI, Android 8.0+).
- [playlisturi] Importul tuturor fișierelor .m3u dintr-un dosar ales, ca playlisturi salvate (perechea exportului tuturor).
- [Listă] „Refă” (Ctrl+Shift+Z) după „Anulează ordonarea”: pasul anulat se poate pune la loc cât lista n-a mai fost schimbată, doar în memorie.
- [Coadă] Ctrl+H (sau săgeata în jos din căutare) să deschidă „Căutări recente” direct de pe tastatură.
- [Coadă] Ștergerea unei singure căutări din „Căutări recente” (ținând apăsat pe ea), nu doar a întregului istoric.
- [playlisturi] „Adaugă bifatele într-un playlist” și dintr-o scurtătură de tastatură (de exemplu Ctrl+Shift+P) când sunt piese bifate.
- [Coadă] Bifarea tuturor pieselor găsite de căutare cu o singură apăsare („Bifează rezultatele”).
- [tastatură] Un indiciu scurt „Ctrl + / arată scurtăturile” o singură dată, prima dată când se conectează o tastatură fizică.
