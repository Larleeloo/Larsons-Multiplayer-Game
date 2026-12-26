#!/usr/bin/env python3
"""What the looter-shooter's dead let one hear: their voices, their steps, what they strike with and how they end; and the three great ones.

The zombie and the ghost are with the game's other sounds (looter_shooter.py, whose tools these are made with, out of nothing but arithmetic
as well). Whoever fights them has to know with their eyes shut who is coming and what it is about to do: so each kind breathes, walks and
cries out in its own way, and a blow is heard from the moment it is drawn back. The times in here are those of the game (shooter/Habits.java
and shooter/Bosses.java): what is loudest comes when the blow does.

    python3 tools/sounds/looter_monsters.py                # all of them, to assets/sounds/looter_shooter/
    python3 tools/sounds/looter_monsters.py barks whistle  # just these
    python3 tools/sounds/looter_monsters.py --list         # what there is, how often and how loud

Needs what looter_shooter.py needs.
"""

import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from matter import *  # noqa: E402,F403
from looter_shooter import *  # noqa: E402,F403
from looter_shooter import SOUNDS, main, sound  # noqa: E402

# (only what is made below)
SOUNDS.clear()


# ------------------------------------------------------------------------------------------------ what large and hollow things do to a voice


def slower(x, by):
    """`x` as somebody so many times larger makes it: deeper, and it takes longer."""
    return np.interp(np.arange(int(len(x) * by)) / by, np.arange(len(x)), x)


def shaken(rng, x, hz, deep, uneven=0.2):
    """`x` as what flaps `hz` times a second lets it through: `deep` of it is gone while that is shut."""
    w = np.sin(2 * np.pi * np.cumsum(hz * (1 + uneven * drift(rng, len(x) / SR, 6)[:len(x)])) / SR)
    return x * (1 - deep * (0.5 + 0.5 * w))


def inside(x, *peaks, wide=0.35):
    """`x` out of something hollow, that answers at `peaks` (Hz, dB)."""
    return through(x, lambda f: loud(sum(db * np.exp(-0.5 * (np.log2(np.maximum(f, 20) / hz) / wide) ** 2) for hz, db in peaks)))


def air(rng, d, says, way, wide=0.9, size=1.2):
    """A breath through a mouth that moves as `says`, as strong as `way`: there is no voice in it."""
    return unit(throat(rng, d, ((0, 90), (1, 90)), mouth(d, *says), voice=0, breath=1, wide=wide, size=size, strength=way))


def dry(rng, x, much):
    """`x` with the air that scrapes past in a throat that hurts: `much` of it, as loud as `x` is just then."""
    x = unit(x)
    e = np.sqrt(np.maximum(0, low(x * x, 60, 1)))
    scrapes_ = shaped(rng.standard_normal(len(x)), (300, -40), (1200, -12), (2600, 0), (5200, -5), (9000, -16), (16000, -34))
    return x + much * e * scrapes_ / np.sqrt(np.mean(scrapes_ ** 2))


def rattles(rng, d, rate, lo=700, hi=2600, stuff="bone", longer=0.7):
    """Bones (or something else) that knock against one another, about `rate` times a second."""
    return crumbs(rng, d, rate, lambda r: struck(r, stuff, r.uniform(lo, hi), hi * 3.2, 14, longer=longer * r.uniform(0.6, 1.4)), 24, 1.8)


def drum(rng, deep, lasts, hard=0.6):
    """Something very heavy comes down: a blow one feels, and still more the noise of it."""
    x = np.zeros(count(lasts * 1.6))
    place(x, knock(deep * 2.1, deep, lasts, 0.024, lasts * 1.5), 0, 0.5)
    place(x, tap(rng, deep * 3.1, 0.8, lasts * 1.2), 0, 0.75)
    place(x, tap(rng, deep * 5, 1.0, lasts * 0.35), 0, 0.5)
    place(x, tap(rng, deep * 16, 1.2, lasts * 0.12), 0, hard)
    return x


def flutters(rng, d, pitch, puffs, rough, push):
    """Something soft that air blows open again and again, as often a second as `pitch` says (points (share, times)): each time one of the `puffs`, as
    strong as `push` (points (share, 0 to 1))."""
    x = np.zeros(count(d + 0.3))
    t = 0.0
    while t < d:
        k = t / d
        place(x, puffs[rng.integers(len(puffs))], t, curve(k, *push) * rng.uniform(0.6, 1))
        t += max(0.0015, 1 / curve(k, *pitch) * (1 + rough * rng.standard_normal()))
    return x


def growl(rng, d):
    """A hound's growl: its folds hit each other hard enough for one to hear every blow."""
    puffs = []
    for _ in range(10):
        by = rng.uniform(0.95, 1.05)
        y = np.zeros(count(0.11))
        for hz, lasts, g in ((694, 0.049, 1.0), (1270, 0.0105, 0.23), (5200, 0.0084, 0.19)):
            place(y, tap(rng, hz * by, 0.33, lasts), 0, g)
        place(y, knock(142, 94.5, 0.064, 0.01), 0, 0.61)
        puffs.append(y)
    r = 88 * rng.uniform(0.95, 1.05)
    x = shaken(rng, unit(flutters(rng, d, ((0, r * 0.75), (0.3, r), (0.7, r * 1.2), (1, r * 0.8)), puffs, 0.113, ((0, 0.1), (0.2, 0.7), (0.7, 1), (1, 0.1)))), 9.2, 0.3, 0.4)
    place(x, air(rng, d, ((0, "er", 0.4), (1, "er", 0.5)), ((0, 0), (0.5, 1), (1, 0)), 0.9, 0.8), 0, 0.2)
    return x


# ------------------------------------------------------------------------------------------------ half a zombie


@sound(4, -20)
def crawler(rng, k):
    # half a chest holds little air: it comes in short pulls, and the teeth go with them
    x = np.zeros(count(2.0))
    at, f = 0.02, rng.uniform(112, 132)
    for g in (0.7, 1.0, 0.8, 0.55)[:3 + k % 2]:
        n = rng.uniform(0.28, 0.40)
        place(x, dead_voice(rng, n, ((0, f), (0.4, f * 1.35), (1, f * 0.8)), ((0, "er", 0.35), (0.4, "eh", 0.8), (1, "er", 0.35)), ((0, 0), (0.2, 1), (1, 0)),
                            growl=0.4, rough=0.15, double=0.3, press=0.5, breath=2.6, size=0.82, rasp=0.34, hard=1.3), at, g)
        at += n + rng.uniform(0.03, 0.10)
    place(x, rattles(rng, at, ((0, 6), (0.5 * at, 30), (at, 4)), 1300, 2400, longer=0.5), 0.1, 0.10)
    return fade(x, 0.01, 0.2)


@sound(3, -16)
def crawler_leaps(rng, k):
    # its nails tear loose, and it comes through the air
    d = rng.uniform(0.70, 0.85)
    f = rng.uniform(170, 205)
    x = np.zeros(count(d + 0.25))
    place(x, crumbs(rng, 0.30, ((0, 90), (0.3, 20)), lambda r: tap(r, r.uniform(1500, 5200), 0.7, r.uniform(0.004, 0.012))), 0, 0.20)
    place(x, dead_voice(rng, d, ((0, f * 0.7), (0.25, f * 1.8), (0.55, f * 2.05), (1, f * 1.0)), ((0, "uh", 0.4), (0.25, "eh", 1.0), (0.65, "ah", 0.9), (1, "uh", 0.3)),
                        ((0, 0), (0.18, 0.8), (0.45, 1), (0.75, 0.6), (1, 0)), growl=0.5, rough=0.10, double=0.35, press=0.8, breath=1.2, size=0.92, hard=2.2), 0.05, 1.0)
    return fade(x, 0.004, 0.15)


@sound(3, -18)
def crawler_dies(rng, k):
    # the cry breaks off, and what was left of its breath goes out through its ribs
    d = rng.uniform(0.95, 1.15)
    f = rng.uniform(190, 220)
    x = np.zeros(count(d + 0.6))
    place(x, dead_voice(rng, d, ((0, f * 1.5), (0.12, f * 1.8), (0.4, f * 1.25), (0.75, f * 0.8), (1, f * 0.6)), ((0, "eh", 1.0), (0.35, "ah", 0.8), (0.75, "er", 0.5), (1, "uh", 0.3)),
                        ((0, 0.2), (0.07, 1), (0.4, 0.6), (0.8, 0.25), (1, 0)), growl=0.45, rough=0.10, double=0.2, press=0.6, breath=2.0, size=0.88, rasp=0.10, hard=1.6), 0, 1.0)
    place(x, air(rng, 0.6, ((0, "eh", 0.6), (1, "uh", 0.3)), ((0, 0), (0.2, 1), (1, 0)), 0.9, 0.9), d * 0.7, 0.30)
    place(x, rattles(rng, 0.7, ((0, 45), (0.7, 4)), 900, 2000), 0.5, 0.20)
    return fade(x, 0.004, 0.3)


@sound(5, -23)
def scrabbles(rng, k):
    # a hand slaps down, nails find a hold, and the rest is dragged after
    x = np.zeros(count(0.50))
    place(x, tap(rng, rng.uniform(230, 320), 0.9, 0.045), 0, 1.0)
    place(x, tap(rng, 95, 0.7, 0.06), 0, 0.5)
    for _ in range(4):
        place(x, struck(rng, "bone", rng.uniform(1700, 3200), 7000, 10, longer=0.5), rng.uniform(0.0, 0.07), rng.uniform(0.15, 0.35))
    n = rng.uniform(0.26, 0.34)
    place(x, gust(rng, n, (0, 420), (0.5, 980), (1, 520), wide=1.2, peak=0.35) * (1 + 0.6 * np.clip(drift(rng, n, 38), -1.3, 1.7)), 0.09, 0.42)
    return fade(x, 0, 0.1)


# ------------------------------------------------------------------------------------------------ one in linen


@sound(4, -21)
def mummy(rng, k):
    # three thousand years of dust, drawn in through cloth and let out again
    x = np.zeros(count(3.0))
    i, o = rng.uniform(0.8, 1.0), rng.uniform(1.3, 1.6)
    place(x, air(rng, i, ((0, "oo", 0.4), (0.7, "er", 0.6), (1, "uh", 0.3)), ((0, 0), (0.7, 1), (1, 0)), 1.1, 1.35), 0, 0.55)
    f = rng.uniform(54, 66)
    place(x, dead_voice(rng, o, ((0, f * 1.2), (0.3, f * 1.35), (0.7, f), (1, f * 0.7)), ((0, "oo", 0.4), (0.35, "oh", 0.7), (1, "oo", 0.2)), ((0, 0), (0.2, 1), (0.6, 0.7), (1, 0)),
                        growl=0.4, rough=0.08, double=0.3, press=0.35, breath=1.9, size=1.38), i + 0.08, 1.0)
    # (all of it goes through the linen)
    x = low(x, 1500, 1)
    place(x, crumbs(rng, 2.4, ((0, 30), (1.0, 120), (2.4, 20)), lambda r: tap(r, r.uniform(2600, 8000), 0.5, r.uniform(0.002, 0.006))), 0.3, 0.05)
    return fade(x, 0.03, 0.3)


@sound(3, -15)
def mummy_strikes(rng, k):
    # both arms go up (0.75 s), and come down with all its weight
    x = np.zeros(count(1.35))
    f = rng.uniform(72, 84)
    v = dead_voice(rng, 1.15, ((0, f * 0.8), (0.45, f * 1.35), (0.66, f * 1.75), (1, f * 0.9)), ((0, "oo", 0.4), (0.45, "oh", 0.8), (0.68, "ah", 1.0), (1, "uh", 0.3)),
                   ((0, 0), (0.3, 0.5), (0.65, 1), (0.8, 0.7), (1, 0)), growl=0.4, rough=0.08, double=0.35, press=0.75, breath=1.2, size=1.42, hard=2.0)
    place(x, low(v, 2300, 1), 0, 1.0)
    place(x, gust(rng, 0.55, (0, 190), (0.6, 760), (1, 240), wide=1.2, peak=0.62), 0.42, 0.45)
    place(x, cloth(rng, 0.5), 0.45, 0.22)
    return fade(x, 0.02, 0.2)


@sound(2, -17)
def mummy_dies(rng, k):
    # the breath goes out of it for good, and it runs away as sand
    x = np.zeros(count(3.2))
    f = rng.uniform(92, 104)
    v = dead_voice(rng, 1.45, ((0, f * 1.4), (0.08, f * 1.75), (0.4, f * 1.3), (0.7, f * 1.0), (1, f * 0.65)), ((0, "ah", 1.0), (0.35, "oh", 0.9), (0.7, "uh", 0.6), (1, "mm", 0.2)),
                   ((0, 0.2), (0.05, 1), (0.4, 0.7), (0.75, 0.3), (1, 0)), growl=0.5, rough=0.10, double=0.42, press=0.65, breath=1.5, size=1.2, hard=2.0)
    place(x, low(slower(v, 1.45), 3600, 1), 0, 1.0)
    sand = painted(rng, 2.2, lambda f_, t: over(f_, (500, -36), (1500, -9), (3400, 0), (8000, -5), (16000, -20)), 1024)
    place(x, unit(sand) * np.interp(t_of(2.2), (0, 0.6, 1.3, 2.2), (0, 0.8, 1, 0)) * np.clip(1 + 0.25 * drift(rng, 2.2, 3), 0.4, 2), 0.95, 0.09)
    place(x, cloth(rng, 0.8), 1.1, 0.22)
    place(x, tap(rng, 170, 1.0, 0.22), 1.4, 0.4)
    return fade(x, 0.004, 0.5)


@sound(5, -20)
def treads(rng, k):
    # somebody heavy puts a foot down: mummies, corpses full of wind, gravediggers
    x = np.zeros(count(0.60))
    place(x, tap(rng, rng.uniform(140, 175), 0.9, 0.20), 0, 1.0)
    place(x, knock(120, 58, 0.16, 0.02), 0, 0.35)
    place(x, tap(rng, rng.uniform(380, 480), 1.1, 0.045), rng.uniform(0.004, 0.010), 0.5)
    place(x, cloth(rng, 0.35), 0.02, 0.20)
    place(x, grit(rng, 0.4, ((0, 60), (0.12, 90), (0.4, 5)), 800, 3600, 0.010), 0.02, 0.16)
    return fade(x, 0, 0.15)


# ------------------------------------------------------------------------------------------------ a hound


@sound(4, -20)
def growls(rng, k):
    # deep in a ribcage with nothing in it: it goes on for as long as it looks at one
    x = np.zeros(count(2.5))
    at = 0.0
    for g in (0.8, 1.0):
        d = rng.uniform(0.80, 1.10)
        place(x, growl(rng, d), at, g)
        at += d + rng.uniform(0.06, 0.12)
    return fade(squash(unit(x), 2.4), 0.03, 0.15)


@sound(4, -14)
def barks(rng, k):
    # once or twice, hoarse, and then it leaps
    x = np.zeros(count(0.95))
    at = 0.0
    for g in (1.0, 0.85)[:1 + k % 2]:
        n, f = rng.uniform(0.19, 0.22), rng.uniform(410, 460)
        place(x, dead_voice(rng, n, ((0, f * 0.75), (0.22, f * 1.53), (0.55, f * 1.47), (1, f * 0.47)), ((0, "uh", 0.3), (0.2, "ah", 1.0), (0.6, "oh", 0.8), (1, "uh", 0.2)),
                            ((0, 0), (0.10, 1), (0.5, 0.8), (1, 0)), growl=0.12, rough=0.085, double=0.12, press=0.9, breath=0.6, size=0.71, rasp=0.04, hard=2.15), at, g)
        place(x, tap(rng, 260, 0.9, 0.04), at + 0.01, 0.32 * g)
        at += n + rng.uniform(0.09, 0.13)
    return fade(x, 0.003, 0.15)


@sound(3, -17)
def snaps(rng, k):
    # its jaws shut (0.3 s after it lunges), on somebody or on air
    x = np.zeros(count(0.75))
    place(x, squash(unit(growl(rng, 0.52)), 2.2), 0, 0.5)
    for at, g in ((0.30, 1.0), (0.30 + rng.uniform(0.010, 0.020), 0.6)):
        place(x, struck(rng, "bone", rng.uniform(560, 760), 7500, 30, longer=0.8, hard=1.3), at, g)
        place(x, tap(rng, 1700, 1.1, 0.020), at, 0.8 * g)
    place(x, tap(rng, 210, 0.8, 0.05), 0.30, 0.6)
    return fade(x, 0.01, 0.12)


@sound(3, -18)
def yelps(rng, k):
    # it is hit: for a moment it is a dog again
    x = np.zeros(count(0.90))
    at = 0.0
    for g in (1.0, 0.75):
        d, f = rng.uniform(0.18, 0.23), rng.uniform(900, 985)
        v = throat(rng, d, ((0, f * 0.8), (0.2, f * 1.3), (0.5, f * 1.17), (1, f * 0.94)), mouth(d, (0, "uh", 0.3), (0.25, "eh", 0.65), (1, "uh", 0.2)), rough=0.045, double=0.05, press=0.55, breath=0.73,
                   wide=0.95, size=0.76, strength=((0, 0), (0.1, 1), (0.5, 0.7), (1, 0)))
        place(x, squash(unit(v), 1.3), at, g)
        at += d + rng.uniform(0.14, 0.24)
    return fade(x, 0.003, 0.08)


@sound(2, -17)
def hound_dies(rng, k):
    # a whine that sinks, and then only bones and a chain
    d = 1.5
    f = rng.uniform(660, 740)
    x = np.zeros(count(2.3))
    way = tuple((a, f * curve(a, (0, 1), (0.1, 1.34), (0.35, 1.05), (0.6, 0.8), (1, 0.6)) * (1 + 0.035 * np.sin(2 * np.pi * 5.8 * a * d))) for a in np.linspace(0, 1, 50))
    v = throat(rng, d, way, mouth(d, (0, "eh", 0.55), (0.4, "ih", 0.45), (1, "uh", 0.2)), rough=0.011, press=0.4, breath=0.68, wide=0.93, size=0.75,
               strength=((0, 0), (0.06, 1), (0.3, 0.7), (0.7, 0.5), (1, 0)))
    place(x, unit(v), 0, 1.0)
    place(x, tap(rng, 105, 0.7, 0.12), 0.75, 0.6)
    place(x, rattles(rng, 0.9, ((0, 70), (0.2, 40), (0.9, 3)), 700, 1900), 0.75, 0.34)
    place(x, rattles(rng, 0.8, ((0, 40), (0.8, 4)), 2000, 3400, "iron", 0.25), 0.80, 0.14)
    return fade(x, 0.003, 0.4)


@sound(6, -26)
def paws(rng, k):
    # one paw: what is left of its pad, and claws
    x = np.zeros(count(0.24))
    place(x, tap(rng, rng.uniform(230, 330), 0.8, 0.032), 0, 1.0)
    place(x, tap(rng, 105, 0.6, 0.045), 0, 0.6)
    for _ in range(3):
        place(x, struck(rng, "bone", rng.uniform(2100, 3600), 8500, 10, longer=0.4), rng.uniform(0.0, 0.022), rng.uniform(0.15, 0.4))
    place(x, grit(rng, 0.18, ((0, 70), (0.18, 5)), 1200, 4200), 0.01, 0.12)
    return fade(x, 0, 0.05)


@sound(4, -27)
def chain(rng, k):
    # what it was once tied up with
    d = 0.60
    x = np.zeros(count(d + 0.4))
    own = [notes(rng, rng.uniform(1500, 2900), 7600, 16) for _ in range(6)]
    t = 0.0
    while t < d:
        g = rng.uniform(0.2, 1) * (1 - 0.6 * t / d)
        place(x, struck(rng, "iron", own[rng.integers(6)], longer=0.42), t, g)
        place(x, tap(rng, 4200, 1.0, 0.009), t, 0.66 * g)
        t += rng.exponential(0.052) + 0.008
    drags_ = painted(rng, d, lambda f, t_: over(f, (900, -20), (3000, 0), (7000, -3), (14000, -20)), 512)
    place(x, unit(drags_) * np.clip(1 + drift(rng, d, 25), 0, 3), 0, 0.17)
    return fade(x, 0, 0.2)


# ------------------------------------------------------------------------------------------------ one full of wind


@sound(4, -20)
def gurgles(rng, k):
    # what is in it goes from one side to the other
    x = np.zeros(count(2.4))
    at = 0.0
    for g in (0.7, 1.0, 0.6)[k % 2:]:
        d, f = rng.uniform(0.32, 0.44), rng.uniform(88, 116)
        v = dead_voice(rng, d, ((0, f), (0.2, f * 1.5), (0.5, f * 1.1), (1, f * 0.6)), ((0, "mm", 0.3), (0.2, "oh", 0.8), (0.6, "uh", 0.6), (1, "mm", 0.2)), ((0, 0.1), (0.15, 1), (0.5, 0.6), (1, 0)),
                       growl=0.5, rough=0.12, double=0.45, press=0.7, breath=1.4, size=1.2, hard=2.0)
        place(x, slower(v, 1.5), at, g)
        at += d * 1.5 + rng.uniform(0.02, 0.12)
    place(x, crumbs(rng, at, ((0, 6), (0.5 * at, 16), (at, 3)), lambda r: drop(r, r.uniform(140, 420), 0.05 * 2 ** r.uniform(-1, 0.7), r.uniform(1.3, 2.1)), 24, 1.8), 0.05, 0.22)
    return fade(x, 0.02, 0.2)


@sound(2, -14)
def swells(rng, k):
    # its skin creaks and gives, the wind in it finds the first cracks: 0.83 s, and then one had better be gone
    d = 0.95
    x = np.zeros(count(d))
    rises = np.linspace(0, 1, count(d)) ** 1.4
    place(x, creak(rng, d, ((0, 11), (0.5, 58), (1, 125)), struck(rng, "wood", 330, 3600, 30, longer=0.6), 0.12, ((0, 0.35), (1, 1))), 0, 0.80)
    place(x, gust(rng, d, (0, 380), (0.6, 1300), (1, 3700), wide=1.1, peak=0.96), 0, 1.2)
    place(x, crumbs(rng, d, ((0, 10), (d, 55)), lambda r: tap(r, r.uniform(200, 900), 0.6, r.uniform(0.01, 0.03))) * (0.3 + 0.7 * rises), 0, 0.30)
    f = rng.uniform(56, 64)
    place(x, dead_voice(rng, d, ((0, f), (0.6, f * 1.7), (1, f * 2.6)), ((0, "mm", 0.3), (0.5, "oh", 0.7), (1, "eh", 1.0)), ((0, 0.1), (0.5, 0.5), (1, 1)), growl=0.5, rough=0.11, double=0.4,
                        press=0.7, breath=1.6, size=1.35, hard=1.9), 0, 0.40)
    return fade(x, 0.02, 0.03)


@sound(3, -10)
def splits(rng, k):
    # ... and it goes: a dull blow, cloth torn to rags, and what falls down afterwards
    x = np.zeros(count(2.3))
    place(x, bursts(rng, 2.0, 0.85, 0.75, -5, 0.5), 0, 1.0)
    n = 0.42
    rip = painted(rng, n, lambda f, t: over(f, (300, -26), (900, -4), (2200, 0), (5200, -5), (12000, -22)), 512)
    place(x, unit(rip) * (1 + 0.9 * np.clip(drift(rng, n, 95), -1.1, 1.8)) * np.interp(t_of(n), (0, 0.03, n), (0, 1, 0)), 0.012, 0.50)
    place(x, gust(rng, 0.9, (0, 1700), (0.3, 620), (1, 210), wide=1.3, peak=0.10), 0.03, 0.55)
    place(x, rattles(rng, 1.5, ((0, 0), (0.25, 30), (0.7, 22), (1.5, 1)), 600, 1800), 0.15, 0.13)
    place(x, falls(rng, 1.4, 90, (900, 4200)), 0.15, 0.07)
    return fade(squash(x, 1.2), 0, 0.6)


# ------------------------------------------------------------------------------------------------ a gravedigger


@sound(4, -18)
def giant(rng, k):
    # a chest like a barrel: one hears it breathe before one sees its lantern
    i, o = rng.uniform(0.55, 0.70), rng.uniform(0.95, 1.2)
    x = np.zeros(count(i + o + 0.2))
    place(x, air(rng, i, ((0, "oo", 0.3), (0.6, "oh", 0.7), (1, "uh", 0.4)), ((0, 0), (0.6, 1), (1, 0.1)), 1.0, 1.25), 0, 0.42)
    f = rng.uniform(78, 92)
    place(x, dead_voice(rng, o, ((0, f * 1.2), (0.25, f * 1.4), (0.6, f), (1, f * 0.7)), ((0, "uh", 0.4), (0.3, "oh", 0.7), (0.7, "er", 0.5), (1, "mm", 0.2)), ((0, 0), (0.15, 1), (0.5, 0.75), (1, 0)),
                        growl=0.5, rough=0.09, double=0.45, press=0.55, breath=1.4, size=1.2, hard=1.6), i + 0.05, 1.0)
    return fade(slower(x, 1.55), 0.03, 0.25)


@sound(3, -13)
def giant_strikes(rng, k):
    # he takes a breath with the shovel over his head, and roars it down (0.77 s)
    f = rng.uniform(98, 110)
    x = np.zeros(count(1.85))
    place(x, slower(air(rng, 0.28, ((0, "oo", 0.4), (1, "ah", 0.8)), ((0, 0), (0.7, 1), (1, 0)), 1.0, 1.2), 1.5), 0, 0.30)
    v = dead_voice(rng, 0.85, ((0, f * 1.2), (0.16, f * 1.75), (0.45, f * 1.35), (0.75, f), (1, f * 0.65)), ((0, "ah", 0.7), (0.15, "ah", 1.0), (0.5, "oh", 0.9), (1, "uh", 0.4)),
                   ((0, 0), (0.12, 0.9), (0.35, 1), (0.7, 0.6), (1, 0)), growl=0.5, rough=0.10, double=0.42, press=0.7, breath=1.3, size=1.2, hard=2.0)
    place(x, slower(v, 1.55), 0.40, 1.0)
    return fade(x, 0.02, 0.2)


@sound(3, -17)
def giant_grunts(rng, k):
    d, f = rng.uniform(0.32, 0.42), rng.uniform(92, 112)
    v = dead_voice(rng, d, ((0, f), (0.2, f * 1.5), (0.5, f * 1.1), (1, f * 0.6)), ((0, "mm", 0.3), (0.2, "oh", 0.9), (0.6, "uh", 0.6), (1, "mm", 0.2)), ((0, 0.1), (0.15, 1), (0.5, 0.6), (1, 0)),
                   growl=0.5, rough=0.12, double=0.45, press=0.7, breath=1.4, size=1.2, hard=2.0)
    return fade(slower(v, 1.5), 0.004, 0.1)


@sound(2, -13)
def giant_dies(rng, k):
    # down on its knees, and then on its face
    d, f = 1.7, rng.uniform(92, 104)
    v = dead_voice(rng, d, ((0, f * 1.5), (0.08, f * 1.8), (0.4, f * 1.2), (0.7, 58), (1, 26)), ((0, "ah", 1.0), (0.35, "oh", 0.8), (0.7, "uh", 0.6), (1, "mm", 0.2)),
                   ((0, 0.2), (0.05, 1), (0.4, 0.8), (0.75, 0.4), (1, 0)), growl=0.5, rough=0.10, double=0.42, press=0.7, breath=1.3, size=1.2, hard=2.0)
    x = np.zeros(count(3.3))
    place(x, slower(v, 1.55), 0, 1.0)
    return fade(x, 0.004, 0.6)


@sound(3, -15)
def swings(rng, k):
    # something long and heavy goes through the air: a gravedigger's shovel; at its fastest after 0.35 s
    x = np.zeros(count(0.85))
    lower = gust(rng, 0.75, (0, 110), (0.48, 460), (1, 140), wide=1.0, peak=0.46)
    place(x, shaken(rng, lower, 17, 0.35), 0, 1.0)
    place(x, gust(rng, 0.62, (0, 600), (0.46, 2500), (1, 700), wide=0.9, peak=0.46), 0.06, 0.45)
    return fade(x, 0.02, 0.12)


@sound(3, -11)
def shovel(rng, k):
    # its blade goes into the ground as deep as an arm
    x = np.zeros(count(1.9))
    place(x, tap(rng, 80, 0.9, 0.34), 0, 1.3)
    place(x, tap(rng, 230, 1.1, 0.18), 0, 1.1)
    own = notes(rng, rng.uniform(420, 520), 8200, 40)
    for at, g in ((0.0, 1.0), (0.014, 0.6), (0.034, 0.35)):
        place(x, struck(rng, "iron", own, longer=0.55, tilt=0.3), at, 0.40 * g)
        place(x, tap(rng, 2600, 1.4, 0.030), at, 0.9 * g)
    place(x, struck(rng, "stone", 260, 4200, 40, longer=1.0, tilt=0.8), 0.008, 0.7)
    place(x, falls(rng, 1.3, 190, (700, 4600)), 0.06, 0.24)
    return fade(squash(x, 1.3), 0, 0.5)


@sound(4, -28)
def lantern(rng, k):
    # it swings from his belt: a dry hook, and loose panes
    d = rng.uniform(0.42, 0.60)
    x = np.zeros(count(d + 0.4))
    place(x, hinge(rng, d, 1, rng.uniform(1050, 1190)), 0, 1.0)
    for _ in range(3):
        place(x, struck(rng, "glass", rng.uniform(1900, 3200), 10000, 12, longer=0.22), rng.uniform(0.05, d), rng.uniform(0.14, 0.36))
    place(x, clack(rng, 1100, 1.2, 0.2), d * 0.9, 0.75)
    return fade(x, 0.005, 0.15)


@sound(3, -12)
def topples(rng, k):
    # something as heavy as a horse falls down, and lies
    x = np.zeros(count(1.7))
    place(x, drum(rng, 40, 0.50, 0.45), 0, 1.4)
    place(x, cloth(rng, 0.7), 0.0, 0.30)
    for at, g in ((rng.uniform(0.16, 0.24), 0.6), (rng.uniform(0.36, 0.48), 0.35)):
        place(x, drum(rng, rng.uniform(56, 72), 0.24, 0.4), at, g)
    place(x, rattles(rng, 0.8, ((0, 40), (0.8, 3)), 420, 1200), 0.03, 0.16)
    place(x, falls(rng, 1.1, 90, (700, 3600)), 0.08, 0.10)
    return fade(squash(x, 1.2), 0, 0.5)


# ------------------------------------------------------------------------------------------------ bones with a rifle


@sound(4, -23)
def teeth(rng, k):
    # it has no throat: its teeth go, once and again, like cold
    x = np.zeros(count(1.5))
    at = 0.03
    for _ in range(2 + k % 2):
        n = int(rng.integers(5, 10))
        each = 1 / rng.uniform(13, 18)
        for i in range(n):
            g = np.sin(np.pi * (i + 1) / (n + 1)) * rng.uniform(0.5, 1)
            # (never the same tooth twice; and the skull sounds along)
            place(x, struck(rng, "bone", rng.uniform(1500, 2900), 9500, 24, longer=0.30), at, 0.6 * g)
            place(x, tap(rng, rng.uniform(2800, 4600), 1.0, 0.006), at, 0.7 * g)
            place(x, tap(rng, rng.uniform(620, 760), 0.5, 0.018), at, 0.35 * g)
            at += each * rng.uniform(0.75, 1.35)
        at += rng.uniform(0.14, 0.28)
    return fade(x, 0.002, 0.1)


@sound(3, -9.5)
def rifle(rng, k):
    # an old charge out of an old barrel: more smoke than speed, and the hills give it back
    x = shot(rng, 2.3, 0.0036, ((25, -9), (70, 5), (320, 3), (1200, -3), (4200, -7), (10000, -14), (20000, -26)),
             ((40, 0.90), (120, 0.75), (400, 0.62), (1500, 0.32), (6000, 0.18), (16000, 0.10)), 1.35, (150, 38, 0.38, 1.1), (0.55, 2.1, -7.0), 2.4)
    place(x, clack(rng, 700, 1.1, 0.3), 0.020, 0.05)
    return fade(x, 0, 0.6)


@sound(3, -18)
def stabs(rng, k):
    # a lunge with the bayonet (0.43 s until it is there): every bone in it moves, and iron goes through the air
    x = np.zeros(count(0.80))
    place(x, rattles(rng, 0.5, ((0, 20), (0.35, 70), (0.5, 10)), 800, 2300), 0, 0.40)
    place(x, gust(rng, 0.34, (0, 900), (0.6, 4200), (1, 1500), wide=0.9, peak=0.65), 0.20, 0.8)
    place(x, struck(rng, "iron", notes(rng, 1450, 10000, 16), longer=0.9), 0.40, 0.18)
    return fade(x, 0.01, 0.15)


@sound(5, -25)
def bones(rng, k):
    # bones that walk
    x = np.zeros(count(0.35))
    place(x, tap(rng, rng.uniform(260, 360), 0.9, 0.03), 0, 0.8)
    place(x, struck(rng, "bone", rng.uniform(520, 760), 5200, 18, longer=0.9), 0, 0.7)
    place(x, rattles(rng, 0.25, ((0, 75), (0.25, 5)), 900, 2600), 0.01, 0.55)
    return fade(x, 0, 0.08)


@sound(3, -15)
def bones_fall(rng, k):
    # nothing holds them together any more; the skull is last, and rolls
    x = np.zeros(count(2.3))
    for _ in range(14):
        at = rng.uniform(0, 0.55) ** 1.2
        g = rng.uniform(0.4, 1)
        place(x, struck(rng, "bone", 700 * 2 ** rng.uniform(-0.5, 1.1), 5400, 34, longer=1.45, hard=1.3), at, 1.1 * g)
        place(x, tap(rng, 450 * 2 ** rng.uniform(-1, 1.3), 1.1, 0.028), at, 0.72 * g)
    place(x, crumbs(rng, 1.3, ((0, 60), (0.4, 78), (1.3, 2)), lambda r: struck(r, "bone", r.uniform(700, 2600), 9000, 26, longer=1.4 * r.uniform(0.5, 1.2), hard=1.4), 24, 1.5), 0.05, 0.75)
    own = notes(rng, rng.uniform(560, 680), 5200, 30)
    for at, g in bounces(rng, 0.24, 0.74, 8):
        place(x, struck(rng, "bone", own, longer=1.7), 0.62 + at, 0.45 * g)
        place(x, tap(rng, 900, 1.1, 0.012), 0.62 + at, 0.3 * g)
    return fade(x, 0, 0.3)


@sound(3, -17)
def iron_falls(rng, k):
    # a rifle or a shovel, let go of: iron at one end, wood at the other
    x = np.zeros(count(1.3))
    for i, (at, g) in enumerate(bounces(rng, 0.17, 0.62, 5)):
        if i % 2 == 0:
            place(x, struck(rng, "wood", rng.uniform(260, 420), 4200, 34, longer=0.7), at, 0.5 * g)
            place(x, tap(rng, rng.uniform(420, 700), 1.2, 0.040), at, 0.9 * g)
        else:
            place(x, struck(rng, "iron", rng.uniform(640, 900), 8200, 34, longer=0.5, tilt=0.3), at, 0.45 * g)
            place(x, tap(rng, 2300, 1.4, 0.018), at, 0.9 * g)
    place(x, tap(rng, 140, 0.9, 0.12), 0, 0.8)
    place(x, rattles(rng, 0.7, ((0, 30), (0.7, 3)), 900, 3000, "iron", 0.25), 0.02, 0.16)
    return fade(x, 0, 0.25)


# ------------------------------------------------------------------------------------------------ a guard


def helmet(rng, x):
    """A voice in a shut helmet."""
    y = inside(x, (240, 4), (680, 4), (1500, 3.2), wide=0.30)
    return low(unit(y), 2000, 1) + 0.07 * unit(together(x, struck(rng, "iron", 420, 3600, 20, d=0.10, longer=0.3)))[:len(x)]


@sound(4, -21)
def guard(rng, k):
    # one hears it breathe in there
    i, o = rng.uniform(0.55, 0.75), rng.uniform(0.7, 0.95)
    x = np.zeros(count(i + o + 0.35))
    place(x, air(rng, i, ((0, "eh", 0.4), (1, "er", 0.6)), ((0, 0), (0.5, 1), (0.92, 0.7), (1, 0)), 0.9, 1.1), 0, 0.75)
    place(x, tap(rng, 900, 0.8, 0.02), i + 0.04, 0.25)
    f = rng.uniform(80, 96)
    place(x, air(rng, o, ((0, "uh", 0.6), (0.5, "oh", 0.5), (1, "oo", 0.3)), ((0, 0), (0.15, 1), (0.6, 0.6), (1, 0)), 0.9, 1.15), i + 0.12, 0.8)
    if k % 2:
        place(x, dead_voice(rng, o, ((0, f), (0.4, f * 1.2), (1, f * 0.8)), ((0, "er", 0.3), (0.5, "uh", 0.6), (1, "mm", 0.2)), ((0, 0), (0.3, 1), (1, 0)), growl=0.5, rough=0.1, size=1.2), i + 0.12, 0.8)
    return fade(helmet(rng, x), 0.02, 0.15)


@sound(4, -15)
def guard_shouts(rng, k):
    # an order, in no language any more; then it fires (0.6 s)
    x = np.zeros(count(1.05))
    f, at = rng.uniform(150, 178), 0.0
    for n, says, by in ((rng.uniform(0.19, 0.24), ("eh", "ah", "oh", "er")[k], 1.0), (rng.uniform(0.36, 0.44), ("ah", "oh", "ah", "ah")[k], 1.1)):
        g = f * by
        place(x, dead_voice(rng, n, ((0, g), (0.2, g * 1.5), (0.6, g * 1.45), (1, g * 0.95)), ((0, "uh", 0.5), (0.2, says, 0.9), (0.6, "ah", 1.0), (1, "uh", 0.3)),
                            ((0, 0), (0.08, 1), (0.6, 0.85), (1, 0)), growl=0.25, rough=0.11, double=0.15, press=0.9, breath=1.0, size=1.0, rasp=0.21, hard=2.1), at, 1.0)
        at += n + 0.05
    return fade(helmet(rng, x), 0.004, 0.12)


@sound(2, -16)
def guard_dies(rng, k):
    d, f = 1.3, rng.uniform(104, 122)
    v = dead_voice(rng, d, ((0, f * 1.4), (0.1, f * 1.6), (0.5, f), (0.8, 44), (1, 25)), ((0, "ah", 1.0), (0.4, "uh", 0.7), (0.8, "er", 0.4), (1, "mm", 0.2)), ((0, 0.2), (0.06, 1), (0.5, 0.6), (1, 0)),
                   growl=0.45, rough=0.08, double=0.35, press=0.7, breath=1.3, size=1.15, hard=1.9)
    return fade(helmet(rng, v), 0.004, 0.3)


@sound(5, -22)
def armor(rng, k):
    # plates that have no straps left to speak of, over a heavy boot
    x = np.zeros(count(0.55))
    place(x, drum(rng, 60, 0.14, 0.4), 0, 0.9)
    for i in range(4):
        at = 0.0 if i == 0 else rng.uniform(0.02, 0.16)
        g = 1.0 if i == 0 else rng.uniform(0.3, 0.7)
        place(x, struck(rng, "iron", rng.uniform(400, 1000), 6200, 28, longer=0.45, tilt=0.6), at, 0.40 * g)
        place(x, tap(rng, rng.uniform(1500, 2300), 1.3, 0.019), at, 0.80 * g)
    place(x, rattles(rng, 0.35, ((0, 45), (0.35, 5)), 700, 2600, "iron", 0.3), 0.01, 0.20)
    place(x, cloth(rng, 0.30), 0, 0.14)
    return fade(x, 0, 0.12)


@sound(3, -13)
def armor_falls(rng, k):
    # breastplate, shoulders, helmet: each by itself
    x = np.zeros(count(2.3))
    for at, by, g in ((0.0, 1.0, 1.0), (rng.uniform(0.10, 0.20), 2.1, 0.7), (rng.uniform(0.25, 0.42), 1.5, 0.8), (rng.uniform(0.45, 0.65), 2.9, 0.55), (rng.uniform(0.7, 0.9), 2.4, 0.45)):
        own = notes(rng, 340 * by * rng.uniform(0.94, 1.06), 6200, 28)
        for b, h in bounces(rng, 0.15, 0.5, 4):
            place(x, struck(rng, "iron", own, longer=0.55, tilt=0.6), at + b, 0.55 * g * h)
            place(x, tap(rng, 1820, 1.5, 0.020), at + b, g * h)
    place(x, drum(rng, 56, 0.30, 0.4), 0.02, 1.0)
    place(x, rattles(rng, 1.6, ((0, 38), (0.5, 50), (1.6, 1)), 700, 2600, "iron", 0.3), 0, 0.24)
    return fade(squash(x, 1.1), 0, 0.4)


# ------------------------------------------------------------------------------------------------ a spectre


def choir(rng, d, tones, says, way, breath=0.7, size=1.0):
    """Many that sing far down: a voice for each of `tones` (Hz, how strong)."""
    out = np.zeros(count(d))
    for f, g in tones:
        by = 2 ** (rng.uniform(-0.12, 0.12) / 12)
        v = throat(rng, d, ((0, f * by * 0.985), (0.3, f * by), (0.7, f * by * 1.006), (1, f * by * 0.98)), mouth(d, *says), rough=0.010, press=0.35, breath=breath, wide=0.8, size=size * rng.uniform(0.95, 1.05), strength=way)
        out += g * unit(v)
    return unit(out)


@sound(3, -21)
def spectre(rng, k):
    # it hums to itself, in more voices than one
    d = rng.uniform(2.4, 3.0)
    f = (98.0, 110.0, 92.5)[k % 3]
    x = np.zeros(count(d + 0.8))
    place(x, choir(rng, d, ((f, 1.0), (f * 1.5, 0.7), (f * 1.782, 0.5), (f * 2.38, 0.25)), ((0, "oo", 0.2), (0.4, "oh", 0.5), (0.7, "oo", 0.4), (1, "oo", 0.15)), ((0, 0), (0.35, 1), (0.7, 0.8), (1, 0)), 0.8, 1.1), 0, 1.0)
    place(x, whispers(rng, d * 0.8, 0.9, 0.95), 0.3, 0.14)
    return fade(haunted(rng, x, 1.5, 0.25), 0.05, 0.6)


@sound(3, -14)
def spectre_throws(rng, k):
    # three lights wake over its hand, one after another; then (1.07 s) it lets them go
    x = np.zeros(count(2.3))
    for i, f in enumerate((587.3, 698.5, 880.0)):
        n = 1.15 - 0.30 * i
        t = t_of(n)
        w = np.interp(t, (0, n - 0.10, n), (0, 1, 0)) ** 1.5
        tone = sum(a * np.sin(2 * np.pi * f * m * t * (1 + 0.0007 * np.sin(2 * np.pi * 5 * t))) for m, a in ((1, 1.0), (1.004, 0.7), (2.0, 0.3), (3.01, 0.12)))
        place(x, tone * w, 0.02 + 0.30 * i, 0.22)
        place(x, struck(rng, "glass", f * 2, 12000, 12, longer=0.7), 0.02 + 0.30 * i, 0.20)
    place(x, gust(rng, 1.10, (0, 260), (1, 1900), wide=0.9, peak=0.95), 0, 0.40)
    place(x, cry(rng, 1.0, rng.uniform(215, 245), (0, 0.8), (0.12, 1.3), (0.4, 1.25), (1, 0.6), press=0.6, breath=1.3), 0.95, 1.0)
    for at in (1.07, 1.16, 1.25):
        place(x, gust(rng, 0.55, (0, 3600), (0.3, 1500), (1, 380), wide=1.1, peak=0.08), at, 0.42)
    return fade(haunted(rng, x, 1.2, 0.16), 0.02, 0.5)


@sound(2, -16)
def spectre_dies(rng, k):
    # the voices break off, one after the other, and the coat falls empty
    x = np.zeros(count(2.9))
    for f, n, g in ((220.0, 1.75, 0.8), (261.6, 1.45, 0.7), (330.0, 1.10, 0.6), (440.0, 0.80, 0.55)):
        v = throat(rng, n, ((0, f), (0.12, f * 1.12), (0.4, f * 1.06), (0.85, f * 1.0), (1, f * 0.8)), mouth(n, (0, "ah", 0.9), (0.5, "oh", 0.8), (1, "oo", 0.3)), rough=0.02, press=0.45, breath=1.1, wide=0.8, size=1.0,
                   strength=((0, 0), (0.06, 1), (0.6, 0.8), (0.92, 0.6), (1, 0)))
        place(x, unit(v), 0, g)
    place(x, cloth(rng, 0.9), 0.9, 0.45)
    place(x, tap(rng, 210, 1.1, 0.16), 1.45, 0.35)
    place(x, gust(rng, 1.3, (0, 500), (0.4, 900), (1, 300), wide=1.4, peak=0.3), 0.9, 0.18)
    return fade(haunted(rng, x, 1.6, 0.22), 0.004, 0.8)


def rolls_out(rng, d, own, stuff, slow=7.5, fast=19.0, longer=0.25):
    """A hoop that has fallen on its side goes round and round, quicker and flatter, and lies; `own`: its notes, a few to choose from."""
    x = np.zeros(count(d + 0.4))
    t, i = 0.0, 0
    while t < d:
        k = t / d
        g = (1 - k) ** 0.7 * rng.uniform(0.5, 1)
        place(x, struck(rng, stuff, own[i % len(own)], longer=longer), t, g)
        place(x, tap(rng, 1500 * 2 ** rng.uniform(-0.7, 0.9), 1.0, 0.013), t, 0.45 * g)
        t += max(0.02, 1 / (slow * (fast / slow) ** (k ** 1.4)) * (1 + 0.16 * rng.standard_normal()))
        i += 1
    scrapes_ = painted(rng, d, lambda f, t_: over(f, (500, -24), (1600, -4), (4000, 0), (9000, -10)), 512)
    place(x, unit(scrapes_) * np.linspace(1, 0, count(d)), 0, 0.22)
    return x


@sound(3, -18)
def crown(rng, k):
    # a ring of iron thorns falls out of the air, and takes a while to lie still
    x = np.zeros(count(1.9))
    own = [notes(rng, 880 * rng.uniform(0.93, 1.07), 9300, 24) for _ in range(3)]
    for at, g in bounces(rng, 0.20, 0.62, 3):
        place(x, struck(rng, "iron", own[0], longer=0.45), at, 0.64 * g)
        place(x, tap(rng, 2600, 1.1, 0.014), at, 0.38 * g)
    place(x, rolls_out(rng, 0.90, own, "iron"), 0.40, 0.46)
    return fade(x, 0, 0.2)


# ------------------------------------------------------------------------------------------------ a wraith


@sound(4, -21)
def wraith(rng, k):
    # air drawn in over something burned, and torn cloth behind it
    d = rng.uniform(1.3, 1.7)
    x = np.zeros(count(d + 0.6))
    v = air(rng, d, ((0, "oo", 0.3), (0.35, "eh", 0.8), (0.75, "ah", 0.7), (1, "oo", 0.2)), ((0, 0), (0.5, 0.8), (0.8, 1), (1, 0)), 0.6, 0.95)
    place(x, shaken(rng, v, 31, 0.40, 0.4), 0, 1.0)
    place(x, whispers(rng, d * 0.9, 0.9, 0.92), 0.05, 0.45)
    for _ in range(4):
        place(x, cloth(rng, rng.uniform(0.08, 0.16)), rng.uniform(0, d), rng.uniform(0.15, 0.30))
    return fade(haunted(rng, x, 1.0, 0.15), 0.04, 0.3)


@sound(3, -15)
def wraith_cries(rng, k):
    # it has seen somebody warm
    d = 1.0
    x = np.zeros(count(1.5))
    f = rng.uniform(690, 760)
    for by, g in ((1.0, 1.0), (1.02, 0.7), (0.5, 0.45)):
        way = tuple((a, f * by * curve(a, (0, 0.7), (0.07, 1.4), (0.3, 1.62), (0.6, 1.5), (1, 0.7)) * (1 + 0.03 * np.sin(2 * np.pi * 7 * a * d))) for a in np.linspace(0, 1, 50))
        v = throat(rng, d, way, mouth(d, (0, "eh", 0.8), (0.2, "ah", 1.0), (0.7, "eh", 1.0), (1, "uh", 0.4)), rough=0.06, double=0.16, press=0.9, breath=0.6, wide=0.88, size=0.76,
                   strength=((0, 0.2), (0.04, 1), (0.55, 0.9), (1, 0)))
        place(x, unit(v), 0, g)
    x = shaken(rng, squash(dry(rng, x, 0.25), 2.5), 52, 0.18, 0.4)
    return fade(haunted(rng, x, 1.1, 0.10), 0.01, 0.4)


@sound(1, -17, loops=True)
def drinks(rng, k):
    # what is warm goes out of one, a draught every half second, for as long as it holds on
    d, each = 3.0, 0.5
    m = count(d)
    y = np.zeros(m + count(0.6))
    for i in range(int(d / each)):
        at = i * each
        place(y, air(rng, 0.44, ((0, "oo", 0.32), (0.6, "eh", 0.64), (1, "ih", 0.45)), ((0, 0), (0.65, 1), (1, 0)), 0.76, 0.95), at, 1.0)
        place(y, gust(rng, 0.42, (0, 250), (1, 660), wide=1.0, peak=0.7), at, 0.33)
        # (and its own heart, that has not had anything to do for long)
        place(y, tap(rng, 70, 0.7, 0.14), at + 0.02, 0.4)
        place(y, tap(rng, 62, 0.7, 0.12), at + 0.20, 0.28)
        v = throat(rng, 0.42, ((0, 248), (1, 470)), mouth(0.42, (0, "oo", 0.3), (1, "ih", 0.5)), rough=0.05, press=0.25, breath=1.4, size=0.9, strength=((0, 0), (0.6, 1), (1, 0)))
        place(y, unit(v), at, 0.40)
    y[:count(0.6)] += y[m:]
    return y[:m]


@sound(2, -15)
def wraith_dies(rng, k):
    # it is torn from top to bottom, and there was nothing in it but smoke
    x = np.zeros(count(2.2))
    f = rng.uniform(600, 680)
    place(x, shaken(rng, cry(rng, 0.9, f, (0, 1.0), (0.1, 1.6), (0.4, 1.4), (1, 0.4), press=0.7, breath=1.6), 47, 0.5, 0.4), 0, 0.9)
    for at, n, g in ((0.10, 0.34, 0.8), (0.40, 0.55, 1.0)):
        rip = painted(rng, n, lambda f_, t: -5 * np.abs(np.log2(np.maximum(f_, 20) / (900 * 2 ** (2.0 * t / n)))) ** 1.3, 512)
        place(x, unit(rip) * (1 + 0.95 * np.clip(drift(rng, n, 120), -1.0, 1.8)) * np.interp(t_of(n), (0, 0.04, n * 0.8, n), (0, 1, 0.8, 0)), at, g * 0.8)
    place(x, gust(rng, 1.4, (0, 420), (1, 3000), wide=1.2, peak=0.35), 0.6, 0.45)
    return fade(haunted(rng, x, 1.2, 0.12), 0.004, 0.6)


# ------------------------------------------------------------------------------------------------ a banshee


@sound(4, -21)
def weeps(rng, k):
    # somebody cries, over there; one ought not to go and look
    x = np.zeros(count(3.1))
    at, f = 0.05, rng.uniform(450, 520)
    for i in range(3 + k % 3):
        n = rng.uniform(0.27, 0.47)
        top = f * 2 ** (rng.uniform(-2, 3) / 12)
        v = throat(rng, n, ((0, top), (0.2, top * 1.04), (0.6, top * 0.94), (1, top * 0.90)), mouth(n, (0, "oo", 0.4), (0.3, "uh", 0.6), (1, "oo", 0.3)), rough=0.012, press=0.45, breath=0.66, wide=0.92,
                   size=0.84, strength=((0, 0), (0.12, 1), (0.5, 0.6), (1, 0)))
        place(x, unit(v) * (1 + 0.21 * np.sin(2 * np.pi * 7.3 * t_of(n))[:len(v)]), at, rng.uniform(0.6, 1))
        at += n + 0.03
        # she draws breath between
        m = rng.uniform(0.14, 0.22)
        place(x, air(rng, m, ((0, "ih", 0.4), (1, "eh", 0.6)), ((0, 0), (0.7, 1), (1, 0)), 0.9, 0.84), at, 0.20)
        at += m + rng.uniform(0.02, 0.16)
    return fade(haunted(rng, x, 1.8, 0.30), 0.02, 0.6)


@sound(2, -15)
def draws_breath(rng, k):
    # a breath that takes the air out of the room: one second to get behind something
    d = 1.05
    x = np.zeros(count(d))
    place(x, air(rng, d, ((0, "oo", 0.4), (0.5, "eh", 0.8), (1, "ah", 1.0)), ((0, 0.05), (0.5, 0.5), (0.95, 1), (1, 0.6)), 0.8, 0.88), 0, 1.0)
    place(x, gust(rng, d, (0, 420), (0.6, 1300), (1, 4200), wide=1.3, peak=0.97), 0, 0.5)
    v = throat(rng, d, ((0, 250), (0.5, 330), (1, 520)), mouth(d, (0, "oo", 0.3), (1, "eh", 0.9)), rough=0.08, double=0.2, press=0.3, breath=2.0, size=0.85, strength=((0, 0), (0.5, 0.25), (1, 1)))
    place(x, unit(v), 0, 0.22)
    return fade(x, 0.05, 0.02)


@sound(3, -8.5)
def screams(rng, k):
    # ... and here it comes
    d = 1.55
    x = np.zeros(count(d + 0.9))
    f = rng.uniform(940, 1020)
    for i, (by, g) in enumerate(((1.0, 1.0), (1.007, 0.8), (1.26, 0.40), (0.5, 0.37))):
        way = tuple((a, f * by * curve(a, (0, 0.8), (0.06, 1.66), (0.3, 1.81), (0.6, 1.69), (1, 0.72)) * (1 + 0.031 * np.sin(2 * np.pi * (6.3 * a * d + 0.3 * i)))) for a in np.linspace(0, 1, 50))
        v = throat(rng, d, way, mouth(d, (0, "eh", 0.9), (0.2, "ah", 1.0), (0.7, "eh", 1.0), (1, "uh", 0.4)), rough=0.042, double=0.12, press=0.9, breath=0.42, wide=0.89, size=0.72,
                   strength=((0, 0.2), (0.03, 1), (0.55, 0.9), (1, 0)))
        place(x, unit(v), 0, g)
    x = squash(dry(rng, x, 0.13), 2.5)
    # what stands about in the room answers
    place(x, gust(rng, 0.8, (0, 260), (0.3, 900), (1, 160), wide=1.2, peak=0.08), 0, 0.25)
    return fade(haunted(rng, x, 1.6, 0.08), 0.002, 0.8)


@sound(2, -16)
def banshee_dies(rng, k):
    # the scream becomes a song, and the song a breath
    d = 2.6
    x = np.zeros(count(d + 0.8))
    f = rng.uniform(600, 640)
    for by, g in ((1.0, 1.0), (0.749, 0.5), (1.004, 0.6)):
        v = throat(rng, d, ((0, f * by * 1.5), (0.07, f * by * 1.7), (0.22, f * by), (0.5, f * by * 1.001), (0.58, f * by * 0.75), (1, f * by * 0.75)),
                   mouth(d, (0, "ah", 1.0), (0.25, "ah", 0.7), (0.6, "oo", 0.5), (1, "oo", 0.2)), rough=0.010, press=0.42, breath=0.7, wide=0.8, size=0.86, strength=((0, 0.2), (0.04, 1), (0.25, 0.7), (0.6, 0.5), (1, 0)))
        place(x, unit(v), 0, g)
    place(x, crumbs(rng, 2.2, ((0, 4), (0.8, 40), (2.2, 6)), lambda r: ring(0.4, [(r.uniform(2200, 6200), 1, r.uniform(0.1, 0.35))], 0.001)), 0.4, 0.05)
    return fade(haunted(rng, x, 2.0, 0.3), 0.003, 0.9)


# ------------------------------------------------------------------------------------------------ the Pale Reaper


@sound(3, -17)
def reaper(rng, k):
    # it does not breathe: a whole graveyard does
    d = 1.7
    f = (73.4, 69.3, 77.8)[k % 3]
    x = np.zeros(count(d + 0.3))
    place(x, air(rng, d, ((0, "oo", 0.3), (0.45, "oh", 0.7), (1, "oo", 0.2)), ((0, 0), (0.45, 1), (1, 0)), 0.8, 1.1), 0, 0.6)
    place(x, choir(rng, d, ((f, 1.0), (f * 1.498, 0.6), (f * 2.12, 0.35)), ((0, "oo", 0.3), (0.5, "oh", 0.6), (1, "oo", 0.2)), ((0, 0), (0.4, 1), (0.7, 0.8), (1, 0)), 0.9, 1.2), 0, 0.9)
    return fade(haunted(rng, slower(x, 2.0), 2.0, 0.25), 0.1, 0.8)


@sound(2, -9)
def reaper_roars(rng, k):
    # all of them at once (1.7 s), and the bell of a church that is not there
    x = np.zeros(count(3.4))
    f = (100.0, 97.0)[k % 2]
    v = dead_voice(rng, 1.25, ((0, f * 1.2), (0.12, f * 1.75), (0.45, f * 1.35), (0.75, f), (1, f * 0.65)), ((0, "ah", 0.7), (0.12, "ah", 1.0), (0.5, "oh", 0.9), (1, "uh", 0.4)),
                   ((0, 0), (0.08, 0.9), (0.35, 1), (0.7, 0.6), (1, 0)), growl=0.5, rough=0.10, double=0.42, press=0.7, breath=1.3, size=1.2, hard=2.0)
    place(x, slower(v, 1.55), 0, 1.0)
    for f_, g in ((349.2, 0.16), (466.2, 0.14), (554.4, 0.10)):
        place(x, cry(rng, 2.0, f_, (0, 0.8), (0.12, 1.3), (0.5, 1.15), (1, 0.6), press=0.6, breath=1.3), 0.02, g)
    place(x, toll(rng, 116.5, 1.2, 0.2, d=3.2), 0.05, 0.16)
    return fade(haunted(rng, squash(x, 1.3), 2.2, 0.09), 0.01, 0.9)


@sound(3, -12)
def scythe(rng, k):
    # a blade as long as a door goes by: at its fastest after half a second, and the steel sings
    x = np.zeros(count(1.6))
    place(x, gust(rng, 0.95, (0, 130), (0.52, 620), (1, 170), wide=1.0, peak=0.52), 0, 1.0)
    place(x, gust(rng, 0.80, (0, 900), (0.52, 4600), (1, 1100), wide=0.8, peak=0.54), 0.08, 0.55)
    n = 1.4
    t = t_of(n)
    w = np.interp(t, (0, 0.40, 0.52, 0.75, n), (0, 0.5, 1, 0.45, 0))
    # (it comes, and it goes: what it sings falls as it passes)
    falls_ = 1 - 0.045 * np.clip((t - 0.38) / 0.3, 0, 1)
    ph = 2 * np.pi * np.cumsum(falls_) / SR
    sings = sum(a * np.sin(f * ph + rng.uniform(0, 6.28)) for f, a in zip(notes(rng, 690, 7600, 18), rng.uniform(0.3, 1, 18)))
    place(x, unit(sings) * w, 0, 0.22)
    return fade(x, 0.02, 0.3)


@sound(2, -9)
def scythe_bites(rng, k):
    # the point goes into the ground, and the ground opens
    x = np.zeros(count(3.0))
    place(x, tap(rng, 70, 0.9, 0.55), 0, 1.4)
    place(x, tap(rng, 240, 1.2, 0.26), 0, 1.1)
    place(x, struck(rng, "iron", 480, 9000, 44, longer=1.2, tilt=0.2), 0, 0.40)
    place(x, tap(rng, 3400, 1.3, 0.036), 0, 1.0)
    for at in (0.012, 0.07, 0.15, 0.26):
        b = at * rng.uniform(0.8, 1.2)
        place(x, struck(rng, "stone", rng.uniform(140, 320), 4200, 44, longer=1.5, tilt=0.8), b, 0.65)
        place(x, tap(rng, rng.uniform(400, 1500), 1.3, 0.08), b, 0.8)
    place(x, grinds(rng, 0.9, ((0, 0), (0.05, 1), (0.5, 0.5), (1, 0)), 150), 0.05, 0.6)
    place(x, falls(rng, 1.9, 300, (700, 4600)), 0.10, 0.24)
    return fade(squash(x, 1.3), 0, 0.9)


@sound(2, -13)
def reaper_sinks(rng, k):
    # it goes down into the ground as if that were water, and takes the sound of the room along (0.67 s)
    x = np.zeros(count(1.7))
    place(x, gust(rng, 0.95, (0, 2600), (0.4, 700), (1, 90), wide=1.0, peak=0.35), 0, 1.0)
    f = rng.uniform(190, 215)
    place(x, cry(rng, 0.9, f, (0, 1.2), (0.3, 1.0), (1, 0.28), press=0.35, breath=1.4), 0, 0.6)
    place(x, tap(rng, 48, 0.6, 0.6), 0.55, 1.1)
    place(x, grit(rng, 0.9, ((0, 40), (0.4, 160), (0.9, 10)), 600, 2600, 0.014), 0.1, 0.22)
    return fade(haunted(rng, x, 1.3, 0.2), 0.01, 0.6)


@sound(2, -11)
def reaper_rises(rng, k):
    # ... and is behind somebody (0.73 s until it strikes)
    x = np.zeros(count(1.9))
    place(x, drum(rng, 42, 0.45, 0.3), 0, 1.0)
    place(x, gust(rng, 0.85, (0, 110), (0.7, 1500), (1, 3000), wide=1.0, peak=0.86), 0, 1.0)
    f = rng.uniform(180, 200)
    for by, g in ((1.0, 0.8), (1.189, 0.5), (1.414, 0.4)):
        place(x, cry(rng, 1.2, f * by, (0, 0.45), (0.55, 1.2), (0.7, 1.35), (1, 0.7), press=0.6, breath=1.4), 0.02, g)
    place(x, falls(rng, 1.0, 130, (600, 3600)), 0.05, 0.14)
    return fade(haunted(rng, x, 1.4, 0.18), 0.004, 0.6)


@sound(2, -12)
def reaper_throws(rng, k):
    # cold fire gathers along the blade (0.9 s), and flies off it in a fan
    x = np.zeros(count(2.4))
    place(x, gust(rng, 0.95, (0, 160), (1, 2300), wide=1.0, peak=0.94), 0, 0.7)
    n = 0.95
    t = t_of(n)
    glows = sum(a * np.sin(2 * np.pi * f * t * (1 + 0.002 * np.sin(2 * np.pi * 7 * t))) for f, a in ((349.2, 1.0), (351.0, 0.7), (523.3, 0.6), (740.0, 0.45), (1108.7, 0.2)))
    place(x, glows * np.linspace(0, 1, len(t)) ** 1.6, 0, 0.16)
    place(x, drum(rng, 46, 0.4, 0.3), 0.90, 0.8)
    for i in range(5):
        place(x, gust(rng, 0.8, (0, 4200), (0.25, 1700), (1, 300), wide=1.2, peak=0.06), 0.90 + 0.025 * i, 0.40)
    f = rng.uniform(170, 190)
    place(x, cry(rng, 1.1, f, (0, 0.9), (0.15, 1.35), (0.5, 1.2), (1, 0.6), press=0.65, breath=1.3), 0.82, 0.8)
    return fade(haunted(rng, x, 1.5, 0.16), 0.02, 0.6)


@sound(1, -10)
def reaper_dies(rng, k):
    # everybody it ever fetched lets go of it, and goes up (5 s)
    d = 4.4
    x = np.zeros(count(6.2))
    f = 100.0
    v = dead_voice(rng, 1.9, ((0, f * 1.3), (0.06, f * 1.7), (0.35, f * 1.2), (0.7, 60), (1, 28)), ((0, "ah", 1.0), (0.4, "oh", 0.8), (1, "oo", 0.3)), ((0, 0.2), (0.04, 1), (0.4, 0.7), (1, 0)), growl=0.4, rough=0.08,
                   double=0.4, press=0.75, breath=1.3, size=1.15, hard=2.0)
    place(x, slower(v, 1.9), 0, 1.0)
    for i, (f_, at) in enumerate(((220.0, 0.6), (277.2, 0.9), (329.6, 1.2), (440.0, 1.6), (554.4, 2.0), (659.3, 2.4))):
        n = d - at * 0.7
        v = throat(rng, n, ((0, f_ * 0.9), (0.2, f_), (0.6, f_ * 1.002), (1, f_ * 1.12)), mouth(n, (0, "oo", 0.3), (0.35, "ah", 0.7), (1, "oo", 0.3)), rough=0.010, press=0.35, breath=0.8, wide=0.8, size=0.95,
                   strength=((0, 0), (0.3, 1), (0.6, 0.7), (1, 0)))
        place(x, unit(v), at, 0.42)
    place(x, toll(rng, 98.0, 1.2, 0.15, d=4.5), 0.9, 0.5)
    place(x, gust(rng, 4.0, (0, 200), (1, 3400), wide=1.3, peak=0.5), 1.0, 0.35)
    place(x, falls(rng, 1.5, 120, (500, 3000)), 0.4, 0.10)
    return fade(haunted(rng, x, 2.6, 0.26), 0.004, 1.6)


# ------------------------------------------------------------------------------------------------ the Barrow Beast


@sound(6, -15)
def hooves(rng, k):
    # one of six, each with the weight of a cart on it
    x = np.zeros(count(0.75))
    place(x, drum(rng, rng.uniform(52, 62), 0.30, 0.35), 0, 1.3)
    place(x, struck(rng, "wood", rng.uniform(230, 280), 2600, 22, longer=0.7), 0, 0.27)
    place(x, tap(rng, rng.uniform(900, 1150), 0.9, 0.025), 0, 0.48)
    place(x, grit(rng, 0.5, ((0, 110), (0.15, 70), (0.5, 5)), 700, 3400, 0.012), 0.012, 0.13)
    return fade(squash(x, 1.1), 0, 0.2)


@sound(4, -16)
def snorts(rng, k):
    # like a bull's, but one feels it in the ground
    x = np.zeros(count(1.6))
    # (its nostrils flap: each time a puff)
    puffs = []
    for _ in range(8):
        by = rng.uniform(0.9, 1.1)
        y = np.zeros(count(0.12))
        for hz, lasts, g in ((550, 0.058, 1.0), (1210, 0.037, 0.76), (3620, 0.029, 0.39)):
            place(y, tap(rng, hz * by, 1.2, lasts), 0, g)
        place(y, knock(119, 80, 0.07, 0.012), 0, 0.36)
        puffs.append(y)
    at = 0.0
    for g in (1.0, 0.65)[:1 + (k + 1) % 2]:
        n, r = rng.uniform(0.42, 0.56), rng.uniform(18.5, 21.5)
        place(x, unit(flutters(rng, n, ((0, r * 1.25), (0.4, r), (1, r * 0.75)), puffs, 0.09, ((0, 0.5), (0.08, 1), (0.5, 0.8), (1, 0.1)))), at, g)
        place(x, air(rng, n, ((0, "eh", 0.8), (1, "uh", 0.5)), ((0, 0), (0.06, 1), (0.5, 0.6), (1, 0)), 0.9, 1.3), at, 0.76 * g)
        v = dead_voice(rng, n * 0.6, ((0, 80), (0.3, 95), (1, 60)), ((0, "mm", 0.3), (0.3, "oh", 0.5), (1, "mm", 0.2)), ((0, 0), (0.2, 1), (1, 0)), growl=0.5, rough=0.12, double=0.5, size=1.2)
        place(x, slower(v, 1.4), at, 0.53 * g)
        at += n + rng.uniform(0.08, 0.16)
    return fade(squash(unit(x), 1.5), 0.004, 0.2)


@sound(3, -9)
def beast_roars(rng, k):
    # a bull, a bear, and a door that is torn off (1.7 s)
    f = rng.uniform(90, 100)
    v = dead_voice(rng, 1.2, ((0, f * 1.2), (0.12, f * 1.75), (0.45, f * 1.4), (0.75, f), (1, f * 0.62)), ((0, "ah", 0.7), (0.12, "ah", 1.0), (0.5, "oh", 0.9), (1, "uh", 0.4)),
                   ((0, 0), (0.08, 0.9), (0.35, 1), (0.7, 0.6), (1, 0)), growl=0.5, rough=0.11, double=0.45, press=0.72, breath=1.3, size=1.25, hard=2.1)
    x = np.zeros(count(2.5))
    place(x, slower(v, 1.6), 0, 1.0)
    # (and one feels it)
    n = 1.7
    b = throat(rng, n, ((0, 58), (0.12, 84), (0.45, 67), (0.75, 48), (1, 32)), mouth(n, (0, "oo", 0.4), (0.2, "oh", 0.9), (0.7, "oh", 0.8), (1, "oo", 0.3)), rough=0.08, double=0.4, press=0.6, breath=0.6, wide=0.9, size=1.9,
               strength=((0, 0), (0.12, 1), (0.6, 0.8), (1, 0)))
    place(x, low(unit(b), 300, 2), 0.0, 0.20)
    return fade(squash(x, 1.2), 0.005, 0.5)


@sound(3, -12)
def jaws(rng, k):
    # its long skull shuts (0.67 s after it draws back)
    x = np.zeros(count(1.3))
    v = slower(dead_voice(rng, 0.55, ((0, 80), (0.6, 135), (1, 75)), ((0, "er", 0.3), (0.6, "ah", 0.8), (1, "uh", 0.2)), ((0, 0), (0.55, 1), (0.7, 0.6), (1, 0)), growl=0.5, rough=0.14, double=0.5, press=0.8, size=1.15, hard=2.2), 1.7)
    place(x, v, 0, 0.55)
    for at, g in ((0.66, 1.0), (0.66 + rng.uniform(0.014, 0.024), 0.6)):
        place(x, struck(rng, "bone", rng.uniform(230, 300), 4800, 36, longer=1.7, tilt=0.6), at, 1.1 * g)
        place(x, tap(rng, 1100, 1.1, 0.030), at, 0.9 * g)
    place(x, drum(rng, 64, 0.16, 0.5), 0.66, 0.8)
    return fade(x, 0.01, 0.25)


@sound(3, -14)
def ribs(rng, k):
    # its ribs clap: open, or shut over what glows in there
    x = np.zeros(count(0.95))
    at = 0.0
    for i in range(9):
        place(x, struck(rng, "bone", rng.uniform(190, 420), 3800, 24, longer=1.8, tilt=0.5), at, rng.uniform(0.5, 1))
        place(x, tap(rng, rng.uniform(300, 700), 1.0, 0.025), at, 0.45)
        at += rng.uniform(0.012, 0.050)
    place(x, creak(rng, 0.40, ((0, 60), (0.5, 28), (1, 14)), struck(rng, "wood", 150, 1700, 22, longer=1.2), 0.18, ((0, 1), (1, 0))), 0.02, 0.35)
    return fade(x, 0, 0.25)


@sound(2, -8)
def crashes(rng, k):
    # it has not hit anybody, but it has hit the wall
    x = np.zeros(count(3.0))
    place(x, tap(rng, 90, 0.9, 0.40), 0, 1.4)
    place(x, tap(rng, 260, 1.1, 0.20), 0, 1.0)
    place(x, tap(rng, 900, 1.4, 0.12), 0, 0.6)
    for i in range(12):
        at = rng.uniform(0, 0.5) ** 1.3
        g = rng.uniform(0.4, 1)
        place(x, struck(rng, "stone", 95 * 2 ** rng.uniform(0, 1.6), 4600, 44, longer=1.7, hard=1.2, tilt=0.8), at, 0.63 * g)
        place(x, tap(rng, rng.uniform(400, 2600), 1.2, 0.06), at, 0.57 * g)
        if i % 3 == 0:
            place(x, struck(rng, "wood", rng.uniform(240, 500), 3800, 30, longer=1.2), at, 0.36 * g)
    place(x, falls(rng, 2.2, 600, (600, 5200)), 0.05, 0.34)
    return fade(squash(x, 1.4), 0, 0.9)


@sound(3, -9)
def stamps(rng, k):
    # the ground gives, and runs away from it in a ring
    x = np.zeros(count(2.4))
    place(x, drum(rng, 30, 0.80, 0.55), 0, 1.6)
    place(x, tap(rng, 240, 1.1, 0.16), 0, 0.9)
    place(x, struck(rng, "stone", 120, 2600, 36, longer=1.6, tilt=1.4), 0.006, 0.5)
    rumble = painted(rng, 1.6, lambda f, t: over(f, (20, -8), (45, 0), (90, -5), (220, -18), (700, -40)) - 22 * t, 4096)
    place(x, unit(rumble), 0.02, 0.8)
    place(x, gust(rng, 1.3, (0, 900), (0.3, 380), (1, 120), wide=1.3, peak=0.10), 0.02, 0.7)
    place(x, falls(rng, 1.7, 240, (500, 3800)), 0.12, 0.16)
    return fade(squash(x, 1.3), 0, 0.8)


@sound(2, -13)
def beast_moans(rng, k):
    # it does not know where it is
    f = rng.uniform(100, 112)
    d = 1.4
    way = tuple((a, f * curve(a, (0, 1.1), (0.15, 1.6), (0.5, 1.2), (0.7, 1.3), (1, 0.6)) * (1 + 0.04 * np.sin(2 * np.pi * 2.6 * a * d))) for a in np.linspace(0, 1, 40))
    v = dead_voice(rng, d, way, ((0, "mm", 0.3), (0.2, "oh", 0.9), (0.6, "oh", 0.8), (1, "mm", 0.2)), ((0, 0), (0.12, 1), (0.5, 0.6), (0.7, 0.7), (1, 0)), growl=0.5, rough=0.11, double=0.42, press=0.6, breath=1.6, size=1.2, hard=1.9)
    return fade(slower(v, 1.55), 0.02, 0.4)


@sound(1, -10)
def breaks_ground(rng, k):
    # something that size comes up through the ground: first one feels it, then stones roll, then it is there (2.5 s)
    d = 3.4
    x = np.zeros(count(d))
    t = t_of(2.7)
    grows = np.interp(t, (0, 1.0, 1.7, 2.2, 2.7), (0.15, 0.45, 1, 0.9, 0))
    deep = painted(rng, 2.7, lambda f, t_: over(f, (18, -8), (42, 0), (95, -5), (240, -17), (800, -40)), 4096)
    place(x, unit(deep) * grows, 0, 1.2)
    place(x, grinds(rng, 2.6, ((0, 0.1), (0.4, 0.5), (0.65, 1), (0.9, 0.6), (1, 0)), 130), 0, 0.8)
    place(x, crumbs(rng, 2.7, ((0, 20), (1.0, 120), (1.7, 330), (2.7, 30)), lambda r: tap(r, r.uniform(300, 2400), 0.8, r.uniform(0.010, 0.032))), 0, 0.34)
    for at, g in ((1.05, 0.7), (1.62, 1.3), (1.95, 0.8)):
        place(x, drum(rng, rng.uniform(30, 40), 0.55, 0.7), at, g)
        place(x, struck(rng, "stone", rng.uniform(110, 200), 2800, 36, longer=1.8, tilt=1.2), at, 0.6 * g)
    place(x, falls(rng, 1.6, 300, (500, 4200)), 1.7, 0.18)
    return fade(squash(x, 1.3), 0.15, 0.7)


@sound(1, -9)
def beast_dies(rng, k):
    # the last of its breath, all six legs, and then a hill (5 s)
    x = np.zeros(count(5.6))
    f = 112.0
    v = dead_voice(rng, 1.75, ((0, f * 1.1), (0.06, f * 1.6), (0.3, f * 1.25), (0.65, 66), (1, 26)), ((0, "ah", 1.0), (0.35, "oh", 0.8), (0.75, "uh", 0.5), (1, "mm", 0.2)), ((0, 0.2), (0.04, 1), (0.35, 0.8), (0.75, 0.35), (1, 0)),
                   growl=0.45, rough=0.12, double=0.48, press=0.8, breath=1.3, size=1.15, rasp=0.04, hard=2.3)
    place(x, slower(shaken(rng, v, 36, 0.5, 0.35), 1.95), 0, 1.0)
    for at, g in ((1.5, 0.8), (1.85, 0.7), (2.35, 1.5)):
        place(x, drum(rng, rng.uniform(32, 44), 0.6, 0.5), at, g)
    place(x, rattles(rng, 1.4, ((0, 10), (0.5, 40), (1.4, 3)), 240, 900), 1.9, 0.30)
    place(x, grinds(rng, 2.4, ((0, 0), (0.15, 1), (0.6, 0.5), (1, 0)), 130), 2.4, 0.45)
    place(x, falls(rng, 2.6, 230, (450, 3600)), 2.4, 0.20)
    return fade(squash(x, 1.2), 0.004, 1.4)


@sound(2, -17)
def great_heart(rng, k):
    # what glows between its ribs, twice for every beat
    x = np.zeros(count(0.85))
    for at, g in ((0.0, 1.0), (0.24, 0.7)):
        place(x, knock(92, 38, 0.30, 0.03), at, 1.2 * g)
        place(x, tap(rng, 120, 0.7, 0.10), at, 0.7 * g)
        place(x, tap(rng, 420, 0.8, 0.04), at + 0.004, 0.22 * g)
    return fade(squash(x, 1.4), 0, 0.2)


# ------------------------------------------------------------------------------------------------ the Iron Sexton


@sound(5, -13)
def iron_foot(rng, k):
    # its rams breathe out, and a ton of boiler plate stands on the ground
    x = np.zeros(count(1.25))
    place(x, gust(rng, 0.26, (0, 5200), (1, 2100), wide=0.9, peak=0.12), 0.0, 0.40)
    at = 0.05
    place(x, tap(rng, 75, 0.9, 0.36), at, 1.3)
    place(x, tap(rng, 210, 1.1, 0.20), at, 1.0)
    place(x, struck(rng, "iron", rng.uniform(300, 420), 6200, 40, longer=0.55, tilt=0.5), at, 0.40)
    place(x, tap(rng, 1700, 1.4, 0.026), at, 1.0)
    for _ in range(5):
        b = at + rng.uniform(0.02, 0.24)
        g = rng.uniform(0.15, 0.45)
        place(x, struck(rng, "iron", rng.uniform(420, 1100), 6000, 26, longer=0.35), b, 0.4 * g)
        place(x, tap(rng, rng.uniform(1300, 2600), 1.3, 0.018), b, g)
    place(x, grit(rng, 0.5, ((0, 100), (0.5, 5)), 600, 3200, 0.012), at, 0.16)
    return fade(squash(x, 1.2), 0.002, 0.35)


@sound(3, -16)
def bell(rng, k):
    # the chapel's bell on its back: it was never told that nobody comes any more
    x = toll(rng, (392.0, 387.0, 396.0)[k % 3], 1.25, 0.12, d=2.6)
    return fade(x, 0, 1.4)


@sound(2, -10)
def whistle(rng, k):
    # it has no throat, it has a boiler (1.7 s)
    d = 1.9
    x = np.zeros(count(d + 0.8))
    t = t_of(d)
    slide = np.interp(t, (0, 0.20, 1.45, 1.75, d), (0.55, 1.0, 1.012, 0.90, 0.60))
    w = np.interp(t, (0, 0.06, 0.3, 1.45, d), (0, 0.7, 1, 0.95, 0))
    hiss = unit(painted(rng, d, lambda f, t_: over(f, (300, -30), (900, -12), (2400, 0), (6500, -4), (14000, -18)), 512))
    for f, g in ((311.1, 1.0), (370.0, 0.9), (466.2, 0.8), (622.3, 0.45)):
        ph = 2 * np.pi * np.cumsum(f * slide * (1 + 0.004 * drift(rng, d, 14))) / SR
        pipe = np.sin(ph) + 0.42 * np.sin(2 * ph + 1) + 0.24 * np.sin(3 * ph + 2) + 0.10 * np.sin(5 * ph)
        place(x, pipe * w * (1 + 0.10 * np.clip(drift(rng, d, 45), -2, 2)), 0, 0.30 * g)
    place(x, hiss * w, 0, 0.42)
    f = rng.uniform(92, 102)
    v = slower(dead_voice(rng, 0.9, ((0, f * 0.8), (0.3, f * 1.4), (0.7, f * 1.3), (1, f * 0.7)), ((0, "oh", 0.5), (0.4, "ah", 1.0), (1, "oh", 0.4)), ((0, 0), (0.2, 1), (0.7, 0.9), (1, 0)), growl=0.5, rough=0.12, double=0.45, press=0.85,
                          size=1.15, hard=2.4), 1.9)
    place(x, v, 0.02, 0.7)
    return fade(squash(x, 1.3), 0.004, 0.6)


def cogs(rng, d, way, teeth_, strong=1.0):
    """Wheels that turn, as often a second as `way` says (points (share, turns)): their hum, `teeth_` teeth on each, and what is loose."""
    k = np.linspace(0, 1, count(d))
    turns_ = np.exp(curve(k, *[(a, np.log(b)) for a, b in way])) * (1 + 0.012 * drift(rng, d, 9))
    ph = 2 * np.pi * np.cumsum(turns_) / SR
    x = np.zeros(len(k))
    for m, a in ((1, 0.5), (2, 0.35), (teeth_, 1.0), (teeth_ * 2, 0.5), (teeth_ * 3, 0.28), (teeth_ * 2.5, 0.2)):
        # (what is higher than an ear hears is left out)
        on = np.clip((9000 - turns_ * m) / 2000, 0, 1)
        x += a * np.sin(m * ph + rng.uniform(0, 6.28)) * on * (1 + 0.35 * np.sin(ph))
    return strong * unit(x)


@sound(2, -14)
def winds_up(rng, k):
    # six barrels begin to turn (0.77 s until the first of them fires)
    d = 0.95
    x = np.zeros(count(d))
    way = ((0, 6), (1, 30))
    place(x, clack(rng, 240, 0.9, 1.0), 0, 0.7)
    place(x, cogs(rng, d, way, 22) * np.linspace(0.25, 1, count(d)), 0, 0.29)
    # (the noise of all that is loose goes round with them)
    round_ = 2 * np.pi * np.cumsum(np.exp(np.interp(t_of(d) / d, (0, 1), np.log((6.0, 30.0))))) / SR
    loose = unit(painted(rng, d, lambda f, t: -5 * np.abs(np.log2(np.maximum(f, 20) / (1100 * (0.4 + 0.6 * t / d)))), 512))
    place(x, loose * (1 + 0.5 * np.sin(round_)) * np.linspace(0.2, 1, count(d)), 0, 0.95)
    place(x, creak(rng, d, ((0, 24), (1, 148)), struck(rng, "iron", 520, 6200, 24, d=0.05, longer=0.10), 0.05, ((0, 0.6), (1, 1))), 0, 0.86)
    return fade(x, 0.002, 0.05)


@sound(4, -10)
def great_gun(rng, k):
    # twelve of these a second
    x = shot(rng, 0.95, 0.0022, ((30, -8), (85, 5), (450, 2), (1700, -4), (5000, -5), (11000, -11), (20000, -24)),
             ((50, 0.42), (200, 0.40), (900, 0.27), (3000, 0.16), (16000, 0.09)), 1.7, (170, 44, 0.20, 1.0), (0.34, 1.2, -5.0), 2.6)
    place(x, struck(rng, "plate", rng.uniform(260, 330), 3600, 20, longer=0.12), 0.010, 0.12)
    place(x, clack(rng, 420, 1.0, 0.5), 0.045, 0.06)
    return fade(x, 0, 0.3)


@sound(1, -15, loops=True)
def drill(rng, k):
    # its other arm
    d, turns_, teeth_ = 2.4, 24.6, 22
    round_ = 2 * np.pi * np.cumsum(turns_ * (1 + 0.016 * drift(rng, d + 0.8, 11))) / SR
    x = sum(a * np.sin(m * round_ + rng.uniform(0, 6.28)) for m, a in ((1, 0.3), (teeth_, 1.0), (2 * teeth_, 0.31), (3 * teeth_, 0.19), (4 * teeth_, 0.12), (7 * teeth_, 0.40), (11 * teeth_, 0.24)))
    rough = unit(painted(rng, d + 0.8, lambda f, t: -5 * np.abs(np.log2(np.maximum(f, 20) / 1600)), 512))
    x = 0.5 * unit(x * (1 + 0.35 * np.sin(round_))) + 0.87 * rough * (1 + 0.5 * np.sin(round_)) + 0.17 * rattles(rng, d + 0.8, 30, 520, 1800, "iron", 0.2)
    return round_again(x, 0.8)


@sound(2, -10)
def drill_bites(rng, k):
    # ... goes into a wall, and it has to be pulled out again
    x = np.zeros(count(2.4))
    place(x, drum(rng, 44, 0.4, 0.8), 0, 1.1)
    place(x, cogs(rng, 1.25, ((0, 21), (0.3, 13), (0.7, 7), (1, 2)), 17) * np.interp(t_of(1.25), (0, 0.8, 1.25), (1, 0.8, 0)), 0, 0.6)
    place(x, grinds(rng, 1.3, ((0, 1), (0.5, 0.8), (1, 0)), 170), 0, 1.0)
    place(x, crumbs(rng, 1.3, ((0, 300), (0.8, 160), (1.3, 10)), lambda r: struck(r, "stone", r.uniform(500, 1500), 5600, 10, longer=0.5)), 0, 0.30)
    place(x, falls(rng, 1.7, 220, (600, 4200)), 0.2, 0.16)
    return fade(squash(x, 1.2), 0, 0.6)


@sound(2, -13)
def vents(rng, k):
    # the doors of its furnace are open, and it lets off steam (3.2 s): now
    d = 3.3
    x = np.zeros(count(d))
    t = t_of(d)
    w = np.interp(t, (0, 0.05, 0.6, 2.4, d), (0, 1, 0.8, 0.5, 0))
    steam = unit(painted(rng, d, lambda f, t_: over(f, (150, -30), (600, -11), (2300, -2), (5200, 0), (9500, -4), (16000, -16)), 512))
    place(x, steam * w * np.clip(1 + 0.22 * drift(rng, d, 22), 0.3, 2), 0, 1.0)
    roars = unit(painted(rng, d, lambda f, t_: over(f, (40, -10), (95, 0), (240, -5), (700, -22)), 2048))
    place(x, roars * w * np.clip(1 + 0.45 * drift(rng, d, 13), 0.2, 2), 0, 0.55)
    # (safety valves flutter)
    place(x, shaken(rng, gust(rng, 1.2, (0, 2600), (1, 1900), wide=0.3, peak=0.2), 24, 0.9), 0.10, 0.25)
    return fade(x, 0.004, 0.6)


@sound(2, -13)
def iron_doors(rng, k):
    # two wings of cast iron, thrown open or shut
    x = np.zeros(count(1.7))
    place(x, hinge(rng, 0.26, 1, 900), 0, 0.30)
    for at, g in ((0.20, 1.0), (0.27 + rng.uniform(0, 0.03), 0.8), (0.40, 0.3)):
        place(x, struck(rng, "plate", rng.uniform(170, 230), 4600, 34, longer=0.62, tilt=0.8), at, g)
        place(x, tap(rng, 1700, 1.2, 0.018), at, 0.7 * g)
        place(x, drum(rng, 70, 0.16, 0.5), at, 0.7 * g)
    return fade(squash(x, 1.1), 0.004, 0.5)


@sound(1, -11)
def seethes(rng, k):
    # its boiler has nowhere to go with all that (1.8 s): it hisses out of every joint, and something knocks from within
    d = 1.85
    x = np.zeros(count(d))
    up = np.linspace(0, 1, count(d))
    hiss = unit(painted(rng, d, lambda f, t: over(f, (400, -26), (1500, -7), (3600, 0), (9000, -5), (16000, -18)), 512))
    x += 1.2 * hiss * (0.12 + 0.88 * up ** 1.4) * np.clip(1 + 0.5 * drift(rng, d, 24), 0.1, 3)
    # (it whistles through the narrow ones, higher and higher: air, not a pipe)
    for f, g in ((900, 0.5), (1350, 0.35)):
        thin = painted(rng, d, lambda f_, t: -46 * np.abs(np.log2(np.maximum(f_, 20) / (f * 2 ** (1.3 * (t / d) ** 1.3)))), 1024)
        x += g * unit(thin) * up ** 1.7
    x += 0.5 * crumbs(rng, d, ((0, 20), (d, 120)), lambda r: tap(r, r.uniform(160, 700), 0.6, r.uniform(0.01, 0.03))) * (0.3 + 0.7 * up)
    at = 0.05
    while at < d - 0.05:
        g = 0.35 + 0.65 * at / d
        place(x, struck(rng, "iron", rng.uniform(150, 240), 3600, 34, longer=0.5, tilt=0.8), at, 0.24 * g)
        place(x, drum(rng, 62, 0.16, 0.5), at, 0.7 * g)
        at += 0.30 * 2 ** (-2.0 * at / d) * rng.uniform(0.8, 1.25)
    return fade(squash(x, 1.2), 0.02, 0.01)


@sound(1, -11)
def iron_rain(rng, k):
    # what it was made of comes down again
    x = np.zeros(count(3.8))
    for _ in range(24):
        at = 0.25 + 2.3 * rng.uniform() ** 1.4
        g = rng.uniform(0.25, 1)
        low_ = 330 * 2 ** rng.uniform(0, 2.0)
        for b, h in bounces(rng, rng.uniform(0.10, 0.22), 0.5, 3):
            place(x, struck(rng, "iron", low_ * rng.uniform(0.95, 1.05), 7000, 40, longer=rng.uniform(0.3, 0.7), tilt=0.4), at + b, 0.35 * g * h)
            place(x, tap(rng, rng.uniform(900, 2600), 1.5, 0.028), at + b, 1.0 * g * h)
        if rng.uniform() < 0.5:
            place(x, tap(rng, rng.uniform(70, 160), 1.0, 0.22), at, g)
    place(x, rattles(rng, 2.6, ((0, 10), (0.8, 45), (2.6, 2)), 900, 3000, "iron", 0.25), 0.3, 0.26)
    place(x, falls(rng, 2.6, 200, (700, 4600)), 0.3, 0.30)
    return fade(squash(x, 1.1), 0, 0.8)


@sound(1, -20, loops=True)
def engine(rng, k):
    # it stands, and works: steam in, steam out, and the fire under it
    each, n = 0.55, 4
    d = each * n
    m = count(d)
    y = np.zeros(m + count(0.8))
    for i in range(n):
        g = (1.0, 0.75, 0.9, 0.7)[i]
        puff = painted(rng, 0.36, lambda f, t: over(f, (60, -10), (150, 0), (520, -3), (1800, -9), (6000, -20)) - 60 * t / 0.42, 512)
        place(y, unit(puff) * np.clip(t_of(0.36) / 0.02, 0, 1), i * each, g)
        place(y, struck(rng, "plate", 210, 2600, 20, longer=0.16, tilt=1.2), i * each + 0.27, 0.22)
        place(y, struck(rng, "iron", 700, 4600, 16, longer=0.2), i * each + 0.30, 0.10)
    y[:count(0.8)] += y[m:]
    under = unit(round_again(painted(rng, d + 0.6, lambda f, t: over(f, (40, -8), (90, 0), (240, -8), (900, -22), (4000, -40)), 2048), 0.6))
    return y[:m] + 0.30 * under[:m]


if __name__ == "__main__":
    main()
