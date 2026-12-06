# Dispozitive din Google Play Console

Generat de `ci/dispozitive/rezumat.py` din `ci/dispozitive/catalog.csv` (catalogul Play Console, fără date de instalare).

Aplicația trebuie să se deschidă, să nu cadă, să nu se blocheze și să redea muzică pe **toate** aceste dispozitive.

## Total

- Dispozitive în catalog: **22890**
- Phone: 12703
- Tablet: 6953
- TV: 3119
- Desktop: 77
- Android Automotive: 30
- necunoscut: 7
- Google Play Games on PC: 1

## Versiuni Android (API → nr. de modele care o rulează)

- API 23: 3
- API 24: 942
- API 25: 436
- API 26: 357
- API 27: 1886
- API 28: 1893
- API 29: 2435
- API 30: 4002
- API 31: 1790
- API 32: 86
- API 33: 2453
- API 34: 3590
- API 35: 2013
- API 36: 2133
- API 37: 352

Cea mai nouă versiune din catalog: API 37.

## Grupe de risc (verificate la fiecare schimbare)

- Doar 32 de biți (fără arm64/x86_64): **8609** modele
- Memorie ≤ 2 GB: **7375** (≤ 1 GB, Android Go: **2465**)
- Telefoane cu latura mică a ecranului < 540 px: **1755**
- Densitate ≤ 160 dpi (ldpi/mdpi): **2474**
- Doar OpenGL ES 2.x: **1572**
- Doar x86 (fără ARM, ex. Chromebook/PC): **10**
- Rămase pe Android 7.x (API ≤ 25): **1355**
- TV (fără ecran tactil, telecomandă): **3119**; Auto: **30**; Desktop/PC: **78**

## Producători (cele mai multe modele)

- Samsung: 860
- Vivo: 446
- Oppo: 419
- ZTE: 402
- Tecno: 337
- Sony: 306
- Motorola: 272
- Blackview: 261
- Doogee: 255
- Infinix: 244
- Sharp: 242
- Blu: 227
- Lenovo: 227
- Itel: 216
- Oukitel: 210
- realme: 205
- TCL: 197
- Xiaomi: 183
- Teclast: 182
- Redmi: 181
- Ulefone: 166
- LGE: 143
- Sky Devices: 141
- Nokia: 137
- Acer: 133
- KTCtv: 133
- Multilaser: 130
- TCT (Alcatel): 128
- Huawei: 125
- Lava: 122
- OnePlus: 121
- HTC: 120
- Umidigi: 120
- Hisense: 117
- Walton: 113
- Honor: 112
- BQru: 111
- Pritom: 109
- Hyundai: 107
- Asus: 106

## Familii de interfață (modele)

- Xiaomi / Redmi / POCO (HyperOS, MIUI): 443
- Samsung (One UI): 860
- Huawei / Honor (adesea fără Google): 237
- OPPO / realme / OnePlus (ColorOS): 814
- vivo / iQOO (Funtouch, OriginOS): 545
- Motorola: 272
- Nokia / HMD: 153
- Tecno / Infinix / itel (HiOS, XOS): 797

## Telefoane raportate de proprietar

- `sapphiren` Redmi Redmi Note 13 — QTI SM6225, Qualcomm Adreno 610 (1115 MHz), RAM 5878-7971MB, API 33;34;35, ABI arm64-v8a;armeabi;armeabi-v7a. Redmi Note 13 4G, Android 15: blocare la prima deschidere după instalare/actualizare
