#!/usr/bin/env python3
"""The pinball tables' sounds, made from nothing but arithmetic.

    assets/sounds/pinball/flipper.mp3     a flipper flipped: the coil's thwack
    assets/sounds/pinball/sling.mp3       a slingshot kicking the ball: a snap of rubber and a click
    assets/sounds/pinball/bumper.mp3      a pop bumper hit: a pop and its bell
    assets/sounds/pinball/target.mp3      a drop target knocked down: a clack and a chime
    assets/sounds/pinball/standup.mp3     a standup target hit: a tick and a blip
    assets/sounds/pinball/lane.mp3        a lane rolled through: two quick notes up
    assets/sounds/pinball/saucer.mp3      the saucer taking the ball: a clunk
    assets/sounds/pinball/kick.mp3        the saucer kicking the ball out: the coil's thwack, louder
    assets/sounds/pinball/drain.mp3       the ball down the drain: a falling "wah"
    assets/sounds/pinball/launch.mp3      the plunger launching the ball: the spring's thunk
    assets/sounds/pinball/bank.mp3        all three drop targets down: three notes up
    assets/sounds/pinball/lit.mp3         something lit (the lock, the extra ball, the multiplier): a sparkle
    assets/sounds/pinball/lock.mp3        a ball locked: a deep clunk, a motif
    assets/sounds/pinball/multiball.mp3   multiball: a siren rising into a fanfare
    assets/sounds/pinball/jackpot.mp3     the jackpot: a big fanfare and a shimmer
    assets/sounds/pinball/extra_ball.mp3  an extra ball (and shoot again): a fanfare
    assets/sounds/pinball/saved.mp3       the ball saved: a quick bloop up
    assets/sounds/pinball/skill_shot.mp3  the skill shot: a sweep up and a ding
    assets/sounds/pinball/nudge.mp3       the table nudged: a dull thud
    assets/sounds/pinball/warning.mp3     the tilt's warning: a buzzer, twice
    assets/sounds/pinball/tilt.mp3        tilt: a long low buzzer, falling
    assets/sounds/pinball/start.mp3       a game started: tokens dropping in, a tune
    assets/sounds/pinball/ball_over.mp3   a ball over: three notes down
    assets/sounds/pinball/bonus.mp3       a step of the bonus counted: a short blip
    assets/sounds/pinball/game_over.mp3   the game over: a tune winding down

Like the air hockey table's (tools/sounds/air_hockey.py) and the claw machine's, they are ringing partials,
thumps and filtered noise, seeded so running this again makes the same files. Replace any of them with a real
recording of the same name.

    python3 tools/sounds/pinball.py                 # all of them
    python3 tools/sounds/pinball.py bumper jackpot  # just these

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

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets", "sounds", "pinball")


def coil(rng, gain=1.0, low=150):
    """A solenoid firing: a low thwack, the plunger's click on top."""
    x = thump(0.14, low, low * 0.5, 0.045)
    x += 0.55 * modal(0.14, [(420, 1.0, 0.03), (980, 0.5, 0.02), (2300, 0.35, 0.012)])
    x += 0.45 * band_noise(rng, 0.14, 900, 7000, 0.008)
    return x * gain


def slide(f0, f1, d, harm=0.25):
    """A tone sliding from f0 to f1 Hz over d seconds."""
    t = t_of(d)
    f = f0 * (f1 / f0) ** np.clip(t / d, 0, 1)
    ph = 2 * np.pi * np.cumsum(f) / SR
    return (np.sin(ph) + harm * np.sin(2 * ph)) * np.clip(t / 0.01, 0, 1) * np.clip((d - t) / 0.05, 0, 1)


def tune(notes, start_at, length, gain=0.32, octave=0.2):
    out = np.zeros(int(length * SR))
    at = start_at
    for f, d in notes:
        place(out, beep(f, d, release=min(0.08, d / 3)), at, gain)
        place(out, beep(f * 2, d, release=min(0.08, d / 3)), at, gain * octave)
        at += d * 0.95
    return out


def buzzer(d, f=110.0):
    """A harsh buzz (a square wave, a little filtered)."""
    t = t_of(d)
    x = np.sign(np.sin(2 * np.pi * f * t)) * 0.5 + 0.3 * np.sin(2 * np.pi * f * 3 * t)
    return x * np.clip(t / 0.01, 0, 1) * np.clip((d - t) / 0.04, 0, 1)


def flipper(rng):
    return fade(norm(coil(rng), 0.7), 0.02)


def sling(rng):
    out = np.zeros(int(0.2 * SR))
    snap = modal(0.12, [(640, 1.0, 0.025), (1350, 0.7, 0.018), (3100, 0.4, 0.01)])
    snap += 0.6 * band_noise(rng, 0.12, 1500, 9000, 0.006)
    place(out, coil(rng, 0.7, 180), 0.0, 1.0)
    place(out, snap, 0.004, 0.8)
    return fade(norm(out, 0.72), 0.02)


def bumper(rng):
    out = np.zeros(int(0.42 * SR))
    place(out, thump(0.12, 130, 60, 0.04), 0.0, 1.0)
    place(out, 0.6 * band_noise(rng, 0.08, 700, 6000, 0.01), 0.0, 1.0)
    # its bell
    bell = modal(0.4, [(1046.5, 1.0, 0.16), (2093.0, 0.45, 0.1), (3140.0, 0.25, 0.06)])
    place(out, bell, 0.01, 0.55)
    return fade(norm(out, 0.78), 0.04)


def target(rng):
    out = np.zeros(int(0.35 * SR))
    clack = modal(0.1, [(760, 1.0, 0.03), (1700, 0.6, 0.02)]) + 0.5 * band_noise(rng, 0.1, 1200, 7000, 0.006)
    place(out, clack, 0.0, 0.9)
    place(out, modal(0.3, [(1568.0, 1.0, 0.1), (3136.0, 0.3, 0.06)]), 0.03, 0.4)
    return fade(norm(out, 0.7), 0.03)


def standup(rng):
    out = np.zeros(int(0.25 * SR))
    place(out, modal(0.06, [(2200, 1.0, 0.012)]) + 0.3 * band_noise(rng, 0.06, 2000, 8000, 0.004), 0.0, 0.8)
    place(out, beep(1318.5, 0.08, release=0.03), 0.03, 0.35)
    return fade(norm(out, 0.6), 0.02)


def lane(rng):
    out = np.zeros(int(0.22 * SR))
    place(out, beep(1318.5, 0.06, release=0.02), 0.0, 0.4)
    place(out, beep(1760.0, 0.09, release=0.03), 0.06, 0.4)
    return fade(norm(out, 0.5), 0.02)


def saucer(rng):
    out = np.zeros(int(0.4 * SR))
    place(out, thump(0.2, 110, 55, 0.07), 0.0, 1.0)
    place(out, 0.35 * band_noise(rng, 0.2, 200, 1800, 0.04), 0.0, 1.0)
    place(out, modal(0.3, [(523.3, 1.0, 0.12), (784.0, 0.5, 0.1)]), 0.05, 0.35)
    return fade(norm(out, 0.7), 0.04)


def kick(rng):
    return fade(norm(coil(rng, 1.0, 120), 0.82), 0.02)


def drain(rng):
    out = np.zeros(int(0.85 * SR))
    place(out, thump(0.15, 90, 50, 0.06), 0.0, 0.7)
    place(out, slide(620, 190, 0.7), 0.08, 0.32)
    return fade(norm(out, 0.62), 0.06)


def launch(rng):
    out = np.zeros(int(0.45 * SR))
    place(out, coil(rng, 0.9, 95), 0.0, 1.0)
    # the spring's ring as it comes to rest
    t = t_of(0.35)
    ring = np.sin(2 * np.pi * 240 * t + 0.8 * np.sin(2 * np.pi * 37 * t)) * np.exp(-t / 0.08)
    place(out, ring, 0.02, 0.4)
    return fade(norm(out, 0.75), 0.04)


def bank(rng):
    out = tune(((1046.5, 0.08), (1318.5, 0.08), (1568.0, 0.18)), 0.0, 0.42, 0.36)
    return fade(norm(out, 0.66), 0.04)


def lit(rng):
    out = np.zeros(int(0.5 * SR))
    for i, f in enumerate((2093.0, 2637.0, 3136.0)):
        place(out, modal(0.3, [(f, 1.0, 0.09)]), 0.06 * i, 0.3)
    return fade(norm(out, 0.55), 0.05)


def lock(rng):
    out = np.zeros(int(0.9 * SR))
    place(out, thump(0.25, 90, 45, 0.09), 0.0, 1.0)
    out += tune(((784.0, 0.1), (659.3, 0.1), (784.0, 0.1), (1046.5, 0.3)), 0.12, 0.9, 0.3)
    return fade(norm(out, 0.75), 0.06)


def multiball(rng):
    out = np.zeros(int(1.9 * SR))
    # a siren, rising twice
    for i in range(2):
        place(out, slide(400, 1300, 0.32, 0.35), 0.34 * i, 0.3)
    out += tune(((1046.5, 0.1), (1318.5, 0.1), (1568.0, 0.1), (2093.0, 0.1), (1568.0, 0.1), (2093.0, 0.1),
                 (2637.0, 0.45)), 0.72, 1.9, 0.32)
    return fade(norm(out, 0.85), 0.08)


def jackpot(rng):
    out = np.zeros(int(2.3 * SR))
    place(out, thump(0.3, 80, 40, 0.1), 0.0, 0.8)
    out += tune(((784.0, 0.1), (1046.5, 0.1), (1318.5, 0.1), (1568.0, 0.1), (2093.0, 0.18), (1760.0, 0.1),
                 (2093.0, 0.1), (2637.0, 0.75)), 0.1, 2.3, 0.34)
    for i in range(10):
        place(out, modal(0.25, [(4200 + 330 * (i % 5), 1.0, 0.12)]), 1.0 + 0.07 * i, 0.12)
    return fade(norm(out, 0.88), 0.08)


def extra_ball(rng):
    out = tune(((1046.5, 0.12), (1046.5, 0.12), (1568.0, 0.12), (2093.0, 0.42)), 0.0, 1.05, 0.34)
    return fade(norm(out, 0.8), 0.06)


def saved(rng):
    out = np.zeros(int(0.45 * SR))
    place(out, slide(500, 1500, 0.22, 0.2), 0.0, 0.35)
    place(out, beep(1568.0, 0.12, release=0.05), 0.2, 0.3)
    return fade(norm(out, 0.62), 0.04)


def skill_shot(rng):
    out = np.zeros(int(0.95 * SR))
    place(out, slide(300, 2400, 0.4, 0.3), 0.0, 0.3)
    place(out, modal(0.5, [(2637.0, 1.0, 0.18), (5274.0, 0.3, 0.1)]), 0.4, 0.5)
    return fade(norm(out, 0.78), 0.06)


def nudge(rng):
    out = thump(0.16, 75, 45, 0.05) + 0.3 * band_noise(rng, 0.16, 100, 900, 0.03)
    return fade(norm(out, 0.6), 0.02)


def warning(rng):
    out = np.zeros(int(0.55 * SR))
    for i in range(2):
        place(out, buzzer(0.16, 220.0), 0.24 * i, 0.4)
    return fade(norm(out, 0.6), 0.03)


def tilt(rng):
    out = np.zeros(int(1.25 * SR))
    place(out, buzzer(0.7, 98.0), 0.0, 0.5)
    place(out, slide(330, 110, 0.9, 0.4), 0.25, 0.25)
    return fade(norm(out, 0.72), 0.08)


def start(rng):
    out = np.zeros(int(1.3 * SR))
    for i, at in enumerate((0.0, 0.06, 0.11, 0.17, 0.22)):
        coin = modal(0.18, [(2400 + 80 * i, 1.0, 0.09), (3870, 0.6, 0.07), (5600, 0.35, 0.05)])
        coin += 0.4 * band_noise(rng, 0.18, 3000, 10000, 0.006)
        place(out, coin, at, 0.4 - 0.05 * i)
    out += tune(((523.3, 0.1), (659.3, 0.1), (784.0, 0.1), (1046.5, 0.1), (784.0, 0.1), (1046.5, 0.35)),
                0.38, 1.3, 0.3)
    return fade(norm(out, 0.8), 0.06)


def ball_over(rng):
    out = tune(((784.0, 0.14), (659.3, 0.14), (523.3, 0.36)), 0.0, 0.75, 0.32)
    return fade(norm(out, 0.62), 0.06)


def bonus(rng):
    return fade(norm(beep(1975.5, 0.045, release=0.015), 0.4))


def game_over(rng):
    out = tune(((784.0, 0.16), (740.0, 0.16), (698.5, 0.16), (659.3, 0.16), (523.3, 0.6)), 0.0, 1.5, 0.32)
    out += tune(((392.0, 0.16), (370.0, 0.16), (349.2, 0.16), (329.6, 0.16), (261.6, 0.6)), 0.0, 1.5, 0.18, 0)
    return fade(norm(out, 0.72), 0.1)


SOUNDS = {"flipper": flipper, "sling": sling, "bumper": bumper, "target": target, "standup": standup,
          "lane": lane, "saucer": saucer, "kick": kick, "drain": drain, "launch": launch, "bank": bank, "lit": lit,
          "lock": lock, "multiball": multiball, "jackpot": jackpot, "extra_ball": extra_ball, "saved": saved,
          "skill_shot": skill_shot, "nudge": nudge, "warning": warning, "tilt": tilt, "start": start,
          "ball_over": ball_over, "bonus": bonus, "game_over": game_over}


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("names", nargs="*", help="only these: " + ", ".join(SOUNDS))
    ap.add_argument("--out", default=OUT, help="where to write them (default: assets/sounds/pinball)")
    a = ap.parse_args()
    if shutil.which("ffmpeg") is None:
        sys.exit("ffmpeg is needed (with libmp3lame) to write MP3s")
    for name in a.names or list(SOUNDS):
        if name not in SOUNDS:
            sys.exit(f"no sound called {name}: " + ", ".join(SOUNDS))
        x = SOUNDS[name](np.random.default_rng(zlib.crc32(("pinball/" + name).encode())))
        write_mp3(x, os.path.join(a.out, name + ".mp3"))
        print(f"pinball/{name}.mp3  {len(x) / SR:.2f} s")


if __name__ == "__main__":
    main()
