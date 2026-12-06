# Dispozitive din Google Play Console

Generat de `ci/dispozitive/rezumat.py` din `ci/dispozitive/catalog.csv` (catalogul Play Console, fără date de instalare).

Aplicația trebuie să se deschidă, să nu cadă, să nu se blocheze și să redea muzică pe **toate** aceste dispozitive.

## Total

- Dispozitive în catalog: **19656**
- Phone: 12703
- Tablet: 6953

## Versiuni Android (API → nr. de modele care o rulează)

- API 23: 3
- API 24: 929
- API 25: 418
- API 26: 274
- API 27: 1885
- API 28: 1569
- API 29: 2294
- API 30: 2716
- API 31: 1530
- API 32: 70
- API 33: 2407
- API 34: 2421
- API 35: 2006
- API 36: 2132
- API 37: 347

Cea mai nouă versiune din catalog: API 37.

## Grupe de risc (verificate la fiecare schimbare)

- Doar 32 de biți (fără arm64/x86_64): **5473** modele
- Memorie ≤ 2 GB: **4955** (≤ 1 GB, Android Go: **1875**)
- Telefoane cu latura mică a ecranului < 540 px: **1755**
- Densitate ≤ 160 dpi (ldpi/mdpi): **2371**
- Doar OpenGL ES 2.x: **953**
- Doar x86 (fără ARM): **6**
- Rămase pe Android 7.x (API ≤ 25): **1329**

## Producători (cele mai multe modele)

- Samsung: 855
- Vivo: 443
- Oppo: 418
- ZTE: 398
- Tecno: 337
- Sony: 281
- Blackview: 261
- Doogee: 255
- Motorola: 254
- Infinix: 238
- Blu: 227
- Lenovo: 222
- Oukitel: 210
- Itel: 207
- realme: 199
- Sharp: 188
- Teclast: 182
- Redmi: 179
- Ulefone: 166
- TCL: 165
- Xiaomi: 149
- LGE: 143
- Sky Devices: 141
- TCT (Alcatel): 128
- Nokia: 126
- Huawei: 125
- Multilaser: 125
- Lava: 122
- HTC: 120
- Umidigi: 120
- OnePlus: 116
- BQru: 111
- Honor: 111
- Acer: 110
- Pritom: 109
- Cubot: 101
- Hisense: 99
- Walton: 99
- Asus: 98
- DEXP: 97

## Familii de interfață (modele)

- Xiaomi / Redmi / POCO (HyperOS, MIUI): 407
- Samsung (One UI): 855
- Huawei / Honor (adesea fără Google): 236
- OPPO / realme / OnePlus (ColorOS): 800
- vivo / iQOO (Funtouch, OriginOS): 542
- Motorola: 254
- Nokia / HMD: 142
- Tecno / Infinix / itel (HiOS, XOS): 782

## Telefoane raportate de proprietar

- `sapphiren` Redmi Redmi Note 13 — QTI SM6225, Qualcomm Adreno 610 (1115 MHz), RAM 5878-7971MB, API 33;34;35, ABI arm64-v8a;armeabi;armeabi-v7a. Redmi Note 13 4G, Android 15: blocare la prima deschidere după instalare/actualizare
