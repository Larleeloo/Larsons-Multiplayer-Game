#!/usr/bin/env python3
"""The looter-shooter's sounds, from nothing but arithmetic (matter.py says how things sound).

Nothing is recorded: a shot is the wave of its blast, the hot gas after it, the iron that moves and what is about; a zombie is a throat;
a door is stone that rubs on stone. They are made dry: the room they are heard in answers them in the game (audio/Echo). Seeded, so
running this again makes the same files. Replace any of them with a real recording of the same name; what has a number at its end is the
same thing again, and each time one of them is heard (audio/SoundPack.takes).

    python3 tools/sounds/looter_shooter.py                 # all of them, to assets/sounds/looter_shooter/
    python3 tools/sounds/looter_shooter.py dash shotgun    # just these
    python3 tools/sounds/looter_shooter.py --to /tmp/x     # somewhere else
    python3 tools/sounds/looter_shooter.py --list          # what there is, how often and how loud

Needs Python 3.9+, numpy and ffmpeg (with libmp3lame) on the PATH. Writes 44.1 kHz MP3s, one channel each but for the two rooms' air.
"""

import argparse
import os
import shutil
import subprocess
import sys
import tempfile
import wave
import zlib
from concurrent.futures import ProcessPoolExecutor

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from matter import *  # noqa: E402,F403

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets", "sounds", "looter_shooter")

#: name: (what makes it, how many of it, how loud in dB, whether it goes round)
SOUNDS = {}


def sound(takes=1, db=-17.0, name=None, loops=False):
    def add(f):
        SOUNDS[name or f.__name__] = (f, takes, db, loops)
        return f
    return add


# ------------------------------------------------------------------------------------------------ guns


def shot(rng, d, long, start, lasts, gas, deep, roar, hard):
    """A shot, close by: the wave of its blast (`long` until it turns, s), hot gas (as loud as `start`, gone after `lasts`, `gas` of it), a
    knock (`deep`: from Hz, to Hz, how long, how strong), all of it more than a microphone can take (`hard`), and what is about it
    answering (`roar`: how strong, how long, how loud its high notes are)."""
    out = np.zeros(count(d))
    t = t_of(0.05)
    blast = (1 - t / long) * np.exp(-1.1 * t / long)
    # (it is up at once, and off the ground it comes a second time)
    place(out, shaped(blast, (20, -14), (60, 0), (9000, 0), (20000, -6)), 0, 1.5)
    place(out, low(blast, 3000), 0.0031 * rng.uniform(0.9, 1.15), -0.45)
    m = min(d, 1.0)
    burns = painted(rng, m, lambda f, s: dying(f, s, start, lasts), 256)
    # it comes in gusts, and not smoothly
    place(out, burns * (1 + 0.35 * np.clip(drift(rng, m, 70), -1.5, 1.5)), 0, gas)
    place(out, knock(deep[0] * rng.uniform(0.95, 1.05), *deep[1:3]), 0, deep[3])
    out = squash(out, hard)
    strong, stays, bright = roar
    about = painted(rng, d - 0.02, lambda f, s: dying(f, s, ((60, -8), (250, 0), (900, -1), (3000, bright), (9000, bright - 14)),
                                                      ((60, stays), (500, stays * 0.95), (2500, stays * 0.7), (9000, stays * 0.4))), 512)
    place(out, about * np.clip(t_of(d - 0.02) / 0.02, 0, 1), 0.012, strong)
    return out


def shine(rng, d, hz, strong):
    """What glows in a gun rings when it is used: glass, very softly."""
    return ring(d, [(hz * m * rng.uniform(0.995, 1.005), strong * a, d * l) for m, a, l in
                    ((1, 1.0, 1.0), (1.503, 0.6, 0.8), (2.31, 0.5, 0.6), (3.27, 0.25, 0.45), (4.6, 0.12, 0.3))], 0.004, rng)


def clack(rng, deep, hard=1.0, heavy=0.5, stuff="iron"):
    """Two parts of a gun meet: iron on iron, held by hands and by one another, so that none of it rings for long, and the weight behind it."""
    x = np.zeros(count(0.12))
    place(x, struck(rng, stuff, deep, 15000, 56, longer=0.11, hard=hard, tilt=-0.6), 0, 1.0)
    place(x, struck(rng, stuff, deep * 1.7, deep * 9, 6, longer=0.26, hard=hard), 0, 0.22)
    # (it does not meet all at once)
    for at, g in ((0.0, 1.0), (rng.uniform(0.003, 0.006), 0.6), (rng.uniform(0.008, 0.014), 0.4)):
        place(x, tap(rng, 3300 * hard * rng.uniform(0.8, 1.25), 1.2, 0.013), at, 0.8 * g)
    place(x, tap(rng, 1300, 0.9, 0.026), 0.001, 0.4)
    place(x, tap(rng, deep * 0.42, 0.7, 0.038), 0, heavy)
    return x


def scrape(rng, d, lo, hi, grit=0.6):
    """Iron slides in its groove."""
    x = painted(rng, d, lambda f, t: over(f, (lo / 3, -40), (lo, -3), ((lo * hi) ** 0.5, 0), (hi, -4), (hi * 2.5, -40)), 512)
    x *= 1 + grit * np.clip(drift(rng, d, 130), -1.2, 1.6)
    k = np.linspace(0, 1, len(x))
    return unit(x) * np.sin(np.pi * k ** 0.7) ** 0.8


@sound(4, -11)
def pistol(rng, k):
    x = shot(rng, 1.3, 0.0016, ((40, -14), (110, 1), (650, 0), (2200, -5), (6000, -7), (12000, -7), (20000, -19)),
             ((60, 0.42), (300, 0.53), (1500, 0.20), (6000, 0.14), (16000, 0.085)), 1.85, (187, 60, 0.19, 0.40), (0.32, 1.6, -3.5), 2.0)
    # its bolt, back and home, and the glass
    place(x, clack(rng, 640, 1.0, 0.2), 0.026, 0.03)
    place(x, clack(rng, 810, 1.0, 0.3), 0.079 * rng.uniform(0.95, 1.05), 0.045)
    place(x, shine(rng, 0.7, 1870, 0.0022), 0.010)
    return fade(x, 0, 0.3)


@sound(4, -9)
def shotgun(rng, k):
    x = shot(rng, 1.7, 0.0024, ((30, -10), (75, 4), (420, 1), (1600, -6), (5000, -1.5), (11000, -12), (20000, -24)),
             ((40, 0.75), (120, 0.61), (400, 0.60), (1500, 0.30), (6000, 0.19), (16000, 0.115)), 1.33, (150, 41, 0.36, 1.2), (0.52, 1.5, -5.4), 2.7)
    place(x, shine(rng, 0.9, 1240, 0.002), 0.015)
    return fade(x, 0, 0.35)


#: How long after its start a pump is all the way back, or home
ARRIVES = 0.09


@sound(2, -20)
def pump(rng, k):
    x = np.zeros(count(0.34))
    place(x, tap(rng, 1500, 1.0, 0.02), 0.0, 0.25)
    place(x, scrape(rng, ARRIVES, 700, 4200), 0.003, 0.30)
    place(x, clack(rng, 430, 0.9, 0.8), ARRIVES, 0.9)
    place(x, clack(rng, 760, 1.2, 0.3), ARRIVES + 0.013, 0.5)
    # (what was in it leaves)
    place(x, struck(rng, "brass", 2400, 11000, 8, longer=0.3), ARRIVES + 0.028, 0.16)
    return fade(x, 0, 0.05)


@sound(2, -19)
def pump_shut(rng, k):
    x = np.zeros(count(0.36))
    place(x, scrape(rng, ARRIVES, 900, 5200), 0.0, 0.28)
    place(x, clack(rng, 520, 1.0, 1.0), ARRIVES, 1.0)
    place(x, clack(rng, 1050, 1.4, 0.2), ARRIVES + 0.017, 0.6)
    place(x, struck(rng, "wood", 210, 1500, 14, longer=0.35), ARRIVES + 0.001, 0.35)
    return fade(x, 0, 0.05)


@sound(1, -24)
def empty(rng, k):
    x = np.zeros(count(0.22))
    place(x, clack(rng, 1150, 1.5, 0.2), 0.0, 0.45)
    place(x, clack(rng, 860, 1.4, 0.35), 0.041, 1.0)
    return fade(x, 0, 0.04)


def cloth(rng, d, strong=1.0):
    """Sleeves and leather."""
    x = painted(rng, d, lambda f, t: over(f, (90, -30), (300, -8), (900, 0), (3500, -6), (9000, -22), (16000, -44)), 1024)
    return strong * unit(x * np.clip(0.55 + drift(rng, d, 9, 0.5), 0, 2) * np.sin(np.pi * np.linspace(0, 1, len(x)) ** 0.8))


@sound(2, -23, name="reload")
def reload_(rng, k):
    # the catch, the spent glass slides out and is gone
    x = np.zeros(count(0.42))
    place(x, cloth(rng, 0.30), 0.0, 0.14)
    place(x, clack(rng, 980, 1.3, 0.4), 0.035, 0.8)
    place(x, scrape(rng, 0.10, 1600, 7000, 0.4), 0.055, 0.20)
    place(x, struck(rng, "glass", 1850, 9000, 16, longer=0.20, tilt=1), 0.105, 0.20)
    place(x, clack(rng, 700, 1.0, 0.5), 0.145, 0.35)
    return fade(x, 0, 0.08)


@sound(3, -22)
def fills(rng, k):
    # a full glass pushed home till it catches
    x = np.zeros(count(0.55))
    place(x, scrape(rng, 0.09, 1300, 6000, 0.4), 0.0, 0.24)
    place(x, struck(rng, "glass", 1500, 8000, 16, longer=0.22, tilt=1), 0.055, 0.20)
    place(x, clack(rng, 560, 1.0, 1.0), 0.092, 1.0)
    place(x, clack(rng, 1240, 1.5, 0.2), 0.112, 0.4)
    # it lights up
    place(x, painted(rng, 0.40, lambda f, t: over(f, (700, -30), (2200, -6), (3600, 0), (6000, -8), (12000, -30)) - 26 * t / 0.4, 512), 0.10, 0.035)
    place(x, shine(rng, 0.45, 1480, 0.012), 0.10)
    return fade(x, 0, 0.12)


@sound(2, -20)
def loaded(rng, k):
    # the bolt let go: home
    x = np.zeros(count(0.30))
    place(x, tap(rng, 2400, 0.9, 0.012), 0.0, 0.35)
    place(x, scrape(rng, 0.05, 1100, 6000), 0.004, 0.22)
    place(x, clack(rng, 600, 1.2, 0.8), 0.052, 1.0)
    place(x, clack(rng, 1500, 1.5, 0.1), 0.064, 0.5)
    return fade(x, 0, 0.05)


@sound(4, -23)
def shell_in(rng, k):
    # a shell pushed past its spring
    x = np.zeros(count(0.34))
    place(x, scrape(rng, 0.075, 900, 4600, 0.5), 0.0, 0.26)
    place(x, struck(rng, "brass", 1900, 8000, 8, longer=0.22), 0.022, 0.20)
    place(x, clack(rng, 780, 1.1, 0.6), 0.078, 1.0)
    place(x, struck(rng, "wood", 330, 1700, 12, longer=0.35), 0.079, 0.35)
    place(x, clack(rng, 1700, 1.5, 0.1), 0.098, 0.35)
    return fade(x, 0, 0.05)


@sound(2, -23)
def change(rng, k):
    # one gun away, another up: leather, buckles, a hand on walnut
    x = np.zeros(count(0.48))
    place(x, cloth(rng, 0.36), 0.0, 0.50)
    for at, g in ((0.07, 0.25), (0.19, 0.45), (0.27, 0.8)):
        place(x, clack(rng, rng.uniform(700, 1300), 1.0, 0.5), at * rng.uniform(0.9, 1.1), g * 0.6)
    place(x, struck(rng, "wood", 260, 1500, 14, longer=0.4), 0.275, 0.45)
    return fade(x, 0, 0.08)


def bounces(rng, first, less, times):
    """When something small that has fallen meets the floor, and how hard."""
    at, gap, g = 0.0, first, 1.0
    out = []
    for _ in range(times):
        out.append((at, g))
        at += gap * rng.uniform(0.9, 1.1)
        gap *= less
        g *= less * rng.uniform(0.75, 1.0)
    return out


@sound(4, -25)
def case(rng, k):
    # a small brass case on stone: a tube no longer than a fingertip, so its notes are high
    x = np.zeros(count(0.80))
    own = notes(rng, rng.uniform(4300, 5300), 15000, 10)
    for at, g in bounces(rng, 0.135, 0.70, 9):
        place(x, struck(rng, "brass", own, longer=0.55, tilt=1.0), at, g)
        place(x, tap(rng, 5200, 1.1, 0.006), at, 0.9 * g)
        place(x, tap(rng, 1900, 0.8, 0.009), at, 0.25 * g)
    return fade(x, 0, 0.1)


@sound(3, -25)
def shell(rng, k):
    # a large one: brass at one end, paper at the other
    x = np.zeros(count(0.70))
    ring_, tube = notes(rng, rng.uniform(2300, 2800), 13000, 14), notes(rng, rng.uniform(640, 780), 2900, 10)
    for at, g in bounces(rng, 0.150, 0.64, 7):
        place(x, struck(rng, "brass", ring_, longer=0.22, tilt=1), at, 0.7 * g)
        place(x, struck(rng, "wood", tube, longer=0.45), at, 0.6 * g)
        place(x, tap(rng, 3800, 1.1, 0.010), at, 0.6 * g)
    return fade(x, 0, 0.1)


# ------------------------------------------------------------------------------------------------ steps


def foot(rng, heel, wide, lasts, bright, deep, weight, gap, sole, scuff, d=0.34):
    """A boot comes down: its heel (a knock about `heel` Hz, `wide` octaves, gone after `lasts`, `bright` of it three times as high, with
    `weight` behind it at `deep` Hz), after `gap` its `sole`, and the scuff (Hz, how strong) between them. Leather gives: it does not
    come down at once."""
    x = np.zeros(count(d))

    def q(a):
        return a * rng.uniform(0.85, 1.18)

    def meets(at, g, hz):
        place(x, tap(rng, q(hz), wide, lasts), at, g)
        place(x, tap(rng, q(hz * 3.3), 0.9, lasts * 0.55), at + 0.001, g * bright)
        place(x, tap(rng, q(deep), 0.6, 0.05), at, g * weight)
        for _ in range(3):
            place(x, tap(rng, q(hz * 1.6), 1.0, lasts * 0.6), at + rng.uniform(0.002, 0.016), g * 0.4)

    meets(0, 1, heel)
    meets(q(gap), sole * rng.uniform(0.8, 1.2), heel * 1.35)
    hz, strong = scuff
    s = painted(rng, 0.22, lambda f, t: over(f, (hz * 0.1, -30), (hz * 0.4, -6), (hz, 0), (hz * 2.4, -7), (17000, -34)), 256)
    k = np.linspace(0, 1, len(s))
    place(x, s * np.interp(k, (0, 0.15, 0.35, 0.6, 1), (0, 0.8, 1, 0.35, 0)) * (1 + 0.6 * np.clip(drift(rng, 0.22, 60), -1.2, 1.6)), 0.006, strong)
    return x


def grit(rng, d, rate, lo, hi, long=0.006):
    """Small hard things that move under something."""
    return crumbs(rng, d, rate, lambda r: tap(r, r.uniform(lo, hi), 0.5, r.uniform(0.4, 1.4) * long))


@sound(6, -21)
def step_stone(rng, k):
    x = foot(rng, 320, 0.4, 0.046, 0.8, 88, 1.7, 0.058, 0.45, (1800, 0.05))
    place(x, grit(rng, 0.14, ((0, 160), (0.14, 20)), 2500, 8000), 0.004, 0.05)
    return fade(x, 0, 0.06)


@sound(6, -22)
def step_earth(rng, k):
    x = foot(rng, 150, 0.8, 0.070, 0.12, 75, 1.2, 0.070, 0.60, (850, 0.12))
    place(x, grit(rng, 0.20, ((0, 420), (0.05, 260), (0.2, 20)), 500, 2600, 0.009), 0.004, 0.14)
    return fade(x, 0, 0.06)


@sound(6, -21)
def step_wood(rng, k):
    x = foot(rng, 215, 0.4, 0.052, 0.45, 95, 1.3, 0.062, 0.50, (1500, 0.04))
    place(x, struck(rng, "wood", rng.uniform(105, 130), 1100, 16, longer=0.8, tilt=2), 0.001, 0.8)
    if k % 3 == 2:
        place(x, creak(rng, 0.16, ((0, 90), (1, 140)), struck(rng, "wood", 420, 2600, 10), 0.1, ((0, 0), (0.4, 1), (1, 0))), 0.05, 0.05)
    return fade(x, 0, 0.06)


def splash(rng, d, hz):
    """Water pushed aside: it is up in a moment, but not at once."""
    x = gust(rng, d, (0, hz * 0.7), (0.3, hz * 1.3), (1, hz), wide=1.75, peak=min(0.6, 0.08 / d))
    return x * (1 + 0.5 * np.clip(drift(rng, d, 29), -1.4, 1.7))


@sound(5, -21)
def step_water(rng, k):
    x = np.zeros(count(0.85))
    place(x, foot(rng, 190, 0.33, 0.05, 0.15, 88, 1.6, 0.05, 0.4, (900, 0.02)), 0, 0.31)
    for at, g in ((0.0, 1.0), (rng.uniform(0.08, 0.15), 0.7)):
        place(x, splash(rng, 0.40 * rng.uniform(0.85, 1.2), 940), at, g * 0.5)
    # what falls back takes air along, each drop its own bubble
    for _ in range(32):
        place(x, drop(rng, 360 * 7.1 ** rng.uniform(), 0.046 * rng.uniform(0.5, 1.6), 1 + 0.30 * rng.uniform(0.3, 1.7)), 0.59 * rng.uniform(0.03, 1) ** 1.3, 0.59 * rng.uniform(0.15, 1) ** 1.5)
    return fade(x, 0, 0.18)


@sound(5, -23)
def drags(rng, k):
    # the dead do not lift their feet
    d = rng.uniform(0.30, 0.40)
    x = np.zeros(count(d + 0.30))
    hz = rng.uniform(850, 1150)
    place(x, gust(rng, d, (0, hz), (0.6, hz * 1.3), (1, hz * 0.8), wide=1.55, peak=0.6) * (1 + 0.17 * np.clip(drift(rng, d, 19), -1.4, 1.7)), 0, 0.35)
    place(x, gust(rng, d, (0, 200), (1, 140), wide=0.8, peak=0.7), 0, 0.17)
    place(x, foot(rng, 120, 0.33, 0.05, 0.28, 88, 2.0, 0.05, 0.4, (1100, 0.04)), d * 0.9, 0.76)
    return fade(x, 0.02, 0.10)


# ------------------------------------------------------------------------------------------------ what one does


def gust(rng, d, *way, wide=1.0, peak=0.5):
    """Air pushed aside: a band of noise, `wide` octaves, whose middle goes along `way` (points (share, Hz)), loudest at `peak` of it."""
    x = painted(rng, d, lambda f, t: -4.3 * np.minimum(16, (np.log2(np.maximum(f, 20) / 2 ** curve(t / d, *[(a, np.log2(b)) for a, b in way])) / wide) ** 2), 1024)
    k = np.linspace(0, 1, len(x))
    return unit(x) * np.sin(np.pi / 2 * np.where(k < peak, k / peak, (1 - k) / (1 - peak))) ** 2


@sound(3, -20)
def dash(rng, k):
    x = np.zeros(count(0.55))
    place(x, gust(rng, 0.42, (0, 260), (0.35, 900), (1, 380), wide=1.3, peak=0.28), 0, 1.0)
    place(x, gust(rng, 0.34, (0, 900), (0.3, 3200), (1, 1300), wide=0.9, peak=0.25), 0.01, 0.35)
    place(x, cloth(rng, 0.30), 0.01, 0.35)
    place(x, tap(rng, 85, 0.6, 0.09), 0, 0.6)
    return fade(x, 0.005, 0.1)


@sound(2, -21)
def slide(rng, k):
    # boot and cloth over stone
    d = 0.95
    x = gust(rng, d, (0, 3000), (1, 1300), wide=1.5, peak=0.20) * (1 + 0.13 * np.clip(drift(rng, d, 11), -1.4, 1.7))
    deep = unit(painted(rng, d, lambda f, t: over(f, (40, -30), (110, -3), (185, 0), (550, -14), (8000, -50)), 2048))
    x = x + 0.17 * deep * np.interp(np.linspace(0, 1, len(x)), (0, 0.14, 0.6, 1), (0, 1, 0.7, 0))
    place(x, cloth(rng, d), 0, 0.30)
    return fade(x, 0.02, 0.15)


@sound(2, -22)
def climb(rng, k):
    # hands on the edge, cloth over it, a knee
    x = np.zeros(count(0.80))
    for at, g in ((0.0, 1.0), (0.055, 0.7)):
        place(x, tap(rng, rng.uniform(700, 950), 1.0, 0.045), at, g)
        place(x, tap(rng, 170, 0.7, 0.06), at, 0.8 * g)
    place(x, cloth(rng, 0.55), 0.08, 0.7)
    place(x, grit(rng, 0.5, ((0, 140), (0.5, 40)), 1800, 7000), 0.03, 0.12)
    place(x, foot(rng, 190, 0.6, 0.06, 0.4, 85, 1.5, 0.06, 0.4, (1500, 0.1)), 0.42, 0.8)
    return fade(x, 0, 0.12)


@sound(3, -17)
def shove(rng, k):
    # an arm goes out, and what it meets
    x = np.zeros(count(0.60))
    place(x, gust(rng, 0.26, (0, 300), (0.6, 1100), (1, 500), wide=1.2, peak=0.6), 0, 0.55)
    place(x, cloth(rng, 0.24), 0, 0.35)
    place(x, knock(120, 62, 0.16), 0.10, 1.1)
    place(x, tap(rng, 420, 1.1, 0.07), 0.10, 1.0)
    place(x, gust(rng, 0.40, (0, 500), (1, 160), wide=1.2, peak=0.08), 0.105, 0.5)
    return fade(squash(x, 1.5), 0.003, 0.12)


@sound(3, -15)
def hurt(rng, k):
    # a blow one takes oneself: heard through one's own bones
    x = np.zeros(count(0.55))
    place(x, knock(120, 50, 0.20), 0, 0.9)
    place(x, tap(rng, 240, 1.1, 0.085), 0, 1.2)
    place(x, tap(rng, 900, 1.1, 0.045), 0.001, 0.9)
    place(x, tap(rng, 3000, 1.0, 0.018), 0.002, 0.45)
    place(x, tap(rng, 160, 0.8, 0.08), 0.045, 0.5)
    place(x, cloth(rng, 0.24), 0.01, 0.35)
    # (breath knocked out)
    b = throat(rng, 0.28, ((0, 130), (1, 90)), mouth(0.28, (0, "uh", 0.8), (1, "uh", 0.3)), voice=0, breath=1.0, wide=1.3, strength=((0, 0), (0.12, 1), (1, 0)))
    place(x, unit(b), 0.05, 0.22)
    return fade(squash(x, 1.7), 0, 0.15)


@sound(1, -14)
def fall(rng, k):
    # one is down: the floor, and the world going away
    d = 2.6
    x = np.zeros(count(d))
    place(x, knock(120, 40, 0.42), 0, 1.5)
    place(x, tap(rng, 260, 1.1, 0.12), 0, 1.0)
    place(x, cloth(rng, 0.4), 0.0, 0.5)
    place(x, knock(80, 38, 0.30), 0.16, 0.7)
    place(x, tap(rng, 420, 1.0, 0.06), 0.165, 0.4)
    away = painted(rng, 2.2, lambda f, t: over(f, (40, -6), (120, 0), (300, -8), (1200, -26), (6000, -50)) - 26 * t / 2.2, 2048)
    place(x, fade(away, 0.25, 1.0), 0.1, 0.35)
    return fade(squash(x, 1.4), 0, 0.8)


@sound(1, -20)
def heart(rng, k):
    x = np.zeros(count(0.60))
    for at, hz, g in ((0.0, 58, 1.0), (0.235, 72, 0.62)):
        place(x, knock(hz * 1.35, hz, 0.15, 0.03), at, g)
        place(x, tap(rng, hz * 2.6, 0.6, 0.06), at, 0.25 * g)
    return fade(low(x, 260), 0.002, 0.15)


@sound(2, -26)
def jump(rng, k):
    x = np.zeros(count(0.40))
    place(x, cloth(rng, 0.32), 0, 1.0)
    place(x, tap(rng, 150, 0.8, 0.05), 0.01, 0.30)
    return fade(x, 0.002, 0.1)


@sound(3, -18)
def land(rng, k):
    # both feet, the knees give, and all that hangs on one
    x = np.zeros(count(0.55))
    place(x, tap(rng, 80, 0.6, 0.11), 0, 1.0)
    place(x, tap(rng, 210, 0.8, 0.05), 0.002, 0.7)
    place(x, tap(rng, 190, 0.8, 0.05), rng.uniform(0.018, 0.035), 0.5)
    place(x, cloth(rng, 0.40), 0.01, 0.32)
    place(x, clack(rng, rng.uniform(700, 900), 1.2, 0.3), rng.uniform(0.05, 0.08), 0.07)
    return fade(x, 0, 0.15)


@sound(3, -19)
def body(rng, k):
    # one of the dead lies down for good: rags, and all the bones in them
    x = np.zeros(count(0.8))
    for at, g in ((0.0, 1.0), (rng.uniform(0.10, 0.16), 0.55), (rng.uniform(0.22, 0.30), 0.25)):
        place(x, tap(rng, rng.uniform(85, 110), 0.7, 0.13), at, g)
        place(x, tap(rng, rng.uniform(240, 330), 0.9, 0.06), at, 0.7 * g)
        for _ in range(3):
            place(x, struck(rng, "bone", rng.uniform(420, 900), 5200, 12, longer=0.8), at + rng.uniform(0, 0.06), 0.22 * g)
    place(x, cloth(rng, 0.55), 0, 0.30)
    return fade(x, 0, 0.2)


# ------------------------------------------------------------------------------------------------ what a shot meets


@sound(2, -20)
def hit(rng, k):
    # one's own shot has hit: short and dry, over at once
    x = np.zeros(count(0.14))
    place(x, tap(rng, 2300, 1.0, 0.022), 0, 1.0)
    place(x, struck(rng, "bone", 1250, 7000, 24, longer=0.4), 0, 0.5)
    place(x, tap(rng, 330, 0.8, 0.040), 0, 0.7)
    place(x, tap(rng, 3600, 0.8, 0.012), 0.012, 0.5)
    return fade(x, 0, 0.03)


@sound(2, -18)
def hit_head(rng, k):
    # ... in the head: a crack, and something bright behind it
    x = np.zeros(count(0.40))
    place(x, tap(rng, 2600, 1.2, 0.030), 0, 1.0)
    place(x, struck(rng, "bone", 700, 8000, 34, longer=0.6), 0, 0.8)
    place(x, tap(rng, 260, 0.8, 0.06), 0, 0.9)
    for at in (0.013, 0.027):
        place(x, struck(rng, "bone", rng.uniform(1100, 1700), 8500, 20, longer=0.4), at, 0.5)
    place(x, ring(0.35, [(2637, 0.5, 0.26), (3951, 0.35, 0.20), (5326, 0.2, 0.14)], 0.001), 0.004, 0.06)
    return fade(x, 0, 0.12)


@sound(2, -17)
def down(rng, k):
    # ... for the last time: something heavy lets go, dust and a breath
    x = np.zeros(count(0.95))
    place(x, knock(115, 47, 0.32), 0, 1.3)
    place(x, tap(rng, 520, 1.1, 0.06), 0, 0.8)
    place(x, struck(rng, "bone", 700, 5000, 14, longer=0.9), 0.012, 0.5)
    place(x, gust(rng, 0.75, (0, 1400), (1, 260), wide=1.2, peak=0.10), 0.02, 0.35)
    place(x, ring(0.9, [(220, 0.6, 0.8), (329.6, 0.35, 0.7), (440, 0.15, 0.5)], 0.02), 0.02, 0.20)
    return fade(squash(x, 1.3), 0, 0.3)


@sound(4, -19)
def struck_rags(rng, k):
    # a shot goes into old cloth, dry flesh and bone
    x = np.zeros(count(0.42))
    place(x, tap(rng, rng.uniform(300, 420), 1.1, 0.075), 0, 1.0)
    place(x, tap(rng, 120, 0.7, 0.08), 0, 0.9)
    place(x, tap(rng, 1500, 1.2, 0.030), 0, 0.7)
    if k % 2:
        place(x, struck(rng, "bone", rng.uniform(700, 1000), 6500, 26, longer=0.5), 0.004, 0.5)
    place(x, tap(rng, 260, 0.9, 0.05), rng.uniform(0.03, 0.05), 0.35)
    place(x, gust(rng, 0.30, (0, 2200), (1, 600), wide=1.3, peak=0.12), 0.006, 0.30)
    return fade(x, 0, 0.12)


@sound(3, -20)
def torn(rng, k):
    # ... into a ghost: cold air torn open, and closing
    x = np.zeros(count(0.60))
    g = gust(rng, 0.40, (0, 5600), (0.3, 2300), (1, 800), wide=1.1, peak=0.05)
    place(x, g * (1 + 0.6 * np.clip(drift(rng, 0.40, 85), -1.3, 1.6)), 0, 0.9)
    place(x, tap(rng, 800, 1.1, 0.045), 0, 0.6)
    place(x, gust(rng, 0.50, (0, 700), (1, 3800), wide=0.9, peak=0.55), 0.05, 0.40)
    place(x, struck(rng, "glass", rng.uniform(1500, 1900), 12000, 26, longer=0.16), 0.001, 0.22)
    return fade(x, 0, 0.2)


@sound(5, -18)
def into_stone(rng, k):
    x = np.zeros(count(0.75))
    place(x, tap(rng, 3400, 1.5, 0.028), 0, 1.0)
    place(x, struck(rng, "stone", rng.uniform(420, 620), 9000, 24, longer=1.0, hard=1.5), 0, 0.9)
    place(x, tap(rng, 190, 0.7, 0.05), 0, 0.5)
    # chips that fly and fall
    place(x, grit(rng, 0.5, ((0, 500), (0.06, 200), (0.2, 60), (0.5, 12)), 2200, 9000, 0.007), 0.004, 0.22)
    place(x, gust(rng, 0.30, (0, 3800), (1, 1300), wide=1.2, peak=0.06), 0.004, 0.18)
    if k in (1, 3):
        # it glances off, and whines away
        n = count(0.55)
        t = np.arange(n) / SR
        f0 = rng.uniform(2300, 3400)
        f = f0 * (0.42 + 0.58 * np.exp(-t / 0.22)) * (1 + 0.012 * np.sin(2 * np.pi * 47 * t))
        z = (np.sin(2 * np.pi * np.cumsum(f) / SR) + 0.35 * np.sin(4 * np.pi * np.cumsum(f) / SR)) * (0.6 + 0.4 * np.sin(2 * np.pi * np.cumsum(70 * np.exp(-t / 0.4)) / SR))
        z = z * np.exp(-t / 0.13) * np.clip(t / 0.01, 0, 1) + 0.4 * through(rng.standard_normal(n), lambda f_: np.exp(-0.5 * (np.log2(np.maximum(f_, 1) / f0) / 0.25) ** 2)) * np.exp(-t / 0.10)
        place(x, unit(z), 0.004, 0.26)
    return fade(x, 0, 0.2)


@sound(3, -18)
def into_wood(rng, k):
    x = np.zeros(count(0.50))
    place(x, struck(rng, "wood", rng.uniform(150, 190), 2600, 30, longer=0.6, tilt=1), 0, 0.5)
    place(x, tap(rng, 1250, 1.3, 0.034), 0, 1.0)
    place(x, tap(rng, 3400, 0.9, 0.015), 0, 0.5)
    # splinters
    for at in (0.006, 0.017, 0.034):
        place(x, struck(rng, "wood", rng.uniform(900, 1700), 7500, 22, longer=0.35, hard=2.2, tilt=-1), at * rng.uniform(0.8, 1.3), 0.45)
    place(x, crumbs(rng, 0.3, ((0, 260), (0.08, 80), (0.3, 8)), lambda r: tap(r, r.uniform(1200, 5000), 0.6, r.uniform(0.004, 0.012))), 0.006, 0.20)
    return fade(x, 0, 0.12)


@sound(3, -18)
def into_iron(rng, k):
    x = np.zeros(count(1.1))
    own = notes(rng, rng.uniform(520, 760), 9500, 22)
    place(x, struck(rng, "iron", own, longer=rng.uniform(1.0, 1.7), hard=1.4), 0, 0.9)
    place(x, tap(rng, 4200, 1.3, 0.020), 0, 1.0)
    place(x, tap(rng, 300, 0.8, 0.04), 0, 0.5)
    place(x, grit(rng, 0.35, ((0, 220), (0.1, 60), (0.35, 6)), 3500, 11000, 0.004), 0.004, 0.10)
    return fade(x, 0, 0.3)


@sound(3, -19)
def into_earth(rng, k):
    x = np.zeros(count(0.60))
    place(x, tap(rng, 230, 1.2, 0.085), 0, 1.0)
    place(x, tap(rng, 90, 0.7, 0.09), 0, 0.7)
    place(x, tap(rng, 1500, 1.3, 0.030), 0, 0.65)
    # clods that fall back
    place(x, grit(rng, 0.5, ((0, 420), (0.1, 260), (0.25, 110), (0.5, 10)), 600, 3600, 0.010), 0.01, 0.30)
    place(x, gust(rng, 0.35, (0, 1500), (1, 400), wide=1.4, peak=0.08), 0.004, 0.35)
    return fade(x, 0, 0.15)


# ------------------------------------------------------------------------------------------------ the dead


def dead_voice(rng, d, pitch, says, strength, growl=0.28, rough=0.05, double=0.24, press=0.5, breath=1.0, size=1.17, rasp=0.0, hard=1.27):
    """A zombie: folds that do not close any more, others above them that flap along, more breath than voice."""
    x = throat(rng, d, pitch, mouth(d, *says), rough=rough, double=double, press=press, breath=breath, wide=0.6, size=size * rng.uniform(0.96, 1.05), strength=strength)
    x = unit(x * (1 - growl * (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(46 * (1 + 0.25 * drift(rng, d, 6))) / SR))))
    # what is dry in it: air that scrapes past, as loud as the voice is just then
    e = np.sqrt(np.maximum(0, low(x * x, 60, 1)))
    dry = shaped(rng.standard_normal(len(x)), (300, -40), (1200, -12), (2600, 0), (5200, -5), (9000, -16), (16000, -34))
    return squash(x + rasp * e * dry / np.sqrt(np.mean(dry ** 2)), hard)


@sound(7, -19)
def groan(rng, k):
    # it has not seen anybody yet, or is on its way: a rattle that becomes a groan
    d = rng.uniform(1.6, 2.6)
    f = rng.uniform(84, 104)
    up = rng.uniform(1.15, 1.40)
    a = rng.uniform(0.08, 0.22)
    open_, then = [("ah", "oh"), ("uh", "ah"), ("er", "uh"), ("oh", "uh")][k % 4]
    x = dead_voice(rng, d, ((0, 34), (a, 48), (a + 0.09, f * up), (0.5, f * up * rng.uniform(0.92, 1.05)), (0.8, f * 0.86), (1, f * 0.55)),
                   ((0, "mm", 0.2), (a, "er", 0.35), (a + 0.12, "uh", 0.7), (0.55, open_, 0.9), (0.78, then, 0.6), (1, "uh", 0.15)),
                   ((0, 0), (0.05, 0.5), (0.35, 1), (0.7, 0.75), (1, 0)))
    return fade(x, 0.03, 0.25)


@sound(4, -16)
def zombie(rng, k):
    # it strikes: from deep down, up, and out
    d = rng.uniform(0.75, 1.0)
    f = rng.uniform(100, 124)
    x = dead_voice(rng, d, ((0, f * 0.7), (0.22, f * 1.55), (0.5, f * 1.7), (1, f * 0.8)), ((0, "uh", 0.4), (0.25, "ah", 1.0), (0.6, "eh", 0.9), (1, "uh", 0.3)),
                   ((0, 0), (0.16, 0.8), (0.4, 1), (0.7, 0.6), (1, 0)), growl=0.45, rough=0.08, double=0.35, press=0.75, breath=1.1, hard=2.0)
    return fade(x, 0.01, 0.12)


@sound(4, -20)
def grunt(rng, k):
    # it is hit: what air it has is knocked out of it
    d = rng.uniform(0.36, 0.50)
    f = rng.uniform(88, 112)
    x = dead_voice(rng, d, ((0, f * 1.1), (0.2, f * 1.45), (0.5, f * 1.1), (1, f * 0.6)), ((0, "mm", 0.3), (0.18, "ah", 0.9), (0.6, "uh", 0.6), (1, "mm", 0.2)),
                   ((0, 0.1), (0.16, 1), (0.5, 0.6), (1, 0)), growl=0.5, rough=0.13, double=0.4, press=0.6, breath=1.8, rasp=0.05, hard=1.8)
    place(x, tap(rng, 300, 0.9, 0.05), 0, 0.25)
    return fade(x, 0.004, 0.10)


@sound(4, -18)
def zombie_dies(rng, k):
    # the last breath goes out of it, and it falls to embers
    d = rng.uniform(1.7, 2.1)
    f = rng.uniform(98, 118)
    v = dead_voice(rng, d, ((0, f * 1.5), (0.12, f * 1.65), (0.5, f), (0.8, 46), (1, 26)), ((0, "ah", 0.9), (0.3, "uh", 0.8), (0.7, "er", 0.5), (1, "mm", 0.2)),
                   ((0, 0.2), (0.06, 1), (0.4, 0.7), (0.8, 0.35), (1, 0)), growl=0.35, rough=0.07, double=0.3, breath=1.3)
    x = np.zeros(count(d + 0.6))
    place(x, v, 0, 1.0)
    # (it burns away)
    b = painted(rng, 1.5, lambda f_, t: over(f_, (120, -14), (500, -4), (2200, 0), (7000, -9), (15000, -24)) - 18 * t / 1.5, 512)
    place(x, fade(b, 0.5, 0.7), d - 0.9, 0.07)
    place(x, grit(rng, 1.4, ((0, 10), (0.4, 90), (1.4, 10)), 1800, 8000), d - 0.8, 0.09)
    return fade(x, 0.004, 0.4)


SAID = ("ah", "uh", "oh", "oo", "er", "eh", "ee", "ih")


def whispers(rng, d, fast=1.0, size=0.82):
    """One breath, and words in it that nobody knows."""
    says, strong, hisses = [(0, "uh", 0.3)], [(0, 0)], []
    t = 0.06
    while t < d - 0.25:
        long, g = rng.uniform(0.10, 0.19) / fast, rng.uniform(0.55, 1) * np.sin(np.pi * min(1, t / d + 0.12)) ** 0.5
        c = rng.integers(4)
        if c > 0:
            # it begins with a hiss
            n = rng.uniform(0.05, 0.11) / fast
            hz, wide = ((6800, 0.42), (3600, 0.45), (5000, 0.5))[c - 1]
            hisses.append((t, n, hz * rng.uniform(0.9, 1.1), wide, g * rng.uniform(0.5, 1)))
            strong += [(t + 0.005, 0.05), (t + n * 0.8, 0.10)]
            t += n
        v = SAID[rng.integers(len(SAID))]
        says += [(t + long * 0.35, v, 0.75), (t + long * 0.8, v, 0.5)]
        strong += [(t + long * 0.3, g), (t + long * 0.75, g * 0.6), (t + long, 0.04)]
        t += long
        if rng.uniform() < 0.18:
            strong += [(t + 0.01, 0), (t + 0.12, 0)]
            t += 0.14
    says = [(min(1, a / d), b, c) for a, b, c in says] + [(1.001, "uh", 0.2)]
    strong = [(min(1, a / d), b) for a, b in strong] + [(1.001, 0)]
    x = throat(rng, d, ((0, 100), (1, 100)), mouth(d, *says), voice=0, breath=1, wide=1.25, size=size, strength=tuple(strong))
    x = unit(shaped(x, (80, -30), (250, -8), (900, 0), (3000, -5), (8000, -9), (16000, -26)))
    for at, n, hz, wide, g in hisses:
        z = through(rng.standard_normal(count(n)), lambda f: np.exp(-0.5 * (np.log2(np.maximum(f, 1) / hz) / wide) ** 2))
        place(x, unit(z) * np.sin(np.pi * np.linspace(0, 1, len(z))) ** 0.8, at, g * 0.38)
    return x


def wail(rng, d, *pitch, breath=0.55, many=3, apart=0.4, size=0.97):
    """Voices that are not all there: a few of them, never quite together."""
    out = np.zeros(count(d))
    for v in range(many):
        by = 2 ** (rng.uniform(-1, 1) * apart / 12) * (0.5 if v == 2 else 1)
        w = rng.uniform(0.02, 0.12)
        x = throat(rng, d, tuple((a, f * by) for a, f in pitch), mouth(d, (0, "oo", 0.3), (0.3 + w, "oh", 0.7), (0.55, "ah", 0.8), (0.8, "oo", 0.5), (1, "oo", 0.2)),
                   rough=0.008, press=0.4, breath=breath, wide=0.8, size=size, strength=((0, 0), (0.2 + w, 0.7), (0.5, 1), (0.75, 0.7), (1, 0)))
        place(out, unit(x), 0, (1, 0.7, 0.35)[v % 3])
    return unit(out)


def cry(rng, d, f0, *pitch, press=0.67, breath=1.45):
    """A ghost's cry: two voices a little apart, that tremble and are half air. `pitch`: points (share, times `f0`)."""
    out = np.zeros(count(d))
    k = np.linspace(0, 1, 40)
    for v in range(2):
        f = f0 * 2 ** (rng.uniform(-0.5, 0.5) / 12) * rng.uniform(0.96, 1.04)
        way = tuple((a, f * curve(a, *pitch) * (1 + 0.015 * np.sin(2 * np.pi * (4.7 * a * d + v * 0.3)))) for a in k)
        x = throat(rng, d, way, mouth(d, (0, "uh", 0.5), (0.15, "ah", 1.0), (0.55, "eh", 0.9), (0.8, "uh", 0.6), (1, "oo", 0.3)), rough=0.023, press=press, breath=breath,
                   wide=0.88, size=0.83, strength=((0, 0), (0.08, 0.8), (0.3, 1), (0.65, 0.7), (1, 0)))
        place(out, unit(x), 0, (1, 0.6)[v])
    return squash(unit(out), 1.97)


def haunted(rng, x, seconds, wet, before=0.0):
    """`x` as it comes from somewhere else: with a room of its own round it, some of which is heard before it (`before`)."""
    h = hall(rng, seconds, 5200, seconds * 0.8)
    n = len(x)
    after = together(x, h)[:n]
    out = (1 - wet) * x + wet * unit(after)
    if before:
        out = out + before * unit(together(x[::-1], h)[:n][::-1])
    return unit(out)


@sound(6, -23)
def whisper(rng, k):
    # a ghost that has not seen anybody, or not yet thrown: words, almost
    d = rng.uniform(1.9, 2.7)
    x = np.zeros(count(d + 0.8))
    place(x, whispers(rng, d, rng.uniform(0.9, 1.1)), 0, 1.0)
    place(x, whispers(rng, d * 0.95, size=0.92), 0.07, 0.38)
    if k % 2:
        f = rng.uniform(300, 380)
        place(x, wail(rng, d, (0, f * 0.84), (0.4, f * 1.22), (0.7, f * 1.1), (1, f * 0.7), breath=1.2), 0, 0.16)
    return fade(haunted(rng, x, 1.1, 0.18, 0.12), 0.05, 0.5)


@sound(2, -20)
def appears(rng, k):
    # mist that draws together, and somebody in it
    d = 1.9
    x = np.zeros(count(d + 0.6))
    place(x, gust(rng, d, (0, 240), (0.7, 900), (1, 1900), wide=1.0, peak=0.80), 0, 0.55)
    place(x, gust(rng, d, (0, 90), (1, 170), wide=0.8, peak=0.75), 0, 0.30)
    place(x, fade(unit(whispers(rng, d, 1.2)), 0.9, 0.3), 0, 0.40)
    place(x, fade(unit(cry(rng, 1.3, rng.uniform(230, 270), (0, 0.8), (0.6, 1.15), (1, 1.3), press=0.2, breath=1.5)), 0.5, 0.4), 0.65, 0.35)
    return fade(haunted(rng, x, 1.6, 0.35), 0.2, 0.7)


@sound(4, -17)
def ghost(rng, k):
    # it throws: a breath drawn in, a cry
    x = np.zeros(count(1.45))
    f = rng.uniform(470, 580)
    place(x, gust(rng, 0.42, (0, 500), (1, 3200), wide=1.1, peak=0.9), 0, 0.28)
    place(x, cry(rng, 1.0, f, (0, 0.75), (0.12, 1.27), (0.35, 1.31), (0.7, 1.0), (1, 0.6)), 0.26, 1.0)
    place(x, gust(rng, 0.60, (0, 2600), (1, 400), wide=1.3, peak=0.08), 0.46, 0.30)
    return fade(haunted(rng, x, 0.9, 0.10, 0.06), 0.03, 0.3)


@sound(4, -17)
def ghost_dies(rng, k):
    # it comes apart: the cry sinks, and what is left goes up in the air
    x = np.zeros(count(2.3))
    place(x, cry(rng, 1.45, rng.uniform(420, 500), (0, 1.1), (0.10, 1.36), (0.35, 1.23), (0.7, 0.75), (1, 0.50), press=0.25, breath=1.2), 0, 1.0)
    place(x, gust(rng, 1.75, (0, 700), (1, 4200), wide=1.2, peak=0.5), 0.35, 0.15)
    place(x, crumbs(rng, 1.4, ((0, 10), (0.5, 40), (1.4, 6)), lambda r: ring(0.12, [(r.uniform(2600, 7400), 1, r.uniform(0.03, 0.10))], 0.001)), 0.5, 0.02)
    return fade(haunted(rng, x, 1.4, 0.12), 0.004, 0.7)


# ------------------------------------------------------------------------------------------------ the rooms


def grinds(rng, d, strength, deep=187):
    """Stone moves over stone for `d` seconds: a rumble one feels, a broad rasp that comes and goes, grit between the two, and now and
    then one of them catches on the other, whose notes begin at `deep` Hz. `strength`: points (share of the way, 0 to 1)."""
    e = curve(np.linspace(0, 1, count(d)), *strength)
    x = 0.38 * unit(painted(rng, d, lambda f, t: -12 * np.abs(np.log2(np.maximum(f, 15) / 74)), 4096)) * (1 + 0.35 * np.clip(drift(rng, d, 5), -1.3, 1.6))
    rasp = painted(rng, d, lambda f, t: -6.2 * np.maximum(0, np.log2(146 / np.maximum(f, 20))) - 8.7 * np.maximum(0, np.log2(np.maximum(f, 20) / 2100)), 1024)
    x += 0.70 * unit(rasp) * np.clip(1 + 0.9 * drift(rng, d, 8.6), 0.05, 3)
    x += 0.30 * unit(crumbs(rng, d, 290, lambda r: tap(r, 850 * 2 ** r.uniform(-1.2, 1.4), 0.9, 0.005 * 2 ** r.uniform(-1, 1)), 40, 1.6))
    x += 0.36 * unit(crumbs(rng, d, 11, lambda r: struck(r, "stone", deep * r.uniform(0.8, 2.2), 2600, 24, longer=r.uniform(0.6, 1.6), tilt=1.2), 16, 2.0))
    return x * e


@sound(3, -15)
def thud(rng, k):
    # something heavy lies down on stone
    x = np.zeros(count(1.0))
    hz = 58 * rng.uniform(0.9, 1.1)
    place(x, knock(hz * 1.7, hz, 0.26, 0.02, 0.5), 0, 1.0)
    place(x, tap(rng, 509, 0.7, 0.11), 0, 0.73)
    place(x, tap(rng, 170, 0.9, 0.15), 0, 0.55)
    place(x, tap(rng, 920, 1.1, 0.012), 0, 0.32)
    place(x, struck(rng, "stone", 190, 3000, 34, longer=0.9, tilt=1.5), 0, 0.30)
    place(x, tap(rng, 300, 0.9, 0.08), rng.uniform(0.05, 0.08), 0.30)
    place(x, grit(rng, 0.7, ((0, 90), (0.2, 50), (0.7, 5)), 700, 3600, 0.012), 0.02, 0.05)
    return fade(squash(x, 1.1), 0.001, 0.3)


@sound(3, -18)
def slab(rng, k):
    # a grave's lid is pushed up from below
    d = rng.uniform(1.25, 1.5)
    x = np.zeros(count(d + 0.35))
    place(x, tap(rng, 95, 0.8, 0.12), 0, 0.9)
    place(x, grinds(rng, d, ((0, 0), (0.08, 1), (0.35, 0.65), (0.6, 0.95), (0.9, 0.5), (1, 0)), 220), 0.03, 1.0)
    place(x, struck(rng, "stone", 220, 3000, 36, longer=1.6), d * 0.93, 0.35)
    return fade(x, 0.002, 0.2)


@sound(3, -19)
def digs(rng, k):
    # hands come up through the earth
    d = 1.9
    x = np.zeros(count(d + 0.3))
    place(x, tap(rng, 70, 0.6, 0.22), 0, 0.9)
    at = 0.0
    while at < d - 0.35:
        n = rng.uniform(0.22, 0.38)
        place(x, gust(rng, n, (0, 420), (0.6, 900), (1, 500), wide=1.3, peak=0.4) * (1 + 0.5 * np.clip(drift(rng, n, 30), -1.3, 1.7)), at, rng.uniform(0.35, 0.6))
        place(x, tap(rng, rng.uniform(110, 170), 0.8, 0.10), at + 0.03, rng.uniform(0.3, 0.7))
        at += n * rng.uniform(0.9, 1.5)
    place(x, crumbs(rng, d, ((0, 40), (0.3, 170), (1.2, 190), (d, 15)), lambda r: tap(r, r.uniform(350, 1700), 0.7, r.uniform(0.010, 0.030))), 0.02, 0.34)
    place(x, painted(rng, d, lambda f, t: over(f, (30, -12), (60, 0), (130, -6), (400, -34)), 4096), 0, 0.30)
    return fade(x * np.interp(t_of(d + 0.3), (0, 0.1, 1.2, d + 0.3), (0.7, 1, 0.9, 0)), 0.004, 0.3)


@sound(2, -18)
def rise(rng, k):
    # something comes up through the floor
    x = np.zeros(count(1.3))
    place(x, tap(rng, 65, 0.6, 0.25), 0, 1.0)
    place(x, grinds(rng, 1.05, ((0, 0), (0.1, 1), (0.6, 0.7), (1, 0))), 0.02, 0.7)
    place(x, crumbs(rng, 1.1, ((0, 150), (0.5, 170), (1.1, 15)), lambda r: tap(r, r.uniform(400, 2200), 0.7, r.uniform(0.008, 0.025))), 0.02, 0.24)
    return fade(x, 0.004, 0.3)


@sound(2, -15)
def gate(rng, k):
    # the slab in a won door sinks into the floor (it takes 2.6 s; the thud at its end is another sound)
    x = np.zeros(count(2.8))
    place(x, clack(rng, 260, 0.8, 1.2), 0, 0.8)
    place(x, tap(rng, 58, 0.5, 0.30), 0.01, 1.0)
    place(x, grinds(rng, 2.5, ((0, 0), (0.06, 1), (0.5, 0.8), (0.9, 1), (1, 0)), 150), 0.04, 1.0)
    return fade(x, 0.001, 0.2)


@sound(2, -15)
def door(rng, k):
    # a door comes up out of the floor
    x = np.zeros(count(2.0))
    place(x, tap(rng, 55, 0.5, 0.35), 0.0, 1.0)
    place(x, grinds(rng, 1.5, ((0, 0), (0.08, 1), (0.6, 0.8), (0.93, 1), (1, 0)), 160), 0.02, 1.0)
    place(x, struck(rng, "stone", 130, 2600, 40, longer=2.0, tilt=1.5), 1.46, 0.9)
    place(x, tap(rng, 60, 0.5, 0.30), 1.46, 1.0)
    return fade(x, 0.002, 0.3)


def hinge(rng, d, times=4, top=1170):
    """Iron that nobody has oiled turns in iron: `times` squeals in `d` seconds, each climbing from a croak and breaking, most to about `top` Hz."""
    x = np.zeros(count(d + 0.3))
    body = struck(rng, "iron", notes(rng, 590, 4240, 18), d=0.12, longer=0.08, tilt=0.5)
    at, each = 0.05, (d - 0.1) / times
    k = np.linspace(0, 1, 10)
    for _ in range(times):
        n = each * 0.47 * rng.uniform(0.7, 1.3)
        high_ = top * 2 ** (0.9 * rng.uniform(-1, 1))
        w = np.clip(drift(rng, max(n, 0.1), 6), -1.5, 1.5)
        way = [(q, (150 + (high_ - 150) * np.sin(np.pi * min(1, q * 0.8 + 0.1)) ** 1.34) * 2 ** (0.12 * w[int(q * (len(w) - 1))])) for q in k]
        place(x, creak(rng, n, way, body, 0.024, ((0, 0), (0.2, 0.8), (0.6, 1), (0.9, 0.5), (1, 0))), at, rng.uniform(0.6, 1))
        at += n + each * 0.53 * rng.uniform(0.6, 1.4)
    return unit(x) + 0.04 * unit(painted(rng, d + 0.3, lambda f, t: over(f, (300, -20), (1500, 0), (4000, -6), (12000, -30)), 1024))


@sound(3, -18)
def creaks(rng, k):
    # two wings of iron swing open
    d = 2.5
    x = np.zeros(count(d + 0.6))
    # the latch
    place(x, clack(rng, 520, 1.1, 0.8), 0, 0.7)
    place(x, clack(rng, 760, 1.2, 0.3), 0.055, 0.5)
    groans = creak(rng, d, ((0, 24), (0.2, 62), (0.45, 38), (0.7, 74), (1, 26)), struck(rng, "iron", notes(rng, 260, 3400, 26), d=0.2, longer=0.12, tilt=0.8), 0.14, ((0, 0), (0.12, 0.8), (0.4, 0.5), (0.7, 1), (1, 0)))
    place(x, unit(groans), 0.07, 0.42)
    place(x, hinge(rng, d, 3, 800), 0.10, 0.20)
    # their weight
    place(x, painted(rng, d, lambda f, t: over(f, (50, -10), (120, 0), (300, -10), (900, -26), (4000, -50)), 2048) * np.sin(np.pi * np.linspace(0, 1, count(d))), 0.05, 0.12)
    place(x, struck(rng, "iron", 240, 4200, 40, longer=1.0, tilt=1), d - 0.05, 0.30)
    return fade(x, 0.001, 0.4)


def pad(d, *tones, swells=0.13, seed=0):
    """Glass that is stroked: tones (Hz, how strong) that come and go, each with one beside it that beats against it. It goes round without a seam."""
    t = t_of(d)
    out = np.zeros(len(t))
    r = np.random.default_rng(seed)

    def near(f):
        # (a whole number of turns in all of it)
        return round(f * d) / d

    for f, a in tones:
        for by, g in ((1, 1.0), (1.0035, 0.7), (2.0, 0.16), (3.01, 0.05)):
            w = 1 + 0.45 * np.sin(2 * np.pi * near(swells * r.uniform(0.6, 1.6)) * t + r.uniform(0, 6.28))
            out += a * g * w * np.sin(2 * np.pi * near(f * by) * t + r.uniform(0, 6.28))
    return out


def round_again(x, lap=1.5):
    """`x` as something that goes round: its last `lap` seconds are laid over its first."""
    m = count(lap)
    n = len(x) - m
    k = np.sin(np.linspace(0, np.pi / 2, m))
    out = x[:n].copy()
    out[:m] = x[:m] * k + x[n:] * k[::-1]
    return out


@sound(1, -14)
def shrine(rng, k):
    # thorns of iron come up out of the ground, and a light among them wakes
    d = 4.2
    x = np.zeros(count(d))
    place(x, tap(rng, 52, 0.5, 0.45), 0, 1.0)
    place(x, grinds(rng, 1.6, ((0, 0), (0.08, 1), (0.6, 0.7), (1, 0))), 0.02, 0.75)
    for n in range(4):
        place(x, struck(rng, "iron", rng.uniform(300, 420), 5200, 30, longer=1.6, tilt=1), 0.35 + 0.28 * n + rng.uniform(-0.05, 0.05), 0.16)
    # the light: an open fifth, a ninth over it, coming up from nothing
    glass = pad(3.4, (196.0, 0.5), (293.66, 0.8), (440.0, 0.55), (587.33, 0.45), (880.0, 0.22), (1174.7, 0.10), seed=5)
    place(x, fade(glass, 1.4, 1.5), 0.75, 0.22)
    place(x, haunted(rng, crumbs(rng, 2.6, ((0, 4), (0.8, 26), (2.6, 5)), lambda r: ring(0.6, [(r.choice((1174.7, 1318.5, 1760.0, 2349.3, 2637.0)) * 2 ** r.integers(0, 2), 1, r.uniform(0.25, 0.6))], 0.002)), 1.2, 0.3), 1.0, 0.09)
    return fade(x, 0.002, 1.2)


@sound(1, -26, loops=True)
def shrine_hums(rng, k):
    d = 9.0
    return pad(d, (98.0, 0.35), (196.0, 0.6), (293.66, 0.7), (440.0, 0.35), (587.33, 0.22), (880.0, 0.07), seed=11) + 0.5 * unit(round_again(painted(rng, d + 1.5, lambda f, t: over(f, (300, -40), (900, -10), (2300, 0), (5200, -9), (12000, -34)), 2048)))


@sound(1, -26, loops=True)
def beyond(rng, k):
    # what comes through an open door: the draught of a long passage
    d = 11.0

    def level(f, t):
        a = 2 * np.pi * t / 11.0
        mid = 330 * 2 ** (0.35 * np.sin(a) + 0.22 * np.sin(2 * a + 1))
        return np.maximum(-9 * np.abs(np.log2(np.maximum(f, 20) / mid)) ** 1.5, over(f, (40, -14), (120, -10), (500, -20), (2500, -30), (9000, -50)))

    x = unit(round_again(painted(rng, d + 1.5, level, 4096)))
    return x + 0.05 * pad(d, (73.42, 1.0), (110.0, 0.8), (164.81, 0.4), seed=3) / 1.6


@sound(3, -21)
def lid(rng, k):
    # the lid of a walnut box, and its brass
    x = np.zeros(count(0.60))
    place(x, clack(rng, 1150, 1.2, 0.2, "brass"), 0, 0.35)
    place(x, creak(rng, 0.16, ((0, 130), (1, 210)), struck(rng, "wood", 520, 3400, 14, longer=0.5), 0.08, ((0, 0), (0.4, 1), (1, 0))), 0.03, 0.10)
    place(x, struck(rng, "wood", rng.uniform(170, 205), 2100, 30, longer=0.8, tilt=1), 0.21, 1.0)
    place(x, tap(rng, 1100, 1.2, 0.030), 0.21, 0.7)
    place(x, clack(rng, 1500, 1.3, 0.1, "brass"), 0.225, 0.25)
    return fade(x, 0, 0.12)


@sound(2, -18)
def ammo(rng, k):
    # a box of ammo is opened, and cartridges are taken by the handful
    x = np.zeros(count(1.15))
    place(x, clack(rng, 1000, 1.2, 0.4, "brass"), 0, 0.55)
    place(x, struck(rng, "wood", 190, 2200, 26, longer=0.7), 0.05, 0.7)
    place(x, cloth(rng, 0.5), 0.15, 0.25)
    own = [notes(rng, 2515 * 2 ** rng.uniform(-0.25, 0.45), 15200, 16) for _ in range(7)]
    for at, n in ((0.16, 9), (0.43, 11), (0.70, 6)):
        for _ in range(n):
            place(x, struck(rng, "brass", own[rng.integers(7)] * rng.uniform(0.99, 1.01), longer=0.35, tilt=0.7), at + 0.13 * rng.uniform() ** 1.4, rng.uniform(0.08, 0.38))
        place(x, tap(rng, 420, 1.0, 0.05), at + 0.01, 0.3)
    place(x, fade(pad(0.9, (587.33, 0.6), (880.0, 0.5), (1318.5, 0.25), seed=4), 0.25, 0.5), 0.25, 0.035)
    return fade(x, 0, 0.25)


@sound(2, -19)
def take(rng, k):
    # a gun picked up: a hand on walnut, iron, and it wakes
    x = np.zeros(count(0.85))
    place(x, cloth(rng, 0.25), 0, 0.35)
    place(x, struck(rng, "wood", 230, 1700, 20, longer=0.5), 0.045, 0.7)
    place(x, clack(rng, 640, 1.1, 0.8), 0.055, 0.8)
    place(x, clack(rng, 980, 1.3, 0.3), 0.155, 0.6)
    place(x, fade(pad(0.65, (440.0, 0.6), (659.26, 0.6), (987.8, 0.35), (1318.5, 0.2), seed=8), 0.10, 0.45), 0.14, 0.05)
    return fade(x, 0, 0.25)


@sound(3, -23)
def coins(rng, k):
    # coins and cartridges come to one
    x = np.zeros(count(0.60))
    for i in range(rng.integers(3, 6)):
        own = notes(rng, 2515 * 2 ** rng.uniform(-0.25, 0.45), 15200, 16)
        at, gap, g = 0.037 * i + rng.uniform(0, 0.03), 0.075 * rng.uniform(0.8, 1.2), rng.uniform(0.6, 1)
        for _ in range(4):
            place(x, struck(rng, "brass", own, longer=0.51, tilt=0.7), at, g)
            place(x, tap(rng, 6500, 0.9, 0.004), at, 0.3 * g)
            at, gap, g = at + gap, gap * 0.54, g * 0.6
    return fade(x, 0, 0.2)


def toll(rng, hz, bright=1.33, cracked=0.04, lasts=13.0, d=4.6):
    """A church bell, the first `d` seconds of it: its hum, its own note, the minor third that makes it one, and all that rings above,
    each a pair that beats. `bright`: how much stronger than another bell's each octave above its hum is; `cracked`: how much of it
    is out of tune."""
    parts = ((0.5, 0.55, 1.0), (1.0, 0.8, 0.62), (1.19, 0.75, 0.50), (1.5, 0.35, 0.40), (2.0, 1.0, 0.38), (2.52, 0.40, 0.24), (3.01, 0.45, 0.22), (4.05, 0.35, 0.16), (5.2, 0.22, 0.11),
             (6.4, 0.16, 0.08), (7.8, 0.10, 0.06))
    tones = []
    for m, a, l in parts:
        a *= bright ** max(0.0, np.log2(m) + 1)
        tones += [(hz * m, a, lasts * l), (hz * m * rng.uniform(1.002, 1.006), a * 0.6, lasts * l * 0.9), (hz * m * rng.uniform(1.02, 1.05), a * cracked, lasts * l * 0.5)]
    x = ring(d, tones, 0.002, rng)
    # the clapper
    place(x, tap(rng, 1500, 1.4, 0.020), 0, 0.8)
    place(x, tap(rng, 3200, 1.3, 0.025), 0, 0.6)
    place(x, struck(rng, "iron", hz * 3.4, 6500, 26, longer=0.4), 0, 0.6)
    return unit(x)


@sound(1, -14, name="wave")
def bell(rng, k):
    # more of them are coming: a cracked bell, tolled twice, and the ground answers
    x = np.zeros(count(5.0))
    place(x, toll(rng, 155.6, 1.30, 0.30), 0, 1.0)
    place(x, toll(rng, 155.6, 1.25, 0.30), 1.25, 0.7)
    place(x, tap(rng, 48, 0.5, 0.8), 0, 0.5)
    place(x, fade(painted(rng, 2.8, lambda f, t: over(f, (28, -8), (52, 0), (110, -6), (300, -26), (1200, -50)), 4096), 1.2, 1.2), 0, 0.28)
    return fade(x, 0, 2.2)


@sound(1, -15)
def clear(rng, k):
    # the room is won: the bells of a place where nobody is dead
    x = np.zeros(count(5.0))
    place(x, tap(rng, 58, 0.5, 0.5), 0, 0.5)
    for at, hz, g in ((0.0, 220.0, 0.9), (0.34, 293.66, 0.62), (0.68, 440.0, 0.55), (1.02, 369.99, 0.45), (1.50, 587.33, 0.40)):
        place(x, toll(rng, hz, 1.15, 0.0, 9.0), at, g * 0.6)
    place(x, fade(pad(4.0, (146.83, 0.5), (220.0, 0.6), (293.66, 0.5), (369.99, 0.35), (440.0, 0.3), (587.33, 0.15), seed=2), 0.9, 2.2), 0.3, 0.06)
    return fade(x, 0, 2.0)


@sound(1, -22)
def tick(rng, k):
    # one second less: a clock in a tomb
    x = np.zeros(count(0.45))
    place(x, struck(rng, "wood", 390, 3000, 14, longer=0.9), 0, 0.8)
    place(x, clack(rng, 1250, 1.2, 0.3), 0, 0.6)
    place(x, ring(0.4, [(784.0, 0.4, 0.3), (1568.0, 0.2, 0.18)], 0.001), 0, 0.2)
    return fade(x, 0, 0.1)


@sound(1, -14)
def go(rng, k):
    # through the door: the draught takes one along, and the passage closes
    d = 2.1
    x = np.zeros(count(d))
    place(x, gust(rng, 1.25, (0, 180), (0.75, 1500), (1, 2600), wide=1.4, peak=0.88), 0, 0.75)
    place(x, gust(rng, 1.2, (0, 90), (1, 260), wide=1.0, peak=0.85), 0, 0.5)
    place(x, tap(rng, 50, 0.5, 0.50), 1.08, 1.0)
    place(x, tap(rng, 210, 1.1, 0.16), 1.08, 0.5)
    place(x, gust(rng, 0.9, (0, 1200), (1, 150), wide=1.4, peak=0.05), 1.09, 0.45)
    return fade(x, 0.05, 0.5)


@sound(1, -15)
def friend_down(rng, k):
    x = np.zeros(count(3.2))
    for at, hz in ((0.0, 311.13), (0.32, 293.66)):
        place(x, toll(rng, hz, 1.2, 0.12, 8.0), at, 0.7)
    place(x, tap(rng, 60, 0.5, 0.35), 0, 0.5)
    return fade(x, 0, 1.4)


@sound(1, -16)
def up(rng, k):
    # somebody stands again: a breath, and two bells that rise
    x = np.zeros(count(2.6))
    b = throat(rng, 0.6, ((0, 100), (1, 100)), mouth(0.6, (0, "ih", 0.6), (0.7, "uh", 0.8), (1, "uh", 0.4)), voice=0, breath=1, wide=1.4, strength=((0, 0), (0.7, 1), (0.85, 0.6), (1, 0)))
    place(x, unit(b), 0, 0.30)
    for at, hz in ((0.30, 293.66), (0.52, 440.0)):
        place(x, toll(rng, hz, 1.15, 0.0, 8.0), at, 0.6)
    return fade(x, 0.01, 1.0)


@sound(1, -14, name="over")
def ends(rng, k):
    # the run is over: three tolls, each lower, and the dark
    x = np.zeros(count(8.0))
    for at, hz in ((0.0, 220.0), (1.25, 185.0), (2.50, 146.83)):
        place(x, toll(rng, hz, 1.25, 0.15), at, 0.8)
        place(x, tap(rng, 60, 0.4, 0.5), at, 0.4)
    place(x, fade(painted(rng, 6.5, lambda f, t: over(f, (28, -8), (52, 0), (110, -6), (300, -26), (1200, -50)), 4096), 1.5, 3.0), 0.5, 0.20)
    return fade(x, 0, 3.0)


# ------------------------------------------------------------------------------------------------ cold fire, and warm


@sound(1, -22, loops=True)
def cold_fire(rng, k):
    # a ghost's fire on its way through the air: heard as it comes past
    d = 6.5
    x = unit(painted(rng, d, lambda f, t: -9 * (np.log2(np.maximum(f, 20) / 760) / 1.5) ** 2, 1024)) * np.clip(1 + 0.32 * drift(rng, d, 9), 0.05, 3)
    x += 0.30 * unit(painted(rng, d, lambda f, t: over(f, (60, -10), (130, 0), (300, -6), (900, -30)), 4096)) * np.clip(1 + 0.3 * drift(rng, d, 4), 0.05, 3)
    x += 0.12 * unit(painted(rng, d, lambda f, t: over(f, (2500, -30), (6000, 0), (12000, -8)), 512)) * np.clip(1 + 0.8 * drift(rng, d, 22), 0.05, 3)
    x += 0.24 * unit(painted(rng, d, lambda f, t: -26 * np.abs(np.log2(np.maximum(f, 20) / 1108)), 4096))
    return round_again(x, 0.8)


@sound(3, -18)
def cold_hit(rng, k):
    # ... and it breaks on something
    x = np.zeros(count(0.95))
    place(x, tap(rng, 170, 0.9, 0.12), 0, 0.9)
    place(x, tap(rng, 900, 1.3, 0.05), 0, 0.8)
    place(x, gust(rng, 0.75, (0, 3600), (0.3, 1500), (1, 600), wide=1.3, peak=0.05), 0, 0.7)
    place(x, crumbs(rng, 0.7, ((0, 160), (0.15, 70), (0.7, 8)), lambda r: struck(r, "glass", r.uniform(1800, 4200), 13000, 8, longer=0.18)), 0.005, 0.14)
    return fade(x, 0, 0.35)


@sound(1, -23, loops=True)
def fire(rng, k):
    # an iron basket of coals and logs: it roars softly, flaps, hisses, and above all crackles, by fits and starts
    d = 14.5
    roar = unit(painted(rng, d, lambda f, t: over(f, (34, -14), (84, -2), (168, 0), (500, -9), (1700, -18), (4500, -30), (12000, -44)), 2048))
    hiss = unit(painted(rng, d, lambda f, t: over(f, (700, -30), (2500, -6), (5000, 0), (9000, -5), (15000, -20)), 512))
    x = 0.142 * roar * (1 + 0.34 * np.clip(drift(rng, d, 8), -1.4, 1.8)) + 0.049 * hiss * np.clip(1 + 0.9 * drift(rng, d, 3), 0.1, 3)
    busy = np.exp(1.27 * drift(rng, d, 2.5))
    often = lambda much: [(t, much * float(busy[min(len(busy) - 1, int(t * SR))])) for t in np.linspace(0, d, 300)]
    place(x, crumbs(rng, d, often(50), lambda r: tap(r, 3500 * 2 ** r.uniform(-1.4, 1.2), 0.8, 0.0075 * 2 ** r.uniform(-1.2, 1.2)), 50, 0.9), 0, 1.24)
    place(x, crumbs(rng, d, often(90), lambda r: tap(r, 3500 * 2 ** r.uniform(0.2, 1.7), 0.7, 0.002 * 2 ** r.uniform(-1, 1)), 40, 1.6), 0, 0.085)
    for _ in range(4):
        # a log gives, and what it held back flies out
        at = rng.uniform(1.6, d - 2.2)
        place(x, struck(rng, "wood", rng.uniform(420, 800), 5200, 20, longer=0.5), at, 0.40)
        place(x, crumbs(rng, 0.25, 90, lambda r: tap(r, r.uniform(1200, 5000), 0.7, r.uniform(0.003, 0.010)), 12), at, 0.5)
    return round_again(x)


# ------------------------------------------------------------------------------------------------ the air of the two rooms


def both(make_, share=0.45):
    """Two ears' worth: each hears its own, and `share` of what is the same for both."""
    same, left, right = make_(0), make_(1), make_(2)
    a = np.sqrt(share)
    b = np.sqrt(1 - share)
    return np.stack([a * same + b * left, a * same + b * right])


def wind(rng, d, low_, falls, gusts, deep, tears, whistles, at, leaves=0.0, strong=1.0):
    """Wind for `d` seconds: a rush under `low_` Hz, `falls` dB softer an octave above; it comes in gusts, about `gusts` a second and
    `deep`, and `tears` at the ear; somewhere it `whistles`, about `at` Hz, and there are `leaves`."""
    g = np.clip(1 + deep * drift(rng, d, gusts), 0.12, 3) * strong
    n = len(g)
    x = unit(painted(rng, d, lambda f, t: -falls * np.maximum(0, np.log2(np.maximum(f, 20) / low_)) - 4 * np.maximum(0, np.log2(low_ / np.maximum(f, 20))), 2048))
    x = x * g * np.clip(1 + tears * drift(rng, d, 11), 0.1, 3)
    if whistles:
        thin = painted(rng, d, lambda f, t: -70 * np.abs(np.log2(np.maximum(f, 20) / (at * (0.75 + 0.25 * g[min(n - 1, int(t * SR))])))), 4096)
        x += whistles * unit(thin) * g ** 2
    if leaves:
        dry = painted(rng, d, lambda f, t: over(f, (900, -40), (2600, -8), (5200, 0), (9000, -7), (15000, -28)), 512)
        x += leaves * unit(dry) * g ** 1.6 * np.clip(1 + 0.7 * drift(rng, d, 17), 0.1, 3)
    return x


@sound(1, -32, loops=True)
def air_tomb(rng, k):
    # nothing stirs, but a draught goes about in the vaults, and moans where it finds a crack
    d = 28.0
    return both(lambda ear: round_again(wind(rng, d, 95, 10.5, 0.45, 0.55, 0.25, 0.10, (330, 330, 392)[ear]), 2.0), 0.45)


@sound(1, -28, loops=True)
def air_yard(rng, k):
    # a night's wind over dry grass and iron: long gusts, and all that is quick in them
    d = 33.0
    slow = np.clip(1 + 0.55 * drift(rng, d, 0.22), 0.25, 2.2)
    return both(lambda ear: round_again(wind(rng, d, 140, 10.3, 2.1, 0.60, 0.52, 0.03, 510, 0.045, slow), 2.0), 0.35)


def far(rng, x, hz, seconds=1.6, wet=0.5):
    """`x` as it comes from a long way off: dull, and more of its echo than of itself."""
    n = len(x) + count(seconds * 0.8)
    y = np.concatenate([x, np.zeros(n - len(x))])
    w = together(x, hall(rng, seconds, hz * 0.8, seconds, 0.05))[:n]
    w = np.concatenate([w, np.zeros(n - len(w))])
    return low((1 - wet) * unit(y) + wet * unit(w), hz, 1)


@sound(8, -27)
def far_tomb(rng, k):
    # what one hears in a tomb when nothing else is to be heard
    if k in (0, 1, 2):
        # drops into a pool
        x = np.zeros(count(1.4))
        for i in range((1, 2, 3)[k]):
            hz, at = 474 * 2 ** rng.uniform(-0.3, 0.8), 0.03 + 0.38 * i * rng.uniform(0.8, 1.2)
            place(x, drop(rng, hz, 0.075, 1.31), at, rng.uniform(0.6, 1))
            place(x, drop(rng, hz * 1.52, 0.075, 1.31), at + 0.018, 0.24)
        return fade(far(rng, x, 5200, 2.2, 0.35), 0, 0.5)
    if k == 3:
        # stone settles, and sand runs
        x = np.zeros(count(2.4))
        place(x, tap(rng, 90, 0.7, 0.16), 0, 1.0)
        place(x, struck(rng, "stone", 260, 2600, 24), 0, 0.5)
        place(x, crumbs(rng, 2.2, ((0, 160), (0.5, 90), (2.2, 5)), lambda r: tap(r, r.uniform(1400, 5200), 0.5, r.uniform(0.002, 0.008))), 0.12, 0.16)
        return fade(far(rng, x, 2600, 2.0, 0.4), 0, 0.6)
    if k == 4:
        # a chain
        x = np.zeros(count(2.0))
        own = [notes(rng, rng.uniform(900, 1500), 7000, 16) for _ in range(5)]
        t = 0.0
        while t < 1.6:
            place(x, struck(rng, "iron", own[rng.integers(5)], longer=0.30), t, rng.uniform(0.2, 1) * np.sin(np.pi * min(1, t / 1.6 + 0.1)))
            t += rng.exponential(0.055) + 0.012
        return fade(far(rng, x, 2400, 2.2, 0.5), 0.02, 0.6)
    if k == 5:
        # far down, something falls shut
        x = np.zeros(count(1.6))
        place(x, tap(rng, 48, 0.5, 0.6), 0, 1.0)
        place(x, tap(rng, 130, 0.9, 0.25), 0, 0.7)
        return fade(far(rng, x, 420, 3.4, 0.6), 0, 1.2)
    if k == 6:
        # and somebody is there
        d = 2.6
        x = dead_voice(rng, d, ((0, 60), (0.3, 104), (0.6, 96), (1, 52)), ((0, "mm", 0.2), (0.3, "oo", 0.6), (0.6, "oh", 0.7), (1, "mm", 0.2)), ((0, 0), (0.35, 1), (0.7, 0.7), (1, 0)))
        return fade(far(rng, x, 800, 3.0, 0.75), 0.1, 1.0)
    # nails, behind a wall
    x = np.zeros(count(2.2))
    for at in (0.0, 0.42, 0.78, 1.42):
        n = rng.uniform(0.16, 0.30)
        place(x, creak(rng, n, ((0, 90), (0.5, 190), (1, 110)), struck(rng, "stone", 900, 6500, 24, longer=0.7), 0.3, ((0, 0), (0.3, 1), (1, 0))), at, rng.uniform(0.5, 1))
    return fade(far(rng, x, 2200, 1.8, 0.45), 0.01, 0.5)


@sound(8, -27)
def far_yard(rng, k):
    # ... and in a graveyard at night
    if k in (0, 1):
        # an owl
        x = np.zeros(count(2.6))
        hz = (305, 322)[k]
        for at, n, g in (((0.0, 0.29, 1.0), (0.95, 0.105, 0.55), (1.16, 0.105, 0.6), (1.38, 0.42, 1.0)), ((0.0, 0.24, 0.8), (0.55, 0.40, 1.0)))[k]:
            t = t_of(n)
            f = hz * (0.852 + 0.207 * np.sin(np.pi * np.clip(t / n, 0, 1)) - 0.04 * t / n) * (1 + 0.0046 * np.sin(2 * np.pi * 7 * t))
            ph = 2 * np.pi * np.cumsum(f) / SR
            breath = unit(low(high(rng.standard_normal(len(t)), 250), 1100))
            place(x, (np.sin(ph) + 0.17 * np.sin(2 * ph) + 0.045 * np.sin(3 * ph) + 0.05 * breath) * np.sin(np.pi * np.clip(t / n, 0, 1)) ** 0.7, at, g)
        return fade(far(rng, x, 2200, 1.4, 0.3), 0.01, 0.6)
    if k == 2:
        # a crow, woken
        x = np.zeros(count(1.7))
        for at, g in ((0.0, 0.8), (0.42, 1.0), (0.86, 0.8)):
            n = rng.uniform(0.24, 0.30)
            y = throat(rng, n, ((0, 480), (0.2, 560), (0.7, 520), (1, 420)), lambda t: (np.array([1250.0, 1750.0, 2900.0, 4300.0, 5600.0]), 0.9), rough=0.09, double=0.35, press=0.9, breath=0.8, wide=2.0, strength=((0, 0), (0.12, 1), (0.7, 0.8), (1, 0)))
            place(x, squash(unit(y), 2.0), at, g)
        return fade(far(rng, x, 2600, 1.2, 0.3), 0, 0.5)
    if k in (3, 4):
        # a branch, or an old gate, in the wind
        d = (1.5, 1.9)[k - 3]
        if k == 3:
            x = creak(rng, d, ((0, 26), (0.3, 44), (0.6, 30), (1, 17)), struck(rng, "wood", 300, 2600, 26, longer=1.2), 0.14, ((0, 0), (0.2, 0.9), (0.45, 0.4), (0.7, 1), (1, 0)))
        else:
            x = creak(rng, d, ((0, 24), (0.25, 66), (0.5, 40), (0.75, 78), (1, 30)), struck(rng, "iron", notes(rng, 330, 3600, 24), d=0.2, longer=0.15), 0.14, ((0, 0), (0.2, 0.9), (0.45, 0.4), (0.7, 1), (1, 0)))
        return fade(far(rng, x, 2400, 1.1, 0.3), 0.02, 0.5)
    if k == 5:
        # a bell, in a village that is no longer there
        return fade(far(rng, toll(rng, 220.0, 1.33, 0.1), 900, 2.4, 0.4), 0, 1.5)
    if k == 6:
        # a howl, over the hills
        d = 2.9
        x = np.zeros(count(d + 0.4))
        for at, by, g in ((0.0, 1.0, 1.0), (0.35, 1.19, 0.45)):
            y = throat(rng, d - at, ((0, 300 * by), (0.14, 470 * by), (0.55, 455 * by), (0.82, 400 * by), (1, 290 * by)), mouth(d - at, (0, "oo", 0.4), (0.3, "oh", 0.7), (0.8, "oo", 0.5), (1, "oo", 0.2)), rough=0.008, press=0.45, breath=0.4, size=1.0,
                       strength=((0, 0), (0.12, 0.8), (0.5, 1), (0.85, 0.5), (1, 0)))
            place(x, unit(y), at, g)
        return fade(far(rng, x, 1300, 2.2, 0.5), 0.05, 1.0)
    # a gust goes through the dead leaves
    d = 3.2
    x = wind(rng, d, 140, 10.3, 2.1, 0.5, 0.6, 0.02, 510, 0.16) * np.interp(t_of(d), (0, 1.1, 1.7, d), (0, 1, 0.8, 0))
    place(x, crumbs(rng, d, ((0, 5), (1.2, 45), (d, 5)), lambda r: tap(r, 3270 * 2 ** r.uniform(-1, 1), 1.0, 0.0033 * 2 ** r.uniform(-1, 1.3))), 0, 0.05)
    return fade(x, 0.2, 0.8)



# ------------------------------------------------------------------------------------------------


def write_mp3(x, path):
    """`x` (one channel, or two) as an MP3 that says how much of it is padding, which the game's decoder then cuts off."""
    x = np.atleast_2d(x)
    pcm = np.clip(np.round(x.T * 32767), -32768, 32767).astype("<i2")
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "s.wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(x.shape[0])
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", wav, "-map_metadata", "-1", "-codec:a", "libmp3lame",
                        "-q:a", "3", "-write_xing", "1", path], check=True)


def make(job):
    name, k, out = job
    f, takes, db, loops = SOUNDS[name]
    x = f(np.random.default_rng(zlib.crc32(f"{name}{k}".encode())), k)
    if x.ndim == 1:
        x = settle(x, db)
    else:
        x = x * loud(db - max(heard(e) for e in x))
    write_mp3(x, os.path.join(out, name + (f"_{k + 1}" if k else "") + ".mp3"))
    return name


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("names", nargs="*", help="which ones (none: all)")
    ap.add_argument("--to", default=OUT, help="the folder they go to")
    ap.add_argument("--list", action="store_true", help="only say what there is")
    a = ap.parse_args()
    unknown = [n for n in a.names if n not in SOUNDS]
    if unknown:
        sys.exit("no such sound: " + ", ".join(unknown))
    names = a.names or list(SOUNDS)
    if a.list:
        for n in names:
            print(f"{n:16s} {SOUNDS[n][1]} x  {SOUNDS[n][2]:.0f} dB{'  goes round' if SOUNDS[n][3] else ''}")
        return
    if shutil.which("ffmpeg") is None:
        sys.exit("ffmpeg is needed to write MP3s")
    os.makedirs(a.to, exist_ok=True)
    jobs = [(n, k, a.to) for n in names for k in range(SOUNDS[n][1])]
    with ProcessPoolExecutor() as pool:
        for n in dict.fromkeys(pool.map(make, jobs)):
            print("wrote", n)


if __name__ == "__main__":
    main()
