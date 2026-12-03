# Halovyn

Player audio pentru fișierele de pe telefon. Versiunea aplicației este **1.9.0**, codul **72**.

Acest depozit conține sursa completă folosită la ultima compilare, inclusiv:

- redare în fundal și reluare după pauză
- cronometru de oprire lângă comenzile de redare
- vizualizator, cu mesaj clar când microfonul este refuzat și muzica continuă
- setări deschise pe ecran separat, ca să pornirea să nu citească căsuțe care încă nu există
- fraze vocale legate doar după ce setările sunt deschise
- margini de fereastră aplicate după ce fereastra există, ca să nu se închidă pe Android 15
- fire de microfon, bibliotecă, deschidere, AAC și DSD care nu mai blochează închiderea aplicației

Cheia de semnare și parola nu sunt în depozit. Pentru un pachet de lansare setează `AURA_KEYSTORE`, `AURA_STORE_PASS` și `AURA_KEY_PASS`, apoi rulează Gradle pentru modulul `app`.
