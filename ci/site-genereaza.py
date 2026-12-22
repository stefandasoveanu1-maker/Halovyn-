"""Generează paginile HTML ale site-ului halovyn.ro din dosarul site/.

Toate paginile (română și engleză) folosesc același șablon: antet cu meniu pe categorii, firul de
navigare (breadcrumb), subsol, adresă canonică, hreflang, Open Graph și date structurate JSON-LD
pentru Google. Textele sunt aici, într-un singur loc. Stilul e în site/assets/style.css.

Folosire:  python3 ci/site-genereaza.py site
Fluxul .github/workflows/site.yml rulează scriptul și pică dacă paginile din depozit nu sunt la zi.
Fără scripturi care rulează în pagină, fără fonturi sau imagini de pe alte servere.
"""
import json
import os
import sys
from html import escape

BAZA = "https://halovyn.ro/"
PLAY = "https://play.google.com/store/apps/details?id=app.halovyn.visualizer"
ACTUALIZAT = "2026-12-22"

# Paginile: cheie -> (cale ro, cale en)
CAI = {
    "acasa": ("", "en/"),
    "functii": ("functii.html", "en/features.html"),
    "noutati": ("noutati.html", "en/whats-new.html"),
    "versiuni": ("versiuni.html", "en/versions.html"),
    "v_intern": ("versiuni-testare-interna.html", "en/versions-internal-testing.html"),
    "v_inchis": ("versiuni-testare-inchisa.html", "en/versions-closed-testing.html"),
    "v_deschis": ("versiuni-testare-deschisa.html", "en/versions-open-testing.html"),
    "v_public": ("versiuni-public.html", "en/versions-public.html"),
    "ajutor": ("ajutor.html", "en/help.html"),
    "confidentialitate": ("confidentialitate.html", "en/privacy.html"),
}

# Subcategoriile: pagina -> categoria din meniul principal căreia îi aparține.
PARINTE = {"noutati": "functii", "v_intern": "versiuni", "v_inchis": "versiuni", "v_deschis": "versiuni", "v_public": "versiuni"}
# Paginile fiecărei categorii, în ordinea din sub-meniu (prima e pagina categoriei).
SUBCATEGORII = {"functii": ["functii", "noutati"], "versiuni": ["versiuni", "v_intern", "v_inchis", "v_deschis", "v_public"]}

T = {
    "ro": {
        "meniu": [("acasa", "Acasă"), ("functii", "Funcții"), ("versiuni", "Versiuni"), ("ajutor", "Ajutor"), ("confidentialitate", "Confidențialitate")],
        "nume": {"noutati": "Noutăți", "v_intern": "Testare internă", "v_inchis": "Testare închisă", "v_deschis": "Testare deschisă", "v_public": "Public"},
        "sub": {"functii": "Toate funcțiile", "noutati": "Noutăți", "versiuni": "Pe scurt", "v_intern": "Testare internă",
                "v_inchis": "Testare închisă", "v_deschis": "Testare deschisă", "v_public": "Public"},
        "sub_eticheta": "Pagini din categorie",
        "alta": ("en", "English"),
        "sari": "Sari la conținut",
        "meniu_eticheta": "Meniu principal",
        "fir_eticheta": "Unde ești",
        "subsol_titlu": "Halovyn · player muzical pentru Android",
        "subsol_text": "Gratuit, fără reclame, fără cont, fără colectare de date.",
        "subsol_pagini": "Pagini",
        "subsol_contact": "Contact",
        "descarca": "Descarcă din Google Play",
        "problema": "Scrie-ne prin Google Play",
        "cuprins": "Cuprins",
        "icona": "Iconița Halovyn",
    },
    "en": {
        "meniu": [("acasa", "Home"), ("functii", "Features"), ("versiuni", "Versions"), ("ajutor", "Help"), ("confidentialitate", "Privacy")],
        "nume": {"noutati": "What's new", "v_intern": "Internal testing", "v_inchis": "Closed testing", "v_deschis": "Open testing", "v_public": "Public"},
        "sub": {"functii": "All features", "noutati": "What's new", "versiuni": "Overview", "v_intern": "Internal testing",
                "v_inchis": "Closed testing", "v_deschis": "Open testing", "v_public": "Public"},
        "sub_eticheta": "Pages in this section",
        "alta": ("ro", "Română"),
        "sari": "Skip to content",
        "meniu_eticheta": "Main menu",
        "fir_eticheta": "You are here",
        "subsol_titlu": "Halovyn · music player for Android",
        "subsol_text": "Free, no ads, no account, no data collection.",
        "subsol_pagini": "Pages",
        "subsol_contact": "Contact",
        "descarca": "Get it on Google Play",
        "problema": "Contact us via Google Play",
        "cuprins": "Contents",
        "icona": "Halovyn icon",
    },
}


def cale(cheie, limba):
    return CAI[cheie][0 if limba == "ro" else 1]


def rel(dela, la):
    """Legătură relativă între două pagini.

    Prima pagină și cea în engleză se leagă ca dosare („./”, „../”, „en/”), exact ca adresele canonice
    https://halovyn.ro/ și https://halovyn.ro/en/, nu ca „index.html”: altfel Google găsește în legăturile
    interne copiile /index.html și /en/index.html și le raportează în Search Console ca „Pagină alternativă
    cu etichetă canonică corespunzătoare”.
    """
    sus = "../" * dela.count("/")
    if not la:
        return sus or "./"
    return sus + la


def fisier(cheie, limba):
    c = cale(cheie, limba)
    return (c + "index.html") if (c == "" or c.endswith("/")) else c


# ---------------------------------------------------------------- conținutul

FUNCTII = {
    "ro": [
        ("redare", "Redare", [
            "Fișiere de pe telefon, de pe cardul SD, de pe un stick USB sau alese din Google Drive.",
            "Formate obișnuite (MP3, FLAC, AAC, WAV, OGG) și Hi-Res, inclusiv DSD (DSF și DFF).",
            "Trecere lină între piese, cu timpul de amestec ales de tine, și pauză între piese.",
            "Ține minte locul din piesă și reia de unde ai rămas.",
            "Oprire programată, cu scăderea lină a volumului la final.",
            "Stingere lină la pauză și la reluare (1 sau 2 secunde), aleasă în Setări > Ritm.",
            "Viteză de redare reglabilă și balans stânga–dreapta.",
            "Notificare și controale pe ecranul de blocare, căști cu fir și Bluetooth; pauză când scoți căștile.",
            "Widget pe ecranul de pornire: piesa curentă, Înapoi, Redare/Pauză și Înainte.",
            "Placă rapidă în panoul de notificări (Android 7.0+): Redare/Pauză fără să deschizi aplicația, cu piesa curentă sub nume.",
            "„Despre piesă” în Setări: formatul, frecvența, biții, canalele, debitul, durata, mărimea și dosarul piesei care cântă.",
        ]),
        ("vizualizator", "Vizualizator", [
            "Bare și spectru care urmăresc muzica în timp real.",
            "Culori: Argint, Ceață, Chihlimbar, Turcoaz, Trandafir și Albastru.",
            "Teme de culori în degrade: Apus, Ocean, Aurora și Jar, cu previzualizare chiar pe buton.",
            "Detaliu reglabil și desen mai liniștit, pentru ochi și pentru baterie.",
            "Merge și pe telefoane vechi, cu plăci video simple (OpenGL ES 2.0).",
            "Opțional, poate urmări sunetul din jur prin microfon.",
        ]),
        ("egalizator", "Egalizator și sunet", [
            "Egalizator pe benzi, cu „Egalizator la zero” pentru a reveni la sunetul original.",
            "Poate fi aplicat doar pe căști sau Bluetooth, nu și pe difuzor.",
            "Întărirea volumului pieselor încete, ca piesele să sune mai egal.",
            "Volum separat pentru difuzor, căști și USB.",
        ]),
        ("liste", "Liste și playlisturi", [
            "Listă de redare cu căutare, ordonare după nume și scoaterea titlurilor repetate.",
            "Favorite cu steluță și marcaje în piese.",
            "Bifează mai multe piese odată: mută, șterge, pune steluță.",
            "Până la 12 playlisturi salvate, cu data salvării și numărul de piese.",
            "Import și export de playlisturi .m3u; un fișier .m3u poate deveni și playlist salvat, cu numele fișierului.",
            "„Cele mai ascultate” în Setări: primele 10 piese după redări, cu minutele ascultate din fiecare, totalul redărilor și minutele ascultate, doar pe telefon; „Redă-le” le pornește una după alta.",
            "Ordonarea Listei după album (în ordinea pieselor din album), după durată sau după dată (cele mai noi piese de pe telefon întâi).",
        ]),
        ("accesibilitate", "Pentru toți", [
            "Telefoane și tablete, rotire, ferestre multiple și imagine în imagine.",
            "Fonturi mari, cititorul de ecran (TalkBack) și mod întunecat.",
            "Tastatură fizică, cu scurtături (Ctrl + / le arată pe toate).",
            "Peste 80 de limbi, alese la prima pornire și schimbate oricând.",
            "Comenzi vocale opționale: pauză, redă, înainte, înapoi.",
        ]),
        ("confidentialitate", "Confidențialitate", [
            "Fără reclame, fără cont, fără statistici.",
            "Fără permisiunea de internet: nimic nu pleacă de pe telefon.",
            "Setările și playlisturile rămân doar pe dispozitiv.",
        ]),
    ],
    "en": [
        ("redare", "Playback", [
            "Files from your phone, SD card, USB drive or picked from Google Drive.",
            "Common formats (MP3, FLAC, AAC, WAV, OGG) and Hi-Res, including DSD (DSF and DFF).",
            "Smooth crossfade with a mix time you choose, and a gap between tracks.",
            "Remembers your place in a track and resumes where you left off.",
            "Sleep timer that gently fades the volume at the end.",
            "Fade on pause and resume (1 or 2 seconds), chosen in Settings > Pace.",
            "Adjustable playback speed and left–right balance.",
            "Notification and lock screen controls, wired and Bluetooth headphones; pause when headphones are unplugged.",
            "Home screen widget: the current track, Back, Play/Pause and Next.",
            "Quick Settings tile (Android 7.0+): Play/Pause without opening the app, with the current track under its name.",
            "“About this track” in Settings: the format, sample rate, bits, channels, bitrate, length, size and folder of the playing track.",
        ]),
        ("vizualizator", "Visualizer", [
            "Bars and spectrum that follow the music in real time.",
            "Colors: Silver, Mist, Amber, Teal, Rose and Blue.",
            "Gradient color themes: Sunset, Ocean, Aurora and Ember, previewed right on the button.",
            "Adjustable detail and calmer drawing, easier on your eyes and battery.",
            "Works on older phones with simple graphics chips (OpenGL ES 2.0).",
            "Optionally follows the sound around you through the microphone.",
        ]),
        ("egalizator", "Equalizer and sound", [
            "Band equalizer, with a reset to the original sound.",
            "Can apply only to headphones or Bluetooth, not to the speaker.",
            "Loudness boost for quiet tracks, so tracks sound more even.",
            "Separate volume for speaker, headphones and USB.",
        ]),
        ("liste", "Lists and playlists", [
            "Play queue with search, sort by name and duplicate removal.",
            "Starred favorites and bookmarks inside tracks.",
            "Select many tracks at once: move, delete, star.",
            "Up to 12 saved playlists, with the save date and track count.",
            "Import and export .m3u playlists; a .m3u file can also become a saved playlist named after the file.",
            "“Most played” in Settings: your top 10 tracks by plays, with the minutes listened to each one, total plays and minutes listened, kept on the phone only; “Play them” plays them one after another.",
            "Sort the queue by album (in album track order), by duration or by date (newest tracks on the phone first).",
        ]),
        ("accesibilitate", "For everyone", [
            "Phones and tablets, rotation, multi-window and picture-in-picture.",
            "Large fonts, screen reader (TalkBack) and dark mode.",
            "Physical keyboard with shortcuts (Ctrl + / shows them all).",
            "More than 80 languages, chosen on first launch and changeable any time.",
            "Optional voice commands: pause, play, next, previous.",
        ]),
        ("confidentialitate", "Privacy", [
            "No ads, no account, no analytics.",
            "No internet permission: nothing leaves your device.",
            "Settings and playlists stay on your device only.",
        ]),
    ],
}

AJUTOR = {
    "ro": [
        ("primii-pasi", "Primii pași", [
            ("Instalează Halovyn", "Deschide Halovyn în Google Play și apasă Instalează. Aplicația merge pe telefoane și tablete cu Android 7.0 sau mai nou."),
            ("Alege limba", "La prima pornire apare „Alege limba”. Bifează limba dorită și apasă Continuă. O poți schimba oricând din butonul Limbă."),
            ("Adaugă muzică", "Apasă „Încarcă o piesă” ca să alegi fișiere de pe telefon, de pe cardul SD, de pe un stick USB sau din Google Drive. Ca să aduci toată muzica de pe telefon, alege „Din biblioteca telefonului”, apoi „Toate piesele” sau „Alege albumul”."),
            ("Permite accesul la muzică", "Pentru biblioteca telefonului, Android îți cere permisiunea „Muzică și audio” (pe versiunile mai vechi, „Fișiere și conținut media”). Dacă o refuzi, poți alege în continuare fișiere cu „Încarcă o piesă”."),
        ]),
        ("redare", "Redarea", [
            ("Butoanele de bază", "Redare/Pauză, Înainte, Înapoi, Amestecă și Repetă sunt pe ecranul principal, în notificare și pe ecranul de blocare."),
            ("Lista de redare", "Deschide Listă ca să vezi piesele. Folosește „Caută în listă”, pune steluță pe favorite sau bifează mai multe piese ca să le muți ori să le ștergi."),
            ("Oprire programată", "Alege „Oprire programată” și peste cât timp să se oprească muzica. Volumul scade lin la final."),
            ("Viteză și balans", "Din Viteză schimbi viteza de redare, iar din Balans echilibrul dintre stânga și dreapta."),
        ]),
        ("playlisturi", "Playlisturi", [
            ("Salvează lista", "În meniul Playlisturi apasă „Salvează playlist” și dă-i un nume. Poți avea până la 12 playlisturi."),
            ("Deschide sau schimbă", "Tot acolo găsești „Deschide playlist”, „Redenumește un playlist”, „Duplică un playlist”, „Scoate o piesă dintr-un playlist” și „Șterge playlist”."),
            ("Fișiere .m3u", "„Importă playlist (.m3u)” aduce o listă făcută în altă aplicație, iar „Exportă lista (.m3u)” o salvează ca fișier."),
        ]),
        ("sunet", "Egalizator și vizualizator", [
            ("Egalizatorul", "Deschide Egalizator și reglează benzile în timp ce cântă o piesă. „Egalizator la zero” readuce sunetul original. Pe unele telefoane egalizatorul de sistem lipsește; muzica rămâne atunci normală."),
            ("Vizualizatorul", "Alege între Bare și Spectru și schimbă Culoarea. Pentru baterie, poți opri desenul când bateria e sub 20%."),
            ("Microfonul", "Microfonul e cerut doar dacă vrei ca vizualizatorul să urmărească sunetul din jur sau dacă pornești comenzile vocale. Sunetul nu se salvează și nu se trimite nicăieri."),
        ]),
        ("probleme", "Probleme frecvente", [
            ("Muzica se oprește când se stinge ecranul", "Unii producători (Xiaomi, Redmi, Samsung, OPPO, realme, vivo, Huawei, Honor, Tecno, Infinix) opresc aplicațiile din fundal. În Halovyn deschide Setări → Energie → „Lasă muzica să meargă în fundal” și alege „Fără restricții” sau scoate Halovyn din optimizarea bateriei."),
            ("Nu apar piesele din telefon", "Verifică permisiunea: Setări telefon → Aplicații → Halovyn → Permisiuni → Muzică și audio → Permite. Apoi alege din nou „Din biblioteca telefonului”."),
            ("Nu văd notificarea", "Pe Android 13 și mai nou, permite notificările: Setări telefon → Aplicații → Halovyn → Notificări. Notificarea arată doar piesa și butoanele de redare."),
            ("O piesă nu se redă", "Fișierul poate fi stricat sau într-un format pe care telefonul nu îl poate decoda. Halovyn trece singur la piesa următoare și îți spune ce s-a întâmplat."),
            ("Am schimbat telefonul", "Dacă e pornită copia de rezervă Android în setările telefonului, setările și playlisturile vin pe telefonul nou. Fișierele audio trebuie copiate separat."),
        ]),
        ("tastatura", "Tastatură și accesibilitate", [
            ("Scurtături de tastatură", "Cu o tastatură conectată, apasă Ctrl + / ca să vezi toate scurtăturile. Ctrl + L deschide „Listă”, iar Ctrl + F o deschide direct în „Caută în listă”, Ctrl + P deschide „Playlisturi”, iar Ctrl + , (virgulă) deschide „Setări”. Ctrl + R trece prin modurile „Repetă” (oprit, lista, piesa), iar Ctrl + S pornește sau oprește „Amestecă”."),
            ("TalkBack și fonturi mari", "Toate butoanele au nume citite de TalkBack, iar textul crește odată cu mărimea fontului din telefon."),
        ]),
    ],
    "en": [
        ("primii-pasi", "Getting started", [
            ("Install Halovyn", "Open Halovyn on Google Play and tap Install. The app runs on phones and tablets with Android 7.0 or newer."),
            ("Choose your language", "On first launch you see “Choose a language”. Tick your language and tap Continue. You can change it any time from the Language button."),
            ("Add music", "Tap “Load a track” to pick files from your phone, SD card, USB drive or Google Drive. To bring in all the music on your phone, choose “From the phone library”, then all tracks or an album."),
            ("Allow access to music", "For the phone library, Android asks for the “Music and audio” permission (on older versions, “Files and media”). If you decline, you can still pick files with “Load a track”."),
        ]),
        ("redare", "Playback", [
            ("Basic controls", "Play/Pause, Next, Previous, Shuffle and Repeat are on the main screen, in the notification and on the lock screen."),
            ("The queue", "Open Queue to see your tracks. Search the list, star favorites or select several tracks to move or delete them."),
            ("Sleep timer", "Choose Sleep timer and when the music should stop. The volume fades gently at the end."),
            ("Speed and balance", "Use Speed to change playback speed and Balance for left–right balance."),
        ]),
        ("playlisturi", "Playlists", [
            ("Save the list", "In the Playlists menu tap “Save playlist” and give it a name. You can keep up to 12 playlists."),
            ("Open or change", "There you also find open, rename, duplicate, remove a track and delete."),
            (".m3u files", "“Import playlist (.m3u)” brings in a list made in another app, and “Export list (.m3u)” saves it as a file."),
        ]),
        ("sunet", "Equalizer and visualizer", [
            ("The equalizer", "Open Equalizer and adjust the bands while a track plays. Reset brings back the original sound. Some phones have no system equalizer; the music then stays unchanged."),
            ("The visualizer", "Choose Bars or Spectrum and change the Color. To save battery, drawing can stop when the battery is below 20%."),
            ("The microphone", "The microphone is requested only if you want the visualizer to follow the sound around you or turn on voice commands. The audio is never saved or sent anywhere."),
        ]),
        ("probleme", "Troubleshooting", [
            ("Music stops when the screen turns off", "Some manufacturers (Xiaomi, Redmi, Samsung, OPPO, realme, vivo, Huawei, Honor, Tecno, Infinix) stop apps in the background. In Halovyn open Settings → Power → “Keep music playing in the background” and choose “Unrestricted” or remove Halovyn from battery optimization."),
            ("My phone's tracks don't show up", "Check the permission: phone Settings → Apps → Halovyn → Permissions → Music and audio → Allow. Then choose “From the phone library” again."),
            ("I don't see the notification", "On Android 13 and newer, allow notifications: phone Settings → Apps → Halovyn → Notifications. The notification only shows the track and playback controls."),
            ("A track won't play", "The file may be damaged or in a format your phone cannot decode. Halovyn moves on to the next track and tells you what happened."),
            ("I changed phones", "If Android backup is on in your phone settings, settings and playlists come to the new phone. Audio files must be copied separately."),
        ]),
        ("tastatura", "Keyboard and accessibility", [
            ("Keyboard shortcuts", "With a keyboard connected, press Ctrl + / to see all shortcuts. Ctrl + L opens the “Queue”, and Ctrl + F opens it straight in “Search the queue”, Ctrl + P opens “Playlists”, and Ctrl + , (comma) opens “Settings”. Ctrl + R cycles “Repeat” (off, queue, track), and Ctrl + S turns “Shuffle” on or off."),
            ("TalkBack and large fonts", "Every button has a name read by TalkBack, and text grows with your phone's font size."),
        ]),
    ],
}

FAQ = {
    "ro": [
        ("Halovyn este gratuit?", "Da. Halovyn este gratuit, fără reclame și fără cumpărături în aplicație."),
        ("Ce formate audio redă Halovyn?", "Formatele obișnuite, ca MP3, FLAC, AAC, WAV și OGG, și formate Hi-Res, inclusiv DSD (DSF și DFF)."),
        ("Funcționează fără internet?", "Da. Halovyn nu cere permisiunea de internet: redă muzica salvată pe telefon, pe cardul SD, pe un stick USB sau aleasă din Google Drive."),
        ("Pe ce telefoane merge?", "Pe telefoane și tablete cu Android 7.0 până la Android 17, inclusiv pe telefoane mai vechi, cu memorie puțină."),
        ("Colectează Halovyn date despre mine?", "Nu. Nu există cont, reclame sau statistici, iar setările și playlisturile rămân doar pe telefon."),
        ("De ce poate cere aplicația microfonul?", "Doar dacă pornești vizualizatorul care urmărește sunetul sau comenzile vocale. Sunetul nu se salvează și nu se trimite nicăieri."),
    ],
    "en": [
        ("Is Halovyn free?", "Yes. Halovyn is free, with no ads and no in-app purchases."),
        ("Which audio formats does Halovyn play?", "Common formats such as MP3, FLAC, AAC, WAV and OGG, plus Hi-Res formats including DSD (DSF and DFF)."),
        ("Does it work offline?", "Yes. Halovyn does not request the internet permission: it plays music stored on your phone, SD card, USB drive or picked from Google Drive."),
        ("Which phones does it run on?", "Phones and tablets running Android 7.0 up to Android 17, including older phones with little memory."),
        ("Does Halovyn collect data about me?", "No. There is no account, no ads and no analytics, and your settings and playlists stay on your device."),
        ("Why might the app ask for the microphone?", "Only if you turn on the sound-following visualizer or voice commands. The audio is never saved or sent anywhere."),
    ],
}

# Noutățile versiunii, pe aceleași categorii ca pagina Funcții (ancorele sunt aceleași).
# Funcțiile noi se scriu aici și în FUNCTII, nu în AJUTOR. Numele butoanelor sunt cele din
# res/values/strings.xml și res/values-en/strings.xml.
VERSIUNE = "1.12.0"
NOUTATI = {
    "ro": [
        ("vizualizator", "Vizualizator", [
            "Teme de culori în degrade pentru desen: Apus, Ocean, Aurora și Jar, în rândul „Culoare” de sub vizualizator, după culorile simple.",
            "Fiecare buton arată chiar degradeul temei, iar desenul de deasupra se schimbă pe loc; o culoare simplă aleasă după aceea întoarce desenul la o singură culoare.",
        ]),
        ("redare", "Redare", [
            "„Despre piesă” în Setări, sub „Cele mai ascultate”: vezi formatul piesei care cântă (FLAC, MP3, DSF…), frecvența în kHz, biții, canalele, debitul în kbps, durata, mărimea fișierului și dosarul în care stă.",
            "Datele se citesc din fișier, doar pe telefon; ce fișierul nu spune nu se arată. Pentru piesele din Google Drive sau din alte aplicații apare numele aplicației de unde vin.",
            "„Stingere lină la pauză și la reluare” în Setări > Ritm: alege „1 secundă” sau „2 secunde”, iar muzica scade treptat când pui pauză și crește treptat când o reiei; „Fără” păstrează pauza pe loc.",
            "Scoaterea căștilor, apelurile și temporizatorul opresc muzica imediat, ca înainte; o a doua apăsare cât muzica se stinge o readuce lin.",
            "Placă rapidă Halovyn în panoul de notificări: trage panoul în jos, apasă pe creion și adaug-o; o atingere pornește sau pune pe pauză muzica, iar sub nume apare piesa curentă.",
            "Dacă telefonul nu lasă muzica să pornească din panou (unele telefoane cu Android 12 sau mai nou), placa deschide aplicația și pornește redarea de acolo.",
        ]),
        ("liste", "Liste și playlisturi", [
            "„Redă-le” în Setări > „Cele mai ascultate”: primele 10 piese din clasament se pun una după alta după piesa care cântă, iar prima pornește imediat.",
            "Piesele din clasament care nu mai erau în Listă intră din nou, cu numele lor; dacă piesa care cântă e chiar prima, ea continuă fără întrerupere.",
            "„Ordonează după dată” în „Meniu ordine” și butonul „Dată” în Setări > Listă: cele mai noi piese de pe telefon vin primele, iar „Anulează ordonarea” aduce înapoi ordinea de dinainte.",
            "„Cele mai ascultate” arată acum și câte minute ai ascultat din fiecare piesă, lângă numărul de redări (doar timpul ascultat de fapt, fără pauze și fără părțile sărite).",
            "„Importă ca playlist salvat (.m3u)” în meniul Playlisturi: un fișier .m3u sau .m3u8 devine un playlist salvat nou, cu numele fișierului, fără să schimbe Lista; dacă numele e deja folosit, primește un număr („Rock 2”).",
        ]),
    ],
    "en": [
        ("vizualizator", "Visualizer", [
            "Gradient color themes for the visualizer: Sunset, Ocean, Aurora and Ember, in the “Color” row under the visualizer, after the plain colors.",
            "Each button shows the theme's gradient, and the drawing above changes right away; choosing a plain color afterwards brings back a single color.",
        ]),
        ("redare", "Playback", [
            "“About this track” in Settings, under “Most played”: see the playing track's format (FLAC, MP3, DSF…), sample rate in kHz, bits, channels, bitrate in kbps, length, file size and the folder it is in.",
            "The details are read from the file, only on the phone; anything the file does not say is left out. For tracks from Google Drive or other apps, the name of that app is shown.",
            "“Fade on pause and resume” in Settings > Pace: choose “1 second” or “2 seconds”, and the music fades out when you pause and fades back in when you resume; “Off” keeps the instant pause.",
            "Unplugging headphones, calls and the sleep timer still stop the music at once; a second tap while it fades brings it back smoothly.",
            "Halovyn Quick Settings tile: pull down the panel, tap the pencil and add it; one tap plays or pauses the music, and the current track shows under its name.",
            "If the phone does not let music start from the panel (some phones with Android 12 or newer), the tile opens the app and starts playback from there.",
        ]),
        ("liste", "Lists and playlists", [
            "“Play them” in Settings > “Most played”: the top 10 tracks are lined up one after another after the playing track, and the first one starts right away.",
            "Ranked tracks that were no longer in the queue come back with their names; if the playing track is the first one, it keeps playing without a break.",
            "“Sort by date” in the “Order menu” and the “Date” button in Settings > Queue: the newest tracks on the phone come first, and “Undo ordering” brings back the order from before.",
            "“Most played” now also shows how many minutes you listened to each track, next to its play count (only the time actually listened, without pauses or skipped parts).",
            "“Import as saved playlist (.m3u)” in the Playlists menu: a .m3u or .m3u8 file becomes a new saved playlist named after the file, without changing the queue; if the name is taken, it gets a number (“Rock 2”).",
        ]),
    ],
}

PAGINI = {
    "acasa": {
        "ro": ("Halovyn – player muzical cu vizualizator pentru Android",
               "Halovyn este un player muzical gratuit pentru Android, cu vizualizator, egalizator și formate Hi-Res (FLAC, DSD). Fără reclame, fără cont, fără internet."),
        "en": ("Halovyn – music player with a visualizer for Android",
               "Halovyn is a free Android music player with a visualizer, equalizer and Hi-Res formats (FLAC, DSD). No ads, no account, no internet."),
    },
    "functii": {
        "ro": ("Funcții – Halovyn, player muzical pentru Android",
               "Tot ce face Halovyn: redare Hi-Res și DSD, trecere lină, oprire programată, vizualizator, egalizator, playlisturi .m3u, peste 80 de limbi."),
        "en": ("Features – Halovyn, music player for Android",
               "Everything Halovyn does: Hi-Res and DSD playback, crossfade, sleep timer, visualizer, equalizer, .m3u playlists, more than 80 languages."),
    },
    "noutati": {
        "ro": ("Noutăți – ce e nou în Halovyn",
               "Ce e nou în Halovyn 1.12.0: teme de culori în degrade, placă rapidă Redare/Pauză și „Redă-le” pentru cele mai ascultate piese."),
        "en": ("What's new – Halovyn music player",
               "What's new in Halovyn 1.12.0: gradient color themes, a Play/Pause Quick Settings tile and “Play them” for your most played tracks."),
    },
    "versiuni": {
        "ro": ("Versiuni în Google Play – Halovyn",
               "Unde e fiecare versiune Halovyn în Google Play: testare internă, închisă, deschisă și lansarea publică. Se actualizează singură."),
        "en": ("Versions on Google Play – Halovyn",
               "Where each Halovyn version is on Google Play: internal, closed and open testing and the public release. Updated automatically."),
    },
    "v_intern": {
        "ro": ("Testare internă – versiunile Halovyn",
               "Ce versiune Halovyn e acum pe testarea internă din Google Play, prima treaptă prin care trece fiecare versiune nouă."),
        "en": ("Internal testing – Halovyn versions",
               "Which Halovyn version is on internal testing on Google Play now, the first step every new version goes through."),
    },
    "v_inchis": {
        "ro": ("Testare închisă – versiunile Halovyn",
               "Ce versiune Halovyn e acum pe testarea închisă din Google Play, pentru testerii invitați, înainte de testarea deschisă."),
        "en": ("Closed testing – Halovyn versions",
               "Which Halovyn version is on closed testing on Google Play now, for invited testers, before open testing."),
    },
    "v_deschis": {
        "ro": ("Testare deschisă – versiunile Halovyn",
               "Ce versiune Halovyn e acum pe testarea deschisă din Google Play și cum te înscrii ca tester."),
        "en": ("Open testing – Halovyn versions",
               "Which Halovyn version is on open testing on Google Play now and how to join as a tester."),
    },
    "v_public": {
        "ro": ("Lansarea publică – versiunile Halovyn",
               "Ce versiune Halovyn e acum în Google Play pentru toată lumea și cât de departe a ajuns lansarea treptată."),
        "en": ("Public release – Halovyn versions",
               "Which Halovyn version is on Google Play for everyone right now and how far the gradual rollout has gone."),
    },
    "ajutor": {
        "ro": ("Ajutor și întrebări frecvente – Halovyn",
               "Cum adaugi muzică în Halovyn, cum faci playlisturi, cum folosești egalizatorul și ce faci dacă muzica se oprește când se stinge ecranul."),
        "en": ("Help and FAQ – Halovyn",
               "How to add music to Halovyn, make playlists, use the equalizer and what to do if music stops when the screen turns off."),
    },
    "confidentialitate": {
        "ro": ("Politica de confidențialitate – Halovyn",
               "Halovyn nu colectează, nu trimite și nu vinde nicio informație despre tine. Fără internet, fără cont, fără reclame."),
        "en": ("Privacy policy – Halovyn",
               "Halovyn does not collect, send or sell any information about you. No internet, no account, no ads."),
    },
}

# ---------------------------------------------------------------- bucăți de pagină


def nume_pagina(cheie, limba):
    return dict(T[limba]["meniu"]).get(cheie) or T[limba]["nume"][cheie]


def lant(cheie):
    """Drumul de la Acasă la pagină: ["acasa", categoria, (subcategoria)]."""
    if cheie == "acasa":
        return ["acasa"]
    if cheie in PARINTE:
        return ["acasa", PARINTE[cheie], cheie]
    return ["acasa", cheie]


def ld(obiect):
    text = json.dumps(obiect, ensure_ascii=False, indent=1).replace("</", "<\\/")
    return '<script type="application/ld+json">\n' + text + "\n</script>\n"


def fir_ld(cheie, limba):
    elemente = [{"@type": "ListItem", "position": i + 1, "name": nume_pagina(k, limba), "item": BAZA + cale(k, limba)}
                for i, k in enumerate(lant(cheie))]
    return {"@context": "https://schema.org", "@type": "BreadcrumbList", "itemListElement": elemente}


def aplicatie_ld(limba, descriere, functii=None):
    app = {
        "@type": "SoftwareApplication", "@id": BAZA + "#app", "name": "Halovyn",
        "url": BAZA + cale("acasa", limba), "description": descriere,
        "applicationCategory": "MultimediaApplication", "applicationSubCategory": "Music player",
        "operatingSystem": "Android 7.0+", "image": BAZA + "assets/icon.png",
        "downloadUrl": PLAY, "installUrl": PLAY, "inLanguage": limba, "isAccessibleForFree": True,
        "offers": {"@type": "Offer", "price": "0", "priceCurrency": "EUR"},
        "privacyPolicy": BAZA + cale("confidentialitate", limba),
    }
    if functii:
        app["featureList"] = functii
    return app


def antet(cheie, limba, pagina):
    t = T[limba]
    linkuri = []
    for k, nume in t["meniu"]:
        curent = ' aria-current="page"' if k == cheie else (' aria-current="true"' if k == PARINTE.get(cheie) else "")
        linkuri.append(f'      <a href="{rel(pagina, cale(k, limba))}"{curent}>{nume}</a>')
    alta, eticheta = t["alta"]
    linkuri.append(f'      <a href="{rel(pagina, cale(cheie, alta))}" hreflang="{alta}" lang="{alta}">{eticheta}</a>')
    return (f'<header class="top">\n  <div class="wrap">\n'
            f'    <a class="brand" href="{rel(pagina, cale("acasa", limba))}"><img src="{rel(pagina, "assets/icon.svg")}" alt="" width="36" height="36">Halovyn</a>\n'
            f'    <nav class="links" aria-label="{t["meniu_eticheta"]}">\n' + "\n".join(linkuri) + "\n    </nav>\n  </div>\n</header>\n")


def fir(cheie, limba, pagina):
    if cheie == "acasa":
        return ""
    drum = lant(cheie)
    pasi = "".join(f'<li><a href="{rel(pagina, cale(k, limba))}">{nume_pagina(k, limba)}</a></li>' for k in drum[:-1])
    iesire = (f'<nav class="crumbs wrap" aria-label="{T[limba]["fir_eticheta"]}"><ol>{pasi}'
              f'<li aria-current="page">{nume_pagina(cheie, limba)}</li></ol></nav>\n')
    # Sub-meniul categoriei: toate paginile ei, cu pagina de acum marcată.
    categorie = PARINTE.get(cheie, cheie)
    if categorie in SUBCATEGORII:
        legaturi = "".join(
            f'<li><a href="{rel(pagina, cale(k, limba))}"' + (' aria-current="page"' if k == cheie else "") + f'>{T[limba]["sub"][k]}</a></li>'
            for k in SUBCATEGORII[categorie])
        iesire += f'<nav class="subnav wrap" aria-label="{T[limba]["sub_eticheta"]}"><ul>{legaturi}</ul></nav>\n'
    return iesire


def subsol(limba, pagina):
    t = T[limba]
    pag = ""
    for k, n in t["meniu"]:
        sub = ""
        if k in SUBCATEGORII:
            sub = '<ul class="foot-sub">' + "".join(f'<li><a href="{rel(pagina, cale(s, limba))}">{t["sub"][s]}</a></li>' for s in SUBCATEGORII[k][1:]) + "</ul>"
        pag += f'<li><a href="{rel(pagina, cale(k, limba))}">{n}</a>{sub}</li>'
    return (f'<footer class="bottom">\n  <div class="wrap">\n'
            f'    <div><strong>{t["subsol_titlu"]}</strong><br>{t["subsol_text"]}</div>\n'
            f'    <nav aria-label="{t["subsol_pagini"]}"><ul class="foot-list">{pag}</ul></nav>\n'
            f'    <nav aria-label="{t["subsol_contact"]}"><ul class="foot-list"><li><a href="{PLAY}">Google Play</a></li><li><a href="{rel(pagina, cale("ajutor", limba))}#contact">{t["subsol_contact"]}</a></li></ul></nav>\n'
            f'  </div>\n</footer>\n')


def pagina_html(cheie, limba, corp, date_ld):
    titlu, descriere = PAGINI[cheie][limba]
    pagina = fisier(cheie, limba)
    adresa = BAZA + cale(cheie, limba)
    ro, en = BAZA + cale(cheie, "ro"), BAZA + cale(cheie, "en")
    loc = "ro_RO" if limba == "ro" else "en_US"
    blocuri = "".join(ld(o) for o in date_ld)
    return f'''<!doctype html>
<html lang="{limba}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{escape(titlu)}</title>
<meta name="description" content="{escape(descriere)}">
<meta name="theme-color" content="#07140E">
<link rel="canonical" href="{adresa}">
<link rel="alternate" hreflang="ro" href="{ro}">
<link rel="alternate" hreflang="en" href="{en}">
<link rel="alternate" hreflang="x-default" href="{ro}">
<meta property="og:type" content="website">
<meta property="og:site_name" content="Halovyn">
<meta property="og:locale" content="{loc}">
<meta property="og:title" content="{escape(titlu)}">
<meta property="og:description" content="{escape(descriere)}">
<meta property="og:url" content="{adresa}">
<meta property="og:image" content="{BAZA}assets/icon.png">
<meta property="og:image:width" content="512">
<meta property="og:image:height" content="512">
<meta name="twitter:card" content="summary">
<link rel="icon" href="{rel(pagina, "assets/icon.svg")}" type="image/svg+xml">
<link rel="apple-touch-icon" href="{rel(pagina, "assets/icon.png")}">
<link rel="stylesheet" href="{rel(pagina, "assets/style.css")}">
{blocuri}</head>
<body>
<a class="skip" href="#continut">{T[limba]["sari"]}</a>
{antet(cheie, limba, pagina)}{fir(cheie, limba, pagina)}<main id="continut">
{corp}
</main>
{subsol(limba, pagina)}</body>
</html>
'''


def carduri(limba, pagina, cu_legatura):
    iesire = []
    for ancora, titlu, randuri in FUNCTII[limba]:
        lista = "".join(f"<li>{escape(r)}</li>" for r in randuri[:3])
        nume = f'<a href="{rel(pagina, cale("functii", limba))}#{ancora}">{titlu}</a>' if cu_legatura else titlu
        iesire.append(f'      <article class="card"><h3>{nume}</h3><ul>{lista}</ul></article>')
    return "\n".join(iesire)


def corp_acasa(limba):
    p = fisier("acasa", limba)
    if limba == "ro":
        h1 = "Muzica ta, cu un vizualizator care se mișcă după sunet."
        lead = "Halovyn este un player muzical gratuit pentru telefoane și tablete Android: redă muzica salvată pe dispozitiv, cu egalizator, formate Hi-Res și un vizualizator viu. Fără reclame, fără cont, fără internet."
        insigne = ["Gratuit", "Fără reclame", "Fără colectare de date", "Android 7.0–17", "Peste 80 de limbi"]
        b2 = "Vezi funcțiile"
        h_fun, h_pasi, h_cat = "Ce face Halovyn", "Începe în trei pași", "Găsește ce cauți"
        pasi = [("Instalează", "Descarcă Halovyn gratuit din Google Play."), ("Adaugă muzică", "Apasă „Încarcă o piesă” sau alege „Din biblioteca telefonului”."), ("Ascultă", "Redă, fă playlisturi și alege cum arată vizualizatorul.")]
        cat = [("functii", "Funcții", "Redare Hi-Res, vizualizator, egalizator, playlisturi și accesibilitate, pe larg."),
               ("noutati", "Noutăți", "Ce e nou în ultima versiune, pe aceleași categorii ca funcțiile."),
               ("versiuni", "Versiuni", "Unde e fiecare versiune în Google Play: testare internă, închisă, deschisă și public."),
               ("ajutor", "Ajutor", "Primii pași, playlisturi, egalizator, probleme frecvente și întrebări."),
               ("confidentialitate", "Confidențialitate", "Ce face și ce nu face Halovyn cu datele tale: pe scurt, nimic.")]
    else:
        h1 = "Your music, with a visualizer that moves with the sound."
        lead = "Halovyn is a free music player for Android phones and tablets: it plays the music stored on your device, with an equalizer, Hi-Res formats and a lively visualizer. No ads, no account, no internet."
        insigne = ["Free", "No ads", "No data collection", "Android 7.0–17", "80+ languages"]
        b2 = "See the features"
        h_fun, h_pasi, h_cat = "What Halovyn does", "Start in three steps", "Find what you need"
        pasi = [("Install", "Get Halovyn free on Google Play."), ("Add music", "Tap “Load a track” or choose “From the phone library”."), ("Listen", "Play, build playlists and choose how the visualizer looks.")]
        cat = [("functii", "Features", "Hi-Res playback, visualizer, equalizer, playlists and accessibility in detail."),
               ("noutati", "What's new", "What's new in the latest version, by the same categories as the features."),
               ("versiuni", "Versions", "Where each version is on Google Play: internal, closed, open testing and public."),
               ("ajutor", "Help", "Getting started, playlists, equalizer, troubleshooting and questions."),
               ("confidentialitate", "Privacy", "What Halovyn does and doesn't do with your data: in short, nothing.")]
    insigne_html = "".join(f"<li>{i}</li>" for i in insigne)
    pasi_html = "".join(f"<li><strong>{a}</strong> {escape(b)}</li>" for a, b in pasi)
    cat_html = "\n".join(f'      <a class="card link-card" href="{rel(p, cale(k, limba))}"><h3>{n}</h3><p>{d}</p></a>' for k, n, d in cat)
    return f'''<div class="wrap">
  <section class="hero">
    <div>
      <h1>{h1}</h1>
      <p class="lead">{lead}</p>
      <div class="actions">
        <a class="btn primary" href="{PLAY}">{T[limba]["descarca"]}</a>
        <a class="btn ghost" href="{rel(p, cale("functii", limba))}">{b2}</a>
      </div>
      <ul class="badges">{insigne_html}</ul>
    </div>
    <div class="art"><img src="{rel(p, "assets/icon.svg")}" alt="{T[limba]["icona"]}" width="288" height="288"></div>
  </section>
  <section class="block" aria-labelledby="titlu-functii">
    <h2 id="titlu-functii">{h_fun}</h2>
    <div class="grid">
{carduri(limba, p, True)}
    </div>
  </section>
  <section class="block" aria-labelledby="titlu-pasi">
    <h2 id="titlu-pasi">{h_pasi}</h2>
    <ol class="steps">{pasi_html}</ol>
  </section>
  <section class="block" aria-labelledby="titlu-cat">
    <h2 id="titlu-cat">{h_cat}</h2>
    <div class="grid">
{cat_html}
    </div>
  </section>
</div>'''


def corp_functii(limba):
    p = fisier("functii", limba)
    h1 = "Funcțiile Halovyn" if limba == "ro" else "Halovyn features"
    intro = ("Un player muzical complet pentru muzica salvată pe telefon sau tabletă, gândit să meargă bine și pe telefoanele mai vechi."
             if limba == "ro" else
             "A complete music player for the music stored on your phone or tablet, built to run well on older phones too.")
    cuprins = "".join(f'<li><a href="#{a}">{t}</a></li>' for a, t, _ in FUNCTII[limba])
    sectiuni = []
    for ancora, titlu, randuri in FUNCTII[limba]:
        lista = "".join(f"<li>{escape(r)}</li>" for r in randuri)
        nou = ""
        if any(a == ancora for a, _, _ in NOUTATI[limba]):
            nou = f'\n    <p class="more"><a href="{rel(p, cale("noutati", limba))}#{ancora}">{"Ce e nou aici" if limba == "ro" else "What is new here"}</a></p>'
        sectiuni.append(f'  <section class="block" id="{ancora}" aria-labelledby="t-{ancora}">\n    <h2 id="t-{ancora}">{titlu}</h2>\n    <ul class="feature-list">{lista}</ul>{nou}\n  </section>')
    final = (f'  <section class="block cta"><p>{"Gata să încerci?" if limba == "ro" else "Ready to try it?"}</p>'
             f'<a class="btn primary" href="{PLAY}">{T[limba]["descarca"]}</a> '
             f'<a class="btn ghost" href="{rel(p, cale("ajutor", limba))}">{"Cum începi" if limba == "ro" else "How to start"}</a></section>')
    return (f'<div class="wrap">\n  <header class="page-head"><h1>{h1}</h1><p class="lead">{intro}</p>\n'
            f'  <nav class="toc" aria-label="{T[limba]["cuprins"]}"><ul>{cuprins}</ul></nav></header>\n' + "\n".join(sectiuni) + "\n" + final + "\n</div>")


def corp_noutati(limba):
    p = fisier("noutati", limba)
    ro = limba == "ro"
    h1 = f"Noutăți în Halovyn {VERSIUNE}" if ro else f"What's new in Halovyn {VERSIUNE}"
    intro = ("Ce s-a adăugat în ultima versiune, pe categorii. Unele funcții ajung în Google Play odată cu următoarea actualizare."
             if ro else
             "What was added in the latest version, by category. Some features reach Google Play with the next update.")
    cuprins = "".join(f'<li><a href="#{a}">{t}</a></li>' for a, t, _ in NOUTATI[limba])
    sectiuni = []
    for ancora, titlu, randuri in NOUTATI[limba]:
        lista = "".join(f"<li>{escape(r)}</li>" for r in randuri)
        toate = f'<a href="{rel(p, cale("functii", limba))}#{ancora}">{"Toate funcțiile din categorie" if ro else "All features in this category"}</a>'
        sectiuni.append(f'  <section class="block" id="{ancora}" aria-labelledby="t-{ancora}">\n    <h2 id="t-{ancora}">{titlu}</h2>\n'
                        f'    <ul class="feature-list">{lista}</ul>\n    <p class="more">{toate}</p>\n  </section>')
    final = (f'  <section class="block cta"><p>{"Ai deja Halovyn? Actualizează-l din Google Play." if ro else "Already have Halovyn? Update it on Google Play."}</p>'
             f'<a class="btn primary" href="{PLAY}">{T[limba]["descarca"]}</a> '
             f'<a class="btn ghost" href="{rel(p, cale("functii", limba))}">{T[limba]["sub"]["functii"]}</a></section>')
    return (f'<div class="wrap">\n  <header class="page-head"><h1>{h1}</h1><p class="lead">{intro}</p>\n'
            f'  <nav class="toc" aria-label="{T[limba]["cuprins"]}"><ul>{cuprins}</ul></nav></header>\n' + "\n".join(sectiuni) + "\n" + final + "\n</div>")


# ---------------------------------------------------------------- categoria „Versiuni” (Google Play)

# Ordinea treptelor prin care trece un cod: intern -> închis -> deschis -> public (un singur AAB).
TREPTE = ["intern", "inchis", "deschis", "public"]
PAGINA_TREAPTA = {"intern": "v_intern", "inchis": "v_inchis", "deschis": "v_deschis", "public": "v_public"}
TESTARE = "https://play.google.com/apps/testing/app.halovyn.visualizer"

V = {
    "ro": {
        "trepte": {"intern": "Testare internă", "inchis": "Testare închisă", "deschis": "Testare deschisă", "public": "Public"},
        "cine": {
            "intern": "Prima treaptă: fiecare versiune nouă ajunge întâi aici, la un grup mic de testeri invitați de dezvoltator, de obicei în câteva minute.",
            "inchis": "A doua treaptă: aceeași versiune, după ce a trecut testarea internă, ajunge la testerii invitați prin listă. Google Play cere un număr minim de testeri și de zile aici înainte de lansarea publică.",
            "deschis": "A treia treaptă: oricine se poate înscrie ca tester din Google Play, în țările alese pentru testare. Versiunea trimisă aici e pregătită ca pentru toți.",
            "public": "Ultima treaptă: versiunea apare în Google Play pentru toată lumea. Poate ajunge treptat (întâi la o parte dintre telefoane), ca o problemă să fie oprită din timp.",
        },
        "cum": {
            "intern": "Doar prin invitația dezvoltatorului.",
            "inchis": "Doar prin invitația dezvoltatorului.",
            "deschis": "Înscrie-te ca tester din pagina de testare Halovyn din Google Play, apoi actualizează aplicația.",
            "public": "Instalează sau actualizează Halovyn din Google Play.",
        },
        "stari": {"completed": "Disponibilă", "inProgress": "Lansare treptată", "halted": "Oprită", "draft": "Pregătită, încă netrimisă"},
        "acum": "Acum pe acest canal", "nimic": "Nicio versiune pe acest canal acum.",
        "cod": "cod", "de_la": "din", "procent": "{p}% dintre utilizatori", "nota": "Ce e nou în această versiune",
        "ultima": "Ultima schimbare văzută în Google Play", "auto": "Pagina se actualizează singură din Google Play, la fiecare 15 minute și după fiecare lansare.",
        "sursa_gh": "Starea vine deocamdată din lansările de pe GitHub; se înlocuiește singură cu cea din Google Play.",
        "drum": "Drumul versiunilor", "cum_titlu": "Cum o primești", "inscriere": "Pagina de testare Halovyn",
        "verificare": "După trimitere, Google mai verifică versiunea, de obicei câteva ore, până apare în magazin.",
        "h1": "Versiunile Halovyn în Google Play",
        "intro": "Unde se află fiecare versiune Halovyn în Google Play: testare internă, testare închisă, testare deschisă și lansarea publică, pentru toți.",
        "nicaieri": "încă nu a ajuns aici",
        "luni": ["ianuarie", "februarie", "martie", "aprilie", "mai", "iunie", "iulie", "august", "septembrie", "octombrie", "noiembrie", "decembrie"],
    },
    "en": {
        "trepte": {"intern": "Internal testing", "inchis": "Closed testing", "deschis": "Open testing", "public": "Public"},
        "cine": {
            "intern": "First step: every new version lands here first, for a small group of testers invited by the developer, usually within minutes.",
            "inchis": "Second step: the same version, once internal testing is done, reaches the testers on the invite list. Google Play requires a minimum number of testers and days here before a public release.",
            "deschis": "Third step: anyone can join as a tester from Google Play, in the countries chosen for testing. A version sent here is as ready as a public one.",
            "public": "Last step: the version is on Google Play for everyone. It may roll out gradually (to part of the phones first), so a problem can be stopped early.",
        },
        "cum": {
            "intern": "By the developer's invitation only.",
            "inchis": "By the developer's invitation only.",
            "deschis": "Join as a tester from the Halovyn testing page on Google Play, then update the app.",
            "public": "Install or update Halovyn from Google Play.",
        },
        "stari": {"completed": "Available", "inProgress": "Gradual rollout", "halted": "Halted", "draft": "Prepared, not sent yet"},
        "acum": "Now on this channel", "nimic": "No version on this channel right now.",
        "cod": "code", "de_la": "since", "procent": "{p}% of users", "nota": "What's new in this version",
        "ultima": "Last change seen on Google Play", "auto": "This page updates itself from Google Play every 15 minutes and after every release.",
        "sursa_gh": "For now the status comes from the GitHub releases; it is replaced automatically by the Google Play status.",
        "drum": "The path of a version", "cum_titlu": "How to get it", "inscriere": "Halovyn testing page",
        "verificare": "After a version is sent, Google still reviews it, usually for a few hours, before it shows up in the store.",
        "h1": "Halovyn versions on Google Play",
        "intro": "Where each Halovyn version is on Google Play: internal testing, closed testing, open testing and the public release for everyone.",
        "nicaieri": "not here yet",
        "luni": ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"],
    },
}


def stare_play():
    cale = os.path.join(os.path.dirname(os.path.abspath(__file__)), "stare-play.json")
    try:
        with open(cale, encoding="utf-8") as f:
            date = json.load(f)
    except (OSError, ValueError):
        date = {}
    if not isinstance(date, dict):
        date = {}
    date.setdefault("piste", {})
    date.setdefault("de_la", {})
    return date


def versiune_din(lansare):
    import re
    m = re.search(r"\d+\.\d+(?:\.\d+)?", lansare.get("nume") or "")
    return m.group(0) if m else ""


def data_citita(iso, limba):
    """2026-12-18T19:05Z -> „18 decembrie 2026, 19:05 UTC” (în limba paginii)."""
    if not iso:
        return ""
    try:
        zi, ora = iso.rstrip("Z").split("T")
        an, luna, z = (int(x) for x in zi.split("-"))
        nume = V[limba]["luni"][luna - 1]
        return (f"{z} {nume} {an}, {ora} UTC" if limba == "ro" else f"{nume} {z}, {an}, {ora} UTC")
    except (ValueError, IndexError):
        return iso


def eticheta_lansare(l, limba):
    v = V[limba]
    versiune = versiune_din(l)
    titlu = f"Halovyn {versiune} ({v['cod']} {l['cod']})" if versiune else f"Halovyn ({v['cod']} {l['cod']})"
    stare = v["stari"].get(l.get("stare", ""), l.get("stare", ""))
    if l.get("procent"):
        stare += " · " + v["procent"].format(p=l["procent"])
    return titlu, stare


def corp_versiuni(limba):
    p = fisier("versiuni", limba)
    v = V[limba]
    date = stare_play()
    pasi = []
    for treapta in TREPTE:
        lansari = date["piste"].get(treapta) or []
        if lansari:
            titlu, stare = eticheta_lansare(lansari[0], limba)
            de_la = data_citita(date["de_la"].get(treapta), limba)
            detaliu = f"<strong>{escape(titlu)}</strong> · {escape(stare)}" + (f" · {v['de_la']} {escape(de_la)}" if de_la else "")
        else:
            detaliu = escape(v["nicaieri"])
        pagina = PAGINA_TREAPTA[treapta]
        pasi.append(f'<li><a href="{rel(p, cale(pagina, limba))}"><strong>{v["trepte"][treapta]}</strong></a><br>{detaliu}</li>')
    sursa = v["sursa_gh"] if date.get("sursa") != "play" else v["auto"]
    ultima = data_citita(date.get("schimbat"), limba)
    carduri_v = "\n".join(
        f'      <a class="card link-card" href="{rel(p, cale(PAGINA_TREAPTA[t], limba))}"><h3>{v["trepte"][t]}</h3><p>{escape(v["cine"][t])}</p></a>'
        for t in TREPTE)
    return f'''<div class="wrap">
  <header class="page-head"><h1>{v["h1"]}</h1><p class="lead">{v["intro"]}</p></header>
  <section class="block" aria-labelledby="t-drum">
    <h2 id="t-drum">{v["drum"]}</h2>
    <ol class="steps">{"".join(pasi)}</ol>
    <p class="meta">{v["ultima"]}: {escape(ultima)}. {sursa}</p>
    <p class="meta">{v["verificare"]}</p>
  </section>
  <section class="block" aria-labelledby="t-canale">
    <h2 id="t-canale">{T[limba]["sub_eticheta"]}</h2>
    <div class="grid">
{carduri_v}
    </div>
  </section>
</div>'''


def corp_treapta(treapta, limba):
    cheie = PAGINA_TREAPTA[treapta]
    p = fisier(cheie, limba)
    v = V[limba]
    date = stare_play()
    lansari = date["piste"].get(treapta) or []
    if lansari:
        titlu, stare = eticheta_lansare(lansari[0], limba)
        de_la = data_citita(date["de_la"].get(treapta), limba)
        nota = lansari[0].get("nota_ro" if limba == "ro" else "nota_en") or ""
        acum = (f'<p class="summary"><strong>{escape(titlu)}</strong><br>{escape(stare)}'
                + (f" · {v['de_la']} {escape(de_la)}" if de_la else "") + "</p>")
        if nota:
            randuri = "".join(f"<li>{escape(r.lstrip('•- ').strip())}</li>" for r in nota.splitlines() if r.strip())
            acum += f'\n    <h3>{v["nota"]}</h3>\n    <ul class="feature-list">{randuri}</ul>'
        mai_vechi = lansari[1:]
        if mai_vechi:
            acum += "\n    <ul>" + "".join("<li>" + escape(" · ".join(eticheta_lansare(l, limba))) + "</li>" for l in mai_vechi) + "</ul>"
    else:
        acum = f"<p>{escape(v['nimic'])}</p>"
    legatura = ""
    if treapta == "deschis":
        legatura = f'<p><a class="btn ghost" href="{TESTARE}">{v["inscriere"]}</a></p>'
    elif treapta == "public":
        legatura = f'<p><a class="btn primary" href="{PLAY}">{T[limba]["descarca"]}</a></p>'
    i = TREPTE.index(treapta)
    vecini = []
    if i > 0:
        vecini.append(f'<a href="{rel(p, cale(PAGINA_TREAPTA[TREPTE[i - 1]], limba))}">← {v["trepte"][TREPTE[i - 1]]}</a>')
    if i < len(TREPTE) - 1:
        vecini.append(f'<a href="{rel(p, cale(PAGINA_TREAPTA[TREPTE[i + 1]], limba))}">{v["trepte"][TREPTE[i + 1]]} →</a>')
    ultima = data_citita(date.get("schimbat"), limba)
    return f'''<div class="wrap">
  <header class="page-head"><h1>{v["trepte"][treapta]}</h1><p class="lead">{escape(v["cine"][treapta])}</p></header>
  <section class="block" aria-labelledby="t-acum">
    <h2 id="t-acum">{v["acum"]}</h2>
    {acum}
    <p class="meta">{v["ultima"]}: {escape(ultima)}. {v["verificare"]}</p>
  </section>
  <section class="block" aria-labelledby="t-cum">
    <h2 id="t-cum">{v["cum_titlu"]}</h2>
    <p>{escape(v["cum"][treapta])}</p>
    {legatura}
    <p class="more">{" · ".join(vecini)}</p>
  </section>
</div>'''


def corp_ajutor(limba):
    h1 = "Ajutor" if limba == "ro" else "Help"
    intro = ("Răspunsuri scurte pentru cele mai dese întrebări. Dacă nu găsești ce cauți, scrie-ne."
             if limba == "ro" else
             "Short answers to the most common questions. If you can't find what you need, write to us.")
    h_faq = "Întrebări frecvente" if limba == "ro" else "Frequently asked questions"
    h_contact = "Nu ai găsit răspunsul?" if limba == "ro" else "Didn't find the answer?"
    t_contact = ("Deschide Halovyn în Google Play, derulează la „Asistență pentru aplicație” și scrie-ne pe e-mailul dezvoltatorului. Spune modelul telefonului, versiunea de Android și ce s-a întâmplat."
                 if limba == "ro" else
                 "Open Halovyn on Google Play, scroll to “App support” and email the developer. Include your phone model, Android version and what happened.")
    cuprins = "".join(f'<li><a href="#{a}">{t}</a></li>' for a, t, _ in AJUTOR[limba])
    cuprins += f'<li><a href="#intrebari">{h_faq}</a></li><li><a href="#contact">{h_contact}</a></li>'
    sectiuni = []
    for ancora, titlu, pasi in AJUTOR[limba]:
        elemente = "".join(f'<li><h3>{escape(a)}</h3><p>{escape(b)}</p></li>' for a, b in pasi)
        sectiuni.append(f'  <section class="block" id="{ancora}" aria-labelledby="t-{ancora}">\n    <h2 id="t-{ancora}">{titlu}</h2>\n    <ol class="help-list">{elemente}</ol>\n  </section>')
    faq = "".join(f'      <details class="faq"><summary>{escape(q)}</summary><p>{escape(a)}</p></details>\n' for q, a in FAQ[limba])
    sectiuni.append(f'  <section class="block" id="intrebari" aria-labelledby="t-intrebari">\n    <h2 id="t-intrebari">{h_faq}</h2>\n{faq}  </section>')
    sectiuni.append(f'  <section class="block" id="contact" aria-labelledby="t-contact">\n    <h2 id="t-contact">{h_contact}</h2>\n    <p>{t_contact}</p>\n    <p><a class="btn ghost" href="{PLAY}">{T[limba]["problema"]}</a></p>\n  </section>')
    return (f'<div class="wrap">\n  <header class="page-head"><h1>{h1}</h1><p class="lead">{intro}</p>\n'
            f'  <nav class="toc" aria-label="{T[limba]["cuprins"]}"><ul>{cuprins}</ul></nav></header>\n' + "\n".join(sectiuni) + "\n</div>")


def corp_confidentialitate(limba, md):
    """Textul vine din CONFIDENTIALITATE.md (aceeași politică ca în depozit)."""
    import re
    bucata = md.split("\n---\n", 1)[0 if limba == "ro" else 1]
    linii = [l.strip() for l in bucata.strip().splitlines()]
    iesire = [f"<h1>{escape(linii[0].lstrip('# ').strip())}</h1>"]
    lista = False
    for l in linii[1:]:
        if not l:
            if lista:
                iesire.append("</ul>")
                lista = False
            continue
        t = escape(l, quote=False)
        t = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", t)
        t = re.sub(r"https://[^\s<),]*[^\s<),.]", lambda m: f'<a href="{m.group(0)}">{m.group(0)}</a>', t)
        if l.startswith("*") and l.endswith("*") and not l.startswith("**"):
            iesire.append(f'<p class="meta">{t.strip("*")}</p>')
        elif l.startswith("- "):
            if not lista:
                iesire.append("<ul>")
                lista = True
            iesire.append(f"<li>{t[2:]}</li>")
        elif t.startswith("<strong>"):
            iesire.append(f'<p class="summary">{t}</p>')
        else:
            iesire.append(f"<p>{t}</p>")
    if lista:
        iesire.append("</ul>")
    return '<div class="wrap"><article class="prose">\n' + "\n".join(iesire) + "\n</article></div>"


def pagina_404():
    return '''<!doctype html>
<html lang="ro">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>Pagina nu există – Halovyn</title>
<meta name="theme-color" content="#07140E">
<link rel="icon" href="/assets/icon.svg" type="image/svg+xml">
<link rel="stylesheet" href="/assets/style.css">
</head>
<body>
<header class="top">
  <div class="wrap">
    <a class="brand" href="/"><img src="/assets/icon.svg" alt="" width="36" height="36">Halovyn</a>
  </div>
</header>
<main id="continut">
<div class="wrap"><article class="prose">
<h1>Pagina nu există</h1>
<p>Adresa nu duce nicăieri. Încearcă <a href="/">prima pagină</a>, <a href="/functii.html">funcțiile</a>, <a href="/noutati.html">noutățile</a> sau <a href="/ajutor.html">ajutorul</a>.</p>
<p lang="en">This page does not exist. Go to the <a href="/en/">home page</a> or <a href="/en/help.html">help</a>.</p>
</article></div>
</main>
</body>
</html>
'''


def harta():
    randuri = ['<?xml version="1.0" encoding="UTF-8"?>',
               '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">']
    for cheie in CAI:
        for limba in ("ro", "en"):
            randuri += ["  <url>", f"    <loc>{BAZA}{cale(cheie, limba)}</loc>", f"    <lastmod>{ACTUALIZAT}</lastmod>",
                        f'    <xhtml:link rel="alternate" hreflang="ro" href="{BAZA}{cale(cheie, "ro")}"/>',
                        f'    <xhtml:link rel="alternate" hreflang="en" href="{BAZA}{cale(cheie, "en")}"/>',
                        f'    <xhtml:link rel="alternate" hreflang="x-default" href="{BAZA}{cale(cheie, "ro")}"/>',
                        "  </url>"]
    randuri.append("</urlset>")
    return "\n".join(randuri) + "\n"


def main():
    radacina = sys.argv[1] if len(sys.argv) > 1 else "site"
    md = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "CONFIDENTIALITATE.md"), encoding="utf-8").read()
    fisiere = {}
    for limba in ("ro", "en"):
        desc_acasa = PAGINI["acasa"][limba][1]
        site_ld = {"@type": "WebSite", "@id": BAZA + "#site", "url": BAZA, "name": "Halovyn", "inLanguage": ["ro", "en"]}
        fisiere[fisier("acasa", limba)] = pagina_html("acasa", limba, corp_acasa(limba), [
            {"@context": "https://schema.org", "@graph": [site_ld, aplicatie_ld(limba, desc_acasa)]}])
        toate = [r for _, _, randuri in FUNCTII[limba] for r in randuri]
        fisiere[fisier("functii", limba)] = pagina_html("functii", limba, corp_functii(limba), [
            {"@context": "https://schema.org", "@graph": [aplicatie_ld(limba, PAGINI["functii"][limba][1], toate)]}, fir_ld("functii", limba)])
        fisiere[fisier("noutati", limba)] = pagina_html("noutati", limba, corp_noutati(limba), [fir_ld("noutati", limba)])
        fisiere[fisier("versiuni", limba)] = pagina_html("versiuni", limba, corp_versiuni(limba), [fir_ld("versiuni", limba)])
        for treapta in TREPTE:
            cheie = PAGINA_TREAPTA[treapta]
            fisiere[fisier(cheie, limba)] = pagina_html(cheie, limba, corp_treapta(treapta, limba), [fir_ld(cheie, limba)])
        fisiere[fisier("ajutor", limba)] = pagina_html("ajutor", limba, corp_ajutor(limba), [
            {"@context": "https://schema.org", "@type": "FAQPage", "inLanguage": limba,
             "mainEntity": [{"@type": "Question", "name": q, "acceptedAnswer": {"@type": "Answer", "text": a}} for q, a in FAQ[limba]]},
            fir_ld("ajutor", limba)])
        fisiere[fisier("confidentialitate", limba)] = pagina_html("confidentialitate", limba, corp_confidentialitate(limba, md), [fir_ld("confidentialitate", limba)])
    fisiere["404.html"] = pagina_404()
    fisiere["sitemap.xml"] = harta()
    fisiere["stare-play.json"] = json.dumps(stare_play(), ensure_ascii=False, indent=1, sort_keys=True) + "\n"
    fisiere["robots.txt"] = "User-agent: *\nAllow: /\n\nSitemap: " + BAZA + "sitemap.xml\n"
    for nume, continut in fisiere.items():
        tinta = os.path.join(radacina, nume)
        os.makedirs(os.path.dirname(tinta), exist_ok=True)
        with open(tinta, "w", encoding="utf-8") as f:
            f.write(continut)
    print(f"{len(fisiere)} fișiere generate în {radacina}/")


if __name__ == "__main__":
    main()
