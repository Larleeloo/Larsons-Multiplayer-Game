"""Shorthand for writing the arcade's songs: chord symbols, tunes as text,
and a funk band's ways of playing - a bass line, chords chopped on the
sixteenths, horn stabs, held strings, an arpeggio, a drum machine's
patterns - on top of midisong.py.

A song (songs.py builds each from its plan) makes a Band, names who plays
what, writes each section as chords and a tune, and plays them:

    band = Band("Moonlit Market", bpm=104, key="F", credit=..., swing=0.15)
    band.voice("bass", "slap bass")
    verse = band.chords(5, "Fmaj7 | Am7 | Bbmaj7 | C9")       # bars 5-8
    band.bass(verse, ["R..R.xO.R.r.7.A."], 96)                 # the bass, a bar to a pattern
    band.comp(verse, ["..X..x.X..X..x.m"], 80, "guitar")       # the guitar chops the chords
    band.lead(5, "rs E4s A4e A4 G4 A4 C5q.", 84, "sax")         # the tune
    band.drums(5, 4, ["K...S..K..K.S...", "h.h.h.h.h.h.h.hO"])
    band.save("moonlit_market")

Tunes
    Notes are a name, an octave (C4 is middle C) and a length: w h q e s
    (whole, half, quarter, eighth, sixteenth), t and T (a third and two
    thirds of a beat, for triplets), x (a sixth), a dot for half as long
    again, joined with + for a held note (C5h+e). A note without a length
    takes the last one's. r is a rest; a ! after a note accents it, a ~
    slurs it into the next. | checks the tune is on a bar line there, and
    @3 jumps to beat 3 of the phrase.

Chords
    Am, G, F#m7, Bb, Esus4, Dadd9, A7sus4, C/E, Fmaj7, G5, Bdim, E7#9,
    D9sus4, Cm11, F13 ... Bars are split by |; chords in a bar share it
    equally unless they say how long (G:3 D:1); % is the bar before again,
    - holds the chord before. A song may colour its chords as funk does
    (Band.chords(colour=...)): a plain C in C major played as Cmaj7, G as
    G9, Am as Am9 ...

Patterns
    A pattern is one bar on a grid: 16 letters are sixteenths in 4/4, 12 are
    triplet eighths, 8 are eighths (in 3/4: 12 sixteenths, 6 eighths). A list
    of patterns takes turns bar by bar. The letters are each way of playing's
    own (see bass(), comp(), drums()); . is nothing, - holds the note before.
"""

import os
import re

import midisong as m

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")

LETTERS = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
UNITS = {"w": 4.0, "h": 2.0, "q": 1.0, "e": 0.5, "s": 0.25, "t": 1 / 3, "T": 2 / 3, "x": 1 / 6}

# Each chord kind: its notes above the root (semitones), and the order they matter in when there
# is room for only some (the third and the seventh say what a chord is; the fifth says least).
QUALITIES = {
    "": ((0, 4, 7), (4, 0, 7)), "m": ((0, 3, 7), (3, 0, 7)), "5": ((0, 7), (0, 7)),
    "sus4": ((0, 5, 7), (5, 0, 7)), "sus2": ((0, 2, 7), (2, 0, 7)), "dim": ((0, 3, 6), (3, 6, 0)),
    "aug": ((0, 4, 8), (4, 8, 0)), "7": ((0, 4, 7, 10), (4, 10, 0, 7)), "m7": ((0, 3, 7, 10), (3, 10, 7, 0)),
    "maj7": ((0, 4, 7, 11), (4, 11, 7, 0)), "add9": ((0, 4, 7, 2), (4, 2, 0, 7)),
    "madd9": ((0, 3, 7, 2), (3, 2, 7, 0)), "6": ((0, 4, 7, 9), (4, 9, 0, 7)), "m6": ((0, 3, 7, 9), (3, 9, 7, 0)),
    "7sus4": ((0, 5, 7, 10), (5, 10, 0, 7)), "dim7": ((0, 3, 6, 9), (3, 9, 6, 0)),
    "9": ((0, 4, 7, 10, 2), (4, 10, 2, 7, 0)), "m9": ((0, 3, 7, 10, 2), (3, 10, 2, 7, 0)),
    "maj9": ((0, 4, 7, 11, 2), (4, 11, 2, 7, 0)), "m7b5": ((0, 3, 6, 10), (3, 10, 6, 0)),
    "13": ((0, 4, 7, 10, 9), (4, 10, 9, 0, 7)), "m11": ((0, 3, 7, 10, 5), (3, 10, 5, 7, 0)),
    "7#9": ((0, 4, 7, 10, 3), (4, 10, 3, 0, 7)), "9sus4": ((0, 5, 7, 10, 2), (5, 10, 2, 0, 7)),
    "6/9": ((0, 4, 7, 9, 2), (4, 9, 2, 0, 7)), "m6/9": ((0, 3, 7, 9, 2), (3, 9, 2, 7, 0)),
}
CHORD = re.compile(r"([A-G][#b]?)(" + "|".join(re.escape(q) for q in sorted((q for q in QUALITIES if q), key=len,
                                                                            reverse=True))
                   + r")?(?:/([A-G][#b]?))?")
NOTE = re.compile(r"(r|[A-G][#b]?-?\d)((?:[whqestTx]\.?)(?:\+[whqestTx]\.?)*|:[0-9.]+)?([!~]*)")

SCALES = {"": (0, 2, 4, 5, 7, 9, 11), "m": (0, 2, 3, 5, 7, 8, 10)}


def pc(name):
    """A note name's pitch class: C 0, C# 1, Db 1 ... B 11."""
    return (LETTERS[name[0]] + name.count("#") - name[1:].count("b")) % 12


def pitch(name):
    """'C4' is middle C, 60; 'Bb3' 58; 'F#5' 78."""
    mt = re.fullmatch(r"([A-G])([#b]?)(-?\d)", name)
    if not mt:
        raise ValueError(f"not a note: {name!r}")
    letter, acc, octave = mt.groups()
    return 12 * (int(octave) + 1) + LETTERS[letter] + (1 if acc == "#" else -1 if acc == "b" else 0)


def length(text):
    """'q.' 1.5, 'h+e' 2.5, ':0.75' 0.75 (beats)."""
    if text.startswith(":"):
        return float(text[1:])
    total = 0.0
    for piece in text.split("+"):
        total += UNITS[piece[0]] * (1.5 if piece.endswith(".") else 1)
    return total


def tune(text, beats_per_bar=4):
    """A tune as [(beat from its start, length, pitch or None for a rest, accent, slur)]."""
    out, at, last, bar = [], 0.0, 1.0, 1
    for token in text.split():
        if token == "|":
            if abs(at / beats_per_bar - round(at / beats_per_bar)) > 1e-6:
                raise ValueError(f"bar {bar} of the tune ends {at % beats_per_bar:g} beats off the bar line: "
                                 f"{text!r}")
            bar += 1
            continue
        if token.startswith("@"):
            at = float(token[1:])
            continue
        mt = NOTE.fullmatch(token)
        if not mt:
            raise ValueError(f"not a note: {token!r} in {text!r}")
        name, dur, marks = mt.groups()
        if dur:
            last = length(dur)
        if name != "r":
            out.append((at, last, pitch(name), "!" in marks, "~" in marks))
        at += last
    return out


def tune_length(text):
    """How many beats a tune lasts, rests included."""
    at, last = 0.0, 1.0
    for token in text.split():
        if token == "|":
            continue
        if token.startswith("@"):
            at = float(token[1:])
            continue
        name, dur, _ = NOTE.fullmatch(token).groups()
        if dur:
            last = length(dur)
        at += last
    return at


class Chord:
    """A chord symbol: its root, its notes (pitch classes), which matter most, and the note in the bass."""

    def __init__(self, symbol):
        mt = CHORD.fullmatch(symbol)
        if not mt:
            raise ValueError(f"not a chord: {symbol!r}")
        root, quality, bass = mt.groups()
        self.symbol = symbol
        self.quality = quality or ""
        self.root = pc(root)
        self.intervals, order = QUALITIES[self.quality]
        self.tones = [(self.root + i) % 12 for i in self.intervals]
        self.important = [(self.root + i) % 12 for i in order]
        self.bass_pc = pc(bass) if bass else self.root
        self.minor = self.quality.startswith("m") and not self.quality.startswith("maj")

    def bass(self, low=28):
        """The bass note at or above `low` (E1 by default), within the octave."""
        return low + (self.bass_pc - low) % 12

    def above(self, interval, low=28):
        """The chord's note `interval` semitones over its root, placed just above its bass note."""
        b = self.bass(low)
        return b + ((self.root + interval) - b) % 12

    def fifth(self, low=28):
        f = 6 if 6 in self.intervals and 7 not in self.intervals else 8 if 8 in self.intervals else 7
        return self.above(f, low)

    def third(self, low=28):
        t = 3 if self.minor or 3 in self.intervals and 4 not in self.intervals else 4
        if self.quality in ("sus4", "7sus4", "9sus4"):
            t = 5
        return self.above(t, low)

    def seventh(self, low=28):
        s = 11 if self.quality in ("maj7", "maj9") else 9 if self.quality in ("6", "m6", "dim7", "6/9", "m6/9") else 10
        return self.above(s, low)

    def __repr__(self):
        return self.symbol


def colour(symbol, key, how):
    """A chord as a funk band would play it: in "lush", a plain major chord on the key's note (or its
    fourth) gains a major seventh and a ninth, the fifth's a dominant ninth, a minor chord a minor
    ninth; "seventh" the same with sevenths only; "dominant" every major chord a dominant ninth (a
    bluesy funk); "plain" as written. A chord written with anything more is left as it is."""
    mt = CHORD.fullmatch(symbol)
    if not mt or how == "plain":
        return symbol
    root, quality, bass = mt.groups()
    quality = quality or ""
    if quality not in ("", "m"):
        return symbol
    tonic = pc(key.rstrip("m"))
    minor_key = key.endswith("m")
    degree = (pc(root) - tonic) % 12
    rich = how in ("lush", "dominant")
    if quality == "m":
        q = "m9" if rich else "m7"
    elif how == "dominant":
        q = "9"
    elif minor_key:
        # in a minor key: its third, sixth (major sevenths) and seventh (a dominant), its fifth a dominant
        q = {3: "maj7", 8: "maj7", 10: "7" if not rich else "9", 7: "7", 5: "9" if rich else "7"}.get(
            degree, "maj7" if rich else "7")
    else:
        q = {0: "maj9" if rich else "maj7", 5: "maj7", 7: "9" if rich else "7",
             2: "9" if rich else "7", 4: "7", 9: "7", 10: "9" if rich else "7", 8: "maj7", 3: "maj7"}.get(
            degree, "7")
    return root + q + ("/" + bass if bass else "")


def colour_line(text, key, how):
    """A whole line of chords (bars, lengths, % and -) coloured with colour()."""
    if how == "plain":
        return text
    out = []
    for token in re.split(r"(\s+|\|)", text):
        if not token.strip() or token == "|" or token in ("%", "-") or token.startswith("-:"):
            out.append(token)
            continue
        name, _, dur = token.partition(":")
        out.append(colour(name, key, how) + (":" + dur if dur else ""))
    return "".join(out)


def voicing(chord, n=3, low=55, high=76, near=None):
    """`n` notes of `chord` between `low` and `high` - the ones that matter most - as close as can be to
    `near` (the voicing before), never wider than a tenth and a half."""
    tones = list(dict.fromkeys(chord.important))[:n]
    while len(tones) < n:                       # a chord of fewer notes than asked: double from the top
        tones.append(tones[len(tones) % max(1, len(set(tones)))])
    near = sorted(near) if near else [low + (high - low) * (i + 1) / (n + 1) for i in range(n)]
    best, cost = None, None
    options = [[p for p in range(low, high + 1) if p % 12 == t] for t in tones]

    def walk(i, chosen):
        nonlocal best, cost
        if i == len(options):
            v = sorted(chosen)
            if len(set(v)) < len(v) or v[-1] - v[0] > 17:
                return
            if len(v) > 1 and v[1] - v[0] == 1 and v[0] < 60:     # no mud at the bottom
                return
            k = sum(abs(a - b) for a, b in zip(v, near)) + 0.01 * sum(v)
            if cost is None or k < cost:
                best, cost = tuple(v), k
            return
        for p in options[i]:
            walk(i + 1, chosen + [p])

    walk(0, [])
    if best is None:                            # nothing fits so close together: the first of each
        best = tuple(sorted(o[0] for o in options if o))
    return best


class Span:
    """A chord sounding from `start` for `length` beats."""

    def __init__(self, start, length, chord):
        self.start, self.length, self.chord = start, length, chord

    @property
    def end(self):
        return self.start + self.length

    def __repr__(self):
        return f"{self.chord}@{self.start:g}+{self.length:g}"


# The instruments, by the name a song gives them: (SoundFont bank, General MIDI program).
INSTRUMENTS = {
    "slap bass": (0, 36), "pop bass": (0, 37), "finger bass": (0, 33), "fretless bass": (0, 35),
    "picked bass": (0, 34), "acoustic bass": (0, 32), "synth bass": (0, 38), "synth bass 2": (0, 39),
    "synth bass 3": (8, 38), "synth bass 4": (8, 39),
    "funk guitar": (8, 28), "clean guitar": (0, 27), "muted guitar": (0, 28), "jazz guitar": (0, 26),
    "overdrive guitar": (0, 29),
    "clavinet": (0, 7), "rhodes": (0, 4), "dx piano": (0, 5), "detuned ep": (8, 4), "piano": (0, 0),
    "organ": (0, 16), "perc organ": (0, 17), "rock organ": (0, 18),
    "brass": (0, 61), "brass 2": (8, 61), "synth brass": (0, 62), "synth brass 2": (0, 63),
    "synth brass 3": (8, 62), "trumpet": (0, 56), "muted trumpet": (0, 59), "trombone": (0, 57),
    "alto sax": (0, 65), "tenor sax": (0, 66), "bari sax": (0, 67), "soprano sax": (0, 64), "flute": (0, 73),
    "strings": (0, 48), "slow strings": (0, 49), "synth strings": (0, 50), "synth strings 2": (0, 51),
    "synth strings 3": (8, 50), "pizzicato": (0, 45),
    "square lead": (0, 80), "saw lead": (0, 81), "calliope": (0, 82), "chiff lead": (0, 83),
    "charang": (0, 84), "solo vox": (0, 85), "fifths lead": (0, 86), "bass lead": (0, 87), "sine lead": (8, 80),
    "polysynth": (0, 90), "warm pad": (0, 89), "fantasia": (0, 88), "halo pad": (0, 94), "sweep pad": (0, 95),
    "synth voice": (0, 54), "choir": (0, 52), "voices": (0, 53),
    "vibes": (0, 11), "marimba": (0, 12), "glockenspiel": (0, 9), "music box": (0, 10), "celesta": (0, 8),
    "steel drums": (0, 114), "kalimba": (0, 108), "orchestra hit": (0, 55), "whistle": (0, 78),
    "harmonica": (0, 22),
}

# The drum machines and kits (programs on the drum channel).
KITS = {"standard": 0, "room": 8, "power": 16, "electronic": 24, "808": 25, "jazz": 32, "brush": 40}

# Each role's usual place in the mix: volume, pan, reverb send, chorus send.
MIX = {
    "bass": (112, 64, 8, 0), "guitar": (110, 40, 30, 20), "guitar2": (100, 88, 30, 20),
    "clav": (90, 78, 22, 10), "keys": (92, 52, 40, 30), "organ": (108, 80, 40, 20),
    "horns": (92, 70, 45, 0), "choir": (100, 72, 60, 20), "strings": (94, 56, 70, 20), "synth": (80, 84, 45, 40),
    "pad": (84, 64, 70, 40), "lead": (104, 64, 48, 10), "lead2": (88, 50, 50, 10),
    "arp": (70, 92, 50, 30), "bells": (90, 36, 60, 10), "drums": (110, 64, 22, 0), "perc": (84, 82, 30, 0),
}

# Instruments that come out louder or softer than the rest of their role in the SoundFont: their
# volume is scaled by this (0.84 is about 3 dB down, by the MIDI volume curve).
TRIM = {"flute": 0.84, "saw lead": 0.84, "square lead": 0.92, "warm pad": 1.3, "synth strings": 1.15}

# The drum channel's letters: (GM note, velocity). Upper case hits harder.
DRUM = {
    "K": (36, 112), "k": (36, 82),                      # kick
    "S": (38, 108), "s": (38, 34),                      # snare, and its ghost notes
    "R": (37, 84), "r": (37, 56),                       # rim (cross stick)
    "C": (39, 100), "c": (39, 70),                      # hand clap
    "E": (40, 104), "e": (40, 72),                      # electric snare
    "H": (42, 88), "h": (42, 58),                       # closed hi-hat
    "O": (46, 84), "o": (46, 60),                       # open hi-hat
    "P": (44, 62),                                      # pedal hi-hat
    "X": (49, 100), "x": (57, 90),                      # crash cymbals
    "Y": (51, 74), "y": (51, 56), "B": (53, 72),        # ride, and its bell
    "T": (50, 96), "M": (47, 92), "L": (43, 94), "l": (41, 92),  # toms, high to low
    "1": (64, 84), "2": (63, 80), "3": (62, 66),        # congas: low, open high, muted high
    "4": (60, 74), "5": (61, 70),                       # bongos
    "J": (54, 70), "j": (54, 46),                       # tambourine
    "m": (70, 52), "a": (69, 48),                       # maracas, cabasa
    "w": (56, 76), "v": (75, 74), "t": (81, 58), "g": (67, 66), "G": (68, 66),  # cowbell, claves, triangle, agogo
    "V": (58, 70),                                      # vibraslap
}


class Band:
    """A Song with a funk band's ways of playing, and the chords each bar has."""

    def __init__(self, title, bpm, key, credit, beats_per_bar=4, swing=0.0, kit="standard"):
        self.key = key
        self.tonic = pc(key.rstrip("m"))
        self.scale = [(self.tonic + s) % 12 for s in SCALES["m" if key.endswith("m") else ""]]
        self.song = m.Song(title, bpm=bpm, bars=1, beats_per_bar=beats_per_bar, key=key, credit=credit, swing=swing)
        self.parts = {}
        self.voices = {}
        self.spans = []
        self.kit = kit
        self.last = {}                  # each role's last voicing, to lead from
        self.seed = sum(map(ord, title)) % 1000
        self.channels = [c for c in range(16) if c != m.DRUMS]

    # --- the parts -------------------------------------------------------------------------

    def voice(self, role, instrument, **mix):
        """Who plays `role` ("bass", "guitar", "lead" ...): one of INSTRUMENTS, and how it sits in the mix."""
        self.voices[role] = (instrument, mix)
        return self

    def part(self, role):
        """The part playing `role`, made the first time it plays."""
        if role not in self.parts:
            if role in ("drums", "perc"):
                name, (bank, program), channel = ("Drums" if role == "drums" else "Percussion"), \
                    (0, KITS[self.kit]), m.DRUMS
                mix = {}
            else:
                if role not in self.voices:
                    raise KeyError(f"nobody plays {role!r}: give it a voice()")
                instrument, mix = self.voices[role]
                bank, program = INSTRUMENTS[instrument]
                name = role.capitalize() + " (" + instrument + ")"
                if not self.channels:
                    raise ValueError("more parts than MIDI channels")
                channel = self.channels.pop(0)
            vol, pan, rev, cho = MIX.get(role, MIX.get(role.rstrip("0123456789"), (90, 64, 40, 0)))
            if role not in ("drums", "perc"):
                vol = min(127, round(vol * TRIM.get(self.voices[role][0], 1.0)))
            settings = dict(volume=vol, pan=pan, reverb=rev, chorus=cho)
            settings.update(mix)
            self.parts[role] = self.song.part(name, program, channel, bank=bank,
                                              seed=self.seed + len(self.parts) * 7, **settings)
        return self.parts[role]

    def at(self, bar, beat=0.0):
        return self.song.at(bar, beat)

    def mark(self, bar, name):
        self.song.mark(bar, name)

    def bars(self, n):
        """The song is `n` bars long."""
        self.song.bars = n

    # --- chords ----------------------------------------------------------------------------

    def chords(self, bar, text, colour_as="plain"):
        """The chords from `bar` on, as written (see the module's notes); returns their Spans."""
        text = colour_line(text, self.key, colour_as)
        bpb = self.song.beats_per_bar
        out, prev_bar = [], None
        for i, cell in enumerate(text.split("|")):
            tokens = cell.split()
            if not tokens:
                continue
            if tokens == ["%"]:
                tokens = prev_bar
            prev_bar = tokens
            fixed = [length(":" + t.split(":")[1]) if ":" in t else None for t in tokens]
            free = sum(1 for f in fixed if f is None)
            share = (bpb - sum(f for f in fixed if f)) / free if free else 0
            beat = 0.0
            for t, f in zip(tokens, fixed):
                dur = f if f is not None else share
                start = self.at(bar + i, beat)
                beat += dur
                if t.split(":")[0] == "-":
                    if out:
                        out[-1].length += dur
                    elif self.spans:
                        self.spans[-1].length += dur
                    continue
                out.append(Span(start, dur, Chord(t.split(":")[0])))
        self.spans.extend(out)
        return out

    def chord_at(self, beat):
        for s in reversed(self.spans):
            if s.start - 1e-6 <= beat < s.end - 1e-6:
                return s
        return None

    def next_chord(self, beat):
        """The next chord to start after `beat`, or None."""
        for s in self.spans:
            if s.start > beat + 1e-6:
                return s
        return None

    def voiced(self, role, span, n, low, high):
        """`span`'s chord voiced for `role`, led from that role's last voicing."""
        v = voicing(span.chord, n, low, high, self.last.get(role))
        self.last[role] = v
        return v

    # --- grids -------------------------------------------------------------------------------

    def grid(self, spans, patterns):
        """The steps of `patterns` (one per bar, taking turns) that fall in `spans`:
        [(beat, letter, step length, the span there, the step's index in its bar)]."""
        bpb = self.song.beats_per_bar
        if isinstance(patterns, str):
            patterns = [patterns]
        out = []
        if not spans:
            return out
        start, end = spans[0].start, spans[-1].end
        first_bar = int(start // bpb)
        b = first_bar
        while b * bpb < end - 1e-6:
            pat = patterns[(b - first_bar) % len(patterns)]
            step = bpb / len(pat)
            for k, c in enumerate(pat):
                t = b * bpb + k * step
                if t < start - 1e-6 or t >= end - 1e-6:
                    continue
                s = next((sp for sp in spans if sp.start - 1e-6 <= t < sp.end - 1e-6), None)
                if s is not None:
                    out.append((t, c, step, s, k))
            b += 1
        return out

    @staticmethod
    def lengths(steps, end, legato):
        """Each step's sounding length: up to the next step that is not a hold (-), times legato."""
        out = []
        for i, (t, c, step, s, k) in enumerate(steps):
            j = i + 1
            while j < len(steps) and steps[j][1] == "-":
                j += 1
            nxt = steps[j][0] if j < len(steps) else end
            held = j > i + 1
            out.append((nxt - t) * (0.98 if held else legato))
        return out

    # --- ways of playing -------------------------------------------------------------------

    def bass(self, spans, patterns, vel, role="bass", low=28, legato=0.82):
        """A bass line on a grid across each bar: R the chord's bass (r softer), O an octave up (o softer),
        F the fifth (f softer), 7 the seventh, 3 the third, A a semitone into the next chord's bass, W a
        step of the scale into it, x a dead note (a thumped string, all click), - the note before held on."""
        p = self.part(role)
        steps = self.grid(spans, patterns)
        lens = self.lengths(steps, spans[-1].end if spans else 0, legato)
        for (t, c, step, s, k), ln in zip(steps, lens):
            if c in ".-":
                continue
            ch = s.chord
            root = ch.bass(low)
            v = vel
            if c in "Rr":
                note = root
            elif c in "Oo":
                note = root + 12
            elif c in "Ff":
                note = ch.fifth(low)
            elif c == "7":
                note = ch.seventh(low)
            elif c == "3":
                note = ch.third(low)
            elif c in "AW":
                nx = self.next_chord(t)
                target = nx.chord.bass(low) if nx else root
                if c == "A":
                    note = target - 1 if target - 1 >= low - 2 else target + 1
                else:
                    below = [target - d for d in (1, 2) if (target - d) % 12 in self.scale]
                    note = below[-1] if below else target - 2
            elif c == "x":
                p.note(t, 0.06, root, int(vel * 0.42), swing=0.004)
                continue
            else:
                continue
            if c.islower() and c not in "x":
                v = int(vel * 0.72)
            if t == s.start:
                v += 6
            p.note(t, max(0.08, ln), note, v)

    def comp(self, spans, patterns, vel, role, n=3, low=58, high=74, legato=0.5, roll=0.008, strum=True):
        """Chords chopped on a grid across each bar: X a stab (x softer), m a muted scratch (all rhythm,
        no note), L a chord held to the next, - the one before held on. A guitar strums down on the beat
        and up off it (strum)."""
        p = self.part(role)
        steps = self.grid(spans, patterns)
        lens = self.lengths(steps, spans[-1].end if spans else 0, legato)
        voiced = {}
        for (t, c, step, s, k), ln in zip(steps, lens):
            if c in ".-":
                continue
            if id(s) not in voiced:
                voiced[id(s)] = self.voiced(role, s, n, low, high)
            v = voiced[id(s)]
            up = not strum or k % 2 == 0
            if c == "X":
                p.chord(t, max(0.07, ln), v, vel, roll=roll, up=up)
            elif c == "x":
                p.chord(t, max(0.07, ln), v, int(vel * 0.76), roll=roll, up=up)
            elif c == "L":
                held = 0.98 * (self.lengths(steps, spans[-1].end, 1.0)[steps.index((t, c, step, s, k))])
                p.chord(t, max(0.1, held), v, int(vel * 0.9), roll=roll * 1.5, up=True)
            elif c == "m":
                p.chord(t, 0.045, v[:3], int(vel * 0.5), roll=0.004, up=up)

    def pad(self, spans, vel, role, n=4, low=55, high=79, swell=(80, 112, 96)):
        """Each chord held, `n` notes, swelling (strings, an organ, a pad)."""
        p = self.part(role)
        for s in spans:
            v = self.voiced(role, s, n, low, high)
            for note in v:
                p.note(s.start, s.length - 0.03, note, vel, swing=0)
            if swell:
                p.swell(s.start, s.length, *swell, steps=6)

    def arp(self, spans, vel, role, pattern="1234321", step=0.25, low=60, high=84, length_=0.22):
        """Up and down each chord: 1 2 3 4 its notes from the bottom (4: the lowest an octave up), . a rest;
        the pattern runs on across the chords."""
        p = self.part(role)
        k = 0
        for s in spans:
            v = self.voiced(role, s, 3, low, high)
            notes_ = list(v) + [v[0] + 12]
            t = s.start
            while t < s.end - 1e-6:
                c = pattern[k % len(pattern)]
                k += 1
                if c != ".":
                    p.note(t, length_, notes_["1234".index(c)], vel + (6 if abs(t - round(t)) < 1e-6 else 0))
                t += step

    def lead(self, bar, text, vel, role="lead", legato=0.9, shift=0, beat=0.0, push=0.0, scoop=False,
             vibrato=False, octave_up=False):
        """A tune (see the module's notes) from `bar` (and `beat`) on `role`. push: how often a note that
        lands on a beat after a long one comes in an eighth early, the way a funk or soul singer pushes
        it; scoop: long notes slide in from a semitone under (a saxophone's way); vibrato: long notes
        shake (the mod wheel); octave_up: doubled an octave up."""
        p = self.part(role)
        start = self.at(bar, beat)
        notes_ = tune(text, self.song.beats_per_bar)
        rng = p.rng
        for i, (at, ln, note, accent, slur) in enumerate(notes_):
            t = start + at
            if push and i > 0 and abs(at - round(at)) < 1e-6 and at % 2 == 0:
                prev = notes_[i - 1]
                if prev[1] >= 1.0 and prev[0] + prev[1] >= at - 1e-6 and rng.random() < push:
                    t -= 0.5
                    ln += 0.5
            nxt = start + notes_[i + 1][0] if i + 1 < len(notes_) else None
            room = (nxt - t) if nxt is not None else ln
            held = min(ln, room) if slur else min(ln, room) * legato if ln < 2 else min(ln, room) - 0.12
            n = note + shift
            v = vel + (12 if accent else 0)
            if scoop and ln >= 1.0:
                p.note(t - 0.06, 0.08, n - 1, int(v * 0.6), swing=0)
            p.note(t, max(0.08, held), n, v)
            if octave_up:
                p.note(t, max(0.08, held), n + 12, int(v * 0.7))
            if vibrato and ln >= 1.5:
                p.control(t, 1, 0)
                p.control(t + 0.5, 1, 30)
                p.control(t + held, 1, 60)
                p.control(t + held + 0.02, 1, 0)
        return start + tune_length(text)

    def harmony(self, bar, text, vel, role, legato=0.88, shift=0, beat=0.0, below=True):
        """A second voice to a tune: under each note the nearest of the chord's notes a third (or a sixth,
        or a fourth) away, as a horn section voices a line."""
        p = self.part(role)
        start = self.at(bar, beat)
        for at, ln, note, accent, slur in tune(text, self.song.beats_per_bar):
            s = self.chord_at(start + at)
            h = self.second(note + shift, s.chord if s else None, below)
            if h is None:
                continue
            p.note(start + at, ln if slur else ln * legato if ln < 2 else ln - 0.12, h, vel + (8 if accent else 0))

    def second(self, note, chord, below=True):
        sign = -1 if below else 1
        if chord:
            for d in (3, 4, 8, 9, 5):
                h = note + sign * d
                if h % 12 in chord.tones:
                    return h
        for d in (3, 4):
            h = note + sign * d
            if h % 12 in self.scale:
                return h
        return None

    def drums(self, bar, bars, lanes, vel=1.0, fill=None, crash=True, role="drums"):
        """The drums for `bars` bars from `bar`: each lane one bar on a grid (or a list of bars, taking turns),
        all lanes together; `fill` replaces the last bar's (a list of lanes too). The letters are DRUM's.
        crash: a crash cymbal on the section's first beat."""
        p = self.part(role)
        bpb = self.song.beats_per_bar
        for i in range(bars):
            last = fill is not None and i == bars - 1
            for lane in (fill if last else lanes):
                pat = lane[i % len(lane)] if isinstance(lane, list) else lane
                step = bpb / len(pat)
                for k, c in enumerate(pat):
                    if c in DRUM:
                        note, v = DRUM[c]
                        p.note(self.at(bar + i, k * step), min(0.4, step * 1.5), note, int(v * vel), swing=0.004,
                               spread=6)
        if crash:
            p.note(self.at(bar), 1.5, 49, int(96 * vel), swing=0)

    def hit(self, bar, beat, role, n=4, low=60, high=84, vel=100, length_=0.5):
        """One chord struck hard at `bar`, `beat` (a horn hit, an orchestra hit)."""
        t = self.at(bar, beat)
        s = self.chord_at(t)
        if s is None:
            return
        self.part(role).chord(t, length_, self.voiced(role, s, n, low, high), vel, roll=0.004)

    # --- out -------------------------------------------------------------------------------

    def save(self, song_id, midi_only=False, wav=None, warmth=1.0):
        """Write music/<song_id>.mid and assets/sounds/music/<song_id>.mp3."""
        mid, mp3 = paths(song_id)
        return self.song.save(mid, None if midi_only else mp3, wav_path=wav, warmth=warmth)


def paths(song_id):
    """Where a song's MIDI and MP3 go."""
    return (os.path.join(ROOT, "music", song_id + ".mid"),
            os.path.join(ROOT, "assets", "sounds", "music", song_id + ".mp3"))
