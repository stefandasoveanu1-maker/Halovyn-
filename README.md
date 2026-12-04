# Halovyn

Player pentru muzica salvată pe telefon. Pachetul este `app.halovyn.visualizer`. Versiunea este **1.9.0**, codul **76**.

## În depozit

- `app` — ecranul, serviciul de redare și manifestul
- `core` — regulile de redare, ceasul de ascultare și formatele
- `ci/weekly.sh` — testele Java, fără Android SDK
- `ci/static.sh` — SpotBugs pe nucleu; urcarea pică doar la probleme grave
- `.github/workflows/weekly.yml` — aceleași teste la fiecare urcare pe `main`, în fiecare luni și în prima zi a lunii
- `.github/workflows/codeql.yml` — CodeQL pe sursa Java, fără Android SDK, la fiecare urcare și în fiecare luni
- `.github/dependabot.yml` — verifică luni Gradle și acțiunile GitHub și deschide actualizări
- `.github/workflows/sonar.yml` — pornește SonarQube, creează tokenul, scanează nucleul și deschide o alertă dacă găsește probleme

## Nu este în depozit

Cheia de semnare, parola și fișierele APK sau AAB. Pentru un pachet de lansare setează `AURA_KEYSTORE`, `AURA_STORE_PASS` și `AURA_KEY_PASS`, apoi rulează Gradle pentru modulul `app`.

## Verificare

Cu Java 17:

```
sh ci/weekly.sh --teste
```
