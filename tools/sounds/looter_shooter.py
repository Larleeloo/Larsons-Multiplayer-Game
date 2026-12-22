#!/usr/bin/env python3
"""The looter-shooter's sounds while it is being made, from nothing but arithmetic.

    assets/sounds/looter_shooter/shot_light.mp3  the light test gun: a dry crack, a little body, a short tail
    assets/sounds/looter_shooter/shot_heavy.mp3  the heavy one: a harder crack, a deep thud, a long tail
    assets/sounds/looter_shooter/shove.mp3       a shove: air pushed, and a thud
    assets/sounds/looter_shooter/dash.mp3        a dash in the air: a rush of air
    assets/sounds/looter_shooter/slide.mp3       a slide: cloth and shoes over stone
    assets/sounds/looter_shooter/climb.mp3       pulling oneself up: hands on the edge, a scuff
    assets/sounds/looter_shooter/change.mp3      the other gun in hand: cloth, a clack
    assets/sounds/looter_shooter/hit.mp3         a shot that hits: a small dull tick
    assets/sounds/looter_shooter/hit_head.mp3    ... in the head: a bright one
    assets/sounds/looter_shooter/down.mp3        ... for the last time: two notes, falling
    assets/sounds/looter_shooter/hurt.mp3        being hit: a low knock, a hum

Stand-ins, like the other games' (tools/sounds/claw_machine.py): the game's own sounds come when it is
finished. Seeded, so running this again makes the same files. Replace any of them with a real recording of the
same name.

    python3 tools/sounds/looter_shooter.py                 # all of them
    python3 tools/sounds/looter_shooter.py dash shot_heavy # just these

Needs Python 3.9+, numpy and ffmpeg (with libmp3lame) on the PATH. Writes mono 44.1 kHz MP3s (LAME's VBR
quality 4), as the other sounds are.
"""

import argparse
import os
import shutil
import sys
import zlib

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from air_hockey import SR, t_of, modal, band_noise, thump, place, norm, fade, write_mp3  # noqa: E402

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets", "sounds", "looter_shooter")


def rush(rng, d, lo0, hi0, lo1, hi1, peak):
    """Air going by: noise whose band slides from (lo0, hi0) to (lo1, hi1) Hz, loudest at `peak` of the way."""
    n = len(t_of(d))
    size, step = 1024, 256
    window = np.hanning(size)
    out = np.zeros(n + size)
    f = np.fft.rfftfreq(size, 1 / SR)
    x = rng.standard_normal(n + size)
    for i in range(0, n, step):
        k = i / n
        lo, hi = lo0 + (lo1 - lo0) * k, hi0 + (hi1 - hi0) * k
        spec = np.fft.rfft(x[i:i + size] * window) / (1 + (lo / np.maximum(f, 1)) ** 4) / (1 + (f / hi) ** 4)
        out[i:i + size] += np.fft.irfft(spec, size) * window
    out = out[:n]
    k = np.linspace(0, 1, n)
    e = np.where(k < peak, k / peak, (1 - k) / (1 - peak))
    return out / (np.max(np.abs(out)) + 1e-12) * np.sin(np.pi / 2 * np.clip(e, 0, 1)) ** 2


def squash(x, hard):
    """Pressed together, as a loud thing is on its way into a microphone."""
    return np.tanh(x * hard) / np.tanh(hard)


def tail(rng, d, lo, hi, decay, late=0.012):
    """The room answering: noise that swells for a moment and dies away."""
    x = band_noise(rng, d, lo, hi, decay)
    return x * np.clip(t_of(d) / late, 0, 1)


def shot_light(rng):
    d = 0.34
    out = np.zeros(int(d * SR))
    place(out, band_noise(rng, 0.05, 900, 9000, 0.022), 0.0, 1.0)
    place(out, thump(0.12, 210, 95, 0.09), 0.0, 0.85)
    place(out, modal(0.05, [(1650, 0.5, 0.02), (2900, 0.3, 0.014)]), 0.004, 0.5)
    place(out, tail(rng, d - 0.01, 250, 2600, 0.30), 0.008, 0.30)
    return fade(norm(squash(out, 1.8), 0.72), 0.05)


def shot_heavy(rng):
    d = 1.15
    out = np.zeros(int(d * SR))
    place(out, band_noise(rng, 0.09, 600, 10000, 0.035), 0.0, 1.0)
    place(out, thump(0.40, 170, 48, 0.32), 0.0, 1.25)
    place(out, modal(0.10, [(820, 0.5, 0.05), (1900, 0.35, 0.03)]), 0.003, 0.5)
    place(out, tail(rng, 1.10, 120, 1700, 0.95, 0.03), 0.015, 0.42)
    place(out, tail(rng, 0.70, 300, 1300, 0.60, 0.05), 0.21, 0.13)
    # (the bolt, once the shot has died down)
    for i, (at, f) in enumerate(((0.52, 1500), (0.60, 1150), (0.78, 1300), (0.86, 1750))):
        place(out, modal(0.05, [(f, 1.0, 0.03), (f * 1.9, 0.6, 0.02)]) + 0.5 * band_noise(rng, 0.05, 1500, 7000, 0.012), at, 0.07)
    return fade(norm(squash(out, 2.4), 0.85), 0.08)


def shove(rng):
    d = 0.42
    out = np.zeros(int(d * SR))
    place(out, rush(rng, 0.34, 150, 900, 90, 500, 0.30), 0.0, 0.9)
    place(out, thump(0.24, 130, 55, 0.18), 0.035, 0.9)
    return fade(norm(out, 0.80), 0.05)


def dash(rng):
    return fade(norm(rush(rng, 0.38, 500, 2600, 220, 1300, 0.22), 0.62), 0.05)


def slide(rng):
    d = 0.95
    x = rush(rng, d, 350, 2600, 260, 1500, 0.10)
    grain = np.abs(band_noise(rng, d, 5, 38, 30.0))
    return fade(norm(x * (0.55 + 0.8 * grain), 0.55), 0.10)


def climb(rng):
    d = 0.55
    out = np.zeros(int(d * SR))
    for i, at in enumerate((0.0, 0.045)):
        place(out, thump(0.10, 190 - 20 * i, 95, 0.06) + 0.45 * band_noise(rng, 0.10, 500, 3000, 0.03), at, 0.8)
    place(out, rush(rng, 0.36, 400, 2200, 300, 1400, 0.4), 0.14, 0.42)
    return fade(norm(out, 0.62), 0.05)


def change(rng):
    d = 0.42
    out = np.zeros(int(d * SR))
    place(out, rush(rng, 0.20, 500, 3200, 400, 2200, 0.5), 0.0, 0.35)
    for at, f, g in ((0.20, 1250, 0.7), (0.27, 1750, 0.9)):
        place(out, modal(0.07, [(f, 1.0, 0.035), (f * 1.62, 0.6, 0.025), (f * 2.7, 0.3, 0.015)]) + 0.5 * band_noise(rng, 0.07, 1500, 8000, 0.008), at, g)
    return fade(norm(out, 0.55), 0.03)


def hit(rng):
    x = modal(0.07, [(880, 1.0, 0.045), (1420, 0.5, 0.03), (2300, 0.25, 0.02)]) + 0.35 * band_noise(rng, 0.07, 1200, 6000, 0.006)
    return fade(norm(x, 0.60))


def hit_head(rng):
    x = modal(0.24, [(1975, 1.0, 0.20), (2960, 0.6, 0.15), (4440, 0.28, 0.09), (880, 0.4, 0.05)]) + 0.3 * band_noise(rng, 0.24, 2000, 9000, 0.006)
    return fade(norm(x, 0.62), 0.03)


def down(rng):
    out = np.zeros(int(0.42 * SR))
    for at, f, g in ((0.0, 1175, 0.8), (0.075, 784, 1.0)):
        place(out, modal(0.32, [(f, 1.0, 0.26), (f * 2, 0.35, 0.16), (f * 3, 0.14, 0.09)], attack=0.002), at, g)
    place(out, thump(0.20, 120, 60, 0.15), 0.0, 0.5)
    return fade(norm(out, 0.66), 0.05)


def hurt(rng):
    out = np.zeros(int(0.46 * SR))
    place(out, thump(0.30, 150, 62, 0.24), 0.0, 1.0)
    place(out, band_noise(rng, 0.10, 200, 1600, 0.04), 0.0, 0.55)
    place(out, modal(0.44, [(233, 0.5, 0.40), (247, 0.5, 0.40)], attack=0.01), 0.01, 0.35)
    return fade(norm(squash(out, 1.6), 0.78), 0.06)


SOUNDS = {f.__name__: f for f in (shot_light, shot_heavy, shove, dash, slide, climb, change, hit, hit_head, down, hurt)}


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("names", nargs="*", help="which to make (all by default): " + ", ".join(SOUNDS))
    args = ap.parse_args()
    if shutil.which("ffmpeg") is None:
        sys.exit("needs ffmpeg on the PATH")
    unknown = [n for n in args.names if n not in SOUNDS]
    if unknown:
        sys.exit("no such sound: " + ", ".join(unknown))
    os.makedirs(OUT, exist_ok=True)
    for name in args.names or SOUNDS:
        rng = np.random.default_rng(zlib.crc32(name.encode()))
        x = SOUNDS[name](rng)
        path = os.path.normpath(os.path.join(OUT, name + ".mp3"))
        write_mp3(x, path)
        print(f"{path}: {len(x) / SR:.2f} s")


if __name__ == "__main__":
    main()
