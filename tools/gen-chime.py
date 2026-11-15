#!/usr/bin/env python3
"""Generates Framy's notification chime (original, no licence question): two soft sine notes, E6 then A6.

Run from the repo root: python3 tools/gen-chime.py   (needs ffmpeg for the OGG step)
"""
import math, os, struct, subprocess, tempfile, wave

RATE = 44100
NOTES = [(1318.5, 0.140), (1760.0, 0.140)]  # E6, A6
GAP, ATTACK, PEAK = 0.030, 0.008, 0.35
OUT = "app/src/main/res/raw/framy_chime.ogg"


def note(freq, dur):
    n = int(RATE * dur)
    for i in range(n):
        t = i / RATE
        env = min(1.0, t / ATTACK) * math.exp(-5.0 * t / dur)
        # a quiet octave overtone makes it sound like a bell, not a beep
        yield PEAK * env * (math.sin(2 * math.pi * freq * t) + 0.25 * math.sin(4 * math.pi * freq * t)) / 1.25


samples = []
for i, (f, d) in enumerate(NOTES):
    if i: samples += [0.0] * int(RATE * GAP)
    samples += list(note(f, d * 3))  # let each note ring past its slot

with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
    path = tmp.name
with wave.open(path, "wb") as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
    w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, s)) * 32767)) for s in samples))
os.makedirs(os.path.dirname(OUT), exist_ok=True)
subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", path, "-c:a", "libvorbis", "-q:a", "4", OUT], check=True)
os.remove(path)
print(OUT, os.path.getsize(OUT), "bytes")
