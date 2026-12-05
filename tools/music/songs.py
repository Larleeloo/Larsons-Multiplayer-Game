#!/usr/bin/env python3
"""The arcade's twenty songs, remade funky and retro: the tunes and chords
of Larson's Game's own songs (an intro, verses, a chorus that comes back
bigger, sometimes a bridge or a break), played now by a funk band - slap
bass, clavinet, chopped guitar, horns, Rhodes, strings, drum machines and
analogue synths - as a disco anthem, a slow jam, an electro-funk dance, a
spy-film groove, a chiptune chase... None of them is anyone else's song.

    python3 tools/music/songs.py                    # every song: its MIDI and the game's MP3
    python3 tools/music/songs.py --midi             # just the MIDI files
    python3 tools/music/songs.py copper_hearts      # just these
    python3 tools/music/songs.py --list             # what there is
    python3 tools/music/songs.py copper_hearts --wav /tmp/copper.wav    # and a WAV to listen to

Each writes music/<id>.mid (open it in FL Studio) and assets/sounds/music/<id>.mp3
(a seamless loop, rendered from that MIDI). The game's list of them is
audio/Songs.java; keep the two in step.

A song here is a plan: its sections in order, each with its chords, the
tune over them (or none), how hard the band plays (0 the intro's hush to 3
the last chorus) and who carries the tune. How a band plays at each of those
is its style (STYLES): who is in it, the drum machine, and what the bass,
the guitar, the keys, the horns and the drums play at each strength.
"""

import argparse
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from band import Band  # noqa: E402

CREDIT = "{title}, an original song for Larson's Arcade, played as {about}. Not for sale."


# --- how a band plays ---------------------------------------------------------------------
#
# voices    who plays each role (band.INSTRUMENTS), and kit: the drum machine (band.KITS)
# swing     how far the off-beat sixteenths lean back (0 straight)
# colour    how the chords are coloured (band.colour: plain, seventh, lush, dominant)
# drums     per strength (0..3): the lanes played together (band.DRUM's letters), or None
# fill      per strength: the lanes of a section's last bar
# bass      per strength: the bass's patterns (band.Band.bass), or None
# comp      [(role, {strength: patterns}, settings)]: chords chopped on the grid (band.Band.comp)
# pad       [(role, from strength, settings)]: chords held (band.Band.pad)
# arp       [(role, from strength, settings)]: up and down the chords (band.Band.arp)
# harmony   (role, from strength): a second voice under the tune in the big choruses
# lead      how the tune is played: push (anticipations), scoop, vibrato, legato, octave_up

def S(**kw):
    return kw


STYLES = {
    # four on the floor, octaves in the bass, the guitar chopping, strings and horns for the chorus
    "disco": S(
        kit="standard", swing=0.0, colour="seventh",
        voices=dict(bass="finger bass", guitar="funk guitar", keys="rhodes", strings="strings", horns="brass"),
        drums={0: ["K...K...K...K...", "..h...h...h...h."],
               1: ["K...K...K...K...", "....S.......S...", "h.O.h.O.h.O.h.O."],
               2: ["K...K...K...K...", "....S.......S...", "....c.......c...", "hhOhhhOhhhOhhhOh"],
               3: ["K...K...K...K...", "....S.......S...", "....C.......C...", "hhOhhhOhhhOhhhOh",
                   "..J...J...J...J.", "2..3.12.2..3.12."]},
        fill={0: ["K...K...K...K...", "............SSSS"],
              1: ["K...K...K.......", "....S...TTMMLLSS", "h.O.h.O........."],
              2: ["K...K...K.......", "....S...TTMMLLSS", "h.O.h.O........."],
              3: ["K...K...K.......", "....S.S.TTMMLLSS", "hhOhhhOh........"]},
        bass={0: ["R.......R.......", "R.......R.....A."], 1: ["R.O.R.O.R.O.R.O."],
              2: ["R.O.R.O.R.O.R.OA"], 3: ["R.O.R.OoR.O.R.OA"]},
        comp=[("guitar", {1: "..x...x...x...x.", 2: "m.X.mmX.m.X.mmX.", 3: "mmX.mmXmmmX.mmXm"}, dict(n=3, low=60, high=74)),
              ("keys", {0: "L.......L.......", 1: "L.....x.L.....x.", 2: "L.....x.L.....x.",
                        3: "L.....x.L.....x."}, dict(n=4, low=55, high=72, legato=0.9)),
              ("horns", {2: "......X.....X...", 3: "X.....X...X.X..."}, dict(n=3, low=65, high=81, legato=0.35))],
        pad=[("strings", 2, dict(n=4, low=60, high=84))],
        harmony=("horns", 3),
        lead=dict(push=0.35, legato=0.86)),

    # the seventies' funk: slap bass, clavinet, a guitar on the backbeat, horn stabs
    "funk": S(
        kit="room", swing=0.12, colour="dominant",
        voices=dict(bass="slap bass", guitar="funk guitar", clav="clavinet", horns="brass", organ="organ"),
        drums={0: ["K.........K.....", "h.h.h.h.h.h.h.h."],
               1: ["K..K......K.....", "....S..s.s..S...", "h.h.h.h.h.h.h.hO"],
               2: ["K..K......KK....", "....S..s.s..S..s", "HhhhHhhhHhhhHhOh"],
               3: ["K..K......KK....", "....S..s.s..S..s", "HhhhHhhhHhhhHhOh", "..3.2..1..3.2.1.",
                   "....J.......J..."]},
        fill={0: ["K.........K.....", "............s.SS"],
              1: ["K..K......K.....", "....S..s.s..SsSS", "h.h.h.h.h.h....."],
              2: ["K..K......K.....", "....S..s.s.STTML", "HhhhHhhhHhh....."],
              3: ["K..K......K.....", "....S..s.sSSTTML", "HhhhHhhhHh......"]},
        bass={0: ["R.......R..R.OA."], 1: ["R..R.xO.R.r.7.A."],
              2: ["R..R.xO.R.r.7.A.", "R.xR.xOxR..R7.O."], 3: ["RxxR.xOxR.rR7.OA", "R..R.xO.R.rR7xOA"]},
        comp=[("clav", {1: "..X..x.X..X..x.x", 2: "x.X.xx.Xx.X.xx.X", 3: "x.X.xx.Xx.X.xx.X"},
               dict(n=3, low=62, high=77, legato=0.45, strum=False)),
              ("guitar", {0: "....X.......X...", 1: "....X.......X...", 2: "m.m.X.m.m.m.X.m.",
                          3: "mmm.Xmm.mmm.Xm.m"}, dict(n=3, low=60, high=74, legato=0.4)),
              ("horns", {2: "..X.......X..X..", 3: "X.....X...X.X..."}, dict(n=3, low=65, high=81, legato=0.3))],
        pad=[("organ", 3, dict(n=3, low=55, high=72, swell=(70, 96, 84)))],
        harmony=("horns", 3),
        lead=dict(push=0.4, legato=0.8, scoop=True)),

    # the eighties' electro-funk: a drum machine, a synth bass, synth chords and a square lead
    "boogie": S(
        kit="808", swing=0.08, colour="seventh",
        voices=dict(bass="synth bass", synth="polysynth", pad="warm pad", horns="synth brass", keys="dx piano"),
        drums={0: ["K.........K.....", "h.h.h.h.h.h.h.h."],
               1: ["K......K..K.....", "....C.......C...", "h.h.h.h.h.h.h.h."],
               2: ["K......K..K..K..", "....C.......C...", "....e.......e...", "hhhhhhhhhhhhhhhh"],
               3: ["K......K..K..K..", "....C.......C...", "....E.......E...", "hhOhhhOhhhOhhhOh",
                   "w..w..w...w..w.."]},
        fill={0: ["K.........K.....", "............CCCC"],
              1: ["K......K..K.....", "....C...TTMMLLLL", "h.h.h.h........."],
              2: ["K......K..K.....", "....C...TTMMLLLL", "hhhhhhhh........"],
              3: ["K......K..K.....", "....C.C.TTMMLLLL", "hhOhhhOh........"]},
        bass={0: ["R.......R......."], 1: ["R..R..R..R..O.R."], 2: ["R..R..R..R..O.RA"],
              3: ["R..R..R..R..O.RA", "R.OR..R.R.OR..7A"]},
        comp=[("synth", {1: "..X...X...X...X.", 2: "X..X..X...X..X..", 3: "X..X..X...X..X.."},
               dict(n=3, low=60, high=76, legato=0.5, strum=False)),
              ("keys", {0: "L.......L.......", 1: "L...............", 2: "L.......L.......",
                        3: "L.......L......."}, dict(n=4, low=55, high=72, legato=0.9, strum=False)),
              ("horns", {3: "......X.....X..."}, dict(n=3, low=65, high=81, legato=0.35, strum=False))],
        pad=[("pad", 0, dict(n=3, low=55, high=72, swell=(60, 90, 80)))],
        harmony=("horns", 3),
        lead=dict(push=0.25, legato=0.92, vibrato=True)),

    # a slow jam: Rhodes, a fretless bass, the rim on the backbeat, strings, a saxophone
    "slowjam": S(
        kit="standard", swing=0.25, colour="lush",
        voices=dict(bass="fretless bass", keys="rhodes", strings="slow strings", guitar="clean guitar",
                    bells="vibes"),
        drums={0: None,
               1: ["K.......K.K.....", "....R.......R...", "h.h.h.h.h.h.h.h."],
               2: ["K.....K.K.K.....", "....S.......S...", "h.hhh.hhh.hhh.hh"],
               3: ["K.....K.K.K.....", "....S.......S...", "h.hhh.hhh.hhh.hh", "a.a.a.a.a.a.a.a."]},
        fill={0: None,
              1: ["K.......K.......", "....R.......R.TM", "h.h.h.h.h.h....."],
              2: ["K.....K.K.......", "....S.......SsTM", "h.hhh.hhh.hh...."],
              3: ["K.....K.K.......", "....S.....s.STML", "h.hhh.hhh.hh...."]},
        bass={0: ["R.......F......."], 1: ["R......RF.....A."], 2: ["R..R...RF..F..A."],
              3: ["R..R...RF..F..A.", "R..R..OR3..F..A."]},
        comp=[("keys", {0: "L.......L.......", 1: "L.....x.L.....x.", 2: "L..x..x.L..x..x.",
                        3: "L..x..x.L..x..x."}, dict(n=4, low=53, high=72, legato=0.9, strum=False)),
              ("guitar", {2: "....x.......x...", 3: "....x..x....x..x"}, dict(n=3, low=62, high=76, legato=0.6))],
        pad=[("strings", 2, dict(n=4, low=55, high=79, swell=(70, 104, 90)))],
        harmony=("strings", 3),
        lead=dict(push=0.3, legato=0.95, scoop=True, vibrato=True)),

    # a spy film's mystery: a bass that prowls, a wah-ish guitar, the organ, vibraphone, a muted trumpet
    "spy": S(
        kit="standard", swing=0.1, colour="seventh",
        voices=dict(bass="finger bass", guitar="funk guitar", organ="organ", bells="vibes", horns="brass",
                    strings="strings"),
        drums={0: ["K...............", "Y...Y...Y...Y..."],
               1: ["K..K......K.....", "....S.......S...", "h.h.h.h.h.h.h.h."],
               2: ["K..K......K.K...", "....S..s.s..S...", "hhhhhhhhhhhhhhhh"],
               3: ["K..K......K.K...", "....S..s.s..S..s", "hhhhhhhhhhhhhhhh", "2.3.1.3.2.3.1.3."]},
        fill={0: ["K...............", "Y...Y...Y...VVVV"],
              1: ["K..K......K.....", "....S.......SsSS", "h.h.h.h.h......."],
              2: ["K..K......K.....", "....S..s.s.STTML", "hhhhhhhhhhh....."],
              3: ["K..K......K.....", "....S..s.sSSTTML", "hhhhhhhhhh......"]},
        bass={0: ["R.......R...R..."], 1: ["R..R..F.7..O..F."], 2: ["R..R..F.7..O..FA"],
              3: ["R..R..F.7..O..FA", "R.rR..F.7.7O..FA"]},
        comp=[("guitar", {1: "..X...X...X...X.", 2: "m.X.m.X.m.X.m.Xm", 3: "m.X.mmX.m.X.mmXm"},
               dict(n=3, low=60, high=74, legato=0.4)),
              ("horns", {3: "X.........X....."}, dict(n=3, low=62, high=79, legato=0.5, strum=False))],
        pad=[("organ", 0, dict(n=3, low=55, high=70, swell=(60, 90, 80))),
             ("strings", 3, dict(n=4, low=60, high=84))],
        arp=[("bells", 2, dict(pattern="1324", step=0.25, low=67, high=86))],
        harmony=("horns", 3),
        lead=dict(push=0.2, legato=0.78)),

    # space funk: a rubbery synth bass, synth brass, a Moog-ish lead, voices from orbit
    "spacefunk": S(
        kit="electronic", swing=0.1, colour="dominant",
        voices=dict(bass="synth bass 3", horns="synth brass", clav="clavinet", pad="synth strings",
                    choir="voices"),
        drums={0: ["K.......K.......", "....C.......C..."],
               1: ["K..K..K...K.....", "....S.......S...", "h.h.h.h.h.h.h.h."],
               2: ["K..K..K...K.K...", "....S.......S...", "....c.......c...", "h.hhh.hhh.hhh.hh"],
               3: ["K..K..K...K.K...", "....S.......S...", "....C.......C...", "h.hOh.hhh.hOh.hh",
                   "..J...J...J...J."]},
        fill={0: ["K.......K.......", "....C.......CCCC"],
              1: ["K..K..K...K.....", "....S...TTMMLLll", "h.h.h.h........."],
              2: ["K..K..K...K.....", "....S...TTMMLLll", "h.hhh.hh........"],
              3: ["K..K..K...K.....", "....S.S.TTMMLLll", "h.hOh.hh........"]},
        bass={0: ["R.......R..R.O.."], 1: ["R.RO..R.R.RO.7O."], 2: ["R.RO..R.R.RO.7OA"],
              3: ["R.RO..R.R.RO.7OA", "RoRO..RoR.RO.7OA"]},
        comp=[("clav", {1: "..x..x.x..x..x.x", 2: "x.X.xx.Xx.X.xx.X", 3: "x.X.xx.Xx.X.xx.X"},
               dict(n=3, low=60, high=76, legato=0.45, strum=False)),
              ("horns", {2: "X.......X..X....", 3: "X.....X.X..X..X."}, dict(n=4, low=60, high=79, legato=0.4,
                                                                         strum=False))],
        pad=[("pad", 0, dict(n=4, low=55, high=79, swell=(60, 96, 84))),
             ("choir", 3, dict(n=3, low=60, high=76, swell=(70, 100, 90)))],
        harmony=("horns", 3),
        lead=dict(push=0.3, legato=0.9, vibrato=True)),

    # a soul-jazz waltz in three: brushes, a walking bass, Rhodes and vibraphone
    "waltz": S(
        kit="brush", swing=0.0, colour="lush",
        voices=dict(bass="acoustic bass", keys="rhodes", bells="vibes", guitar="jazz guitar", strings="strings"),
        drums={0: ["k...........", "Y...Y.y.Y..."],
               1: ["k...........", "....P...P...", "Y...Y.y.Y...", "........r..."],
               2: ["k.......k...", "....P...P...", "Y...Y.y.Y.y.", "....r...s..."],
               3: ["k.......k...", "....P...P...", "Y...Y.y.Y.y.", "....r...s..s", "t..........."]},
        fill={0: ["k...........", "Y...Y.y.Y..."],
              1: ["k...........", "....P...ssss", "Y...Y.y....."],
              2: ["k.......k...", "....P...TTML", "Y...Y.y....."],
              3: ["k.......k...", "....s.s.TTML", "Y...Y.y....."]},
        bass={0: ["R.......F..."], 1: ["R...3...F...", "R...F...A..."], 2: ["R...3...F...", "R...F...A..."],
              3: ["R...3...F..A", "R...F...O..A"]},
        comp=[("keys", {0: "L...........", 1: "L.....x...x.", 2: "L.....x...x.", 3: "L.....x.x.x."},
               dict(n=4, low=53, high=72, legato=0.85, strum=False)),
              ("guitar", {2: "....x...x...", 3: "....x...x..."}, dict(n=3, low=60, high=74, legato=0.6))],
        pad=[("strings", 3, dict(n=4, low=60, high=81))],
        arp=[("bells", 2, dict(pattern="123432", step=0.5, low=64, high=84))],
        harmony=("bells", 3),
        lead=dict(push=0.0, legato=0.9, vibrato=True)),

    # a doo-wop love song in twelve-eight: piano triplets, voices oohing, a tenor saxophone
    "doowop": S(
        kit="standard", swing=0.0, colour="seventh",
        voices=dict(bass="finger bass", keys="piano", choir="voices", guitar="clean guitar", strings="strings"),
        drums={0: None,
               1: ["K.....K.....", "...R.....R..", "hhhhhhhhhhhh"],
               2: ["K.....K..k..", "...S.....S..", "hhhhhhhhhhhh"],
               3: ["K.....K..k..", "...S.....S..", "hhhhhhhhhhhh", "...c.....c.."]},
        fill={0: None,
              1: ["K.....K.....", "...R.....RRR", "hhhhhh......"],
              2: ["K.....K.....", "...S.....SSS", "hhhhhh......"],
              3: ["K.....K.....", "...S..SSSTML", "hhhhhh......"]},
        bass={0: ["R.....F....."], 1: ["R.....F....."], 2: ["R..R..F..A.."], 3: ["R..R..F..A..", "R..O..F..A.."]},
        comp=[("keys", {0: "x.xx.xx.xx.x", 1: "XxxXxxXxxXxx", 2: "XxxXxxXxxXxx", 3: "XxxXxxXxxXxx"},
               dict(n=4, low=55, high=74, legato=0.6, strum=False)),
              ("guitar", {2: "...x.....x..", 3: "...x.....x.."}, dict(n=3, low=60, high=74, legato=0.5))],
        pad=[("choir", 1, dict(n=3, low=60, high=74, swell=(70, 100, 88))),
             ("strings", 3, dict(n=4, low=64, high=86))],
        harmony=("choir", 9),
        lead=dict(push=0.0, legato=0.95, scoop=True, vibrato=True)),

    # a chiptune chase: square waves, a pumping octave bass, arpeggios like an old console
    "chip": S(
        kit="electronic", swing=0.0, colour="plain",
        voices=dict(bass="bass lead", arp="square lead", lead2="square lead", synth="polysynth"),
        drums={0: ["K.......K.......", "h.h.h.h.h.h.h.h."],
               1: ["K...K...K...K...", "....S.......S...", "h.h.h.h.h.h.h.h."],
               2: ["K.K.K...K.K.K...", "....S.......S...", "h.O.h.O.h.O.h.O."],
               3: ["K.K.K..KK.K.K...", "....S..s....S...", "h.O.h.O.h.O.h.O.", "....C.......C..."]},
        fill={0: ["K.......K.......", "............SSSS"],
              1: ["K...K...K.......", "....S...TTMMLLSS"],
              2: ["K.K.K...K.......", "....S...TTMMLLSS"],
              3: ["K.K.K...K.......", "....S.S.SSSSTTML"]},
        bass={0: ["R...R...R...R..."], 1: ["R.R.O.R.R.R.O.R."], 2: ["R.R.O.R.R.R.O.RA"], 3: ["RRO.RRO.RRO.RROA"]},
        comp=[("synth", {2: "X.....X...X.....", 3: "X..X..X...X..X.."}, dict(n=3, low=60, high=76, legato=0.5,
                                                                         strum=False))],
        pad=[],
        arp=[("arp", 1, dict(pattern="1234", step=0.25, low=72, high=91, length_=0.18))],
        harmony=("lead2", 3),
        lead=dict(push=0.0, legato=0.85, vibrato=False)),

    # Italo disco at full gallop: octave synth bass in eighths, synth strings, a sawtooth lead
    "italo": S(
        kit="electronic", swing=0.0, colour="plain",
        voices=dict(bass="synth bass 2", synth="polysynth", pad="synth strings", horns="synth brass",
                    arp="sine lead"),
        drums={0: ["K...K...K...K...", "..h...h...h...h."],
               1: ["K...K...K...K...", "....E.......E...", "..O...O...O...O."],
               2: ["K...K...K...K...", "....E.......E...", "....c.......c...", "h.O.h.O.h.O.h.O."],
               3: ["K...K...K...K...", "....E.......E...", "....C.......C...", "hhOhhhOhhhOhhhOh"]},
        fill={0: ["K...K...K...K...", "............EEEE"],
              1: ["K...K...K.......", "....E...TTMMLLll"],
              2: ["K...K...K.......", "....E...TTMMLLll", "h.O.h.O........."],
              3: ["K...K...K.......", "....E.E.TTMMLLll", "hhOhhhOh........"]},
        bass={0: ["R.O.R.O.R.O.R.O."], 1: ["RrOrRrOrRrOrRrOr"], 2: ["RrOrRrOrRrOrRrOr"], 3: ["RrOrRrOrRrOrRrOA"]},
        comp=[("synth", {1: "..X...X...X...X.", 2: "..X...X...X...X.", 3: "X.X...X.X.X...X."},
               dict(n=3, low=60, high=76, legato=0.5, strum=False))],
        pad=[("pad", 0, dict(n=4, low=55, high=79, swell=(60, 96, 84)))],
        arp=[("arp", 2, dict(pattern="1324", step=0.25, low=72, high=91, length_=0.2))],
        harmony=("horns", 3),
        lead=dict(push=0.15, legato=0.9, vibrato=True)),

    # a sunny seventies soul groove: Rhodes, a clean guitar, congas, a flute
    "sunshine": S(
        kit="room", swing=0.2, colour="lush",
        voices=dict(bass="finger bass", keys="rhodes", guitar="clean guitar", strings="strings", bells="vibes"),
        drums={0: ["K.......K.......", "h.h.h.h.h.h.h.h."],
               1: ["K.......K.K.....", "....S.......S...", "h.h.h.h.h.h.h.h."],
               2: ["K.......K.K.....", "....S.......S...", "h.hhh.hhh.hhh.hh", "....2.3.1...2.3."],
               3: ["K.....K.K.K.....", "....S.......S..s", "h.hhh.hhh.hhh.hh", "1.3.2.3.1.3.2.31", "..J...J...J...J."]},
        fill={0: ["K.......K.......", "............ssSS"],
              1: ["K.......K.......", "....S.......SsSS", "h.h.h.h.h.h....."],
              2: ["K.......K.......", "....S.....s.STML", "h.hhh.hhh.hh...."],
              3: ["K.....K.K.......", "....S...s.s.STML", "h.hhh.hhh......."]},
        bass={0: ["R.......R......."], 1: ["R.....RF..R...A."], 2: ["R.....RF..R...A.", "R..R..R.F.....A."],
              3: ["R..R..RF..R.O.A.", "R..R..R.F..F..A."]},
        comp=[("keys", {0: "L.......L.......", 1: "L.....x...x.....", 2: "L.....x...x..x..",
                        3: "L.....x...x..x.."}, dict(n=4, low=55, high=72, legato=0.85, strum=False)),
              ("guitar", {1: "....x.......x...", 2: "..x...x...x...x.", 3: "..x..xx...x..xx."},
               dict(n=3, low=62, high=76, legato=0.5))],
        pad=[("strings", 3, dict(n=4, low=60, high=84))],
        harmony=("strings", 3),
        lead=dict(push=0.3, legato=0.88)),

    # a hand-clap stomp: organ off the beat, claps, tambourine, a trumpet
    "stomp": S(
        kit="power", swing=0.1, colour="dominant",
        voices=dict(bass="picked bass", organ="perc organ", horns="brass", guitar="funk guitar"),
        drums={0: ["K.......K.......", "....C.......C..."],
               1: ["K...K...K...K...", "....C.......C...", "..J...J...J...J."],
               2: ["K...K...K.K.K...", "....S.......S...", "....C.......C...", "J.J.J.J.J.J.J.J."],
               3: ["K...K...K.K.K...", "....S.......S...", "....C.......C...", "JjJjJjJjJjJjJjJj",
                   "w.......w......."]},
        fill={0: ["K.......K.......", "....C.......CCCC"],
              1: ["K...K...K.......", "....C...SSSSCCCC"],
              2: ["K...K...K.......", "....S...TTMMLLSS", "J.J.J.J........."],
              3: ["K...K...K.......", "....S.S.TTMMLLSS", "JjJjJjJj........"]},
        bass={0: ["R.......R......."], 1: ["R.r.F.r.R.r.O.A."], 2: ["R.r.F.r.R.r.O.A."], 3: ["R.rRF.r.R.rRO.A."]},
        comp=[("organ", {0: "L...............", 1: "..X...X...X...X.", 2: "..X...X...X...X.",
                         3: "..X..XX...X..XX."}, dict(n=3, low=60, high=74, legato=0.5, strum=False)),
              ("guitar", {2: "....X.......X...", 3: "m.m.X.m.m.m.X.m."}, dict(n=3, low=60, high=74, legato=0.4)),
              ("horns", {2: "X.........X.....", 3: "X.....X...X.X..."}, dict(n=3, low=65, high=81, legato=0.35,
                                                                       strum=False))],
        pad=[],
        harmony=("horns", 3),
        lead=dict(push=0.35, legato=0.8)),
}

# the eighties' anthem: the boogie's synths on a big power kit
STYLES["anthem"] = dict(STYLES["boogie"], kit="power", swing=0.0,
                        voices=dict(bass="synth bass 4", synth="polysynth", pad="synth strings 2",
                                    horns="synth brass 2", keys="dx piano", choir="voices"),
                        drums={0: ["K.......K.......", "....E.......E..."],
                               1: ["K.......K.......", "....E.......E...", "h.h.h.h.h.h.h.h."],
                               2: ["K.....K.K.......", "....E.......E...", "....C.......C...", "h.hhh.hhh.hhh.hh"],
                               3: ["K.....K.K.K.....", "....E.......E...", "....C.......C...", "h.hOh.hhh.hOh.hh"]},
                        pad=[("pad", 0, dict(n=3, low=55, high=72, swell=(60, 90, 80))),
                             ("choir", 3, dict(n=3, low=60, high=76, swell=(70, 100, 90)))])

# a jazz-funk lullaby: the slow jam on brushes, vibraphone leading
STYLES["lullaby"] = dict(STYLES["slowjam"], kit="brush", swing=0.2,
                         voices=dict(bass="fretless bass", keys="rhodes", strings="strings", guitar="clean guitar",
                                     bells="vibes", pad="warm pad"),
                         drums={0: None,
                                1: ["K.......K.......", "....r.......r...", "Y.y.Y.y.Y.y.Y.y."],
                                2: ["K.......K.K.....", "....r.......r...", "Y.yyY.yyY.yyY.yy"],
                                3: ["K.....K.K.K.....", "....s.......s...", "Y.yyY.yyY.yyY.yy", "t..............."]},
                         fill={0: None, 1: ["K.......K.......", "....r.......rrrr"],
                               2: ["K.......K.......", "....r.....s.ssss"],
                               3: ["K.....K.K.......", "....s.....s.sTML"]},
                         arp=[("bells", 1, dict(pattern="1234321.", step=0.5, low=67, high=86, length_=0.6))],
                         pad=[("pad", 0, dict(n=3, low=55, high=72, swell=(60, 90, 80))),
                              ("strings", 2, dict(n=4, low=55, high=79, swell=(70, 104, 90)))])


def section_bars(chords):
    """How many bars a chord progression spans."""
    return len([c for c in chords.split("|") if c.strip()])


def play(band, st, spans, bar, n, e, only=None, first=False):
    """The band's part in a section of `n` bars from `bar`, at strength `e`: everyone but the tune."""
    def on(role):
        return only is None or role in only

    for role, by, opts in st.get("comp", []):
        pat = by.get(e)
        if pat and on(role):
            o = dict(opts)
            band.comp(spans, pat, 70 + 5 * e, role, **o)
    b = st["bass"].get(e)
    if b and on("bass"):
        band.bass(spans, b, 92 + 4 * e)
    d = st["drums"].get(e)
    if d and on("drums"):
        f = (st.get("fill") or {}).get(e)
        band.drums(bar, n, d, vel=0.8 + 0.07 * e, fill=f if n > 1 else None, crash=e >= 1 and not first)
    for role, frm, opts in st.get("pad", []):
        if e >= frm and on(role):
            band.pad(spans, 50 + 6 * e, role, **opts)
    for role, frm, opts in st.get("arp", []):
        if e >= frm and on(role):
            band.arp(spans, 56 + 6 * e, role, **opts)


def ending(band, st, spans, bar, e):
    """The song's last bar: everyone strikes its chord on the one and lets it ring, over a kick and a crash."""
    steps = 4 * band.song.beats_per_bar
    hold = "L" + "-" * (steps - 1)
    for role, by, opts in st.get("comp", []):
        if by and min(by) <= max(e, 1) and role in band.voices:
            o = dict(opts)
            o["legato"] = 1.0
            band.comp(spans, hold, 78, role, **o)
    for role, frm, opts in st.get("pad", []):
        if e >= frm:
            band.pad(spans, 60, role, **opts)
    if st["bass"].get(e) or st["bass"].get(1):
        band.bass(spans, "R" + "-" * (steps - 1), 100, legato=1.0)
    band.drums(bar, 1, ["K" + "." * (steps - 1)], vel=0.9, crash=True)


def build(song):
    """A Band playing `song` (one of SONGS), ready to save."""
    st = STYLES[song["style"]]
    band = Band(song["title"], bpm=song["bpm"], key=song["key"],
                credit=CREDIT.format(title=song["title"], about=song["about"]),
                beats_per_bar=song.get("beats", 4), swing=song.get("swing", st.get("swing", 0.0)),
                kit=song.get("kit", st["kit"]))
    voices = dict(st["voices"])
    voices.update(song.get("voices", {}))
    for role, instrument in voices.items():
        band.voice(role, instrument)
    if song.get("reverb"):
        band.song.reverb.update(song["reverb"])
    bar = 1
    lead_opts = dict(st.get("lead", {}))
    lead_opts.update(song.get("lead_opts", {}))
    colour = song.get("colour", st.get("colour", "plain"))
    plan = song["plan"]
    for i, sec in enumerate(plan):
        name, chords, tune, e = sec[:4]
        opts = sec[4] if len(sec) > 4 else {}
        n = section_bars(chords)
        last = i == len(plan) - 1
        band.mark(bar, name)
        spans = band.chords(bar, chords, colour_as=opts.get("colour", colour))
        if last:
            # the last bar is the ending: the band plays up to it
            end_at = band.at(bar + n - 1)
            body = [sp for sp in spans if sp.start < end_at - 1e-6]
            tail = [sp for sp in spans if sp.start >= end_at - 1e-6]
            if body:
                play(band, st, body, bar, n - 1, e, only=opts.get("only"), first=i == 0)
            ending(band, st, tail[:1], bar + n - 1, e)
        else:
            play(band, st, spans, bar, n, e, only=opts.get("only"), first=i == 0)
        for role, text, vel in opts.get("riffs", []):
            band.lead(bar, text, vel, role, legato=0.8)
        if tune:
            lead = opts.get("lead", song.get("lead", "lead"))
            lo = dict(lead_opts)
            lo.update(opts.get("lead_opts", {}))
            band.lead(bar, tune, opts.get("vel", 84 + 4 * e), lead, shift=opts.get("shift", 0), **lo)
            hrole, hfrom = opts.get("harmony", st.get("harmony", (None, 9)))
            if hrole and e >= hfrom and not opts.get("alone") and hrole != lead:
                band.harmony(bar, tune, 70 + 3 * e, hrole, shift=opts.get("shift", 0))
        bar += n
    band.bars(bar - 1)
    return band


# --- the songs ------------------------------------------------------------------------------
#
# Each: id (its file names), title, about (what kind of song: shown beside its title), key, tempo, style,
# who sings it (lead: the role, and voices: who plays that role), and its plan: (section, chords, tune or
# None, strength 0-3[, options]). The tunes and chords are the songs' own, from Larson's Game.

SONGS = []


def song(**kw):
    SONGS.append(kw)


# 1 ------------------------------------------------------------------------------------------
LANTERN_VERSE = ("re F#4e F#4 E4 D4q F#4q | E4q. C#4e E4h | re F#4e F#4 G4 A4q F#4q | G4h. rq | "
                 "re A4e A4 B4 A4q F#4q | E4q. D4e E4h | re D4e E4 F#4 G4q. F#4e | E4w")
LANTERN_PRE = "G4q G4e A4 B4q A4q | B4q B4e C#5 D5h | D5q C#5e B4 A4q F#4q | E4h. rq"
LANTERN_CHORUS = ("D5q. B4e D5q E5q | F#5h. D5q | E5q. C#5e A4q B4q | B4h. rq | "
                  "D5q. B4e D5q E5q | F#5h A5q F#5q | E5q. D5e C#5q E5q | D5w")
song(id="lanterns_over_brasswick", title="Lanterns Over Brasswick", about="a disco anthem", key="D", bpm=118,
     style="disco", voices=dict(lead="alto sax", lead2="trumpet"), plan=[
         ("Intro", "D | A | Bm | G", None, 0),
         ("Verse", "D | A | Bm | G | D | A | G | A", LANTERN_VERSE, 1),
         ("Pre-chorus", "Em | G | Bm | A", LANTERN_PRE, 2),
         ("Chorus", "G | D | A | Bm | G | D | A | D", LANTERN_CHORUS, 2),
         ("Verse", "D | A | Bm | G | D | A | G | A", LANTERN_VERSE, 2, dict(lead="lead2", shift=12)),
         ("Pre-chorus", "Em | G | Bm | A", LANTERN_PRE, 2),
         ("Chorus", "G | D | A | Bm | G | D | A | D", LANTERN_CHORUS, 3),
         ("Break", "D | A | Bm | G", None, 1, dict(only=("drums", "bass", "guitar"))),
         ("Chorus", "G | D | A | Bm | G | D | A | D", LANTERN_CHORUS, 3),
         ("Outro", "G | A | D | D", None, 1),
     ])

# 2 ------------------------------------------------------------------------------------------
MILLER_VERSE = ("D4q G4q A4q | B4h. | C5q B4q A4q | B4h G4q | E4q G4q B4q | C5q. B4e A4q | A4q B4q C5q | "
                "D5h. |")
MILLER_CHORUS = ("E5q D5q C5q | B4h G4q | A4q B4q C5q | B4h. | E5q D5q C5q | D5q. B4e G4q | A4q G4q F#4q | "
                 "G4h. |")
MILLER_BRIDGE = ("B4q. A4e G4q | E4h. | G4q A4q B4q | D5h. | B4q. A4e G4q | E4h G4q | A4q B4q A4q | F#4h. |")
song(id="the_millers_daughter", title="The Miller's Daughter", about="a soul-jazz waltz", key="G", bpm=132,
     beats=3, style="waltz", voices=dict(lead="flute", lead2="alto sax"), plan=[
         ("Intro", "G | C | D | G", None, 0),
         ("Verse", "G | G | C | G | Em | C | D | D", MILLER_VERSE, 1, dict(shift=12)),
         ("Chorus", "C | G | D | Em | C | G | D | G", MILLER_CHORUS, 2, dict(lead="lead2")),
         ("Verse", "G | G | C | G | Em | C | D | D", MILLER_VERSE, 1, dict(lead="lead2")),
         ("Bridge", "Em | C | G | D | Em | C | D | D", MILLER_BRIDGE, 1, dict(lead="bells", shift=12)),
         ("Chorus", "C | G | D | Em | C | G | D | G", MILLER_CHORUS, 3, dict(lead="lead2")),
         ("Chorus", "C | G | D | Em | C | G | D | G", MILLER_CHORUS, 3, dict(shift=12)),
         ("Outro", "C | D | G | G", None, 0),
     ])

# 3 ------------------------------------------------------------------------------------------
COPPER_VERSE = ("rq E4q A4q B4q | C5h. A4q | G4q. A4e G4q E4q | G4w | rq E4q A4q B4q | C5h. D5q | "
                "E5q. D5e C5q B4q | B4w")
COPPER_CHORUS = ("A5h G5q. E5e | D5h. B4q | C5q. D5e E5q A4q | A4h. rq | A5h G5q. E5e | D5h. G5q | "
                 "E5q. D5e C5q D5q | B4h. rq")
song(id="copper_hearts", title="Copper Hearts", about="a slow jam", key="Am", bpm=76, style="slowjam",
     voices=dict(lead="alto sax"), plan=[
         ("Intro", "Am | F | C | G", None, 0),
         ("Verse", "Am | F | C | G | Am | F | G | G", COPPER_VERSE, 1),
         ("Chorus", "F | G | Am | Am | F | G | C | E", COPPER_CHORUS, 2),
         ("Verse", "Am | F | C | G | Am | F | G | G", COPPER_VERSE, 1),
         ("Chorus", "F | G | Am | Am | F | G | C | E", COPPER_CHORUS, 3),
         ("Outro", "F | G | Am | Am", None, 0),
     ])

# 4 ------------------------------------------------------------------------------------------
CLOCK_RIFF = ("E5e G5 B5 G5 E5 G5 A5q | G5e E5 D5 E5 B4h | C5e E5 G5 E5 C5 E5 F#5q | D5e F#5 A5 F#5 D5h")
CLOCK_VERSE = ("E4q E4e G4 rq E4q | D4e E4 G4q E4h | E4q E4e G4 rq A4q | G4e F#4 D4q D4h | "
               "E4q E4e G4 rq B4q | A4e G4 E4q E4h | G4q G4e A4 rq B4q | A4e G4 F#4q F#4h")
CLOCK_PRE = "A4q C5q E5q C5q | E5q. D5e C5q G4q | A4q C5q E5q A5q | F#5h D#5h"
CLOCK_CHORUS = ("B5q. A5e G5q E5q | G5q. F#5e E5h | D5q. E5e G5q D5q | F#5h. rq | "
                "B5q. A5e G5q E5q | G5q. F#5e E5q G5q | A5q. G5e F#5q E5q | D#5h. rq")
song(id="clockwork_heart", title="Clockwork Heart", about="an electro-funk dance", key="Em", bpm=118,
     style="boogie", voices=dict(lead="square lead", lead2="saw lead", riff="square lead"), plan=[
         ("Intro", "Em | Em | C | D", CLOCK_RIFF, 1, dict(lead="riff", alone=True)),
         ("Verse", "Em | Em | C | D | Em | Em | C | D", CLOCK_VERSE, 1, dict(lead="lead2", shift=12)),
         ("Pre-chorus", "Am | C | Am | B", CLOCK_PRE, 2, dict(lead="lead2")),
         ("Chorus", "Em | C | G | D | Em | C | G | B", CLOCK_CHORUS, 3),
         ("Break", "Em | Em | C | D", CLOCK_RIFF, 2, dict(lead="riff", alone=True)),
         ("Verse", "Em | Em | C | D | Em | Em | C | D", CLOCK_VERSE, 2, dict(lead="lead2", shift=12)),
         ("Pre-chorus", "Am | C | Am | B", CLOCK_PRE, 2, dict(lead="lead2")),
         ("Chorus", "Em | C | G | D | Em | C | G | B", CLOCK_CHORUS, 3),
         ("Outro", "Em | Em | C | D | Em", CLOCK_RIFF + " | E5w", 1, dict(lead="riff", alone=True)),
     ])

# 5 ------------------------------------------------------------------------------------------
DAWN_VERSE = ("B4q B4q A4q B4q | D5h B4h | G4q G4q F#4q G4q | A4h. rq | B4q B4q A4q B4q | D5q. E5e F#5h | "
              "E5q D5q B4q D5q | C#5h. rq")
DAWN_CHORUS = ("F#5h. E5q | E5q. C#5e A4h | D5q. C#5e B4q D5q | D5h B4h | F#5h. A5q | A5q. G5e E5h | "
               "D5q. C#5e B4q D5q | C#5w")
DAWN_BRIDGE = ("G4q B4q E5q B4q | D5h. B4q | F#5q E5q D5q B4q | C#5h. rq | G4q B4q E5q G5q | G5q. F#5e D5h | "
               "E5q D5q C#5q B4q | A#4w")
song(id="ride_out_at_dawn", title="Ride Out at Dawn", about="an Italo-disco gallop", key="Bm", bpm=136,
     style="italo", voices=dict(lead="saw lead", lead2="synth brass 3"), plan=[
         ("Intro", "Bm | G | D | A", None, 1),
         ("Verse", "Bm | Bm | G | A | Bm | Bm | G | A", DAWN_VERSE, 1),
         ("Chorus", "D | A | Bm | G | D | A | G | A", DAWN_CHORUS, 3),
         ("Verse", "Bm | Bm | G | A | Bm | Bm | G | A", DAWN_VERSE, 2, dict(lead="lead2")),
         ("Chorus", "D | A | Bm | G | D | A | G | A", DAWN_CHORUS, 3),
         ("Bridge", "Em | G | Bm | A | Em | G | A | F#", DAWN_BRIDGE, 2),
         ("Chorus", "D | A | Bm | G | D | A | G | A", DAWN_CHORUS, 3),
         ("Outro", "Bm | G | A | Bm | Bm", None, 2),
     ])

# 6 ------------------------------------------------------------------------------------------
MARKET_VERSE = ("re A4e C5 A4 G4q F4q | re G4e A4 G4 E4h | re F4e G4 A4 Bb4q A4q | G4q. F4e G4h | "
                "re A4e C5 A4 G4q F4q | re G4e A4 C5 D5h | C5q. Bb4e A4q G4q | E4h. rq")
MARKET_CHORUS = ("D5q D5e F5 rq E5q | D5q C5e Bb4 rq A4q | A4q A4e C5 rq F5q | E5h C5h | "
                 "D5q D5e F5 rq E5q | D5q C5e D5 rq F5q | G5q. F5e E5q C5q | C5h. rq")
MARKET_RIFF = ("D5s r D5s C5s A4e C5s D5s r F5s r D5s C5e A4e | "
               "Bb4s r Bb4s A4s F4e A4s Bb4s r D5s r Bb4s A4e F4e | "
               "C5s r C5s Bb4s G4e Bb4s C5s r E5s r C5s Bb4e G4e | C5e. E5s G5e E5e C5q rq")
song(id="moonlit_market", title="Moonlit Market", about="a sly clavinet funk", key="F", bpm=100, style="funk",
     voices=dict(lead="tenor sax", lead2="trumpet", riff="clavinet"), plan=[
         ("Intro", "F | Am | Bb | C", None, 0),
         ("Verse", "F | Am | Bb | C | F | Am | Bb | C", MARKET_VERSE, 1),
         ("Chorus", "Dm | Bb | F | C | Dm | Bb | C | C", MARKET_CHORUS, 2, dict(lead="lead2")),
         ("Verse", "F | Am | Bb | C | F | Am | Bb | C", MARKET_VERSE, 2),
         ("Chorus", "Dm | Bb | F | C | Dm | Bb | C | C", MARKET_CHORUS, 3, dict(lead="lead2")),
         ("Break", "Dm | Bb | C | C", MARKET_RIFF, 2, dict(lead="riff", alone=True, only=("drums", "bass", "guitar"),
                                                           lead_opts=dict(push=0, scoop=False, legato=0.7))),
         ("Chorus", "Dm | Bb | F | C | Dm | Bb | C | C", MARKET_CHORUS, 3, dict(lead="lead2")),
         ("Outro", "F | Am | Bb | C | F", None, 1),
     ])

# 7 ------------------------------------------------------------------------------------------
EMBER_VERSE = ("G4q. Eb4e C4q Eb4q | F4h Eb4h | G4q. Bb4e G4q F4q | D4w | G4q. Eb4e C4q Eb4q | F4h Ab4h | "
               "G4q. F4e Eb4q D4q | D4w")
EMBER_CHORUS = ("C5h Eb5h | F5q. Eb5e D5h | Eb5q. D5e C5q G4q | C5w | C5h Eb5h | F5q. G5e Ab5h | "
                "G5q. F5e Eb5q D5q | D5w")
song(id="ember_and_ash", title="Ember and Ash", about="a soul ballad", key="Cm", bpm=70, style="slowjam",
     voices=dict(lead="soprano sax", strings="strings"), plan=[
         ("Intro", "Cm | Ab | Eb | Bb", None, 0),
         ("Verse", "Cm | Ab | Eb | Bb | Cm | Ab | Fm | G", EMBER_VERSE, 1),
         ("Chorus", "Ab | Bb | Cm | Cm | Ab | Bb | Eb | G", EMBER_CHORUS, 2),
         ("Verse", "Cm | Ab | Eb | Bb | Cm | Ab | Fm | G", EMBER_VERSE, 2),
         ("Chorus", "Ab | Bb | Cm | Cm | Ab | Bb | Eb | G", EMBER_CHORUS, 3),
         ("Outro", "Ab | Bb | Cm | Cm", None, 0),
     ])

# 8 ------------------------------------------------------------------------------------------
TAVERN_VERSE = ("C4q E4q G4q E4q | F4q A4q C5h | C5q B4q A4q G4q | G4h D4h | C4q E4q G4q C5q | "
                "A4q G4q F4q A4q | G4q F4q E4q D4q | C4h. rq")
TAVERN_CHORUS = ("A4q. A4e C5q A4q | G4q. E4e G4h | G4q. G4e B4q D5q | C5h. rq | A4q. A4e C5q F5q | "
                 "E5q. D5e C5h | D5q. C5e B4q G4q | C5h. rq")
song(id="tavern_lights", title="Tavern Lights", about="a disco singalong", key="C", bpm=124, style="disco",
     voices=dict(lead="trumpet", choir="voices"), plan=[
         ("Intro", "C | G | Am | F", None, 1),
         ("Verse", "C | F | C | G | C | F | G | C", TAVERN_VERSE, 1, dict(shift=12)),
         ("Chorus", "F | C | G | Am | F | C | G | C", TAVERN_CHORUS, 2),
         ("Verse", "C | F | C | G | C | F | G | C", TAVERN_VERSE, 2, dict(shift=12)),
         ("Chorus", "F | C | G | Am | F | C | G | C", TAVERN_CHORUS, 3),
         ("Chorus", "F | C | G | Am | F | C | G | C", TAVERN_CHORUS, 3, dict(lead="choir", shift=12)),
         ("Outro", "F | G | C | C", None, 1),
     ])

# 9 ------------------------------------------------------------------------------------------
ROAD_VERSE = ("B4q. A4e G4q D4q | F#4q. G4e A4h | G4q. F#4e E4q B4q | C5h. rq | B4q. A4e G4q D4q | "
              "F#4q. G4e A4q D5q | C5q. B4e A4q G4q | A4h. rq")
ROAD_CHORUS = ("E5h D5q B4q | D5h. B4q | A4q. B4e A4q F#4q | G4h E4h | E5h D5q B4q | D5h. G5q | "
               "F#5q. E5e D5q A4q | B4h G4h")
song(id="the_long_road_home", title="The Long Road Home", about="a laid-back soul groove", key="G", bpm=92,
     style="sunshine", voices=dict(lead="harmonica", lead2="alto sax"), plan=[
         ("Intro", "G | D | Em | C", None, 0),
         ("Verse", "G | D | Em | C | G | D | C | D", ROAD_VERSE, 1),
         ("Chorus", "C | G | D | Em | C | G | D | G", ROAD_CHORUS, 2, dict(lead="lead2")),
         ("Verse", "G | D | Em | C | G | D | C | D", ROAD_VERSE, 1),
         ("Chorus", "C | G | D | Em | C | G | D | G", ROAD_CHORUS, 3, dict(lead="lead2")),
         ("Outro", "C | D | G | G", None, 0),
     ])

# 10 -----------------------------------------------------------------------------------------
PORTAL_VERSE = ("D4q D4e E4 F4q D4q | A4h. G4q | F4q F4e G4 A4q Bb4q | G4h. rq | D4q D4e E4 F4q D4q | "
                "A4h. C5q | Bb4q. A4e G4q F4q | E4h. rq")
PORTAL_CHORUS = ("F5h. G5q | G5h. E5q | F5q. E5e D5q A4q | D5w | F5h. G5q | G5h. C6q | A5q. G5e F5q E5q | "
                 "E5w")
song(id="sky_portals", title="Sky Portals", about="a space-funk march", key="Dm", bpm=106, style="spacefunk",
     voices=dict(lead="saw lead", lead2="synth brass"), plan=[
         ("Intro", "Dm | Bb | C | A", None, 0),
         ("Verse", "Dm | Dm | Bb | C | Dm | Dm | Gm | A", PORTAL_VERSE, 1, dict(shift=12)),
         ("Chorus", "Bb | C | Dm | Dm | Bb | C | A | A", PORTAL_CHORUS, 3),
         ("Interlude", "Bb | C | Dm | Dm | Bb | C | A | A", None, 2),
         ("Verse", "Dm | Dm | Bb | C | Dm | Dm | Gm | A", PORTAL_VERSE, 2, dict(lead="lead2", shift=12)),
         ("Chorus", "Bb | C | Dm | Dm | Bb | C | A | A", PORTAL_CHORUS, 3),
         ("Outro", "Bb | C | Dm | Dm | Dm", None, 1),
     ])

# 11 -----------------------------------------------------------------------------------------
STAR_VERSE = ("G5q. F5e Eb5h | G5q. Bb5e C6h | Ab5q. G5e F5q Eb5q | F5w | G5q. F5e Eb5h | Eb5q. F5e G5h | "
              "C6q. Bb5e Ab5q G5q | F5w")
STAR_CHORUS = ("C6h Bb5h | G5h. Eb5q | F5q. G5e Ab5q C6q | Bb5w | C6h Bb5h | G5h. Bb5q | Ab5q. G5e F5q D5q | "
               "Eb5w")
song(id="starlit_courtyard", title="Starlit Courtyard", about="a jazz-funk lullaby", key="Eb", bpm=74,
     style="lullaby", voices=dict(lead="flute", lead2="vibes"), plan=[
         ("Intro", "Eb | Ab | Eb | Bb", None, 0),
         ("Verse", "Eb | Cm | Ab | Bb | Eb | Cm | Ab | Bb", STAR_VERSE, 1),
         ("Chorus", "Ab | Eb | Fm | Bb | Ab | Eb | Bb | Eb", STAR_CHORUS, 2),
         ("Verse", "Eb | Cm | Ab | Bb | Eb | Cm | Ab | Bb", STAR_VERSE, 1, dict(lead="lead2", shift=-12)),
         ("Chorus", "Ab | Eb | Fm | Bb | Ab | Eb | Bb | Eb", STAR_CHORUS, 3),
         ("Outro", "Ab | Bb | Eb | Eb", None, 0),
     ])

# 12 -----------------------------------------------------------------------------------------
IVY_VERSE = ("E4q E4q E4q F#4q | G#4h E4h | F#4q F#4q F#4q G#4q | D#4h B3h | E4q E4q G#4q B4q | C#5h B4h | "
             "A4q G#4q F#4q E4q | F#4h. rq")
IVY_CHORUS = ("C#5q C#5q B4q A4q | B4h G#4h | B4q B4q A4q G#4q | G#4h F#4h | C#5q C#5q B4q A4q | B4h E5h | "
              "D#5q C#5q B4q F#4q | F#4h. rq")
song(id="iron_and_ivy", title="Iron and Ivy", about="a chiptune funk chase", key="E", bpm=160, style="chip",
     voices=dict(lead="square lead"), plan=[
         ("Intro", "E | B | C#m | A", None, 2),
         ("Verse", "E | E | B | B | C#m | C#m | A | B", IVY_VERSE, 2, dict(shift=12)),
         ("Chorus", "A | E | B | C#m | A | E | B | B", IVY_CHORUS, 3, dict(shift=12)),
         ("Verse", "E | E | B | B | C#m | C#m | A | B", IVY_VERSE, 2, dict(shift=12)),
         ("Chorus", "A | E | B | C#m | A | E | B | B", IVY_CHORUS, 3, dict(shift=12)),
         ("Breakdown", "C#m | A | E | B | C#m | A | E | B", None, 1),
         ("Chorus", "A | E | B | C#m | A | E | B | B", IVY_CHORUS, 3, dict(shift=12)),
         ("Outro", "A | B | E | E | E", None, 3),
     ])

# 13 -----------------------------------------------------------------------------------------
DRAW_VERSE = ("A4e A4 rq C5e B4 A4q | D5q. C5e A4h | B4e B4 rq D5e C5 B4q | E5q. D5e C5h | "
              "A4e A4 rq C5e B4 A4q | D5q. E5e F5h | E5q D5q C5q B4q | G#4h. rq")
DRAW_CHORUS = ("C5q C5e D5 E5q C5q | D5q D5e E5 F5h | E5q E5e D5 B4q G4q | A4h. rq | "
               "C5q C5e D5 E5q A5q | G5q. F5e D5h | E5q. D5e C5q B4q | G#4w")
DRAW_BREAK = "A5e E5 C5 E5 A5 E5 C5 E5 | A5e E5 C5 E5 A5 E5 C5 E5 | D5e F5 A5 F5 D5 F5 A5 F5 | E5e G#5 B5 G#5 E5h"
song(id="dancing_on_the_drawbridge", title="Dancing on the Drawbridge", about="a string-section disco romp",
     key="Am", bpm=120, style="disco", voices=dict(lead="synth brass 3", lead2="strings", riff="strings"), plan=[
         ("Intro", "Am | Am | Dm | E", None, 2),
         ("Verse", "Am | Dm | G | C | Am | Dm | E | E", DRAW_VERSE, 2),
         ("Chorus", "F | G | Em | Am | F | G | E | E", DRAW_CHORUS, 3, dict(lead="lead2", lead_opts=dict(octave_up=True))),
         ("Verse", "Am | Dm | G | C | Am | Dm | E | E", DRAW_VERSE, 2),
         ("Chorus", "F | G | Em | Am | F | G | E | E", DRAW_CHORUS, 3, dict(lead="lead2", lead_opts=dict(octave_up=True))),
         ("Break", "Am | Am | Dm | E", DRAW_BREAK, 2, dict(lead="riff", alone=True, lead_opts=dict(push=0))),
         ("Chorus", "F | G | Em | Am | F | G | E | E", DRAW_CHORUS, 3, dict(lead="lead2", lead_opts=dict(octave_up=True))),
         ("Outro", "Am | Am | Dm | E | Am", None, 1),
     ])

# 14 -----------------------------------------------------------------------------------------
FIELDS_VERSE = ("re C#5e C#5 B4 A4q E4q | F#4q. A4e A4h | re C#5e C#5 B4 A4q C#5q | B4h. rq | "
                "re C#5e C#5 B4 A4q E4q | F#4q. A4e D5h | C#5q B4q A4q G#4q | B4h. rq")
FIELDS_CHORUS = ("F#5q. E5e D5q A4q | C#5h. A4q | B4q. C#5e B4q G#4q | A4h F#4h | F#5q. E5e D5q F#5q | "
                 "E5h. C#5q | D5q. C#5e B4q G#4q | A4h. rq")
song(id="golden_fields", title="Golden Fields", about="a sunny seventies groove", key="A", bpm=92,
     style="sunshine", voices=dict(lead="flute", lead2="vibes"), plan=[
         ("Intro", "A | D | E | D", None, 1),
         ("Verse", "A | D | A | E | A | D | E | E", FIELDS_VERSE, 1),
         ("Chorus", "D | A | E | F#m | D | A | E | A", FIELDS_CHORUS, 2),
         ("Verse", "A | D | A | E | A | D | E | E", FIELDS_VERSE, 2, dict(lead="lead2")),
         ("Chorus", "D | A | E | F#m | D | A | E | A", FIELDS_CHORUS, 3),
         ("Outro", "D | E | A | A", None, 1),
     ])

# 15 -----------------------------------------------------------------------------------------
CAVE_VERSE = ("F#4e A4 C#5q C#5q B4q | A4h. F#4q | E4e A4 C#5q C#5q E5q | E5h. rq | F#4e A4 C#5q C#5q B4q | "
              "A4h. D5q | C#5q. B4e A4q F#4q | E#4w")
CAVE_CHORUS = ("A5h. F#5q | G#5h. E5q | E5q. F#5e G#5q C#5q | F#5w | A5h. F#5q | G#5h. B5q | "
               "G#5q. F#5e E#5q G#5q | C#5w")
song(id="the_crystal_cave", title="The Crystal Cave", about="a spy-film mystery", key="F#m", bpm=96, style="spy",
     voices=dict(lead="muted trumpet", lead2="flute"), plan=[
         ("Intro", "F#m | D | F#m | C#", None, 0),
         ("Verse", "F#m | D | A | E | F#m | D | Bm | C#", CAVE_VERSE, 1),
         ("Chorus", "D | E | C#m | F#m | D | E | C# | C#", CAVE_CHORUS, 2, dict(lead="lead2")),
         ("Verse", "F#m | D | A | E | F#m | D | Bm | C#", CAVE_VERSE, 2),
         ("Chorus", "D | E | C#m | F#m | D | E | C# | C#", CAVE_CHORUS, 3, dict(lead="lead2")),
         ("Outro", "F#m | D | F#m | C# | F#m", None, 0),
     ])

# 16 -----------------------------------------------------------------------------------------
CANDLE_VERSE = ("F4T D4t F4T Bb4t D5h | C5T Bb4t G4T Bb4t D5h | Eb5T D5t C5T Bb4t G4h | A4w | "
                "F4T D4t F4T Bb4t D5h | C5T Bb4t G4T Bb4t G5h | Eb5T D5t C5T Bb4t C5h | C5w")
CANDLE_CHORUS = ("G5T F5t Eb5T D5t Eb5h | F5T Eb5t D5T C5t C5h | D5T C5t Bb4T A4t F5h | D5w | "
                 "G5T F5t Eb5T D5t Eb5h | F5T G5t A5T Bb5t F5h | D5T C5t Bb4T A4t C5h | Bb4w")
song(id="two_candles", title="Two Candles", about="a doo-wop love song", key="Bb", bpm=72, style="doowop",
     voices=dict(lead="tenor sax", lead2="trumpet"), plan=[
         ("Intro", "Bb | Gm | Eb | F", None, 0),
         ("Verse", "Bb | Gm | Eb | F | Bb | Gm | Cm | F", CANDLE_VERSE, 1, dict(shift=-12)),
         ("Chorus", "Eb | F | Dm | Gm | Eb | F | Bb | Bb", CANDLE_CHORUS, 2, dict(shift=-12)),
         ("Verse", "Bb | Gm | Eb | F | Bb | Gm | Cm | F", CANDLE_VERSE, 1, dict(shift=-12)),
         ("Chorus", "Eb | F | Dm | Gm | Eb | F | Bb | Bb", CANDLE_CHORUS, 3, dict(shift=-12)),
         ("Outro", "Eb | F | Bb | Bb", None, 0),
     ])

# 17 -----------------------------------------------------------------------------------------
SAILS_VERSE = ("A4q A4e A4 D5q A4q | G4q E4e E4 C4h | A4q A4e A4 D5q E5q | E5h C#5h | F5q E5e D5 A4q F4q | "
               "G4q E4e E4 C4q E4q | F4q. E4e D4q C#4q | D4h. rq")
SAILS_CHORUS = ("F5q. F5e F5q E5q | E5q. D5e C5h | D5q. E5e F5q D5q | E5h. rq | F5q. F5e A5q G5q | "
                "E5q. D5e C5h | D5q E5q C#5q E5q | D5h. rq")
song(id="steam_and_sails", title="Steam and Sails", about="a hand-clap stomp", key="Dm", bpm=104, style="stomp",
     voices=dict(lead="trumpet", lead2="tenor sax", choir="voices"), plan=[
         ("Intro", "Dm | C | Dm | A", None, 1),
         ("Verse", "Dm | C | Dm | A | Dm | C | Dm A | Dm", SAILS_VERSE, 1, dict(lead="lead2")),
         ("Chorus", "F | C | Dm | A | F | C | Dm A | Dm", SAILS_CHORUS, 3),
         ("Verse", "Dm | C | Dm | A | Dm | C | Dm A | Dm", SAILS_VERSE, 2, dict(lead="lead2")),
         ("Chorus", "F | C | Dm | A | F | C | Dm A | Dm", SAILS_CHORUS, 3),
         ("Chorus", "F | C | Dm | A | F | C | Dm A | Dm", SAILS_CHORUS, 3, dict(lead="choir")),
         ("Outro", "Dm | C | Dm | Dm", None, 1),
     ])

# 18 -----------------------------------------------------------------------------------------
HOLLOW_VERSE = ("B4q B4e B4 B4q G#4q | F#4h. D#4q | E4q E4e F#4 G#4q B4q | A4h. rq | B4q B4e B4 B4q G#4q | "
                "F#4h. B4q | C#5q. B4e A4q G#4q | F#4h. rq")
HOLLOW_PRE = "G#4q G#4e A4 B4q C#5q | C#5h. A4q | B4q B4e C#5 D#5q E5q | F#5h. D#5q"
HOLLOW_CHORUS = ("E5h. C#5q | D#5h. B4q | E5q. D#5e C#5q B4q | G#4h. rq | E5h. C#5q | D#5h. F#5q | "
                 "G#5q. F#5e E5q D#5q | E5h. rq")
song(id="heroes_of_the_hollow", title="Heroes of the Hollow", about="an eighties funk anthem", key="E", bpm=116,
     style="anthem", voices=dict(lead="saw lead", lead2="synth brass 2"), plan=[
         ("Intro", "E | C#m | A | B", None, 2),
         ("Verse", "E | B | C#m | A | E | B | A | B", HOLLOW_VERSE, 1),
         ("Pre-chorus", "C#m | A | E | B", HOLLOW_PRE, 2),
         ("Chorus", "A | B | C#m | E | A | B | E | E", HOLLOW_CHORUS, 3, dict(lead="lead2")),
         ("Verse", "E | B | C#m | A | E | B | A | B", HOLLOW_VERSE, 2, dict(shift=12)),
         ("Pre-chorus", "C#m | A | E | B", HOLLOW_PRE, 2),
         ("Chorus", "A | B | C#m | E | A | B | E | E", HOLLOW_CHORUS, 3, dict(lead="choir")),
         ("Outro", "A | B | E | E", None, 2),
     ])

# 19 -----------------------------------------------------------------------------------------
FEATHER_VERSE = ("G4e Bb4 D5q D5e C5 Bb4q | Bb4e C5 Eb5q D5h | D5e C5 Bb4q Bb4e A4 F4q | F4h. rq | "
                 "G4e Bb4 D5q D5e C5 Bb4q | Bb4e C5 Eb5q G5h | F5e Eb5 D5q C5e Bb4 A4q | A4h. rq")
FEATHER_CHORUS = ("G5q G5e F5 Eb5q D5q | F5q F5e Eb5 D5q C5q | D5q. C5e Bb4q A4q | G4h. rq | "
                  "G5q G5e F5 Eb5q G5q | A5q A5e G5 F5q C5q | D5w | F#5h. rq")
song(id="feather_and_flame", title="Feather and Flame", about="a bouncy synth-funk", key="Gm", bpm=122,
     style="boogie", voices=dict(lead="square lead", riff="glockenspiel", arp="sine lead"),
     plan=[
         ("Intro", "Gm | Eb | Bb | F", None, 1),
         ("Verse", "Gm | Eb | Bb | F | Gm | Eb | Bb | D", FEATHER_VERSE, 1),
         ("Chorus", "Eb | F | Gm | Gm | Eb | F | D | D", FEATHER_CHORUS, 3),
         ("Verse", "Gm | Eb | Bb | F | Gm | Eb | Bb | D", FEATHER_VERSE, 2),
         ("Chorus", "Eb | F | Gm | Gm | Eb | F | D | D", FEATHER_CHORUS, 3),
         ("Break", "Gm | Eb | Bb | F | Gm | Eb | Bb | D", FEATHER_VERSE, 1, dict(lead="riff", alone=True, shift=12)),
         ("Outro", "Gm | Eb | Bb | F | Gm", None, 1),
     ])

# 20 -----------------------------------------------------------------------------------------
MOON_VERSE = ("A4q. G4e F4q C4q | E4q. F4e G4h | F4q. E4e D4q A4q | Bb4h. rq | A4q. G4e F4q C4q | "
              "E4q. F4e G4q C5q | D5q. C5e Bb4q A4q | G4h. rq")
MOON_CHORUS = ("D5h. C5q | C5h. A4q | G4q. A4e Bb4q C5q | A4h. rq | D5h. C5q | C5h. F5q | E5q. D5e C5q Bb4q | "
               "A4h. rq")
song(id="farewell_fair_moon", title="Farewell, Fair Moon", about="a late-night slow jam", key="F", bpm=74,
     style="slowjam", voices=dict(lead="flute", lead2="tenor sax"), plan=[
         ("Intro", "F | C | Dm | Bb", None, 0),
         ("Verse", "F | C | Dm | Bb | F | C | Bb | C", MOON_VERSE, 1, dict(shift=12)),
         ("Chorus", "Bb | F | C | Dm | Bb | F | C | F", MOON_CHORUS, 2, dict(lead="lead2")),
         ("Verse", "F | C | Dm | Bb | F | C | Bb | C", MOON_VERSE, 1, dict(shift=12)),
         ("Chorus", "Bb | F | C | Dm | Bb | F | C | F", MOON_CHORUS, 3, dict(lead="lead2")),
         ("Outro", "Bb | C | F | F", None, 0),
     ])


def by_id(song_id):
    for s in SONGS:
        if s["id"] == song_id:
            return s
    return None


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("ids", nargs="*", help="only these songs")
    ap.add_argument("--midi", action="store_true", help="write only the MIDI files")
    ap.add_argument("--list", action="store_true", help="list the songs")
    ap.add_argument("--wav", help="also write the mix as a WAV here (with one song), to listen to")
    a = ap.parse_args()
    if a.list:
        for s in SONGS:
            b = build(s)
            beats = b.song.bars * b.song.beats_per_bar
            secs = beats * 60 / s["bpm"]
            print(f'{s["id"]:28} {s["title"]:28} {s["key"]:4} {s["bpm"]:4} bpm  {b.song.bars:3} bars  '
                  f'{int(secs // 60)}:{int(secs % 60):02d}  {s["about"]}')
        return
    for s in SONGS:
        if a.ids and s["id"] not in a.ids:
            continue
        print("--", s["title"], flush=True)
        build(s).save(s["id"], midi_only=a.midi, wav=a.wav)


if __name__ == "__main__":
    main()
