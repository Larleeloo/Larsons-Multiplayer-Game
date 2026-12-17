#!/usr/bin/env python3
"""The air hockey table's sounds, made from nothing but arithmetic.

    assets/sounds/air_hockey/hit.mp3    the puck hit by a mallet: a hard plastic clack
    assets/sounds/air_hockey/rail.mp3   the puck off a rail or a goal's post: a hollow knock
    assets/sounds/air_hockey/goal.mp3   a goal: the puck down the chute, then the score board's chime

Like the rest of the arcade's placeholder sounds (Larson's Game's
tools/sounds/make_placeholders.py, kept in "larsons unfinished game/"),
they are ringing partials and filtered noise, seeded so running this
again makes the same files. Replace any of them with a real recording of
the same name.

    python3 tools/sounds/air_hockey.py            # all three
    python3 tools/sounds/air_hockey.py goal       # just these

Needs Python 3.9+, numpy and ffmpeg (with libmp3lame) on the PATH. Writes
mono 44.1 kHz MP3s (LAME's VBR quality 4), as the other sounds are.
"""

import argparse
import os
import shutil
import subprocess
import sys
import tempfile
import wave
import zlib

import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets", "sounds", "air_hockey")


def t_of(d):
    return np.arange(max(1, int(round(d * SR)))) / SR


def modal(d, partials, attack=0.0008):
    """Ringing partials: (Hz, amplitude, seconds to -60 dB) each."""
    t = t_of(d)
    out = np.zeros_like(t)
    for f, a, dec in partials:
        out += a * np.sin(2 * np.pi * f * t + 0.3) * 10 ** (-3 * t / dec)
    return out * np.clip(t / attack, 0, 1)


def band_noise(rng, d, lo, hi, decay):
    """A burst of noise between lo and hi Hz (shaped in the frequency domain), gone in `decay` seconds."""
    t = t_of(d)
    x = rng.standard_normal(len(t))
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(t), 1 / SR)
    spec *= 1 / (1 + (lo / np.maximum(f, 1)) ** 4) / (1 + (f / hi) ** 4)
    x = np.fft.irfft(spec, len(t))
    return x / (np.max(np.abs(x)) + 1e-12) * 10 ** (-3 * t / decay)


def thump(d, f0, f1, decay):
    """A low knock: a sine falling from f0 to f1 Hz."""
    t = t_of(d)
    f = f1 + (f0 - f1) * np.exp(-t / 0.02)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * 10 ** (-3 * t / decay)


def beep(f, d, attack=0.004, release=0.03):
    """One of the score board's electronic notes: a soft square wave."""
    t = t_of(d)
    x = np.sin(2 * np.pi * f * t) + 0.3 * np.sin(6 * np.pi * f * t) + 0.12 * np.sin(10 * np.pi * f * t)
    e = np.clip(t / attack, 0, 1) * np.clip((d - t) / release, 0, 1)
    return x * e


def place(out, x, at, gain=1.0):
    i = int(round(at * SR))
    m = min(len(x), len(out) - i)
    if m > 0:
        out[i:i + m] += x[:m] * gain
    return out


def norm(x, peak):
    x = x - np.mean(x)
    return x / (np.max(np.abs(x)) + 1e-12) * peak


def fade(x, fout=0.01):
    x = x.copy()
    n = min(len(x), int(fout * SR))
    x[len(x) - n:] *= np.linspace(1, 0, n)
    return x


def hit(rng):
    d = 0.12
    x = modal(d, [(760, 0.25, 0.04), (1240, 0.55, 0.035), (2180, 1.0, 0.03), (3420, 0.6, 0.022),
                  (5150, 0.3, 0.015)])
    x += 0.9 * band_noise(rng, d, 2200, 9000, 0.004)
    return fade(norm(x, 0.85))


def rail(rng):
    d = 0.17
    x = 0.6 * thump(d, 190, 140, 0.06)
    x += modal(d, [(610, 1.0, 0.07), (1330, 0.55, 0.05), (2270, 0.35, 0.03), (3600, 0.18, 0.02)])
    x += 0.5 * band_noise(rng, d, 1000, 5000, 0.006)
    return fade(norm(x, 0.75))


def goal(rng):
    out = np.zeros(int(0.86 * SR))
    # the puck drops into the goal's slot and rattles down the chute
    clunk = 0.8 * thump(0.2, 150, 105, 0.09) + modal(0.2, [(420, 1.0, 0.08), (980, 0.5, 0.05), (1730, 0.2, 0.03)])
    clunk += 0.4 * band_noise(rng, 0.2, 600, 4000, 0.008)
    place(out, clunk, 0.0)
    knock = modal(0.06, [(1500, 1.0, 0.02), (2600, 0.5, 0.015)]) + 0.3 * band_noise(rng, 0.06, 1500, 6000, 0.004)
    place(out, knock, 0.07, 0.35)
    place(out, knock, 0.12, 0.2)
    # the score board's chime: up a major arpeggio, the last note held
    for i, (f, d) in enumerate(((1318.5, 0.085), (1661.2, 0.085), (1975.5, 0.3))):
        place(out, beep(f, d), 0.18 + i * 0.095, 0.34)
    place(out, beep(2637.0, 0.3, release=0.12), 0.37, 0.08)
    return fade(norm(out, 0.8), 0.03)


SOUNDS = {"hit": hit, "rail": rail, "goal": goal}


def write_mp3(x, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    pcm = np.clip(np.round(x * 32767), -32768, 32767).astype("<i2")
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "s.wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", wav, "-map_metadata", "-1",
                        "-fflags", "+bitexact", "-flags:a", "+bitexact", "-id3v2_version", "0",
                        "-codec:a", "libmp3lame", "-q:a", "4", path], check=True)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("names", nargs="*", help="only these: " + ", ".join(SOUNDS))
    ap.add_argument("--out", default=OUT, help="where to write them (default: assets/sounds/air_hockey)")
    a = ap.parse_args()
    if shutil.which("ffmpeg") is None:
        sys.exit("ffmpeg is needed (with libmp3lame) to write MP3s")
    for name in a.names or list(SOUNDS):
        if name not in SOUNDS:
            sys.exit(f"no sound called {name}: " + ", ".join(SOUNDS))
        x = SOUNDS[name](np.random.default_rng(zlib.crc32(("air_hockey/" + name).encode())))
        write_mp3(x, os.path.join(a.out, name + ".mp3"))
        print(f"air_hockey/{name}.mp3  {len(x) / SR:.2f} s")


if __name__ == "__main__":
    main()
