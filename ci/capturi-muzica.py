"""Piese de probă pentru capturile din Google Play (ci/capturi-tableta.sh): acorduri, bas, tobă și țambal
generate aici, ca vizualizatorul să aibă ce desena. Fără muzică a altcuiva, fără descărcări.
Folosire: python3 ci/capturi-muzica.py <dosar>"""
import math
import os
import random
import struct
import sys
import wave

RATA = 22050
SECUNDE = 40
NOTE = {"C": 261.63, "D": 293.66, "E": 329.63, "F": 349.23, "G": 392.00, "A": 440.00, "B": 493.88}
PIESE = [
    ("Aurora - Lumini de seară", 96, ["C", "A", "F", "G"]),
    ("Delta - Valuri", 120, ["A", "F", "C", "G"]),
    ("Nord - Drum lung", 84, ["D", "B", "G", "A"]),
    ("Halo - Început", 108, ["E", "C", "G", "D"]),
    ("Lumen - Noapte", 72, ["F", "D", "A", "C"]),
]


def acord(radacina):
    f = NOTE[radacina]
    return [f, f * 1.26, f * 1.5]


def piesa(cale, tempo, progresie, samanta):
    rnd = random.Random(samanta)
    bataie = 60.0 / tempo
    cadre = bytearray()
    for i in range(RATA * SECUNDE):
        t = i / RATA
        masura = int(t / (bataie * 4)) % len(progresie)
        frecvente = acord(progresie[masura])
        faza = (t % bataie) / bataie
        v = 0.0
        for k, f in enumerate(frecvente):
            v += 0.16 * math.sin(2 * math.pi * f * t) + 0.05 * math.sin(2 * math.pi * f * 2 * t + k)
        v += 0.30 * math.sin(2 * math.pi * frecvente[0] / 4 * t)                       # bas
        v += 0.55 * math.sin(2 * math.pi * 55 * t) * math.exp(-faza * 18)              # toba mare
        if (t % (bataie / 2)) / (bataie / 2) < 0.08:                                    # țambal
            v += 0.12 * (rnd.random() * 2 - 1)
        v *= 0.55 + 0.45 * math.sin(2 * math.pi * t / (bataie * 8)) ** 2               # respirație
        cadre += struct.pack("<h", max(-32767, min(32767, int(v * 14000))))
    with wave.open(cale, "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(RATA)
        out.writeframes(bytes(cadre))


dosar = sys.argv[1]
os.makedirs(dosar, exist_ok=True)
for n, (nume, tempo, progresie) in enumerate(PIESE):
    piesa(os.path.join(dosar, nume + ".wav"), tempo, progresie, n)
    print(nume)
