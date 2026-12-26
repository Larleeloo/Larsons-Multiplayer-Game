"""An orchestra for the looter-shooter's music: who sits in it and where, how each of them plays, the drums that stand behind them, and
the hall they are all heard in. looter_shooter.py writes what they play.

A piece is made of layers - what always goes on, a tune for when it is quiet, the beat, the drums, the brass - which are all of the same
length and are played in step: the game makes each louder or softer as things get worse or better (`audio/Score.java`). Every layer is an
MP3 of its own; all of them together are as loud as the piece is meant to be at its worst.

    p = Piece("stone", bpm=112, bars=48)
    a = p.chords(1, "Dm:2 A/C#:2 | Dm:2 Bb:2 | C:2 Am:2 | Dm")           # bars 1-4
    bed, drums = p.layer("bed"), p.layer("drums")
    bed.play("celli").hold(a, 36, 50, n=1, loud=0.5)                    # chords, held
    bed.play("horns").tune(1, "F4h E4 | F4 D4 | E4 C4 | D4w", 0.6)      # a tune (see band.py for how it is written)
    bed.play("basses short").rhythm(a, "R.R.R.R.", low=28, loud=0.7)     # the chords' notes, to a pattern
    drums.beat(1, 4, {"taiko": "X..x..x.X..x..x."}, 0.8)                 # a bar of it, four times
    p.save(folder)

How loud something is goes from 0 to 1 (0.5 is 12 dB softer than 1), and may be a line through (bar, how loud) points: `p.line(...)`.

The players are those of the MuseScore General sound set (MIT; its strings are the Versilian Studios Chamber Orchestra's, CC0), each
section rendered by FluidSynth without any room round it. The drums are made here out of arithmetic (../sounds/matter.py): skins, a
coffin's lid, bones, spades, chains, an anvil. So is the hall.

Needs Python 3.9+, numpy, scipy, mido, FluidSynth and ffmpeg (with libmp3lame), and the sound set (on Debian or Ubuntu: `apt install
fluidsynth musescore-general-soundfont-lossless ffmpeg`).
"""

import os
import subprocess
import sys
import tempfile
import zlib
from concurrent.futures import ThreadPoolExecutor
from typing import NamedTuple

import mido
import numpy as np
from scipy import signal

import midisong as m
from band import Chord, tune, tune_length, voicing

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "sounds"))
import matter as mt  # noqa: E402

SR = m.SR
SOUND_SETS = ["/usr/share/sounds/sf2/MuseScore_General_Full.sf2", "/usr/share/sounds/sf2/MuseScore_General.sf2"]


class Voice(NamedTuple):
    """Who plays: which sound of the set, where they sit (-1 the left, 1 the right; 0 near, 1 at the back), how much louder they are made to
    come out as loud as the others (dB), how long before the beat they begin so that they are heard on it (s), whether their notes can grow
    while they last, how many times over they play (each time a little differently), and how wide they sit."""
    bank: int
    program: int
    at: float
    far: float
    gain: float
    early: float = 0.01
    swells: bool = False
    desks: int = 1
    wide: float = 0.6


VOICES = {
    # the strings, long notes
    "violins": Voice(21, 49, -0.60, 0.35, 2, 0.07, True), "second violins": Voice(26, 49, -0.28, 0.40, 2, 0.07, True),
    "violas": Voice(31, 49, 0.22, 0.42, 4, 0.07, True), "celli": Voice(41, 49, 0.45, 0.35, 5, 0.08, True),
    "basses": Voice(51, 49, 0.66, 0.50, 6, 0.07, True),
    # ... short ones
    "violins short": Voice(20, 48, -0.58, 0.32, 1, 0.055, desks=2), "second violins short": Voice(25, 48, -0.28, 0.36, 2, 0.055, desks=2),
    "violas short": Voice(30, 48, 0.22, 0.36, 3, 0.045, desks=2), "celli short": Voice(40, 48, 0.44, 0.30, 3, 0.045, desks=2),
    "basses short": Voice(50, 48, 0.64, 0.42, 6, 0.055, desks=2),
    # ... shivering
    "violins shiver": Voice(21, 44, -0.60, 0.42, 2, 0.05, True), "violas shiver": Voice(31, 44, 0.22, 0.45, 5, 0.06, True),
    "celli shiver": Voice(41, 44, 0.45, 0.40, 7, 0.05, True), "basses shiver": Voice(51, 44, 0.64, 0.50, 6, 0.05, True),
    # ... and plucked
    "violins plucked": Voice(20, 45, -0.58, 0.30, 12, 0.015, desks=2), "violas plucked": Voice(30, 45, 0.22, 0.32, 11, 0.01, desks=2),
    "celli plucked": Voice(40, 45, 0.44, 0.28, 10, 0.02, desks=2), "basses plucked": Voice(50, 45, 0.62, 0.35, 12, 0.03, desks=2),
    # the winds
    "flute": Voice(17, 73, -0.12, 0.45, 0, 0.02, True, wide=0), "oboe": Voice(17, 68, 0.08, 0.45, -1, 0.02, True, wide=0),
    "english horn": Voice(17, 69, 0.14, 0.42, 7, 0.02, True, wide=0), "clarinet": Voice(17, 71, -0.10, 0.48, 1, 0.04, True, wide=0),
    "bassoon": Voice(17, 70, 0.18, 0.48, 1, 0.02, True, wide=0),
    # the brass
    "horns": Voice(17, 60, -0.38, 0.68, 1, 0.02, True, 2), "trumpets": Voice(17, 56, 0.24, 0.66, 0, 0.02, True, 2),
    "trombones": Voice(17, 57, 0.42, 0.66, -3, 0.03, True, 2), "tuba": Voice(17, 58, 0.55, 0.68, -1, 0.02, True),
    "muted trumpet": Voice(17, 59, 0.16, 0.35, 1, 0.01, True, wide=0),
    # those who sing, and the organ behind them
    "choir": Voice(17, 52, 0.0, 0.85, 5, 0.08, True, wide=1.0), "voices": Voice(17, 53, 0.0, 0.80, 3, 0.08, True, 2, wide=1.0),
    "organ": Voice(18, 19, 0.0, 0.90, -1, 0.04, True, wide=1.0),
    # one alone
    "violin": Voice(17, 40, -0.16, 0.16, 2, 0.04, True, wide=0), "viola": Voice(17, 41, 0.10, 0.18, 2, 0.03, True, wide=0),
    "cello": Voice(17, 42, 0.18, 0.16, 0, 0.03, True, wide=0), "fiddle": Voice(17, 110, -0.18, 0.12, 5, 0.03, True, wide=0),
    "harmonica": Voice(17, 22, 0.20, 0.25, 6, 0.03, True, wide=0),
    # what is plucked and struck
    "harp": Voice(0, 46, -0.45, 0.38, 6, wide=0), "celesta": Voice(0, 8, -0.30, 0.45, 8, wide=0), "music box": Voice(0, 10, -0.20, 0.30, 14, wide=0.4),
    "piano": Voice(0, 0, 0.30, 0.55, 9), "dulcimer": Voice(0, 15, -0.25, 0.28, 13, wide=0), "banjo": Voice(0, 105, -0.32, 0.14, 5, wide=0),
    "guitar": Voice(0, 25, 0.30, 0.16, 9, wide=0), "upright bass": Voice(0, 32, 0.12, 0.18, 3, wide=0),
    "xylophone": Voice(0, 13, 0.36, 0.50, 11, 0, wide=0), "bells": Voice(0, 14, 0.40, 0.72, 5, 0, wide=0),
    "great bell": Voice(8, 14, -0.25, 0.92, 1, 0.005, wide=0.5), "glass": Voice(17, 92, 0.0, 0.70, 5, 0.09, True, wide=0.5),
    "timpani": Voice(0, 47, 0.10, 0.70, 7, 0.01, wide=0),
}


#: Those who sound brighter the louder they play
BLARES = ("horns", "trumpets", "trombones", "tuba")

# ------------------------------------------------------------------------------------------------ the drums


def several(rng, one, many, late=0.012):
    """Many who strike together, and are not quite together: `one(by)` is one of them, `by` how much larger a drum than the next one's."""
    out = np.zeros(mt.count(2.6))
    for _ in range(many):
        mt.place(out, one(rng.uniform(0.94, 1.06)), abs(rng.normal(0, late)), rng.uniform(0.7, 1.0))
    return out / np.sqrt(many)


def skin(rng, hz, falls, lasts, stick, hard):
    """A skin over a barrel, struck with a `stick` Hz bright: it is stretched as it is struck, so its note falls by `falls`."""
    d = lasts * 1.1
    x = np.zeros(mt.count(d))
    for r, a, less in ((1, 1.0, 1.0), (1.59, 0.42, 0.55), (2.14, 0.28, 0.42), (2.65, 0.18, 0.35), (3.16, 0.12, 0.28), (4.06, 0.07, 0.2)):
        mt.place(x, mt.knock(hz * r * falls, hz * r, lasts * less, 0.02, d), 0, a)
    mt.place(x, mt.tap(rng, stick, 1.1, 0.032), 0, 0.72 * hard)
    mt.place(x, mt.tap(rng, stick * 3.2, 0.9, 0.012), 0, 0.50 * hard)
    mt.place(x, mt.struck(rng, "wood", 190, 2400, 12), 0, 0.20 * hard)
    return x


def deep(rng):
    """One feels it more than one hears it."""
    x = np.zeros(mt.count(2.4))
    mt.place(x, mt.knock(88, 41, 2.2, 0.035, 2.4), 0)
    mt.place(x, mt.knock(132, 82, 0.5, 0.02), 0, 0.35)
    mt.place(x, mt.tap(rng, 260, 1.2, 0.07), 0, 0.25)
    mt.place(x, mt.tap(rng, 1300, 1.0, 0.02), 0, 0.05)
    return x


def tamtam(rng):
    d = 6.0
    f = np.sort(62 * (4200 / 62) ** rng.uniform(0, 1, 90))
    t = mt.t_of(d)
    x = np.zeros_like(t)
    for q in f:
        # (what is high in it comes later than what is low, and goes sooner)
        x += rng.uniform(0.3, 1) * (q / 62) ** -0.35 * np.sin(2 * np.pi * q * t + rng.uniform(0, 6.28)) * (1 - np.exp(-t / (0.02 + 0.09 * np.log2(q / 55)))) * 10 ** (-3 * t / (7.0 * (120 / q) ** 0.45))
    return x


def cymbal(rng, d, comes):
    """Brass that shimmers: `comes` s until it is at its loudest."""
    x = mt.painted(rng, d, lambda f, t: mt.over(f, (180, -34), (500, -20), (1600, -9), (4500, 0), (9000, -1), (16000, -10)) - (34 * (1 - t / comes) ** 1.3 if t < comes else 60 * (t - comes) / mt.over(f, (300, 3.2), (3000, 2.6), (9000, 1.6), (16000, 0.9))), 1024)
    n = mt.notes(rng, 420, 9000, 40)
    r = mt.ring(d - comes, [(q, rng.uniform(0.3, 1), 2.4 * (2000 / q) ** 0.4) for q in n], 0.004, rng)
    mt.place(x, r / len(n) ** 0.5, comes, 0.35 * np.std(x))
    return x


def chain(rng):
    return mt.crumbs(rng, 0.5, ((0, 130), (0.1, 70), (0.5, 0)), lambda r: mt.struck(r, "iron", 1700 * 2 ** r.uniform(-0.4, 0.9), 9500, 10, longer=0.35), 20, 1.9)


def spade(rng):
    x = np.zeros(mt.count(0.7))
    mt.place(x, mt.struck(rng, "iron", 1050, 8800, 22, longer=0.55), 0)
    mt.place(x, mt.tap(rng, 4600, 1.1, 0.02), 0, 0.8)
    mt.place(x, mt.crumbs(rng, 0.25, ((0, 260), (0.25, 0)), lambda r: mt.tap(r, 3300 * 2 ** r.uniform(-1, 1), 0.8, 0.006), 16), 0.012, 0.35)
    return x


def lid(rng):
    """A coffin's lid, from within."""
    x = np.zeros(mt.count(0.7))
    mt.place(x, mt.struck(rng, "wood", 132, 1900, 22, longer=1.7, tilt=2), 0)
    mt.place(x, mt.knock(190, 104, 0.22, 0.012), 0, 0.8)
    mt.place(x, mt.tap(rng, 1500, 1.1, 0.012), 0, 0.3)
    return x


def snares(rng):
    x = np.zeros(mt.count(0.4))
    mt.place(x, mt.knock(300, 196, 0.11, 0.012), 0, 0.55)
    y = mt.painted(rng, 0.35, lambda f, t: mt.over(f, (150, -30), (700, -10), (2600, 0), (6000, -1), (13000, -12)) - 60 * t / 0.19, 256)
    mt.place(x, mt.unit(y), 0.001, 0.7)
    mt.place(x, mt.tap(rng, 2400, 0.8, 0.008), 0, 0.6)
    return x


def piston(rng):
    x = mt.unit(mt.painted(rng, 0.34, lambda f, t: mt.over(f, (300, -30), (1500, -9), (4200, 0), (9000, -5), (16000, -20)) - (18 * abs(t - 0.05) / 0.05 if t < 0.05 else 60 * (t - 0.05) / 0.24), 512))
    mt.place(x, mt.knock(130, 74, 0.16, 0.02), 0.03, 0.8)
    return x


def claps(rng):
    x = np.zeros(mt.count(0.3))
    for _ in range(7):
        mt.place(x, mt.tap(rng, rng.uniform(1000, 1700), 0.75, rng.uniform(0.05, 0.09)), abs(rng.normal(0, 0.011)), rng.uniform(0.5, 1))
    return x


#: Each drum: how it is made, where it stands, how far back, and how loud it is (dB)
DRUMS = {
    "deep": (deep, 0.0, 0.45, -1), "taiko": (lambda r: several(r, lambda by: skin(r, 66 * by, 1.9, 0.85, 900, 1.0), 4), 0.12, 0.55, 0),
    "taiko two": (lambda r: several(r, lambda by: skin(r, 88 * by, 1.7, 0.65, 1200, 1.1), 3), -0.30, 0.55, -2),
    "small taiko": (lambda r: several(r, lambda by: skin(r, 172 * by, 1.35, 0.30, 2100, 1.4), 3, 0.007), 0.42, 0.50, -6),
    "frame drum": (lambda r: skin(r, 92, 1.35, 0.55, 520, 0.6), -0.18, 0.30, -4), "tom": (lambda r: several(r, lambda by: skin(r, 112 * by, 1.6, 0.5, 1500, 1.0), 2, 0.006), -0.42, 0.45, -4),
    "lid": (lid, 0.26, 0.32, -6), "bones": (lambda r: mt.struck(r, "bone", r.uniform(820, 1150), 6200, 16, longer=0.9) + 0.0, -0.40, 0.35, -13), "stick": (lambda r: mt.struck(r, "wood", 900, 4200, 9, longer=0.7), 0.38, 0.40, -14),
    "spade": (spade, 0.34, 0.45, -11), "chain": (chain, -0.46, 0.45, -15), "anvil": (lambda r: mt.struck(r, "iron", 780, 9800, 26, longer=2.2, tilt=1), -0.30, 0.60, -11),
    "piston": (piston, 0.36, 0.40, -13), "stomp": (lambda r: several(r, lambda by: lid(r)[:mt.count(0.4)] * 0.5 + np.pad(mt.knock(120 * by, 62 * by, 0.3, 0.02), (0, mt.count(0.1)))[:mt.count(0.4)], 4, 0.014), -0.1, 0.30, -5),
    "claps": (claps, 0.22, 0.34, -12), "snares": (lambda r: several(r, lambda by: snares(r), 4, 0.004), -0.12, 0.62, -10),
    "crash": (lambda r: cymbal(r, 4.5, 0.01), -0.26, 0.62, -13), "gong": (tamtam, 0.30, 0.80, -8),
}


# ------------------------------------------------------------------------------------------------ a piece


class Piece:
    """What is played: so many `bars` of `beats` beats, at `bpm` of them a minute; `goes_on`: it begins again where it ends (otherwise it
    rings out for `rings` s)."""

    def __init__(self, name, bpm, bars, beats=4, goes_on=True, rings=0.0, hall=2.3, loud=-18.0, swing=0.0):
        self.name, self.bpm, self.bars, self.beats, self.goes_on, self.rings = name, bpm, bars, beats, goes_on, rings
        self.hall, self.loud, self.swing = hall, loud, swing
        self.layers = {}

    @property
    def seconds(self):
        return self.bars * self.beats * 60.0 / self.bpm

    def at(self, bar, beat=0.0):
        """Beat `beat` of bar `bar` (counted from 1), in beats from the start."""
        return (bar - 1) * self.beats + beat

    def layer(self, name):
        return self.layers.setdefault(name, Layer(self, name))

    def line(self, *points):
        """How loud, as a line through (bar, how loud) points."""
        x, y = [self.at(b) for b, _ in points], [v for _, v in points]
        return lambda at: float(np.interp(at, x, y))

    def chords(self, bar, text):
        """`Dm | F:2 C:2 | % | -` from `bar` on, as [(beat, length, Chord)]: bars are split by |, and a chord takes its share of the bar unless
        it says how many beats it has; % is the bar before again, - goes on with the chord before."""
        out, before = [], None
        for i, part in enumerate(text.split("|")):
            part = part.strip()
            part = before if part == "%" else part
            before = part
            names = part.split()
            told = sum(float(n.split(":")[1]) for n in names if ":" in n)
            rest = [n for n in names if ":" not in n]
            at = self.at(bar + i)
            for n in names:
                name, _, d = n.partition(":")
                d = float(d) if d else (self.beats - told) / len(rest)
                if name == "-":
                    a, was, c = out.pop()
                    out.append((a, was + d, c))
                else:
                    out.append((at, d, Chord(name)))
                at += d
        return out

    # -- how it comes out --

    def sound(self):
        """Every layer by its name, as it is heard in the hall, all of them at one level: together they are `loud` LUFS."""
        jobs = [(layer, who, p) for layer in self.layers.values() for who, p in layer.players.items() if p.notes]
        with ThreadPoolExecutor(max(1, os.cpu_count() or 1)) as pool:
            made = list(pool.map(lambda j: j[2].sound(), jobs))
        n = int(round(self.seconds * SR))
        long = n + int((self.rings if not self.goes_on else self.hall + 3) * SR)
        room = Hall(self.hall, zlib.crc32(self.name.encode()))
        out = {}
        for name, layer in self.layers.items():
            near, back = np.zeros((long, 2)), np.zeros((long, 2))
            for (its, _, p), x in zip(jobs, made):
                if its is layer:
                    seat(x, p.voice.at, p.voice.far, p.voice.wide, near, back)
            for x, at, far, start in layer.drums():
                # (the hall is told less of them, or one blow would run into the next)
                seat(np.stack([x, x], 1), at, far, 0, near, back, start, 0.5)
            x = near + room.answers(back)[:long]
            x = signal.sosfilt(signal.butter(2, 28, "high", fs=SR, output="sos"), x, axis=0)
            # a little nearer to the ear than the sound set is
            x = x + 0.5 * signal.sosfilt(signal.butter(1, 3200, "high", fs=SR, output="sos"), x, axis=0)
            if self.goes_on:
                # what still rings when it ends rings into its beginning
                tail = x[n:]
                x = x[:n]
                x[:len(tail)] += tail
            else:
                k = min(len(x), int(0.8 * SR))
                x[-k:] *= np.linspace(1, 0, k)[:, None] ** 2
            out[name] = x
        g = 10 ** ((self.loud - m.loudness_of(sum(x for k, x in out.items() if k != "quiet"))) / 20)
        return {k: held(x * g) for k, x in out.items()}

    def save(self, folder):
        os.makedirs(folder, exist_ok=True)
        made = self.sound()
        with ThreadPoolExecutor(4) as pool:
            list(pool.map(lambda k: m.write_mp3(made[k], os.path.join(folder, f"score_{self.name}" + (f"_{k}" if k else "") + ".mp3")), made))
        return made


def held(x, most=0.89, from_=0.55):
    """What is too loud is pressed together."""
    a = np.abs(x)
    return np.where(a <= from_, x, np.sign(x) * (from_ + (most - from_) * np.tanh((a - from_) / (most - from_))))


def seat(x, at, far, wide, near, back, start=0, told=1.0):
    """Put `x` (left, right) where it sits: what one hears of it straight into `near`, what the hall gets of it, `told` as much as usual, into `back`."""
    mid, side = x.mean(1), (x[:, 0] - x[:, 1]) / 2 * wide
    a = (at * 0.85 + 1) * np.pi / 4
    y = np.stack([mid * np.cos(a) + side * 0.7, mid * np.sin(a) - side * 0.7], 1) * np.sqrt(2)
    # the air between takes some of what is high
    y = signal.sosfilt(signal.butter(1, 17000 - 11500 * far, "low", fs=SR, output="sos"), y, axis=0)
    late = int(0.012 * far * SR)
    for bus, much, s in ((near, 1 - 0.62 * far, start + late), (back, (0.16 + 0.66 * far) * told, start)):
        k = min(len(y), len(bus) - s)
        if k > 0:
            bus[s:s + k] += y[:k] * much


class Hall:
    """A hall of stone and wood: a few answers of its walls, and then all of them at once, dying away in `seconds`."""

    def __init__(self, seconds, seed):
        rng = np.random.default_rng(seed)
        lasts = ((60, 1.15 * seconds), (250, 1.1 * seconds), (1000, seconds), (3000, 0.72 * seconds), (7000, 0.42 * seconds), (15000, 0.22 * seconds))
        d = seconds * 1.15
        self.ears = []
        for _ in range(2):
            x = mt.painted(rng, d, lambda f, t: mt.over(f, (50, -8), (130, -1), (400, 0), (2500, -1.5), (6000, -6), (15000, -18)) - 60 * t / mt.over(f, *lasts), 1024)
            x *= np.clip((mt.t_of(d) - 0.022) / 0.06, 0, 1)
            x /= np.sqrt((x ** 2).sum())
            for at, g in zip(np.sort(rng.uniform(0.011, 0.085, 11)), np.linspace(0.42, 0.16, 11)):
                mt.place(x, mt.low(np.pad([1.0], (8, 60)), 5200, 1), at, g * rng.choice((-1, 1)) * 0.6)
            self.ears.append(x)

    def answers(self, x):
        # each ear hears its own side of the hall most, and the other's too
        out = np.empty((len(x) + len(self.ears[0]) - 1, 2))
        for i in range(2):
            out[:, i] = signal.oaconvolve(0.78 * x[:, i] + 0.42 * x[:, 1 - i], self.ears[i])
        return 0.62 * out


class Layer:
    """One of the layers of a piece: who plays in it, and its drums."""

    def __init__(self, piece, name):
        self.piece, self.name = piece, name
        self.players, self.struck = {}, []

    def play(self, who):
        """Those players, in this layer."""
        return self.players.setdefault(who, Player(self.piece, who, f"{self.piece.name} {self.name} {who}"))

    def beat(self, bar, bars, patterns, loud=0.8, grid=None):
        """`bars` bars from `bar` on: each drum's `patterns` (one or several, taking turns), a letter to each part of the bar: X hard, x less so,
        o soft, r a roll that grows until the next one, . nothing. As many letters as there are parts."""
        p = self.piece
        for drum, lines in patterns.items():
            lines = [lines] if isinstance(lines, str) else lines
            for b in range(bars):
                s = lines[b % len(lines)].replace(" ", "")
                step = p.beats / len(s)
                for i, c in enumerate(s):
                    at = p.at(bar + b) + i * step
                    v = loud(at) if callable(loud) else loud
                    if c == "r":
                        for k in range(6):
                            self.struck.append((at + k * step / 6, drum, v * (0.35 + 0.1 * k)))
                    elif c != ".":
                        self.struck.append((at, drum, v * {"X": 1.0, "x": 0.68, "o": 0.42}[c]))
        return self

    def hit(self, bar, beat, drum, loud=0.9):
        self.struck.append((self.piece.at(bar, beat), drum, loud))
        return self

    def rises(self, bar, beat, lasts, loud=0.7):
        """A cymbal that grows for `lasts` beats, until `beat` of `bar`."""
        self.struck.append((self.piece.at(bar, beat) - lasts, ("rises", lasts * 60 / self.piece.bpm), loud))
        return self

    def drums(self):
        """Every blow: (what it sounds like, where, how far back, from which sample on)."""
        rng = np.random.default_rng(zlib.crc32(f"{self.piece.name} {self.name} drums".encode()))
        takes, turn = {}, {}
        for at, drum, loud in sorted(self.struck, key=lambda s: s[0]):
            if isinstance(drum, tuple):
                x, where, far, db = cymbal(rng, drum[1] + 2.2, drum[1]), -0.2, 0.62, -13
                x = x / np.sqrt(np.mean(x[:mt.count(drum[1])][-8000:] ** 2) + 1e-12) * 0.18
            else:
                make, where, far, db = DRUMS[drum]
                if drum not in takes:
                    takes[drum] = [mt.unit(make(rng)) for _ in range(5)]
                k = turn[drum] = (turn.get(drum, -1) + 1 + int(rng.integers(3))) % 5
                x = takes[drum][k]
                # what is struck softly is dull
                if loud < 0.6:
                    x = mt.low(x, 900 + 14000 * loud, 1)
            late = rng.normal(0, 0.004)
            yield x * loud ** 1.5 * 10 ** (db / 20) * rng.uniform(0.9, 1.05), where, far, max(0, int((at * 60 / self.piece.bpm + late) * SR))


class Player:
    """One section, or one alone, and all it plays in one layer."""

    def __init__(self, piece, who, seed):
        self.piece, self.who, self.voice = piece, who, VOICES[who]
        self.notes = []             # (beat, length, pitch, how loud)
        self.rng = np.random.default_rng(zlib.crc32(seed.encode()))

    def note(self, at, length, pitch, loud):
        self.notes.append((at, length, int(pitch), float(loud(at) if callable(loud) else loud)))
        return self

    def tune(self, bar, text, loud=0.6, up=0, short=1.0, again=1, beat=0.0):
        """A tune as band.py's tunes are written, `up` half tones higher; `short`: so much of each note is held. An accent (!) is louder, and a
        note tied to the next one (~) runs into it."""
        n = tune_length(text)
        for k in range(again):
            for at, length, pitch, accent, slur in tune(text, self.piece.beats):
                at += self.piece.at(bar, beat) + k * n
                v = loud(at) if callable(loud) else loud
                self.note(at, length * (1.03 if slur else short), pitch + up, min(1, v * (1.25 if accent else 1)))
        return self

    def hold(self, chords, low, high, n=3, loud=0.5, short=1.0, near=None):
        """The chords, `n` notes of each between `low` and `high`, each as near to the one before as it can be. A note that two chords share
        is held through both."""
        held = {}
        for at, length, c in chords:
            v = [c.bass(low)] if n == 1 else voicing(c, n, low, high, near)
            near = v
            for p in list(held):
                if p not in v or short < 1 or held[p][1] < at - 1e-6:
                    a, e = held.pop(p)
                    self.note(a, e - a, p, loud)
            for p in v:
                held[p] = (held[p][0], at + length) if p in held else (at, at + length * short)
        for p, (a, e) in held.items():
            self.note(a, e - a, p, loud)
        return self

    def bass(self, chords, low, loud=0.6, short=1.0, octave=False):
        """The chords' lowest notes, held."""
        for at, length, c in chords:
            for up in (0, 12) if octave else (0,):
                self.note(at, length * short, c.bass(low) + up, loud)
        return self

    def rhythm(self, chords, pattern, low, loud=0.7, short=0.6, every=None):
        """The chords' notes one after the other, to a `pattern` that takes a bar (or several, taking turns): R the root (or the note in the
        bass), 3 the third, 5 the fifth, 7 the seventh, 8 the octave, T the third above it, V the fifth above it, u half a tone above the root, d a whole tone below
        it, . nothing, - the note before goes on; ! after one makes it louder, ' softer."""
        lines = [pattern] if isinstance(pattern, str) else pattern
        p = self.piece
        for b in range(int(round((chords[-1][0] + chords[-1][1] - chords[0][0]) / p.beats))):
            s = lines[b % len(lines)].replace(" ", "")
            steps = []
            for c in s:
                if c in "!'":
                    steps[-1] = steps[-1][0] + c
                else:
                    steps.append(c)
            step = p.beats / len(steps)
            for i, c in enumerate(steps):
                if c[0] in ".-":
                    continue
                k = 1
                while i + k < len(steps) and steps[i + k] == "-":
                    k += 1
                at = chords[0][0] + b * p.beats + i * step
                its = next((q for a, l, q in chords if a <= at + 1e-6 < a + l), None)
                if its is None:         # (they are silent in between)
                    continue
                r = its.bass(low)
                pitch = {"R": r, "3": its.third(low), "5": its.fifth(low), "7": its.seventh(low), "8": r + 12, "T": its.third(low) + 12, "V": its.fifth(low) + 12, "u": r + 1, "d": r - 2}[c[0]]
                v = loud(at) if callable(loud) else loud
                v *= 1.2 if "!" in c else 0.72 if "'" in c else 1
                if p.swing and len(steps) % 3 and i % 2:
                    at += p.swing * step
                self.note(at, step * (k - 1 + short), pitch, min(1, v))
        return self

    def chop(self, chords, pattern, low, high, n=3, loud=0.6, short=0.7):
        """The chords, `n` notes of each at once, struck to a `pattern` that takes a bar (or several, taking turns): X hard, x less so, o soft,
        - still held, . nothing."""
        lines = [pattern] if isinstance(pattern, str) else pattern
        p, near, last, notes = self.piece, None, None, None
        for b in range(int(round((chords[-1][0] + chords[-1][1] - chords[0][0]) / p.beats))):
            s = lines[b % len(lines)].replace(" ", "")
            step = p.beats / len(s)
            for i, c in enumerate(s):
                at = chords[0][0] + b * p.beats + i * step
                its = next((q for a, l, q in chords if a <= at + 1e-6 < a + l), None)
                if its is None or c in ".-":
                    continue
                if its is not last:
                    notes = [its.bass(low)] if n == 1 else voicing(its, n, low, high, near)
                    near, last = notes, its
                k = 1
                while i + k < len(s) and s[i + k] == "-":
                    k += 1
                v = (loud(at) if callable(loud) else loud) * {"X": 1.0, "x": 0.8, "o": 0.6}[c]
                for q in notes:
                    self.note(at, step * (k - 1 + short), q, v)
        return self

    # -- how it comes out --

    def sound(self):
        """All of it, dry, as (left, right), from the piece's start on."""
        v, p = self.voice, self.piece
        second = p.bpm / 60
        f = mido.MidiFile(type=1, ticks_per_beat=960)
        head = mido.MidiTrack()
        head.append(mido.MetaMessage("set_tempo", tempo=mido.bpm2tempo(p.bpm), time=0))
        f.tracks.append(head)
        # everything is late by as much as they begin early, and that is cut off again
        lead = 0.25
        end = max(a + n for a, n, _, _ in self.notes) + 2 * second
        for desk in range(v.desks):
            ch = desk
            events = [(0, mido.Message("control_change", channel=ch, control=0, value=v.bank, time=0)),
                      (0, mido.Message("control_change", channel=ch, control=32, value=0, time=0)),
                      (0, mido.Message("program_change", channel=ch, program=v.program, time=0)),
                      (0, mido.Message("control_change", channel=ch, control=7, value=110, time=0)),
                      (0, mido.Message("pitchwheel", channel=ch, pitch=0 if v.desks == 1 else (-1) ** desk * 210, time=0))]
            tick = lambda beat: max(0, int(round((beat + lead * second) * 960)))  # noqa: E731
            played = []
            for at, n, pitch, loud in sorted(self.notes):
                a = at - v.early * second + self.rng.normal(0, 0.007) * second
                # (a player leans on some notes more than on others)
                vel = 96 if v.swells else np.clip(127 * loud * self.rng.normal(1, 0.05), 6, 127)
                played.append([tick(a), tick(at + n - v.early * second), pitch, int(vel)])
            last = {}
            for n in played:
                b = last.get(n[2])
                if b is not None and b[1] >= n[0]:
                    b[1] = n[0] - 1
                last[n[2]] = n
            for a, e, pitch, vel in played:
                if e > a:
                    events += [(a, mido.Message("note_on", channel=ch, note=pitch, velocity=vel, time=0)), (e, mido.Message("note_off", channel=ch, note=pitch, velocity=0, time=0))]
            if v.swells:
                events += [(tick(at), mido.Message("control_change", channel=ch, control=2, value=int(c), time=0)) for at, c in self.breath()]
            f.tracks.append(m.track(events, tick(end)))
        font = next((s for s in SOUND_SETS if os.path.isfile(s)), None)
        if font is None:
            raise SystemExit("the MuseScore General sound set is not here: looked for " + ", ".join(SOUND_SETS))
        with tempfile.TemporaryDirectory() as tmp:
            mid, raw = os.path.join(tmp, "a.mid"), os.path.join(tmp, "a.raw")
            f.save(mid)
            subprocess.run(["fluidsynth", "-ni", "-q", "-g", "0.5", "-r", str(SR), "-O", "float", "-T", "raw", "-F", raw, "-R", "0", "-C", "0", "-o", "synth.polyphony=1024", font, mid],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            x = np.fromfile(raw, dtype="<f4").reshape(-1, 2).astype(np.float64)
        x = x[int(lead * SR):] * 10 ** (v.gain / 20) / np.sqrt(v.desks)
        if self.who.endswith(("short", "plucked")):
            # the bow bites, and the string snaps
            x = x + 0.8 * signal.sosfilt(signal.butter(1, 1900, "high", fs=SR, output="sos"), x, axis=0)
        elif self.who in BLARES:
            # brass that is blown hard is bright: its notes bend out of shape
            hard = 5.5 * x
            x = 0.62 * x + 0.38 * np.tanh(hard) / 5.5 + 0.10 * signal.sosfilt(signal.butter(1, 1500, "high", fs=SR, output="sos"), np.tanh(2.2 * hard), axis=0) / 5.5
        return x

    def breath(self):
        """How hard they bow or blow, every sixteenth of a beat: a long note grows, and is let go."""
        end = max(a + n for a, n, _, _ in self.notes)
        t = np.arange(0, end + 1, 1 / 16)
        want = np.zeros_like(t)
        for at, n, _, loud in self.notes:
            i, j = np.searchsorted(t, (at - 0.12, at + n))
            k = np.clip((t[i:j] - at) / n, 0, 1)
            grow = min(1.0, max(0.0, (n - 1) / 3))
            want[i:j] = np.maximum(want[i:j], loud * (1 - grow * 0.34 * (1 - np.sin(np.pi * np.clip(0.18 + 0.72 * k, 0, 1)))))
        # between two notes they do not stop, and nothing jumps
        for i in range(1, len(want)):
            want[i] = max(want[i], want[i - 1] - 0.03)
        want = np.convolve(np.pad(want, 2, "edge"), np.ones(5) / 5, "valid")
        last = None
        for at, w in zip(t, want):
            c = int(np.clip(round(127 * w), 1, 127))
            if c != last:
                yield at, c
                last = c
