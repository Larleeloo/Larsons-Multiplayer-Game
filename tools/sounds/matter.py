#!/usr/bin/env python3
"""What things sound like: the building blocks of the looter-shooter's sounds (looter_shooter.py), from nothing but arithmetic.

Air that rushes (`painted`: noise as loud at every pitch and every moment as one says), things that ring when they are struck (`struck`:
iron, brass, glass, wood, stone, each with its own notes and its own way to lose them), many small things (`crumbs`: grit, sparks,
crumbling earth), things that rub (`creak`: what sticks and slips, sticks and slips), drops (`drop`), and throats (`throat`: folds that
flap, breath that rushes through them, and a mouth that shapes both). Levels are in dB, times in seconds, pitches in Hz.

Needs Python 3.9+ and numpy.
"""

import numpy as np

SR = 44100


def count(d):
    return max(1, int(round(d * SR)))


def t_of(d):
    return np.arange(count(d)) / SR


def curve(x, *points):
    """A line through `points` (x, y), read at `x`; pitches are met evenly by ear, so give them as `np.log2` would: see `over`."""
    px, py = zip(*points)
    return np.interp(x, px, py)


def over(f, *points):
    """A line through `points` (Hz, value), read at the pitches `f`, even to the ear from one to the next."""
    px, py = zip(*points)
    return np.interp(np.log2(np.maximum(f, 1)), np.log2(px), py)


def loud(db):
    return 10 ** (np.asarray(db) / 20)


def place(out, x, at, gain=1.0):
    """Add `x` to `out` from `at` seconds on; what goes past its end is lost."""
    i = int(round(at * SR))
    if i < 0:
        x, i = x[-i:], 0
    m = min(len(x), len(out) - i)
    if m > 0:
        out[i:i + m] += x[:m] * gain
    return out


def through(x, response):
    """`x` with every pitch made louder or softer by `response(f)`."""
    n = len(x) + 2048
    return np.fft.irfft(np.fft.rfft(x, n) * response(np.fft.rfftfreq(n, 1 / SR)), n)[:len(x)]


def low(x, hz, order=2):
    return through(x, lambda f: 1 / np.sqrt(1 + (f / hz) ** (2 * order)))


def high(x, hz, order=2):
    return through(x, lambda f: 1 / np.sqrt(1 + (hz / np.maximum(f, 0.5)) ** (2 * order)))


def shaped(x, *points):
    """`x` with its pitches made louder or softer along `points` (Hz, dB)."""
    return through(x, lambda f: loud(over(f, *points)))


def together(a, b):
    """`a` heard through `b`: every one of its samples sets off all of `b`."""
    n = len(a) + len(b) - 1
    size = 1 << int(np.ceil(np.log2(n)))
    return np.fft.irfft(np.fft.rfft(a, size) * np.fft.rfft(b, size), size)[:n]


def squash(x, hard):
    """Pressed together, as a loud thing is on its way into a microphone."""
    return np.tanh(x * hard) / np.tanh(hard)


def fade(x, fin=0.0, fout=0.01):
    x = x.copy()
    for d, rise in ((fin, True), (fout, False)):
        n = min(len(x), int(d * SR))
        if n > 1:
            k = np.sin(np.linspace(0, np.pi / 2, n)) ** 2
            if rise:
                x[:n] *= k
            else:
                x[-n:] *= k[::-1]
    return x


def unit(x):
    """`x` with its loudest moment at 1."""
    return x / (np.max(np.abs(x)) + 1e-12)


def drift(rng, d, rate, deep=1.0):
    """Something that wanders: about `rate` turns a second, mostly within `deep` of 0."""
    n = max(4, int(np.ceil(d * rate * 2)) + 4)
    p = rng.standard_normal(n)
    x = np.linspace(0, n - 3.001, count(d)) + 1
    i = x.astype(int)
    k = x - i
    a, b, c, e = p[i - 1], p[i], p[i + 1], p[np.minimum(i + 2, n - 1)]
    # (a smooth line through the points)
    return deep * 0.7 * (b + 0.5 * k * (c - a + k * (2 * a - 5 * b + 4 * c - e + k * (3 * (b - c) + e - a))))


# ------------------------------------------------------------------------------------------------ air


def painted(rng, d, level, size=1024, tone=None):
    """Noise that is `level(f, t)` dB loud at every pitch `f` and moment `t`. A short `size` keeps what is sudden sharp, a long one what
    is narrow narrow. With `tone`, that sound is painted over instead of noise."""
    hop, n = size // 4, count(d)
    w = np.sin(np.pi * (np.arange(size) + 0.5) / size) ** 2
    x = rng.standard_normal(n + 2 * size) if tone is None else np.concatenate([np.zeros(size), tone, np.zeros(2 * size)])[:n + 2 * size]
    f = np.fft.rfftfreq(size, 1 / SR)
    out = np.zeros(n + 3 * size)
    for i in range(0, n + size, hop):
        t = max(0.0, (i - size / 2) / SR)
        out[i:i + size] += np.fft.irfft(np.fft.rfft(x[i:i + size] * w) * loud(level(f, min(t, d))), size) * w
    return out[size:size + n] / 1.5 / (np.sqrt(size) * 0.0276 if tone is None else 1)


def dying(f, t, start, lasts):
    """dB of what begins as loud as `start` says and has gone (60 dB less) after `lasts`, both lists of points (Hz, value)."""
    return over(f, *start) - 60 * t / over(f, *lasts)


# ------------------------------------------------------------------------------------------------ things that ring


def ring(d, partials, attack=0.0006, rng=None):
    """Notes that ring: (Hz, how strong, seconds until it has gone) each."""
    t = t_of(d)
    out = np.zeros_like(t)
    for f, a, dec in partials:
        if f < SR / 2.2:
            out += a * np.sin(2 * np.pi * f * t + (0.3 if rng is None else rng.uniform(0, 6.283))) * 10 ** (-3 * t / dec)
    return out * np.clip(t / attack, 0, 1)


#: How long 1000 Hz rings in it, how much shorter the higher notes do, how high a blow on it reaches
STUFF = {
    "iron": (0.34, 0.75, 9000), "plate": (0.9, 0.6, 7000), "brass": (0.55, 0.62, 12000), "glass": (0.50, 0.55, 15000),
    "stone": (0.075, 0.9, 5200), "wood": (0.090, 1.0, 3000), "bone": (0.055, 0.8, 5500), "earth": (0.045, 1.0, 900),
}


def notes(rng, deep, high_, many):
    """The notes of one thing, between `deep` and `high_` Hz, nearly in pairs as nothing is quite round: it has them however it is struck."""
    f = deep * (high_ / deep) ** np.sort(np.append(rng.uniform(0.03, 1, (many + 1) // 2 - 1), 0.0))
    return np.sort(np.concatenate([f, f * rng.uniform(1.004, 1.016, len(f))]))


def struck(rng, stuff, deep, high_=None, many=14, d=None, longer=1.0, hard=1.0, tilt=0.0):
    """Something of `stuff` struck once: `many` notes of its own between `deep` and `high_` Hz (or `deep` is its `notes`), the deepest
    strongest by `tilt` dB an octave."""
    lasts, less, up = STUFF[stuff]
    f = deep if high_ is None else deep * (high_ / deep) ** np.sort(np.append(rng.uniform(0.03, 1, many - 1), 0.0))
    deep, many = f[0], len(f)
    dec = lasts * longer * (1000 / f) ** less * rng.uniform(0.7, 1.3, many)
    a = rng.uniform(0.35, 1.0, many) * np.exp(-(f / (up * hard)) ** 2) * loud(-tilt * np.log2(f / deep))
    d = d or min(3.0, 1.1 * dec.max())
    x = ring(d, zip(f, a, dec), 0.0004 / hard, rng)
    return x / (np.sqrt((a ** 2).sum()) + 1e-12)


def tap(rng, hz, wide, lasts):
    """The noise of a touch: a burst about `hz`, `wide` octaves to either side, gone after `lasts`."""
    d = max(0.012, lasts * 1.2)
    x = through(rng.standard_normal(count(d)), lambda f: np.exp(-0.5 * (np.log2(np.maximum(f, 1) / hz) / wide) ** 2))
    return unit(x) * 10 ** (-3 * t_of(d) / lasts)


def knock(deep0, deep1, lasts, falls=0.018, d=None):
    """A low knock: a note that falls from `deep0` to `deep1` Hz."""
    t = t_of(d or lasts)
    f = deep1 + (deep0 - deep1) * np.exp(-t / falls)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * 10 ** (-3 * t / lasts) * np.clip(t / 0.0015, 0, 1)


def crumbs(rng, d, rate, grain, kinds=24, few=1.4):
    """Many small sounds: about `rate` of them a second (a number, or points (s, rate)), each one of `kinds` that `grain(rng)` makes, most
    of them soft and a few loud (the smaller `few`, the louder those few)."""
    made = [grain(rng) for _ in range(kinds)]
    out = np.zeros(count(d))
    step = 0.005
    for i in range(int(d / step)):
        r = rate if np.isscalar(rate) else curve(i * step, *rate)
        for _ in range(rng.poisson(r * step)):
            g = made[rng.integers(kinds)]
            place(out, g, (i + rng.uniform()) * step, min(6, (1 - rng.uniform()) ** (-1 / few)) * 0.25 * rng.choice((-1, 1)))
    return out


def creak(rng, d, pitch, body, rough=0.12, push=None):
    """Something that sticks and slips: `pitch` (points (share of the way, how often a second)), every slip setting off `body`; `push` says
    how hard (points (share, 0 to 1))."""
    slips = np.zeros(count(d))
    t = 0.0
    while t < d:
        k = t / d
        slips[int(t * SR)] = (1 if push is None else curve(k, *push)) * rng.uniform(1 - 3 * rough, 1)
        t += max(0.0004, 1 / curve(k, *pitch) * (1 + rough * rng.standard_normal()))
    return together(slips, body)[:count(d)]


def drop(rng, hz, lasts=0.09, rises=1.35):
    """A drop falls into water: what one hears is the bubble of air it takes along, whose note rises as it comes up."""
    d = lasts * 1.3
    t = t_of(d)
    f = hz * (1 + (rises - 1) * (t / lasts) ** 1.5)
    x = np.sin(2 * np.pi * np.cumsum(f) / SR) * 10 ** (-3 * t / lasts) * np.clip(t / 0.002, 0, 1)
    place(x, tap(rng, 5200, 0.7, 0.008), 0, 0.10)
    return x


# ------------------------------------------------------------------------------------------------ throats


#: What a mouth does to a voice for each of these sounds: its five resonances, Hz (a grown person's)
MOUTHS = {
    "ah": (730, 1090, 2440, 3400, 4300), "uh": (620, 1190, 2390, 3350, 4250), "oh": (500, 850, 2400, 3300, 4200),
    "oo": (320, 800, 2240, 3200, 4100), "er": (480, 1350, 1700, 3200, 4200), "eh": (550, 1770, 2490, 3500, 4400),
    "ee": (290, 2200, 2950, 3600, 4500), "ih": (400, 1920, 2560, 3500, 4400), "mm": (250, 1000, 2100, 3100, 4100),
}


def mouth(d, *says):
    """How the resonances of a mouth move in `d` seconds: `says` are (share of the way, a name of MOUTHS, how wide open 0 to 1)."""
    k = np.linspace(0, 1, 200)
    at = [s[0] for s in says]
    shape = np.array([np.interp(k, at, [np.log2(MOUTHS[s[1]][i]) for s in says]) for i in range(5)])
    return lambda t: (np.array([2 ** np.interp(t / d, k, shape[i]) for i in range(5)]), float(np.interp(t / d, at, [s[2] for s in says])))


def flaps(rng, pitch, rough, double, press):
    """The folds of a throat, and the breath they let through: at `pitch` (Hz, for each sample), each one off by about `rough` of its
    time, every second one weaker by `double`, shut hard (`press` 1) or softly (0). Gives what they sound like and how far open they are."""
    n = len(pitch)
    out, open_ = np.zeros(n), np.zeros(n)
    i, odd = 0.0, False
    while i < n - 2:
        long = SR / max(8.0, pitch[int(i)]) * (1 + rough * np.clip(rng.standard_normal(), -2, 2))
        m = max(8, int(long))
        strong = (1 - (double if odd else 0)) * (1 + 1.6 * rough * np.clip(rng.standard_normal(), -2, 2))
        # they never stay open longer than a deep voice's do, however long they then stay shut
        o = min(0.62 * m, 0.0062 * SR)
        u = np.arange(m)
        flow = np.where(u < o, np.sin(np.pi * np.minimum(u / o, 1) ** 1.45) ** 1.1, 0)
        shuts = 0.00006 * SR * (1 + 14 * (1 - press) ** 2)
        x = np.gradient(np.where(u < o, np.sin(np.pi / 2 * np.clip(u / (0.72 * o), 0, 1)) ** 2 * np.clip((o - u) / (0.28 * o), 0, 1) ** 0.6, 0)) * o
        tail = np.exp(-u / shuts)
        x = np.convolve(x, tail[:max(2, int(6 * shuts))] / tail[:max(2, int(6 * shuts))].sum())[:m]
        a = int(i)
        b = min(n, a + m)
        out[a:b] += strong * x[:b - a]
        open_[a:b] += strong * flow[:b - a]
        i += long
        odd = not odd
    return out, open_


def throat(rng, d, pitch, mouth_, rough=0.03, double=0.0, press=0.6, voice=1.0, breath=0.2, wide=1.0, size=1.0, strength=None):
    """Somebody makes a sound for `d` seconds: `pitch` (points (share of the way, Hz)) of the folds, as rough as that says (`flaps`), with
    so much `breath` beside so much `voice`; the mouth moves as `mouth_` says, `wide` how blurred its resonances are, `size` how large the
    creature is (1 a person, 1.3 something larger). `strength`: points (share, 0 to 1)."""
    n = count(d)
    k = np.linspace(0, 1, n)
    f0 = curve(k, *pitch)
    f0 = f0 * 2 ** (drift(rng, d, 5.0, 0.35 * rough) + drift(rng, d, 1.3, 0.05))
    buzz, open_ = flaps(rng, f0, rough, double, press)
    hiss = rng.standard_normal(n)
    hiss = low(high(hiss, 500, 1), 9000, 1)
    x = voice * buzz + breath * hiss * (0.25 + open_) * 1.2
    if voice == 0:
        x = breath * hiss
    if strength is not None:
        x *= curve(k, *strength)
    # through the mouth, moment by moment
    part, hop = 2048, 512
    w = np.sin(np.pi * (np.arange(part) + 0.5) / part) ** 2
    f = np.fft.rfftfreq(part * 2, 1 / SR)
    z = np.exp(-2j * np.pi * f / SR)
    src = np.concatenate([np.zeros(part), x, np.zeros(2 * part)])
    out = np.zeros(len(src) + 2 * part)
    for i in range(0, n + part, hop):
        res, wide_open = mouth_(min(d, max(0.0, (i - part / 2) / SR)))
        h = np.ones(len(f), complex)
        for j, r in enumerate(res / size):
            r *= (0.75 + 0.25 * wide_open) if j == 0 else 1
            bw = (50 + 0.045 * r + 20 * j) * wide
            q = np.exp(-np.pi * bw / SR)
            c = 2 * q * np.cos(2 * np.pi * r / SR)
            h *= (1 - c + q * q) / (1 - c * z + q * q * z * z)
        # a mouth held shut lets less of it out, and what is high least
        h *= (0.12 + 0.88 * wide_open) / np.sqrt(1 + (f / (600 + 9000 * wide_open)) ** 2)
        # (what is far above the last resonance is missed otherwise)
        h *= np.sqrt(1 + (f / 3800) ** 2)
        out[i:i + 2 * part] += np.fft.irfft(np.fft.rfft(src[i:i + part] * w, 2 * part) * h, 2 * part)
    return out[part:part + n] / 2


# ------------------------------------------------------------------------------------------------ rooms, and how loud things are


def hall(rng, seconds, bright=3500, d=None, late=0.0):
    """What a room answers to a single tick: noise that dies away in `seconds`, sooner above `bright`; `late`, how long it takes to come."""
    d = d or seconds * 0.8
    x = painted(rng, d, lambda f, t: -60 * t / (seconds / np.sqrt(1 + (f / bright) ** 2)) - 6 * (f > 9000), 512)
    return x * np.clip((t_of(d)) / max(late, 1e-4), 0, 1) / np.sqrt((x ** 2).sum())


def heard(x):
    """How loud `x` is to an ear in its loudest fifth of a second, dB (low notes count for less, high ones for a little more)."""
    y = through(x, lambda f: loud(over(f, (30, -14), (60, -5), (110, -1), (200, 0), (1000, 0), (2000, 2.5), (4000, 4), (16000, 4))))
    m = min(len(y), count(0.2))
    e = np.convolve(y ** 2, np.ones(m) / count(0.2), "valid")
    return 10 * np.log10(e.max() + 1e-12)


def settle(x, db=-17.0, peak=0.94):
    """`x` as loud as `db` to an ear; what then goes past `peak` is pressed under it."""
    x = x - np.mean(x)
    x = x * loud(db - heard(x))
    m = np.max(np.abs(x))
    if m > peak:
        # (at most 6 dB of it: the rest is made softer)
        x = x * max(peak / m, 0.5)
        x = np.where(np.abs(x) > 0.6 * peak, np.sign(x) * (0.6 * peak + 0.4 * peak * np.tanh((np.abs(x) - 0.6 * peak) / (0.4 * peak))), x)
    return x
