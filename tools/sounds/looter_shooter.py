#!/usr/bin/env python3
"""The looter-shooter's sounds while it is being made, from nothing but arithmetic.

    assets/sounds/looter_shooter/pistol.mp3       a pistol: a dry crack, some body, a short tail
    assets/sounds/looter_shooter/shotgun.mp3      a shotgun: a boom, a long tail, and the pump
    assets/sounds/looter_shooter/reload.mp3       a reload begun: cloth, the catch, something slid out
    assets/sounds/looter_shooter/loaded.mp3       ... and done: something pushed home, a clack
    assets/sounds/looter_shooter/empty.mp3        no ammo left: a dry click
    assets/sounds/looter_shooter/shove.mp3        a shove: air pushed, and a thud
    assets/sounds/looter_shooter/dash.mp3         a dash in the air: a rush of air
    assets/sounds/looter_shooter/slide.mp3        a slide: cloth and shoes over stone
    assets/sounds/looter_shooter/climb.mp3        pulling oneself up: hands on the edge, a scuff
    assets/sounds/looter_shooter/change.mp3       another gun in hand: cloth, a clack
    assets/sounds/looter_shooter/hit.mp3          a shot that hits: a small dull tick
    assets/sounds/looter_shooter/hit_head.mp3     ... in the head: a bright one
    assets/sounds/looter_shooter/down.mp3         ... for the last time: two notes, falling
    assets/sounds/looter_shooter/hurt.mp3         being hit: a low knock, a hum
    assets/sounds/looter_shooter/rise.mp3         a monster comes up out of the ground: earth moving
    assets/sounds/looter_shooter/zombie.mp3       a zombie about to strike or throw: a groan
    assets/sounds/looter_shooter/ghost.mp3        a ghost about to throw: thin voices, air
    assets/sounds/looter_shooter/take.mp3         a gun picked up: a clack, a small chime
    assets/sounds/looter_shooter/coins.mp3        ammo and coins come in: a few coins
    assets/sounds/looter_shooter/ammo.mp3         a box of ammo opened: its catch, cartridges by the handful
    assets/sounds/looter_shooter/wave.mp3         more monsters are coming: a low horn
    assets/sounds/looter_shooter/clear.mp3        a room is cleared: three notes, rising
    assets/sounds/looter_shooter/door.mp3         a door rises: stone on stone, a deep note at the end
    assets/sounds/looter_shooter/shrine.mp3       the shrine rises: soft bells
    assets/sounds/looter_shooter/tick.mp3         a second before a door takes everyone along
    assets/sounds/looter_shooter/go.mp3           ... and it does: a rush of air, inward
    assets/sounds/looter_shooter/fall.mp3         you are down: a heavy knock, a note that sinks
    assets/sounds/looter_shooter/friend_down.mp3  a friend is down: two notes, falling, twice
    assets/sounds/looter_shooter/up.mp3           somebody is up again: two notes, rising
    assets/sounds/looter_shooter/over.mp3         the run is over: three slow notes, falling

Stand-ins, like the other games' (tools/sounds/claw_machine.py): the game's own sounds come when it is
finished. Seeded, so running this again makes the same files. Replace any of them with a real recording of the
same name.

    python3 tools/sounds/looter_shooter.py                 # all of them
    python3 tools/sounds/looter_shooter.py dash shotgun    # just these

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


def clack(rng, f, g=1.0):
    """Metal on metal: a gun's own parts."""
    return g * (modal(0.07, [(f, 1.0, 0.035), (f * 1.62, 0.6, 0.025), (f * 2.7, 0.3, 0.015)]) + 0.5 * band_noise(rng, 0.07, 1500, 8000, 0.008))


def bell(f, d, bright=0.35):
    """A soft bell: a note and what rings along with it."""
    return modal(d, [(f, 1.0, d), (f * 2, bright, d * 0.6), (f * 2.76, bright * 0.5, d * 0.35), (f * 5.4, bright * 0.16, d * 0.15)], attack=0.003)


def voice(rng, d, f0, f1, wobble, formants, breath):
    """Something with a throat: a buzz that slides from f0 to f1 Hz and trembles, through a mouth's resonances (Hz, how strong, how wide)."""
    t = t_of(d)
    k = t / d
    f = f0 + (f1 - f0) * k + wobble * np.sin(2 * np.pi * (4.1 * t + 0.6 * np.sin(2 * np.pi * 1.3 * t)))
    phase = np.cumsum(f) / SR
    x = 2 * (phase % 1) - 1 + breath * rng.standard_normal(len(t))
    spec, hz = np.fft.rfft(x), np.fft.rfftfreq(len(t), 1 / SR)
    x = np.fft.irfft(spec * sum(g / (1 + ((hz - c) / w) ** 2) for c, g, w in formants), len(t))
    return x / (np.max(np.abs(x)) + 1e-12)


def swell(x, up, down):
    """Let it come and go: so long to come in and so long to die away, as shares of the whole."""
    k = np.linspace(0, 1, len(x))
    return x * np.sin(np.pi / 2 * np.clip(k / up, 0, 1)) ** 2 * np.sin(np.pi / 2 * np.clip((1 - k) / down, 0, 1)) ** 2


def pistol(rng):
    d = 0.55
    out = np.zeros(int(d * SR))
    place(out, band_noise(rng, 0.06, 800, 9500, 0.026), 0.0, 1.0)
    place(out, thump(0.20, 205, 78, 0.14), 0.0, 1.05)
    place(out, modal(0.06, [(1250, 0.5, 0.03), (2500, 0.3, 0.018)]), 0.003, 0.5)
    place(out, tail(rng, d - 0.01, 200, 2300, 0.46), 0.010, 0.34)
    # (the slide comes back)
    place(out, clack(rng, 2100), 0.075, 0.05)
    return fade(norm(squash(out, 2.0), 0.78), 0.05)


def shotgun(rng):
    d = 1.20
    out = np.zeros(int(d * SR))
    place(out, band_noise(rng, 0.12, 350, 8000, 0.055), 0.0, 1.0)
    place(out, thump(0.45, 150, 42, 0.36), 0.0, 1.35)
    place(out, modal(0.10, [(520, 0.5, 0.06), (1300, 0.35, 0.03)]), 0.003, 0.5)
    place(out, tail(rng, 1.15, 100, 1500, 0.90, 0.03), 0.015, 0.45)
    place(out, tail(rng, 0.70, 260, 1100, 0.60, 0.05), 0.20, 0.13)
    # (the pump, once the shot has died down: back, and forth)
    for at, f in ((0.40, 900), (0.44, 1250), (0.60, 1100), (0.635, 1600)):
        place(out, clack(rng, f), at, 0.085)
    return fade(norm(squash(out, 2.4), 0.86), 0.08)


def reload(rng):
    d = 0.60
    out = np.zeros(int(d * SR))
    place(out, rush(rng, 0.26, 600, 3400, 400, 2400, 0.4), 0.0, 0.30)
    place(out, clack(rng, 1350), 0.16, 0.9)
    place(out, rush(rng, 0.12, 1600, 5200, 900, 3000, 0.3), 0.20, 0.35)
    place(out, thump(0.08, 260, 170, 0.05), 0.31, 0.5)
    place(out, rush(rng, 0.22, 500, 2600, 400, 1900, 0.5), 0.36, 0.22)
    return fade(norm(out, 0.52), 0.05)


def loaded(rng):
    d = 0.34
    out = np.zeros(int(d * SR))
    place(out, thump(0.09, 300, 160, 0.06), 0.0, 0.7)
    place(out, clack(rng, 980), 0.012, 0.8)
    place(out, clack(rng, 1500), 0.150, 0.9)
    place(out, clack(rng, 2050), 0.195, 0.7)
    return fade(norm(out, 0.55), 0.03)


def empty(rng):
    out = np.zeros(int(0.12 * SR))
    place(out, clack(rng, 2350), 0.0, 0.7)
    place(out, clack(rng, 1700), 0.028, 0.5)
    return fade(norm(out, 0.42), 0.02)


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
    place(out, clack(rng, 1250), 0.20, 0.7)
    place(out, clack(rng, 1750), 0.27, 0.9)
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


def rise(rng):
    d = 1.10
    grain = np.abs(band_noise(rng, d, 8, 60, 30.0))
    x = rush(rng, d, 60, 420, 90, 900, 0.35) * (0.35 + 1.1 * grain)
    out = np.zeros(int(d * SR))
    place(out, x, 0.0, 1.0)
    place(out, swell(modal(d, [(46, 1.0, 9.0), (71, 0.5, 9.0)]), 0.3, 0.5), 0.0, 0.5)
    for at in (0.18, 0.41, 0.56, 0.77):
        place(out, thump(0.12, 170, 80, 0.07) + 0.3 * band_noise(rng, 0.12, 400, 2600, 0.03), at, 0.30)
    return fade(norm(out, 0.60), 0.15)


def zombie(rng):
    x = swell(voice(rng, 0.95, 92, 66, 5, ((430, 1.0, 90), (900, 0.55, 130), (2300, 0.12, 300)), 0.35), 0.22, 0.45)
    return fade(norm(squash(x, 1.6), 0.55), 0.05)


def ghost(rng):
    d = 1.05
    t = t_of(d)
    out = np.zeros(len(t))
    for f, g, v in ((620, 1.0, 5.1), (655, 0.8, 4.3), (930, 0.45, 6.0)):
        out += g * np.sin(2 * np.pi * np.cumsum(f * (1 + 0.10 * t / d) + 9 * np.sin(2 * np.pi * v * t)) / SR)
    out = 0.35 * out + 0.9 * rush(rng, d, 500, 1500, 900, 2900, 0.6)[:len(t)]
    return fade(norm(swell(out, 0.45, 0.35), 0.46), 0.08)


def take(rng):
    out = np.zeros(int(0.62 * SR))
    place(out, rush(rng, 0.14, 600, 3600, 500, 2600, 0.5), 0.0, 0.35)
    place(out, clack(rng, 1150), 0.06, 0.9)
    place(out, clack(rng, 1650), 0.11, 0.6)
    place(out, bell(1318.5, 0.42, 0.2), 0.12, 0.22)
    place(out, bell(1975.5, 0.40, 0.2), 0.18, 0.20)
    return fade(norm(out, 0.58), 0.05)


def coins(rng):
    out = np.zeros(int(0.36 * SR))
    for i, at in enumerate((0.0, 0.055, 0.105, 0.170)):
        f = 3300 + 420 * ((i * 7) % 4)
        place(out, modal(0.18, [(f, 1.0, 0.14), (f * 1.51, 0.6, 0.09), (f * 2.3, 0.25, 0.05)]), at, 1.0 - 0.17 * i)
    return fade(norm(out, 0.40), 0.04)


def ammo(rng):
    out = np.zeros(int(0.74 * SR))
    place(out, clack(rng, 760), 0.0, 0.8)
    place(out, thump(0.12, 170, 90, 0.07), 0.01, 0.6)
    # (heavier than coins, and more of them)
    for i, at in enumerate((0.10, 0.135, 0.180, 0.205, 0.255, 0.300, 0.355, 0.430)):
        f = 1450 + 210 * ((i * 5) % 7)
        place(out, modal(0.14, [(f, 1.0, 0.055), (f * 1.83, 0.55, 0.035), (f * 3.1, 0.25, 0.02)]), at, 0.55 - 0.045 * i)
    place(out, bell(880.0, 0.45, 0.2), 0.12, 0.20)
    return fade(norm(out, 0.52), 0.05)


def wave(rng):
    d = 1.25
    x = voice(rng, d, 98, 98, 0.6, ((220, 1.0, 110), (520, 0.5, 160), (1100, 0.10, 260)), 0.05)
    y = voice(rng, d, 146.8, 146.8, 0.8, ((300, 1.0, 120), (620, 0.4, 160)), 0.05)
    return fade(norm(swell(x + 0.6 * y, 0.16, 0.55), 0.55), 0.10)


def clear(rng):
    out = np.zeros(int(1.70 * SR))
    for at, f, g, d in ((0.0, 523.25, 0.8, 0.9), (0.13, 659.25, 0.8, 0.9), (0.26, 783.99, 1.0, 1.4), (0.26, 1046.5, 0.45, 1.3)):
        place(out, bell(f, d), at, g)
    place(out, thump(0.30, 110, 65, 0.22), 0.26, 0.45)
    return fade(norm(out, 0.62), 0.15)


def door(rng):
    d = 1.95
    grain = np.abs(band_noise(rng, 1.5, 14, 90, 60.0))
    out = np.zeros(int(d * SR))
    place(out, rush(rng, 1.5, 70, 600, 120, 1100, 0.6) * (0.4 + 1.0 * grain), 0.0, 0.9)
    place(out, swell(modal(1.5, [(41, 1.0, 20.0), (62, 0.5, 20.0)]), 0.25, 0.25), 0.0, 0.55)
    # (it stands)
    place(out, thump(0.45, 95, 38, 0.36), 1.46, 1.2)
    place(out, band_noise(rng, 0.20, 150, 1800, 0.07), 1.46, 0.5)
    return fade(norm(squash(out, 1.3), 0.70), 0.12)


def shrine(rng):
    out = np.zeros(int(2.60 * SR))
    for i, (at, f) in enumerate(((0.0, 392.0), (0.22, 587.33), (0.44, 783.99), (0.70, 987.77), (0.98, 1174.7))):
        place(out, bell(f, 1.6, 0.25), at, 0.75 - 0.08 * i)
    place(out, swell(rush(rng, 2.2, 1800, 5200, 2600, 7600, 0.5), 0.5, 0.5), 0.1, 0.10)
    return fade(norm(out, 0.55), 0.3)


def tick(rng):
    return fade(norm(bell(880, 0.16, 0.2) + 0.2 * band_noise(rng, 0.16, 1500, 6000, 0.005), 0.42), 0.03)


def go(rng):
    d = 0.95
    out = np.zeros(int(d * SR))
    place(out, rush(rng, 0.80, 160, 700, 700, 5200, 0.80), 0.0, 1.0)
    place(out, thump(0.24, 120, 45, 0.20), 0.66, 0.9)
    return fade(norm(out, 0.64), 0.10)


def fall(rng):
    d = 1.30
    t = t_of(d)
    out = np.zeros(len(t))
    place(out, thump(0.45, 120, 38, 0.36), 0.0, 1.3)
    place(out, band_noise(rng, 0.14, 150, 1500, 0.06), 0.0, 0.5)
    f = 196 * 2 ** (-7 / 12 * np.clip(t / 0.9, 0, 1))
    out += 0.42 * swell(np.sin(2 * np.pi * np.cumsum(f) / SR) + 0.3 * np.sin(4 * np.pi * np.cumsum(f) / SR), 0.08, 0.6)
    return fade(norm(squash(out, 1.4), 0.76), 0.12)


def friend_down(rng):
    out = np.zeros(int(0.95 * SR))
    for at in (0.0, 0.34):
        place(out, bell(698.46, 0.34, 0.45), at, 0.9)
        place(out, bell(554.37, 0.50, 0.45), at + 0.13, 1.0)
    return fade(norm(out, 0.58), 0.10)


def up(rng):
    out = np.zeros(int(0.90 * SR))
    place(out, bell(587.33, 0.45, 0.3), 0.0, 0.8)
    place(out, bell(880.0, 0.75, 0.3), 0.13, 1.0)
    return fade(norm(out, 0.56), 0.10)


def over(rng):
    out = np.zeros(int(3.0 * SR))
    for at, f, d in ((0.0, 392.0, 1.2), (0.55, 311.13, 1.2), (1.10, 233.08, 1.9)):
        place(out, bell(f, d, 0.3) + 0.5 * bell(f / 2, d, 0.2), at, 1.0)
        place(out, thump(0.40, 90, 42, 0.32), at, 0.6)
    return fade(norm(out, 0.66), 0.3)


SOUNDS = {f.__name__: f for f in (pistol, shotgun, reload, loaded, empty, shove, dash, slide, climb, change, hit, hit_head, down, hurt,
                                  rise, zombie, ghost, take, coins, ammo, wave, clear, door, shrine, tick, go, fall, friend_down, up, over)}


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
