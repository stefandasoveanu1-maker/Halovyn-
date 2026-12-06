# Generează o piesă de probă: 20 de secunde, ton de 440 Hz, mono, 16 biți, 22050 Hz.
import math
import struct
import sys
import wave

rate = 22050
seconds = 20
with wave.open(sys.argv[1], "wb") as out:
    out.setnchannels(1)
    out.setsampwidth(2)
    out.setframerate(rate)
    frames = bytearray()
    for i in range(rate * seconds):
        frames += struct.pack("<h", int(8000 * math.sin(2 * math.pi * 440 * i / rate)))
    out.writeframes(bytes(frames))
