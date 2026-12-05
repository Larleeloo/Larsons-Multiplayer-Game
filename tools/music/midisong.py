"""The toolkit behind the arcade's songs: write an arrangement as parts of
notes, save it as a MIDI file (for FL Studio, or any DAW), and render that
MIDI file to the MP3 the game plays.

A song is built (by songs.py, through band.py) as a Song out of Parts - a
slap bass, a clavinet, a horn section, a drum machine - note by note, bar by
bar, and then song.save(...). The MIDI it writes is a type-1 file with one
track per instrument, named, panned and set to its General MIDI sound (or one
of the SoundFont's variations, by bank), so FL Studio opens it with every
part on its own channel, ready to be given a better instrument.

The MP3 is that MIDI file played by FluidSynth through the FluidR3 General
MIDI SoundFont (MIT licensed), its last chord left to ring out (the arcade
plays a song through once, the jukebox and the shuffle alike); or, for a song
that is to loop, made to loop without a seam: whatever is still ringing when
the song ends is laid over its start, the way it would ring into the next
time round. The game's MP3 decoder trims LAME's delay and padding, so either
is exactly as long as it was made. Last, a little warmth: the mix is levelled to the arcade's loudness and
leant on gently, the way a tape machine would.

Needs Python 3.9+, numpy, scipy, mido, FluidSynth with FluidR3_GM.sf2 and
ffmpeg (with libmp3lame) on the PATH. On Debian or Ubuntu:

    sudo apt install fluidsynth fluid-soundfont-gm ffmpeg
    pip install numpy scipy mido

(Larson's Game's medieval songs were made the same way: its toolkit,
medieval.py, is in "larsons unfinished game/tools/music/".)
"""

import os
import random
import shutil
import subprocess
import tempfile
import wave

import mido
import numpy as np
from scipy import signal

SR = 44100
PPQ = 480
DRUMS = 9               # MIDI channel 10, counted from 0

# Where FluidR3 lives on Debian/Ubuntu (fluid-soundfont-gm), and elsewhere.
SOUNDFONTS = ["/usr/share/sounds/sf2/FluidR3_GM.sf2", "/usr/share/soundfonts/FluidR3_GM.sf2",
              "/usr/share/sounds/sf2/default-GM.sf2"]


class Part:
    """One instrument's notes, in beats from the start of the song (a beat is a quarter note).

    bank and program pick its sound (bank 0 is General MIDI's own; FluidR3's bank 8 has
    variations, such as its Funk Guitar); on the drum channel, program picks the kit
    (0 Standard, 16 Power, 24 Electronic, 25 TR-808, 32 Jazz, 40 Brush).
    """

    def __init__(self, name, program, channel, volume=100, pan=64, reverb=40, chorus=0, bank=0, seed=1):
        self.name, self.program, self.channel, self.bank = name, program, channel, bank
        self.volume, self.pan, self.reverb, self.chorus = volume, pan, reverb, chorus
        self.notes = []         # (start, length, pitch, velocity), in beats
        self.controls = []      # (time, controller, value), in beats
        self.bends = []         # (time, value -8192..8191), in beats
        self.rng = random.Random(seed)

    def note(self, at, length, pitch, velocity, swing=0.006, spread=4):
        """A note at beat `at`, nudged off the grid by up to `swing` beats and `spread` velocity, as hands are."""
        if swing:
            at = max(0.0, at + self.rng.uniform(-swing, swing))
        velocity = int(max(1, min(127, velocity + (self.rng.randint(-spread, spread) if spread else 0))))
        self.notes.append((at, length, int(pitch), velocity))

    def chord(self, at, length, pitches, velocity, roll=0.012, up=True):
        """A chord struck (or strummed, `roll` beats between its notes), up or down."""
        order = list(pitches) if up else list(reversed(pitches))
        for i, p in enumerate(order):
            self.note(at + i * roll, max(0.03, length - i * roll), p, velocity - i, swing=0.004)

    def control(self, at, controller, value):
        self.controls.append((at, controller, int(max(0, min(127, value)))))

    def bend(self, at, value):
        """The pitch wheel at beat `at`: 0 in the middle, +-8192 a whole tone (FluidSynth's default range)."""
        self.bends.append((at, int(max(-8192, min(8191, value)))))

    def swell(self, at, length, start, peak, end, steps=12, controller=11):
        """An expression (CC11) swell: from `start` up to `peak` halfway, and down to `end`."""
        for i in range(steps + 1):
            t = i / steps
            v = start + (peak - start) * (t * 2) if t <= 0.5 else peak + (end - peak) * ((t - 0.5) * 2)
            self.control(at + length * t, controller, v)


class Song:
    """A whole arrangement: its tempo, its length in bars, its parts and the sections marked in it.

    swing delays every off-beat sixteenth (the e and the a) by that much of a sixteenth, the way a
    drummer leans on a groove (0: straight; 0.33 is close to a triplet shuffle).
    """

    def __init__(self, title, bpm, bars, beats_per_bar=4, key="C", credit="", swing=0.0):
        self.title, self.bpm, self.bars, self.beats_per_bar = title, bpm, bars, beats_per_bar
        self.key, self.credit, self.swing = key, credit, swing
        self.parts = []
        self.markers = []       # (beat, name)
        self.reverb = dict(room=0.55, damp=0.45, width=0.85, level=0.6)

    @property
    def beats(self):
        return self.bars * self.beats_per_bar

    @property
    def seconds(self):
        return self.beats * 60.0 / self.bpm

    def part(self, *args, **kwargs):
        p = Part(*args, **kwargs)
        self.parts.append(p)
        return p

    def mark(self, bar, name):
        self.markers.append(((bar - 1) * self.beats_per_bar, name))

    def at(self, bar, beat=0.0):
        """Bar `bar` (counted from 1), beat `beat` (from 0), in beats from the start."""
        return (bar - 1) * self.beats_per_bar + beat

    def swung(self, beat):
        """Where `beat` falls once the swing is applied: an off-beat sixteenth a little late."""
        if not self.swing:
            return beat
        q = beat * 4
        k = round(q)
        if abs(q - k) < 0.12 and k % 2 == 1:
            return beat + self.swing * 0.25
        return beat

    # --- the MIDI file --------------------------------------------------------------------

    def midi(self, tail_seconds=0.0):
        """The song as a type-1 MIDI file: a conductor track, then one track per part.

        Every note ends by the end of the last bar, so the file loops cleanly in
        a DAW; `tail_seconds` adds silence after it (rendering lets the last
        notes and the reverb ring out into it).
        """
        f = mido.MidiFile(type=1, ticks_per_beat=PPQ)
        end = self.beats * PPQ
        conductor = [(0, mido.MetaMessage("track_name", name=self.title, time=0)),
                     (0, mido.MetaMessage("set_tempo", tempo=mido.bpm2tempo(self.bpm), time=0)),
                     (0, mido.MetaMessage("time_signature", numerator=self.beats_per_bar, denominator=4,
                                          time=0)),
                     (0, mido.MetaMessage("key_signature", key=self.key, time=0))]
        if self.credit:
            conductor.append((0, mido.MetaMessage("text", text=self.credit, time=0)))
        for beat, name in self.markers:
            conductor.append((round(beat * PPQ), mido.MetaMessage("marker", text=name, time=0)))
        f.tracks.append(track(conductor, end + round(tail_seconds * self.bpm / 60.0 * PPQ)))

        for p in self.parts:
            ch = p.channel
            events = [(0, mido.MetaMessage("track_name", name=p.name, time=0))]
            if ch != DRUMS:
                events.append((0, mido.Message("control_change", channel=ch, control=0, value=p.bank, time=0)))
                events.append((0, mido.Message("control_change", channel=ch, control=32, value=0, time=0)))
            events.append((0, mido.Message("program_change", channel=ch, program=p.program, time=0)))
            for cc, v in ((7, p.volume), (10, p.pan), (91, p.reverb), (93, p.chorus), (11, 127), (1, 0)):
                events.append((0, mido.Message("control_change", channel=ch, control=cc, value=v, time=0)))
            events.append((0, mido.Message("pitchwheel", channel=ch, pitch=0, time=0)))
            for at, cc, v in p.controls:
                events.append((min(end, round(self.swung(at) * PPQ)),
                               mido.Message("control_change", channel=ch, control=cc, value=v, time=0)))
            for at, v in p.bends:
                events.append((min(end, round(self.swung(at) * PPQ)),
                               mido.Message("pitchwheel", channel=ch, pitch=v, time=0)))
            swung = [(self.swung(at), self.swung(at + ln) - self.swung(at), pitch, vel)
                     for at, ln, pitch, vel in p.notes]
            for on, off, pitch, vel in notes(swung, end):
                events.append((on, mido.Message("note_on", channel=ch, note=pitch, velocity=vel, time=0)))
                events.append((off, mido.Message("note_off", channel=ch, note=pitch, velocity=0, time=0)))
            f.tracks.append(track(events, end))
        return f

    # --- the MP3 --------------------------------------------------------------------------

    def render(self, tail_seconds=5.0, gain=0.5):
        """The song through FluidSynth as float stereo, with `tail_seconds` of ring-out after it."""
        sf2 = next((s for s in SOUNDFONTS if os.path.isfile(s)), None)
        if sf2 is None:
            raise SystemExit("FluidR3_GM.sf2 not found (apt install fluid-soundfont-gm): looked in "
                             + ", ".join(SOUNDFONTS))
        if shutil.which("fluidsynth") is None:
            raise SystemExit("fluidsynth is needed to render the MP3 (apt install fluidsynth)")
        r = self.reverb
        with tempfile.TemporaryDirectory() as tmp:
            mid, raw = os.path.join(tmp, "song.mid"), os.path.join(tmp, "song.raw")
            self.midi(tail_seconds).save(mid)
            subprocess.run(["fluidsynth", "-ni", "-q", "-g", str(gain), "-r", str(SR), "-O", "float",
                            "-T", "raw", "-F", raw,
                            "-o", "synth.reverb.active=1", "-o", f"synth.reverb.room-size={r['room']}",
                            "-o", f"synth.reverb.damp={r['damp']}", "-o", f"synth.reverb.width={r['width']}",
                            "-o", f"synth.reverb.level={r['level']}", "-o", "synth.chorus.active=1",
                            "-o", "synth.chorus.level=1.0", "-o", "synth.chorus.depth=5",
                            "-o", "synth.polyphony=512",
                            sf2, mid], check=True)
            x = np.fromfile(raw, dtype="<f4").reshape(-1, 2).astype(np.float64)
        return x

    def loop(self, x):
        """Fold everything after the song's end back over its start, so it loops without a seam."""
        n = int(round(self.seconds * SR))
        if len(x) < n:
            x = np.vstack([x, np.zeros((n - len(x), 2))])
        out = x[:n].copy()
        tail = x[n:]
        while len(tail):
            k = min(n, len(tail))
            out[:k] += tail[:k]
            tail = tail[k:]
        return out

    def ring_out(self, x, tail_seconds):
        """The song and `tail_seconds` of its last chord ringing after it, faded to nothing at the very end."""
        n = int(round((self.seconds + tail_seconds) * SR))
        if len(x) < n:
            x = np.vstack([x, np.zeros((n - len(x), 2))])
        out = x[:n].copy()
        fade = int(0.4 * SR)
        out[-fade:] *= np.linspace(1, 0, fade)[:, None] ** 2
        return out

    def save(self, mid_path, mp3_path=None, loudness=-21.0, peak=-3.0, wav_path=None, warmth=1.0, loop=False,
             tail_seconds=2.5):
        """Write the MIDI file, and the MP3 rendered from it at about `loudness` LUFS: the song played once,
        its last chord ringing out (`tail_seconds`), or (loop) made to loop without a seam."""
        os.makedirs(os.path.dirname(os.path.abspath(mid_path)), exist_ok=True)
        self.midi().save(mid_path)
        print(f"wrote {mid_path} ({self.bars} bars, {self.seconds:.1f} s at {self.bpm} bpm)")
        if mp3_path is None:
            return None
        x = self.render(tail_seconds=max(5.0, tail_seconds + 1))
        x = self.loop(x) if loop else self.ring_out(x, tail_seconds)
        x = master(x, loudness, peak, warmth)
        write_mp3(x, mp3_path)
        print(f"wrote {mp3_path} ({len(x) / SR:.2f} s{', loops' if loop else ''})")
        if wav_path:
            write_wav(x, wav_path)
            print(f"wrote {wav_path}")
        return x


def notes(part_notes, end):
    """A part's notes as (on tick, off tick, pitch, velocity), each within the song and none overlapping itself.

    A key struck again while it still sounds (a held chord struck again, a
    bass note ringing into the next) ends just as it is struck again: in MIDI
    a note's off would otherwise silence the new one.
    """
    out = []
    for at, length, pitch, vel in sorted(part_notes):
        on = round(at * PPQ)
        off = min(end, round((at + length) * PPQ))
        if on < end and off > on:
            out.append([on, off, pitch, vel])
    held = {}
    for n in out:
        last = held.get(n[2])
        if last is not None and last[1] > n[0]:
            last[1] = n[0]
        held[n[2]] = n
    return [tuple(n) for n in out if n[1] > n[0]]


def track(events, end):
    """A mido track from (absolute tick, message) pairs: offs before ons at a tick, ended at `end`."""
    def order(e):
        tick, msg = e
        rank = 0 if msg.is_meta else 1 if msg.type in ("program_change", "control_change", "pitchwheel") else \
            2 if msg.type == "note_off" else 3
        return tick, rank
    t = mido.MidiTrack()
    now = 0
    for tick, msg in sorted(events, key=order):
        t.append(msg.copy(time=tick - now))
        now = tick
    t.append(mido.MetaMessage("end_of_track", time=max(0, end - now)))
    return t


# --- mastering ----------------------------------------------------------------------------


def loudness_of(x):
    """Integrated loudness in LUFS (ITU-R BS.1770: K-weighting, 400 ms blocks, the two gates)."""
    k = k_weight(x)
    block, hop = int(0.4 * SR), int(0.1 * SR)
    power = np.array([np.mean(k[i:i + block] ** 2, axis=0).sum() for i in range(0, len(k) - block, hop)])
    lufs = -0.691 + 10 * np.log10(np.maximum(power, 1e-12))
    gated = power[lufs > -70]
    rel = -0.691 + 10 * np.log10(np.mean(gated)) - 10
    gated = power[(lufs > -70) & (lufs > rel)]
    return -0.691 + 10 * np.log10(np.mean(gated))


def k_weight(x):
    """BS.1770's K-weighting at 44.1 kHz: a high shelf, then a high-pass."""
    array = np.array
    shelf_b, shelf_a = array([1.53090959966, -2.65116903469, 1.16916686598]), \
        array([1.0, -1.66375011340, 0.71265752775])
    hp_b, hp_a = array([1.0, -2.0, 1.0]), array([1.0, -1.98916967363, 0.98919159781])
    return biquad(biquad(x, shelf_b, shelf_a), hp_b, hp_a)


def biquad(x, b, a):
    """A second-order IIR filter down each channel."""
    return signal.lfilter(b, a, x, axis=0)


def warm(x, amount=1.0):
    """A little of a tape machine: the low end lifted a touch, the top rolled off above ~13 kHz, and the
    loudest moments rounded rather than clipped (a soft saturation). 0 leaves the mix as it is."""
    if amount <= 0:
        return x
    # a low shelf: +2 dB under ~110 Hz
    b, a = signal.butter(2, 110 / (SR / 2), "low")
    x = x + (10 ** (2.0 * amount / 20) - 1) * signal.lfilter(b, a, x, axis=0)
    # the top end rolled off gently
    b, a = signal.butter(1, 13000 / (SR / 2), "low")
    x = (1 - 0.6 * amount) * x + 0.6 * amount * signal.lfilter(b, a, x, axis=0)
    # saturation: a gentle tanh, the level put back where it was
    peak = np.abs(x).max() or 1.0
    drive = 1.0 + 1.2 * amount
    y = np.tanh(x / peak * drive) / np.tanh(drive) * peak
    return y


def master(x, loudness, peak, warmth=1.0):
    """Warm the mix, bring it to `loudness` LUFS, then soft-limit anything over `peak` dBFS."""
    x = x - x.mean(axis=0)
    x = warm(x, warmth)
    x *= 10 ** ((loudness - loudness_of(x)) / 20)
    ceiling = 10 ** (peak / 20)
    over = np.abs(x) > ceiling * 0.8
    if over.any():          # a gentle knee rather than a hard clip
        knee = ceiling * 0.8
        s = np.sign(x[over])
        a = np.abs(x[over]) - knee
        x[over] = s * (knee + (ceiling - knee) * np.tanh(a / (ceiling - knee)))
    return x


def write_wav(x, path):
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    pcm = np.clip(np.round(x * 32767), -32768, 32767).astype("<i2")
    with wave.open(path, "wb") as w:
        w.setnchannels(2)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())


def write_mp3(x, path):
    """Stereo 44.1 kHz, LAME's VBR quality 4, with the encoder's delay and padding in its tag (for a gapless loop)."""
    if shutil.which("ffmpeg") is None:
        raise SystemExit("ffmpeg is needed (with libmp3lame) to write MP3s")
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "song.wav")
        write_wav(x, wav)
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", wav, "-map_metadata", "-1",
                        "-fflags", "+bitexact", "-flags:a", "+bitexact", "-id3v2_version", "0",
                        "-codec:a", "libmp3lame", "-q:a", "4", path], check=True)
