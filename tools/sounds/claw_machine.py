#!/usr/bin/env python3
"""The claw machine's sounds, made from nothing but arithmetic.

    assets/sounds/claw_machine/start.mp3    a play paid for: tokens dropping in, a little tune
    assets/sounds/claw_machine/move.mp3     the carriage moved by the joystick: a short motor whirr
    assets/sounds/claw_machine/drop.mp3     the claw dropped: a click as it opens, the motor going down
    assets/sounds/claw_machine/grab.mp3     the claw closing: a solenoid's clack and its fingers' rattle
    assets/sounds/claw_machine/lift.mp3     the claw going up: the motor, rising
    assets/sounds/claw_machine/release.mp3  the claw letting go over the chute: a click and a soft thump
    assets/sounds/claw_machine/win.mp3      a plush won: a thump down the chute, then a fanfare
    assets/sounds/claw_machine/golden.mp3   a big prize won (the alien, the golden bear): a longer fanfare
    assets/sounds/claw_machine/slip.mp3     a plush slipping from the claw: a soft thump, a falling "aww"
    assets/sounds/claw_machine/tick.mp3     one of the last seconds to aim: a short beep

Like the air hockey table's (tools/sounds/air_hockey.py), they are ringing partials, motors and filtered
noise, seeded so running this again makes the same files. Replace any of them with a real recording of the
same name.

    python3 tools/sounds/claw_machine.py            # all of them
    python3 tools/sounds/claw_machine.py win tick   # just these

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
from air_hockey import SR, t_of, modal, band_noise, thump, beep, place, norm, fade, write_mp3  # noqa: E402

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets", "sounds", "claw_machine")


def motor(rng, d, f0, f1, attack=0.03, release=0.05):
    """A small geared motor: a buzz whose pitch goes from f0 to f1 Hz, its gears' rattle on top."""
    t = t_of(d)
    f = f0 + (f1 - f0) * np.clip(t / d, 0, 1)
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = 0.6 * np.sin(ph) + 0.3 * np.sin(2 * ph + 0.4) + 0.18 * np.sign(np.sin(3 * ph)) * 0.5
    x += 0.25 * band_noise(rng, d, 1800, 6000, 10.0) * (0.6 + 0.4 * np.sin(ph * 4))
    e = np.clip(t / attack, 0, 1) * np.clip((d - t) / release, 0, 1)
    return x * e


def click(rng, gain=1.0):
    """A solenoid's click."""
    x = modal(0.05, [(1900, 1.0, 0.012), (3300, 0.6, 0.009), (5200, 0.3, 0.006)])
    x += 0.6 * band_noise(rng, 0.05, 2500, 9000, 0.003)
    return x * gain


def soft(rng, d=0.18):
    """A plush landing: a soft, low thump."""
    x = thump(d, 140, 70, 0.07) + 0.25 * band_noise(rng, d, 150, 1200, 0.03)
    return x


def start(rng):
    out = np.zeros(int(0.95 * SR))
    # tokens dropping in
    for i, at in enumerate((0.0, 0.07, 0.12)):
        coin = modal(0.18, [(2400 + 90 * i, 1.0, 0.09), (3870, 0.6, 0.07), (5600, 0.35, 0.05)])
        coin += 0.4 * band_noise(rng, 0.18, 3000, 10000, 0.006)
        place(out, coin, at, 0.45 - 0.08 * i)
    # the machine's little tune: up and down a major arpeggio
    notes = ((784.0, 0.09), (987.8, 0.09), (1174.7, 0.09), (1568.0, 0.24))
    for i, (f, d) in enumerate(notes):
        place(out, beep(f, d), 0.26 + i * 0.1, 0.32)
    return fade(norm(out, 0.8), 0.03)


def move(rng):
    x = motor(rng, 0.26, 230, 245, attack=0.02, release=0.06)
    return fade(norm(x, 0.55))


def drop(rng):
    out = np.zeros(int(1.0 * SR))
    place(out, click(rng), 0.0, 0.8)
    place(out, motor(rng, 0.9, 260, 190, attack=0.06, release=0.15), 0.08, 0.7)
    return fade(norm(out, 0.7), 0.04)


def grab(rng):
    out = np.zeros(int(0.5 * SR))
    clack = modal(0.12, [(820, 1.0, 0.05), (1500, 0.6, 0.04), (2900, 0.4, 0.02)])
    clack += 0.5 * band_noise(rng, 0.12, 1200, 6000, 0.01)
    place(out, clack, 0.0, 0.9)
    # its fingers rattling shut
    for i in range(5):
        tick_ = modal(0.03, [(3100 + 140 * i, 1.0, 0.01)]) + 0.3 * band_noise(rng, 0.03, 3000, 9000, 0.004)
        place(out, tick_, 0.06 + 0.045 * i, 0.3 * (1 - i / 6))
    return fade(norm(out, 0.75), 0.03)


def lift(rng):
    x = motor(rng, 1.1, 185, 255, attack=0.08, release=0.12)
    return fade(norm(x, 0.65), 0.05)


def release(rng):
    out = np.zeros(int(0.6 * SR))
    place(out, click(rng), 0.0, 0.8)
    place(out, soft(rng), 0.25, 0.7)
    return fade(norm(out, 0.65), 0.03)


def fanfare(notes, start_at, length, gain=0.34):
    out = np.zeros(int(length * SR))
    at = start_at
    for f, d in notes:
        place(out, beep(f, d, release=min(0.08, d / 3)), at, gain)
        place(out, beep(f * 2, d, release=min(0.08, d / 3)), at, gain * 0.18)
        at += d * 0.92
    return out


def win(rng):
    out = np.zeros(int(1.35 * SR))
    place(out, soft(rng, 0.22), 0.0, 0.9)
    place(out, soft(rng, 0.15), 0.12, 0.4)
    tune = ((1046.5, 0.1), (1318.5, 0.1), (1568.0, 0.1), (2093.0, 0.12), (1568.0, 0.1), (2093.0, 0.45))
    out += fanfare(tune, 0.28, 1.35)
    return fade(norm(out, 0.82), 0.05)


def golden(rng):
    out = np.zeros(int(2.3 * SR))
    place(out, soft(rng, 0.25), 0.0, 0.9)
    tune = ((784.0, 0.11), (1046.5, 0.11), (1318.5, 0.11), (1568.0, 0.11), (2093.0, 0.2),
            (1760.0, 0.11), (2093.0, 0.11), (2637.0, 0.7))
    out += fanfare(tune, 0.25, 2.3)
    # a shimmer over the last note
    for i in range(9):
        sparkle = modal(0.25, [(4200 + 370 * (i % 4), 1.0, 0.12)])
        place(out, sparkle, 1.15 + 0.08 * i, 0.12)
    return fade(norm(out, 0.85), 0.08)


def slip(rng):
    out = np.zeros(int(0.95 * SR))
    place(out, soft(rng, 0.2), 0.0, 0.8)
    # a falling "aww": two soft notes sliding down
    t = t_of(0.6)
    f = 660 * 2 ** (-np.clip(t / 0.6, 0, 1) * 0.42)
    ph = 2 * np.pi * np.cumsum(f) / SR
    aww = (np.sin(ph) + 0.25 * np.sin(2 * ph)) * np.clip(t / 0.03, 0, 1) * np.clip((0.6 - t) / 0.2, 0, 1)
    place(out, aww, 0.25, 0.3)
    return fade(norm(out, 0.65), 0.04)


def tick(rng):
    return fade(norm(beep(1760.0, 0.07, release=0.02), 0.5))


SOUNDS = {"start": start, "move": move, "drop": drop, "grab": grab, "lift": lift, "release": release,
          "win": win, "golden": golden, "slip": slip, "tick": tick}


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("names", nargs="*", help="only these: " + ", ".join(SOUNDS))
    ap.add_argument("--out", default=OUT, help="where to write them (default: assets/sounds/claw_machine)")
    a = ap.parse_args()
    if shutil.which("ffmpeg") is None:
        sys.exit("ffmpeg is needed (with libmp3lame) to write MP3s")
    for name in a.names or list(SOUNDS):
        if name not in SOUNDS:
            sys.exit(f"no sound called {name}: " + ", ".join(SOUNDS))
        x = SOUNDS[name](np.random.default_rng(zlib.crc32(("claw_machine/" + name).encode())))
        write_mp3(x, os.path.join(a.out, name + ".mp3"))
        print(f"claw_machine/{name}.mp3  {len(x) / SR:.2f} s")


if __name__ == "__main__":
    main()
