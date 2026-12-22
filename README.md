# Halovyn

Player pentru muzica salvată pe telefon. Pachetul este `app.halovyn.visualizer`. Versiunea este **1.12.0**, codul **106**. Sursa este Kotlin.

## În depozit

- `app/src/main/kotlin/app/halovyn/visualizer` — ecranul, serviciul de redare și bibliotecile native
- `app/src/main/cpp` — `libhalovyn.so`, `libhalovyn_pcm.so`, `libhalovyn_dsd.so`
- `app/src/main/res` — ecranele și textele
- `app/src/main/AndroidManifest.xml` — manifestul
- `core/src/main/kotlin/app/halovyn/visualizer` — regulile de redare, ceasul de ascultare și formatele
- `app/src/test/kotlin` și `core/src/test/kotlin` — testele
- `site/` — site-ul https://halovyn.ro (Acasă, Funcții, Ajutor, Confidențialitate, în română și engleză). Paginile se generează cu `python3 ci/site-genereaza.py site`, se verifică cu `ci/site-verifica.py` și se publică pe GitHub Pages de `.github/workflows/site.yml`
- `ci/weekly.sh` — testele, fără Android SDK
- `ci/static.sh` — SpotBugs pe nucleu; urcarea pică doar la probleme grave
- `.github/workflows/kotlin.yml` — compilarea Kotlin la fiecare urcare pe `main`
- `.github/workflows/weekly.yml` — testele la fiecare urcare pe `main`, în fiecare luni și în prima zi a lunii
- `.github/workflows/codeql.yml` — CodeQL pe sursă, fără Android SDK, la fiecare urcare și în fiecare luni
- `.github/dependabot.yml` — verifică luni Gradle și acțiunile GitHub și deschide actualizări
- `.github/workflows/sonar.yml` — pornește SonarQube cu profilul Halovyn (fără mirosurile minore; bug-urile și vulnerabilitățile rămân). Jobul pică doar la vulnerabilități. SonarCloud preia analiza când în depozit există secretul `SONAR_TOKEN` și variabila `SONAR_ORGANIZATION`.

## Nu este în depozit

Cheia de semnare, parola și fișierele APK sau AAB. Pentru un pachet de lansare setează `AURA_KEYSTORE`, `AURA_STORE_PASS` și `AURA_KEY_PASS`, apoi rulează Gradle pentru modulul `app`.

## Verificare

Cu Java 17:

```
sh ci/weekly.sh --teste
```
