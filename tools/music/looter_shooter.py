#!/usr/bin/env python3
"""The looter-shooter's music: what is played in the gatehouse, in its rooms and against its bosses, and the few bars for a room that is
cleared, a boss that comes or falls, and the end of a run. orchestra.py is who plays it and where; the game's `audio/Score.java` plays
the layers of a piece in step, and makes them louder and softer as it goes.

    python3 tools/music/looter_shooter.py                     # all of it, into assets/sounds/looter_shooter/
    python3 tools/music/looter_shooter.py stone reaper        # some of it
    python3 tools/music/looter_shooter.py --to /tmp/x stone   # somewhere else
    python3 tools/music/looter_shooter.py --list

One tune goes through all of it: it begins with the first four notes of the Dies irae, which has been sung over the dead for eight
hundred years (F E F D), and then goes its own way. Everything is in D, as the game's own bells are.
"""

import argparse
import os
import sys

from orchestra import Piece

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets", "sounds", "looter_shooter")

#: The tune, and the chords it is over
THEME = "F4h E4 | F4 D4 | E4 C4 | D4w | A4h Bb4q A4 | G4h. F4q | E4h F4q Eb4 | D4w"
UNDER = "Dm:2 A/C#:2 | Dm:2 Bb/D:2 | C:2 Am:2 | Dm | F | Gm | A7:2 Eb:2 | Dm"
#: What answers it
RISES = "F4h. G4q | E4h. F4e G4 | A4w | A4h C5 | Bb4h. A4q | D4h F4 | G4h. F4q | E4w"
OVER = "Bb | C | Dm | F | Gm | Bb | C | A"

PIECES = {}


def piece(f):
    PIECES[f.__name__] = f
    return f


@piece
def stone():
    """Under the earth: a slow machine of low strings, coffin lids and bones, and over it, when it comes to the worst, the old tune in the brass."""
    p = Piece("stone", 112, 48)
    a, a2, b, c, a3, b2 = (p.chords(1 + 8 * i, s) for i, s in enumerate((UNDER, UNDER, OVER, "Dm | Bbm/Db | Dm | Bbm/Db | Gm | Eb | A7sus4 | A7", UNDER, OVER)))
    all_ = a + a2 + b + c + a3 + b2
    down = p.line((1, 0.42), (17, 0.46), (24, 0.55), (25, 0.38), (32, 0.55), (33, 0.46), (48, 0.58))

    bed = p.layer("bed")
    bed.play("basses").bass(all_, 26, down)
    bed.play("celli").hold(all_, 38, 53, 2, down)
    bed.play("violas").hold(a + a2, 50, 62, 2, p.line((1, 0.30), (9, 0.36), (17, 0.40)))
    bed.play("violas shiver").hold(c, 50, 65, 3, p.line((25, 0.25), (32, 0.55)))
    bed.play("second violins").hold(b + a3 + b2, 57, 69, 2, p.line((17, 0.34), (24, 0.42), (33, 0.30), (48, 0.44)))
    bed.play("voices").hold(b, 53, 65, 2, 0.34).hold(b2, 53, 67, 2, 0.38)
    bed.play("great bell").tune(1, "D3h", 0.40).tune(25, "D3w", 0.44).tune(29, "G2w", 0.34)
    bed.play("piano").tune(1, "D1h", 0.34).tune(9, "D1h", 0.34).tune(25, "D1w | Db1 | D1 | Db1", 0.34).tune(33, "D1h", 0.34)
    bed.beat(1, 48, {"chain": ["................", "................", "................", "............o..."]}, 0.7)

    quiet = p.layer("quiet")
    quiet.play("english horn").tune(1, THEME, 0.60).tune(33, THEME, 0.62)
    quiet.play("cello").tune(9, THEME, 0.62, up=-12).tune(17, RISES, 0.60, up=-12)
    quiet.play("celesta").tune(1, "rw | rh F5q D5 | rw | rh A4e D5 F5 A5 | rw | rh Bb4e D5 G5 Bb5 | rw | rh A4e D5 A5q", 0.34).tune(9, "rh. F5q | rh D5 | rw | r | rh C5e F5 A5 C6 | rw | rh. G5q | F5h D5", 0.32)
    quiet.play("violin").tune(25, "A5w | Bb5h. Ab5q | A5w | Bb5h Db6 | D6h. Bb5q | G5h Bb5 | A5w~ | A5h G5q E5", 0.44)
    quiet.play("clarinet").tune(41, RISES, 0.52)
    quiet.play("harp").rhythm(b2, "R.5.8.T.V.T.8.5.", 38, 0.36, short=1.4)

    # 3 + 3 + 2
    pulse = p.layer("pulse")
    low = p.line((1, 0.62), (9, 0.70), (25, 0.56), (32, 0.80), (33, 0.68), (48, 0.82))
    pulse.play("celli short").rhythm(a + a2 + b, ["R!R'R5!R'R3!R'", "R!R'R5!R'Ru!R'"], 38, low, 0.55).rhythm(c, ["R!..R!..R!.", "R!..R!..5!3'"], 38, low, 0.6).rhythm(a3 + b2, ["R!R'R5!R'R3!R'", "R!R'R8!R'5u!R'"], 38, low, 0.55)
    pulse.play("basses plucked").rhythm(all_, "R!..R..5.", 26, low, 0.9)
    pulse.play("basses short").rhythm(a2 + b + a3 + b2, "R!..R..R.", 26, low, 0.7)
    pulse.play("violas plucked").rhythm(b + b2, ".T.V.T.8", 38, 0.46)
    pulse.beat(1, 48, {"lid": ["X.....x.....x...", "X.....x.........", "X.....x.....x...", "X.....x...o.x.o."], "bones": ["..x...x...x..xx.", "..x...x..x..x..."], "frame drum": ["X.....o.....x...", "X.....o...o.x..."]}, p.line((1, 0.62), (17, 0.72), (25, 0.58), (33, 0.70), (48, 0.80)))

    drums = p.layer("drums")
    hard = p.line((1, 0.72), (17, 0.84), (24, 0.92), (25, 0.70), (32, 0.95), (33, 0.80), (41, 0.92), (48, 1.0))
    drums.beat(1, 24, {"deep": ["X...............", "X.........x....."], "taiko": ["X..x..x.X..x..x.", "X..x..x.X.xx..xx"], "spade": "........x.......", "small taiko": ["......x.......x.", "......x...x.x.xx"]}, hard)
    drums.beat(25, 6, {"deep": "X...............", "taiko two": ["X.....x.........", "X.....x.....x.x."], "anvil": ["........x.......", "................"]}, hard)
    drums.beat(31, 2, {"deep": "X.......X.......", "taiko": ["x.x.x.x.x.x.x.x.", "xxxxxxxxXXXXXXXX"], "small taiko": ["........x...x...", "x..x..x.xxxxxxxx"]}, hard)
    drums.beat(33, 16, {"deep": ["X...............", "X.........x....."], "taiko": ["X..x..x.X..x..x.", "X..x..x.X.xx..xx"], "taiko two": ["..x..x.x..x..x.x", "..x..x.x..x.x..."], "spade": "........x.......", "small taiko": ["......x.......x.", "......x...x.x.xx"]}, hard)
    drums.play("violas short").rhythm(a2 + b, "R!R5R3R5RR!R5R3R5u", 50, p.line((9, 0.50), (17, 0.62), (24, 0.70)), 0.6).rhythm(a3 + b2, "R!R5R3R5RR!R5R3R5u", 50, p.line((33, 0.56), (48, 0.74)), 0.6)
    drums.play("second violins short").rhythm(b + b2, "8!8V8T8V88!8V8T8V8", 50, 0.52, 0.6)
    drums.play("timpani").rhythm(a + a2 + b, ["R!.....R.....R.", "R!.........R!R'R.R."][0:1], 38, 0.55, 1.0).rhythm(a3 + b2, "R!..R..R.R!..R..R.", 38, 0.60, 1.0)
    for bar in (9, 17, 33, 41):
        drums.hit(bar, 0, "crash", 0.8)
    drums.hit(25, 0, "gong", 0.8)

    brass = p.layer("brass")
    brass.play("trombones").tune(1, THEME, 0.74, up=-12).hold(b, 43, 58, 3, 0.62).hold(b2, 43, 58, 3, 0.68)
    brass.play("tuba").bass(a + a2 + b + a3 + b2, 26, 0.58)
    brass.play("horns").tune(9, THEME, 0.74).tune(17, RISES, 0.80).tune(33, THEME, 0.78).tune(41, RISES, 0.84)
    brass.play("trumpets").tune(33, "rw | r | r | r | C5h D5q C5 | Bb4h. A4q | G4h A4q G4 | F4w", 0.62).tune(41, RISES, 0.66, up=12 - 12).tune(45, "D5h. C5q | F4h Bb4 | C5h. A4q | A4w", 0.60)
    brass.play("choir").hold(a2, 53, 69, 3, 0.62).hold(c, 53, 70, 3, p.line((25, 0.46), (32, 0.80))).hold(b2, 57, 74, 4, 0.74)
    brass.play("violins shiver").tune(25, "A5w | Bb5 | A5 | Db6 | D6 | Eb6 | E6 | E6", p.line((25, 0.38), (32, 0.82)))
    brass.play("violins").tune(17, "D5w | E5 | F5 | A5h G5q F5 | G5h. A5q | F5h D5 | E5h G5 | A5h G5q E5", 0.62).tune(41, "D5w | E5 | F5 | A5h G5q F5 | G5h. A5q | Bb5h F5 | G5h C6 | A5w", 0.70)
    brass.rises(9, 0, 4, 0.7).rises(17, 0, 4, 0.7).rises(33, 0, 8, 0.9).rises(41, 0, 4, 0.8).rises(48, 4, 4, 0.7)
    return p


@piece
def water():
    """Where the water stands: harp and glass over a slow swell, and at its worst the organ and the choir of a church that has gone under."""
    p = Piece("water", 72, 32, hall=2.9)
    a = p.chords(1, "Dm | Dm/C | Bbmaj7 | Gm6 | Dm | Dm/F | Gm | A7sus4:2 A7:2")
    b = p.chords(9, "Bb | F/A | Gm | Dm/F | Eb | Bb/D | Gm | A7")
    c = p.chords(17, "Dm | F#m/C# | Dm | Bbm/Db | F/C | Bdim | Bb | A7")
    d = p.chords(25, "Dm | Dm/C | Bbmaj7 | Gm6 | Dm/A | A7 | Bb:2 C:2 | D5")
    all_ = a + b + c + d
    first = "F4T E4t F4q D4h | A4T G4t A4q F4h | D5T C5t D5q A4q Bb4 | G4h. E4q | F4T E4t F4q D4h | A4T Bb4t A4q D5h | D5T C5t Bb4q G4 A4t Bb4 G4 | D5h C#5"
    answer = "D5h. C5T Bb4t | C5h. A4q | Bb4T A4t G4q D5h | A4w | G4T Ab4t Bb4q Eb5h | D5T C5t Bb4q F4h | G4T A4t Bb4q D5 G5 | E5h C#5"
    far_off = "A5w | A5h. G#5q | A5w | Bb5h Db6 | C6h A5 | B5h F5 | D6h Bb5 | C#6h. A5q"
    back = "F4T E4t F4q D4h | A4T G4t A4q F4h | D5T C5t D5q A4q Bb4 | G4h. E4q | F4T E4t F4q A4h | G4T F4t E4q C#5h | D5h E5 | D5w"

    bed = p.layer("bed")
    down = p.line((1, 0.40), (9, 0.46), (17, 0.36), (24, 0.50), (25, 0.42), (32, 0.46))
    bed.play("basses").bass(all_, 26, down)
    bed.play("celli").hold(all_, 41, 55, 2, down)
    bed.play("harp").rhythm(a + d, ["R58TVT8TVT85", "R58TVT85T8VT"], 38, 0.34, 1.6).rhythm(b, "R58TVT8TVT85", 38, 0.40, 1.6).rhythm(c, "R..8..T..V..", 38, 0.36, 2.2)
    bed.play("glass").hold(a + b, 62, 76, 3, 0.44).hold(c, 64, 79, 3, 0.50).hold(d, 62, 76, 3, 0.44)
    bed.play("voices").hold(b, 57, 70, 2, 0.36).hold(c, 57, 70, 3, p.line((17, 0.30), (24, 0.46)))
    bed.play("violas").hold(b + d, 53, 65, 2, 0.36)
    bed.play("great bell").tune(1, "D3w", 0.38).tune(17, "D3w", 0.40).tune(21, "C3w", 0.30)
    bed.play("celesta").tune(1, "rh. rT A5t | rw | rq rT D6t rh | rw | rh rT F5t A5q | rw | rT G5t Bb5q rh | rw", 0.30).tune(17, "rT A5t D6q rh | rh rT C#6t F#6q | rT D6t F6q rh | rh rT Bb5t Db6q", 0.30)

    quiet = p.layer("quiet")
    quiet.play("clarinet").tune(1, first, 0.56)
    quiet.play("viola").tune(9, answer, 0.60)
    quiet.play("violin").tune(17, far_off, 0.42)
    quiet.play("flute").tune(25, back, 0.54, up=12)
    quiet.play("celesta").tune(25, "rq rT A5t D6h | rw | rq rT D6t F6h | rh rT E6t D6q | rq rT A5t D6h | rh rT E6t C#6q | rw | rT D5t A5q D6h", 0.30)

    pulse = p.layer("pulse")
    low = p.line((1, 0.60), (9, 0.70), (17, 0.60), (24, 0.80), (25, 0.70), (32, 0.80))
    pulse.play("celli short").rhythm(a + b, ["R!.5R.8R!.5R.3", "R!.5R.8R!.58.5"], 38, low, 0.6).rhythm(c, ["R!..R..R!.uR..", "R!..R..R!.58.5"], 38, low, 0.6).rhythm(d, ["R!.5R.8R!.5R.3", "R!.5R.8R!.58.5"], 38, low, 0.6)
    pulse.play("basses plucked").rhythm(all_, "R!..R..5..R..", 26, low, 1.0)
    pulse.play("dulcimer").rhythm(a + b, "..8T.V..8T.V", 50, 0.52, 1.2).rhythm(c + d, "T.8V.T8.VT.8", 50, 0.50, 1.2)
    pulse.play("violas plucked").rhythm(b + c + d, "..8..T..8..V", 38, 0.44)
    pulse.beat(1, 32, {"frame drum": ["X..o.xX..o..", "X..o.xX.oo.x"], "stick": "..x..x..x..x", "lid": ["......x.....", "......x..x.."]}, p.line((1, 0.62), (17, 0.68), (32, 0.80)))

    drums = p.layer("drums")
    hard = p.line((1, 0.74), (9, 0.84), (16, 0.92), (17, 0.76), (24, 0.98), (25, 0.88), (32, 1.0))
    drums.beat(1, 16, {"deep": ["X...........", "X.....X....."], "taiko": ["X..x.xX..x.x", "X..x.xX.xxxx"], "small taiko": ["..x..x..x..x", "..x..x..xxxx"], "spade": "...x.....x.."}, hard)
    drums.beat(17, 6, {"deep": "X...........", "taiko two": ["X.....x..x..", "X.....x.x.xx"], "chain": "...x.....x.."}, hard)
    drums.beat(23, 2, {"deep": "X.....X.....", "taiko": ["X.xX.xX.xX.x", "XxxXxxXXXXXX"], "small taiko": ["x.xx.xx.xx.x", "xxxxxxxxxxxx"]}, hard)
    drums.beat(25, 8, {"deep": ["X...........", "X.....X....."], "taiko": ["X..x.xX..x.x", "X..x.xX.xxxx"], "taiko two": "..x..x..x.x.", "small taiko": ["..x..x..x..x", "..x..x..xxxx"], "spade": "...x.....x.."}, hard)
    drums.play("violas short").rhythm(a + b, "R!5RR!5RR!5RR!5u", 50, p.line((1, 0.52), (16, 0.68)), 0.62).rhythm(c + d, "R!5RR!3RR!5RR!5u", 50, p.line((17, 0.54), (32, 0.74)), 0.62)
    drums.play("violins short").rhythm(b + d, "8!V8T8V8!V8T8V", 50, 0.52, 0.62)
    drums.play("timpani").rhythm(all_, "R!.....R..R.R.", 38, 0.58, 1.0)
    for bar in (9, 17, 25):
        drums.hit(bar, 0, "crash", 0.8)
    drums.hit(1, 0, "gong", 0.6).hit(17, 0, "gong", 0.8)

    brass = p.layer("brass")
    brass.play("organ").hold(a, 50, 69, 4, 0.60).hold(b, 50, 70, 4, 0.66).hold(c, 50, 70, 4, p.line((17, 0.52), (24, 0.74))).hold(d, 50, 70, 4, 0.72).bass(all_, 26, 0.62)
    brass.play("choir").tune(1, first, 0.66, up=12).tune(9, answer, 0.72).hold(b, 57, 70, 3, 0.56).hold(c, 57, 74, 4, p.line((17, 0.50), (24, 0.84))).tune(25, back, 0.80, up=12).hold(d, 55, 69, 3, 0.62)
    brass.play("horns").tune(1, first, 0.66).tune(9, answer, 0.78).tune(25, back, 0.80)
    brass.play("trombones").hold(b, 43, 57, 3, 0.58).hold(c, 43, 58, 3, p.line((17, 0.44), (24, 0.76))).hold(d, 43, 57, 3, 0.66)
    brass.play("trumpets").tune(21, "C5h A4 | B4 F4 | D5 Bb4 | C#5h. A4q", 0.62).tune(29, "F5h. A5q | G5h. E5q | D5h E5 | D5w", 0.64)
    brass.play("bells").tune(1, "D4w | C4 | D4 | D4 | D4 | F4 | G4 | A4", 0.52).tune(25, "D4w | C4 | D4 | D4 | A4 | A4 | Bb4h C5 | D5w", 0.60)
    brass.rises(9, 0, 4, 0.7).rises(17, 0, 4, 0.7).rises(25, 0, 8, 0.9).rises(32, 4, 4, 0.7)
    return p


@piece
def sky():
    """Under the open sky: a hunt by night, at a gallop."""
    p = Piece("sky", 138, 56, hall=1.9)
    ride, turn, still = "Dm | Dm | Bb | Bb | Gm | Gm | A | A7", "Dm | C | Bb | F | Gm | Dm | Eb | A", "Bb | C | Dm | F | Gm | Bb | Em7b5 | A7"
    a, a2, b, c, a3, b2, a4 = (p.chords(1 + 8 * i, s) for i, s in enumerate((ride, ride, turn, still, ride, turn, ride)))
    all_ = a + a2 + b + c + a3 + b2 + a4
    call = "D4q. D4e A4h | A4q. G4e F4q E4 | F4h. D4q | D4h. rq | G4q. G4e Bb4h | Bb4q. A4e G4q F4 | E4h. C#4q | E4h. rq"
    under = "D4q. D4e D4h | D4q. D4e D4q C4 | D4h. Bb3q | Bb3h. rq | D4q. D4e G4h | G4q. F4e D4q D4 | C#4h. A3q | C#4h. rq"
    over = "A4h D5 | C5h G4q A4 | Bb4h. A4q | A4h F4 | G4q A4 Bb4 C5 | D5h A4 | Bb4h G4 | A4h. C#5q"

    bed = p.layer("bed")
    down = p.line((1, 0.42), (17, 0.50), (25, 0.38), (32, 0.52), (33, 0.46), (56, 0.52))
    bed.play("basses").bass(all_, 26, down)
    bed.play("celli").hold(all_, 38, 53, 2, down)
    bed.play("violas").hold(a + a2 + a3 + a4, 50, 64, 2, 0.38).hold(b + b2, 50, 65, 3, 0.42)
    bed.play("violins shiver").tune(1, "D6w+w+w+w | D6w+w | C#6w+w", 0.24).tune(9, "A5w+w | Bb5w+w | Bb5w+w | A5w+w", 0.28).hold(c, 69, 82, 2, p.line((25, 0.24), (32, 0.44))).tune(33, "D6w+w+w+w | D6w+w | C#6w+w", 0.26).tune(49, "A5w+w | Bb5w+w | Bb5w+w | A5w+w", 0.30)
    bed.play("horns").hold(b + c, 50, 62, 2, 0.30)
    bed.play("great bell").tune(1, "D3w", 0.36).tune(25, "Bb2w", 0.34).tune(33, "D3w", 0.36)
    bed.play("harp").rhythm(c, "R.5.8.T.V.T.8.5.", 38, 0.36, 1.5)

    quiet = p.layer("quiet")
    quiet.play("cello").tune(1, "A3w~ | A3h F3 | D4w~ | D4h C4q Bb3 | Bb3w~ | Bb3h A3q G3 | E3w~ | E3w", 0.60).tune(33, "A3w~ | A3h F3 | D4w~ | D4h C4q Bb3 | Bb3w~ | Bb3h A3q G3 | E3w~ | E3w", 0.60)
    quiet.play("english horn").tune(9, "F4w~ | F4h E4 | F4w~ | F4h D4 | G4w~ | G4h Bb4 | A4w~ | A4h E4", 0.58).tune(17, "F4h. E4q | E4h C4 | D4h. C4q | C4h A3 | Bb3h. A3q | A3h F4 | G4h Bb4 | A4w", 0.60)
    quiet.play("violin").tune(25, "D5h F5 | E5h. C5q | A4w | A4h C5 | D5h. Bb4q | D5h F5 | E5h G4 | E5h C#5", 0.52)
    quiet.play("oboe").tune(41, over, 0.50)
    quiet.play("flute").tune(49, "A5w~ | A5h F5 | D5w~ | D5h F5 | G5w~ | G5h Bb5 | A5w~ | A5w", 0.44)

    pulse = p.layer("pulse")
    low = p.line((1, 0.62), (17, 0.72), (25, 0.58), (32, 0.80), (33, 0.70), (56, 0.80))
    gallop = ["R!.RR'R!.RR'R!.RR'R!.R5", "R!.RR'R!.RR'8!.RR'5!.3'R'"]
    pulse.play("celli short").rhythm(a + a2 + b, gallop, 38, low, 0.62).rhythm(c, "R!...R...R!...R.5.", 38, low, 0.7).rhythm(a3 + b2 + a4, gallop, 38, low, 0.62)
    pulse.play("basses short").rhythm(all_, "R!.....R.R!.....R.", 26, low, 0.8)
    pulse.play("basses plucked").rhythm(all_, "R!...R...5...R...", 26, low, 0.9)
    pulse.play("violins plucked").rhythm(b + b2, ".T.V.T.8", 50, 0.46)
    pulse.beat(1, 56, {"snares": ["x..oo.o.x..oo.oo", "x..oo.o.x.oox.oo"], "frame drum": ["X.....x.X.....x.", "X.....x.X...x.x."], "stick": "..x...x...x...x."}, p.line((1, 0.56), (17, 0.66), (25, 0.52), (33, 0.66), (56, 0.76)))

    drums = p.layer("drums")
    hard = p.line((1, 0.74), (17, 0.86), (24, 0.94), (25, 0.70), (32, 1.0), (33, 0.86), (56, 1.0))
    ride_ = {"deep": ["X.......x.......", "X.......x.....x."], "taiko": ["X.xxX.xxX.xxX.xx", "X.xxX.xxX.xxXxxx"], "small taiko": ["....x.......x...", "....x.......x.xx"], "tom": ["......x.......x.", "......x...x.x.x."]}
    drums.beat(1, 24, ride_, hard)
    drums.beat(25, 6, {"deep": "X...............", "taiko two": ["X.......x.......", "X.......x...x.x."]}, hard)
    drums.beat(31, 2, {"deep": "X.......X.......", "taiko": ["X.x.X.x.X.x.X.x.", "XxxxXxxxXXXXXXXX"], "snares": ["x.x.x.x.x.x.xxxx", "xxxxxxxxXxXxXXXX"]}, hard)
    drums.beat(33, 24, dict(ride_, anvil=["............x...", "................"]), hard)
    drums.play("violas short").rhythm(a + a2 + b, "R!R5R3R5RR!R5R8R5R", 50, p.line((1, 0.50), (24, 0.68)), 0.62).rhythm(a3 + b2 + a4, "R!R5R3R5RR!R5R8R5R", 50, p.line((33, 0.58), (56, 0.76)), 0.62)
    drums.play("violins short").rhythm(a2 + b, "8!V8T8V8T8!V8T8V8V", 50, 0.52, 0.62).rhythm(b2 + a4, "8!V8T8V8T8!V8T8V8V", 50, 0.60, 0.62)
    drums.play("timpani").rhythm(a + a2 + b, "R!...R...R!...R.R.", 38, 0.56, 1.0).rhythm(a3 + b2 + a4, "R!...R...R!...R.R.", 38, 0.62, 1.0)
    for bar in (1, 9, 17, 33, 41, 49):
        drums.hit(bar, 0, "crash", 0.8)

    brass = p.layer("brass")
    brass.play("horns").tune(1, call, 0.80).tune(1, under, 0.70).tune(9, call, 0.80).tune(9, under, 0.70).tune(17, over, 0.80).tune(33, call, 0.86).tune(33, under, 0.74).tune(41, over, 0.84).tune(49, call, 0.90).tune(49, under, 0.78)
    brass.play("trombones").chop(a + a2, ["X--.x-x-", "X-------"], 43, 58, 3, 0.60).hold(b, 43, 58, 3, 0.64).hold(c, 43, 58, 3, p.line((25, 0.34), (32, 0.72))).chop(a3, ["X--.x-x-", "X-------"], 43, 58, 3, 0.66).hold(b2, 43, 58, 3, 0.70).chop(a4, ["X--.x-x-", "X-------"], 43, 58, 3, 0.72)
    brass.play("tuba").bass(a + a2 + b + a3 + b2 + a4, 26, 0.58)
    brass.play("trumpets").tune(41, over, 0.66).tune(49, call, 0.66, up=12)
    brass.play("choir").hold(b, 57, 72, 3, 0.62).hold(c, 57, 72, 3, p.line((25, 0.44), (32, 0.80))).hold(b2, 57, 74, 4, 0.74).hold(a4, 57, 74, 4, 0.76)
    brass.play("violins").tune(9, "D5w~ | D5h F5 | F5w~ | F5h D5 | G5w~ | G5h Bb5 | A5w~ | A5w", 0.58).tune(17, over, 0.66, up=12).tune(41, over, 0.74, up=12)
    brass.rises(9, 0, 4, 0.6).rises(17, 0, 4, 0.7).rises(33, 0, 8, 0.95).rises(41, 0, 4, 0.7).rises(49, 0, 4, 0.8).rises(56, 4, 4, 0.7)
    return p


@piece
def swamp():
    """Mud: a slow blues for a plucked bass, a banjo, boots on planks and spades."""
    p = Piece("swamp", 84, 32, hall=1.5)
    blues, mire = "Dm7 | % | % | % | Gm7 | % | Dm7 | % | Bb7 | A7 | Dm7 | A7", "Dm7 | % | Ab7 | % | Gm7 | % | A7 | %"
    a, b, c = p.chords(1, blues), p.chords(13, mire), p.chords(21, blues)
    all_ = a + b + c
    riff, step = "D2T D2t F2T G2t Ab2T G2t F2T C2t", "D2T D2t F2T G2t A2T C3t A2T F2t"
    steps = {"Dm7": 0, "Gm7": 5, "Bb7": -4, "A7": -5, "Ab7": 6}
    ups = [steps[c_.symbol] for _, _, c_ in all_]

    bed = p.layer("bed")
    down = p.line((1, 0.36), (13, 0.44), (20, 0.50), (21, 0.38), (32, 0.44))
    bed.play("basses").bass(all_, 26, down)
    bed.play("celli").hold(all_, 38, 52, 2, down)
    bed.play("violas shiver").hold(all_, 53, 65, 2, p.line((1, 0.20), (13, 0.30), (20, 0.48), (21, 0.22), (32, 0.34)))
    bed.play("banjo").rhythm(a + c, ["..8..T..V..T", "..8..T......", "..8..TV.T8..", "............"], 38, 0.40, 1.5)
    bed.play("voices").hold(b, 50, 63, 3, p.line((13, 0.26), (20, 0.48)))
    bed.beat(1, 32, {"stick": ["...o.....o..", "...o.....o.o"]}, 0.7)

    quiet = p.layer("quiet")
    quiet.play("harmonica").tune(1, "A4h. C5T A4t | D4w | rw | rw | Bb4h. D5T Bb4t | G4w | A4h F4T D4t rq | rw | D5T C5t Bb4q F4h | E4q G4 A4h | D4w | rw", 0.52)
    quiet.play("fiddle").tune(13, "D5w | F5h. E5q | Eb5w~ | Eb5h C5 | D5w | Bb4h. A4q | C5h. Bb4q | C#5w", 0.52).tune(21, "D5T C5t A4q F4h | A4h. C5q | D5w | rw | D5T C5t Bb4q G4h | Bb4h. D5q | A4w | rw | F5T D5t Bb4q Ab4h | G4h E4 | D4w | rw", 0.54)
    quiet.play("guitar").tune(1, "rw | rh A3T C4t D4q | rw | rh F4T D4t C4T A3t | rw | rh D4T F4t G4q | rw | rh A3T C4t D4q | rw | rw | rh. A3T C4t | D4w", 0.46)

    pulse = p.layer("pulse")
    low = p.line((1, 0.66), (13, 0.72), (20, 0.86), (21, 0.74), (32, 0.88))
    for bar, up in enumerate(ups, 1):
        its = step if bar % 4 == 0 else riff
        pulse.play("upright bass").tune(bar, its, low, up=up, short=0.85)
        pulse.play("basses plucked").tune(bar, its, p.line((1, 0.52), (32, 0.70)), up=up, short=0.85)
        if bar > 12:
            pulse.play("celli plucked").tune(bar, its, 0.56, up=up + 12, short=0.85)
    pulse.play("banjo").rhythm(b + c, ["8.TV.T8.TV.T", "8.TV.T8.VT.8"], 38, 0.50, 1.2)
    pulse.play("guitar").chop(all_, "...x.....x..", 50, 64, 3, 0.44, 0.6)
    pulse.beat(1, 32, {"stomp": ["X.....X.....", "X.....X..x.."], "claps": "...X.....X..", "stick": ["x.xx.xx.xx.x", "x.xx.xx.xxxx"], "spade": ["............", "...........o"]}, p.line((1, 0.70), (13, 0.76), (32, 0.88)))

    drums = p.layer("drums")
    hard = p.line((1, 0.74), (12, 0.88), (13, 0.74), (20, 0.98), (21, 0.88), (32, 1.0))
    drums.beat(1, 12, {"deep": ["X.....X.....", "X.....X..x.."], "taiko": ["X.xx.xX.xx.x", "X.xx.xX.xxxx"], "tom": ["..x..x..x..x", "..x..x..xxxx"], "chain": "...X.....X..", "snares": "...x.....x.."}, hard)
    drums.beat(13, 6, {"deep": "X...........", "taiko two": ["X..x....x..x", "X..x....xxxx"], "anvil": "...x.....x.."}, hard)
    drums.beat(19, 2, {"deep": "X.....X.....", "taiko": ["X.xX.xX.xX.x", "XxxXxxXXXXXX"], "snares": ["...x.....x.x", "x.xx.xxxxxxx"]}, hard)
    drums.beat(21, 12, {"deep": ["X.....X.....", "X.....X..x.."], "taiko": ["X.xx.xX.xx.x", "X.xx.xX.xxxx"], "tom": ["..x..x..x..x", "..x..x..xxxx"], "chain": "...X.....X..", "snares": "...x.....x..", "spade": "...x.....x.."}, hard)
    drums.play("violas short").chop(all_, ["...x..x..x..", "...x..x..x.x"], 50, 66, 3, 0.60, 0.5)
    drums.play("second violins short").chop(b + c, ["...x..x..x..", "...x..x..x.x"], 62, 76, 3, 0.54, 0.5)
    drums.hit(13, 0, "gong", 0.8).hit(21, 0, "crash", 0.8)

    brass = p.layer("brass")
    for bar, up in enumerate(ups, 1):
        if not 13 <= bar <= 16:
            brass.play("trombones").tune(bar, step if bar % 4 == 0 else riff, 0.66 if bar < 21 else 0.76, up=up + 12, short=0.8)
        if bar > 20:
            brass.play("tuba").tune(bar, step if bar % 4 == 0 else riff, 0.62, up=up + (12 if up < 0 else 0), short=0.8)
    brass.play("horns").chop(a + c, ["......X--...", "......X--..x"], 50, 65, 3, 0.68, 0.9).hold(b, 50, 65, 3, p.line((13, 0.44), (20, 0.84)))
    brass.play("muted trumpet").tune(1, "rh. F5T D5t | C5T D5t rq rh | rw | rh. A4T C5t | rh. Bb5T G5t | F5T G5t rq rh | rw | rh. A4T C5t | rh Ab5T F5t D5q | rh G5T E5t C#5q | rw | rh. G5T C#5t", 0.60)
    brass.play("trumpets").tune(21, "rh. F5T D5t | C5T D5t rq rh | rw | rh. A4T C5t | rh. Bb5T G5t | F5T G5t rq rh | rw | rh. A4T C5t | rh Ab5T F5t D5q | rh G5T E5t C#5q | D5w | rh. G5T C#5t", 0.66)
    brass.play("choir").hold(b, 50, 66, 4, p.line((13, 0.46), (20, 0.86))).hold(c, 50, 66, 3, 0.62)
    brass.play("violins shiver").tune(13, "D6w+w | Eb6w+w | F6w+w | G6w+w", p.line((13, 0.26), (20, 0.72)))
    brass.rises(13, 0, 4, 0.6).rises(21, 0, 8, 0.9).rises(32, 4, 4, 0.7)
    return p


@piece
def gate():
    """The gatehouse, by the fire: the tune as it might have been before any of this, and a heartbeat under it once everyone is about to go."""
    p = Piece("gate", 66, 24, hall=2.2, loud=-20)
    a = p.chords(1, "Dm | Bb | F | C | Gm | Dm/F | A7sus4:2 A7:2 | D")
    b = p.chords(9, "Bb | F/A | Gm | D/F# | Gm | Bb | A7sus4:2 A7:2 | Dm")
    c = p.chords(17, "Dm:2 A/C#:2 | Dm:2 Bb:2 | C:2 Am:2 | Dm | F | Gm | A7:2 Eb:2 | D")
    all_ = a + b + c

    bed = p.layer("bed")
    down = p.line((1, 0.40), (9, 0.46), (17, 0.44), (24, 0.40))
    bed.play("basses").bass(all_, 26, 0.36)
    bed.play("celli").hold(all_, 41, 55, 2, down)
    bed.play("violas").hold(all_, 53, 65, 2, down)
    bed.play("second violins").hold(all_, 60, 74, 2, p.line((1, 0.30), (9, 0.40), (24, 0.36)))
    bed.play("harp").rhythm(all_, ["R.5.8.T.V.T.8.5.", "R.5.8.T.V...8..."], 38, 0.40, 1.8)
    bed.play("voices").hold(b, 57, 70, 2, 0.28)

    quiet = p.layer("quiet")
    quiet.play("cello").tune(1, "A3h. D4q | F4h. D4q | C4h. A3q | G3h r | Bb3h. D4q | A3h. F3q | E3h G3 | F#3w", 0.62)
    quiet.play("english horn").tune(9, "D5h. C5q | C5h A4 | Bb4q A4 G4 Bb4 | A4h F#4 | G4h. A4q | Bb4h D5 | D5h C#5 | D5w", 0.56)
    quiet.play("horns").tune(17, THEME, 0.44)
    quiet.play("violin").tune(17, "rw | r | r | rh F5q E5 | C5h D5q C5 | Bb4h. A4q | G4h A4q G4 | F#4w", 0.50)
    quiet.play("celesta").tune(4, "rh G5e C6 E6q", 0.30).tune(8, "rh A5e D6 F#6q", 0.30).tune(16, "rh A5e D6 F6q", 0.30).tune(24, "rh A5e D6 F#6q", 0.30)

    # everyone is at the door
    pulse = p.layer("pulse")
    pulse.play("celli short").rhythm(all_, ["R!R'5R'R!R'5R'", "R!R'5R'8R'5R'"], 38, 0.60, 0.6)
    pulse.play("basses plucked").rhythm(all_, "R!...R.5.", 26, 0.66, 1.0)
    pulse.play("violas plucked").rhythm(all_, ".T.V.T.V", 38, 0.42)
    pulse.play("timpani").rhythm(all_, "R!......RR!.......", 38, 0.42, 1.0)
    pulse.beat(1, 24, {"deep": "X.o.....X.o.....", "snares": ["o..oo.o.o..oo.oo", "o..oo.o.o.oooooo"], "stick": "..o...o...o...o."}, 0.72)
    return p


@piece
def reaper():
    """Death fiddles, and everyone dances: a waltz, with the Dies irae walking through it."""
    p = Piece("reaper", 172, 96, beats=3, hall=2.2)
    one = "Dm | % | Gm | % | C#dim7 | % | Dm | % | Bb | % | Eb | % | A7 | % | Dm | A7"
    two = "Bbm | % | Dm | % | Gm | % | A7 | % | F | C | Gm | Dm | Eb | % | A7 | %"
    three = "Dm | A/C# | Dm | Bb | C | Am | Dm | % | F | Gm | F | Dm | Gm | Eb | A7 | %"
    a, a2, b, c, a3, b2 = (p.chords(1 + 16 * i, s) for i, s in enumerate((one, one, two, three, one, two)))
    all_ = a + a2 + b + c + a3 + b2
    fiddles = ("A4e D5 F5 D5 A5q | F5q. E5e D5q | G4e Bb4 D5 Bb4 G5q | D5q. C5e Bb4q | G5e E5 C#5 E5 Bb5q | A5q. G5e E5q | F5e D5 A4 D5 F5q | D5h. | "
               "D5e F5 Bb5 F5 D6q | C6q. Bb5e F5q | G5e Eb5 Bb4 Eb5 G5q | Bb5q. Ab5e G5q | A5e G5 E5 C#5 E5q | G5q. F5e E5q | D5q A4e D5 F5q | E5q C#5 A4")
    walks = "D4h A4q | F4h. | G4h Bb4q | D4h. | C#4h E4q | G4h Bb4q | A4h. | F4h D4q | D4h F4q | Bb4h. | G4h Bb4q | Eb4h. | E4h G4q | C#5h A4q | D5h. | C#5h."
    turns = "Db5q. C5e Bb4q | F5h. | D5q. E5e F5q | A5h. | Bb5q. A5e G5q | D5h. | C#5q D5 E5 | G5h. | F5q. G5e A5q | G5q. F5e E5q | D5q G5 Bb5 | A5h F5q | G5h Bb5q | Eb6h. | C#6h A5q | E5q F5 G5"
    irae = "F4h. | E4 | F4 | D4 | E4 | C4 | D4 | D4 | A4 | Bb4 | A4 | F4 | G4 | G4 | E4 | A4"

    main = p.layer("main")
    main.play("basses plucked").rhythm(all_, ["R!..", "5.."], 26, 0.78, 1.0)
    main.play("celli plucked").rhythm(all_, ["R!..", "5.."], 38, 0.56, 1.0)
    main.play("violas plucked").chop(all_, ".xx", 50, 65, 3, 0.52)
    main.play("harp").chop(all_, ".xx", 57, 74, 3, 0.38)
    main.play("violins plucked").chop(b + a3 + b2, ".xo", 62, 77, 2, 0.44)
    main.play("violin").tune(1, fiddles, 0.74).tune(33, turns, 0.76).tune(65, fiddles, 0.80).tune(81, turns, 0.82)
    main.play("viola").tune(17, walks, 0.74)
    main.play("violin").tune(17, "D5e A5 D5 A5 D5 A5 | D5 A5 D5 A5 F5q | D5e Bb5 D5 Bb5 D5 Bb5 | D5 Bb5 D5 Bb5 G5q | E5e Bb5 E5 Bb5 E5 Bb5 | E5 Bb5 E5 Bb5 G5q | D5e A5 D5 A5 D5 A5 | D5 A5 F5 D5 A4q | "
                             "D5e Bb5 D5 Bb5 D5 Bb5 | D5 Bb5 D5 Bb5 F5q | Eb5e Bb5 Eb5 Bb5 Eb5 Bb5 | Eb5 Bb5 Eb5 Bb5 G5q | C#5e A5 C#5 A5 C#5 A5 | C#5 A5 C#5 A5 E5q | D5e A5 F5 D5 A4 D5 | C#5q E5 A5", 0.54)
    main.play("violin").tune(49, "A5e F5 D5 F5 A5q | G5e E5 C#5 E5 A5q | A5e F5 D5 F5 A5q | F5e D5 Bb4 D5 F5q | G5e E5 C5 E5 G5q | E5e C5 A4 C5 E5q | F5e D5 A4 D5 F5 A5 | D6h. | "
                             "C6e A5 F5 A5 C6q | Bb5e G5 D5 G5 Bb5q | A5e F5 C5 F5 A5q | F5e D5 A4 D5 F5q | G5e D5 Bb4 D5 G5q | G5e Eb5 Bb4 Eb5 G5q | E5e C#5 A4 C#5 E5q | G5e E5 C#5 E5 A5q", 0.66)
    main.play("celli").hold(all_, 45, 57, 2, 0.40)
    main.play("great bell").tune(1, "D3h.", 0.5).tune(33, "Bb2h.", 0.44).tune(49, "D3h.", 0.52).tune(65, "D3h.", 0.52)
    main.beat(1, 96, {"frame drum": ["X.....", "X...x."], "bones": ["..x.x.", "..x.xx"], "lid": ["X.....", "......"]}, p.line((1, 0.66), (49, 0.74), (96, 0.86)))

    rage = p.layer("rage")
    hard = p.line((1, 0.74), (48, 0.90), (49, 0.80), (96, 1.0))
    rage.beat(1, 96, {"deep": ["X.....", "......", "X.....", "....x."], "taiko": ["X..x.x", "X.xx.x", "X..x.x", "X.xxxx"], "small taiko": ["..x.x.", "..x.xx"], "snares": ["..x.x.", "..x.x.", "..x.x.", "..xxxx"]}, hard)
    rage.play("trombones").chop(all_, ["Xxx", "Xoo"], 43, 58, 3, 0.58, 0.55)
    rage.play("tuba").rhythm(all_, ["R!..", "5.."], 26, 0.66, 0.8)
    rage.play("horns").tune(17, walks, 0.76).tune(33, turns, 0.66, up=-12).tune(49, irae, 0.86).tune(65, walks, 0.78).tune(81, turns, 0.78, up=-12)
    rage.play("violins short").chop(all_, ".xx", 62, 79, 3, 0.56, 0.5)
    rage.play("violins").tune(33, turns, 0.62).tune(65, fiddles, 0.62).tune(81, turns, 0.72)
    rage.play("xylophone").tune(1, fiddles, 0.44, up=12).tune(65, fiddles, 0.52, up=12)
    rage.play("timpani").rhythm(all_, ["R!..", "5.R"], 38, 0.60, 1.0)
    for bar in range(1, 97, 16):
        rage.hit(bar, 0, "crash", 0.8).rises(bar + 16 if bar < 81 else 97, 0, 6, 0.7)

    last = p.layer("last")
    for bar in (1, 17, 65):
        last.play("choir").hold(p.chords(bar, one), 57, 74, 4, 0.70)
    last.play("choir").hold(b, 57, 74, 4, 0.74).hold(b2, 57, 74, 4, 0.80).tune(49, irae, 0.86, up=12)
    last.play("organ").hold(all_, 50, 69, 4, 0.60).bass(all_, 26, 0.62)
    last.play("trumpets").tune(49, irae, 0.76, up=12).chop(a + a2 + b, ["X-.", "..."], 60, 74, 3, 0.58, 0.8).chop(a3 + b2, ["X-.", "..x"], 60, 74, 3, 0.66, 0.8)
    last.play("violins shiver").hold(all_, 74, 88, 2, p.line((1, 0.50), (96, 0.72)))
    last.play("violas short").rhythm(all_, "R!58585", 50, 0.62, 0.6)
    last.beat(1, 96, {"taiko two": ["x.xxxx", "xxxxxx"], "anvil": ["....x.", "......"], "tom": ["..x.x.", "..xxxx"]}, p.line((1, 0.76), (96, 0.96)))
    return p


@piece
def beast():
    """Something large runs at you, and does not tire."""
    p = Piece("beast", 150, 64, hall=1.6)
    runs, climbs, stamps, raves = "Dm | % | % | Eb/D | Dm | % | Bbm/Db | Eb/D", "Dm | Ebm | Em | Fm | F#m | Gm | G#m | A7", "Dm | % | Bbm | % | Gm | % | Eb | A7", "Dm | Eb/D | Dm | Eb/D | Bbm | Ebm | A7 | %"
    parts = [p.chords(1 + 8 * i, s) for i, s in enumerate((runs, runs, climbs, stamps, runs, climbs, stamps, raves))]
    a, a2, b, c, a3, b2, c2, d = parts
    all_ = sum(parts, [])
    fast = a + a2 + a3 + d
    snarls = "D3q. Eb3e D3h | rh. A2e C3 | D3q. Eb3e D3q F3 | Eb3h. D3q | D3q. Eb3e D3h | rh. A2e C3 | F3q. Eb3e Db3h | Eb3h D3"
    answers = "rw | A4e Ab4 rq A4e Bb4 A4q | rw | G4e Bb4 rq Eb5h | rw | A4e Ab4 rq A4e Bb4 A4q | F5q. Eb5e Db5h | Eb5h G5"

    # 3 + 3 + 3 + 3 + 2 + 2
    gait = ["R!R'R'R!R'R'R!R'R'u!u'u'R!R'd!d'", "R!R'R'R!R'R'8!R'R'5!R'R'u!u'R!R'"]
    main = p.layer("main")
    low = p.line((1, 0.70), (24, 0.82), (25, 0.70), (33, 0.76), (64, 0.88))
    main.play("celli short").rhythm(fast, gait, 38, low, 0.62).rhythm(b + b2, "R!R'R'R!R'R'R!R'R'3!R'R'5!R'3!R'", 38, low, 0.62).rhythm(c + c2, "R!.....R!.....R!.R!.", 38, low, 1.2)
    main.play("basses short").rhythm(all_, "R!..R!..R!..R!..R!.R!.", 26, low, 0.8)
    main.play("violas short").rhythm(fast, "8!R'R'8!R'R'8!R'R'8!R'R'8!R'8!R'", 50, 0.56, 0.6).rhythm(b + b2, "8!R'R'8!R'R'8!R'R'8!R'R'8!R'8!R'", 50, 0.66, 0.6)
    main.play("trombones").tune(1, snarls, 0.62).tune(9, snarls, 0.66).tune(33, snarls, 0.70).chop(c + c2, "X--...X--...X-X-", 38, 55, 3, 0.66, 0.8).chop(d, "X-----..X-----..", 38, 55, 3, 0.70, 0.9)
    main.play("bassoon").tune(1, snarls, 0.60).tune(9, snarls, 0.60).tune(33, snarls, 0.60)
    main.play("violins shiver").hold(b, 69, 84, 2, p.line((17, 0.30), (24, 0.66))).hold(b2, 69, 84, 2, p.line((41, 0.34), (48, 0.72))).hold(d, 69, 84, 2, 0.60)
    main.play("celli").hold(c + c2, 38, 52, 2, 0.60)
    hard = p.line((1, 0.76), (24, 0.92), (25, 0.84), (48, 0.94), (64, 1.0))
    main.beat(1, 24, {"deep": ["X...........x...", "X.....x.....x..."], "taiko": ["X..X..X..X..X.X.", "X..X..X..X..XxXx"]}, hard)
    main.beat(25, 8, {"deep": ["X.....X.....X...", "X.....X.....X.X."], "taiko": ["X.....X.....X.x.", "X.....X.....XxXx"], "stomp": "....X.......X..."}, hard)
    main.beat(33, 16, {"deep": ["X...........x...", "X.....x.....x..."], "taiko": ["X..X..X..X..X.X.", "X..X..X..X..XxXx"]}, hard)
    main.beat(49, 8, {"deep": ["X.....X.....X...", "X.....X.....X.X."], "taiko": ["X.....X.....X.x.", "X.....X.....XxXx"], "stomp": "....X.......X..."}, hard)
    main.beat(57, 8, {"deep": ["X.......X.......", "X...X...X...X..."], "taiko": ["XxxXxxXxxXxxXxXx", "XxxXxxXxxXxxXXXX"]}, hard)

    rage = p.layer("rage")
    rage.play("horns").tune(1, answers, 0.80).tune(9, answers, 0.84).hold(b, 50, 66, 3, p.line((17, 0.54), (24, 0.92))).chop(c + c2, ["X-----X-----X---", "X-----X-----x-x-"], 50, 67, 3, 0.80, 0.9).tune(33, answers, 0.86).hold(b2, 50, 66, 3, p.line((41, 0.58), (48, 0.96))).tune(57, "D5h. C5q | Eb5h. D5q | D5h F5 | G5h Eb5 | F5h Db5 | Gb5h Eb5 | E5w | C#5h E5", 0.90)
    rage.play("trumpets").tune(9, answers, 0.60, up=12).chop(b + b2, "...x..x..x..x.x.", 60, 76, 3, 0.62, 0.6).tune(33, answers, 0.66, up=12).chop(d, "x..x..x..x..x.x.", 60, 76, 3, 0.70, 0.6)
    rage.play("tuba").rhythm(all_, "R!.....R!.....R!...", 26, 0.68, 1.0)
    rage.play("second violins short").rhythm(fast, "T!8'8'T!8'8'V!8'8'T!8'8'T!8'V!8'", 50, 0.60, 0.6).rhythm(b + b2, "T!8'8'T!8'8'V!8'8'T!8'8'T!8'V!8'", 50, 0.70, 0.6)
    rage.play("timpani").rhythm(all_, "R!..R..R!..R..R!.R.", 38, 0.66, 1.0)
    rage.beat(1, 64, {"small taiko": ["..x..x..x..x..x.", "..x..x..x..x.xxx"], "taiko two": ["..xx.xx.xx.xx.x.", ".xx.xx.xx.xx.x.x"], "anvil": ["............X...", "................"], "chain": "......x.........", "snares": ["....x.......x...", "....x.......xxxx"]}, hard)
    for bar in range(1, 65, 8):
        rage.hit(bar, 0, "crash", 0.85).rises(bar + 8, 0, 4, 0.75)

    last = p.layer("last")
    last.play("choir").hold(a + a2, 57, 72, 3, 0.64).hold(b, 57, 76, 4, p.line((17, 0.56), (24, 0.92))).chop(c + c2, ["X-----X-----X---", "X---------------"], 57, 74, 4, 0.84, 0.95).hold(a3, 57, 74, 4, 0.76).hold(b2, 57, 76, 4, p.line((41, 0.62), (48, 0.98))).hold(d, 60, 77, 4, 0.90)
    last.play("violins").tune(1, "A5w | Bb5 | A5 | G5 | A5 | D6 | Db6 | Bb5 | A5 | Bb5 | A5 | G5 | A5 | D6 | Db6 | Eb6", 0.70).tune(25, "F6h. E6q | D6w | Db6h. C6q | Bb5w | D6h. C6q | Bb5h D6 | Eb6w | E6h C#6", 0.78).tune(33, "A5w | Bb5 | A5 | G5 | A5 | D6 | Db6 | Eb6", 0.76).tune(49, "F6h. E6q | D6w | Db6h. C6q | Bb5w | D6h. C6q | Bb5h D6 | Eb6w | E6h C#6", 0.82).tune(57, "D6w | Eb6 | F6 | G6 | F6 | Gb6 | E6 | G6", 0.84)
    last.play("organ").bass(all_, 26, 0.68).hold(c + c2 + d, 50, 67, 4, 0.60)
    last.beat(1, 64, {"tom": ["X..X..X..X..X.X.", "XxxXxxXxxXxxXxXx"], "spade": "....x.......x...", "gong": ["X...............", "................", "................", "................"]}, 0.9)
    return p


@piece
def sexton():
    """He has a machine for it: an anvil, a piston, and a bass that goes down step by step, the way a coffin does."""
    p = Piece("sexton", 98, 40, hall=2.0)
    drives, turns, sinks = "Dm | % | Bbm/Db | Dm | Gm | Dm/F | Eb | A7", "Dm | F | Eb | Dm | Bb | Gm | Eb | A7", "Dm | A/C# | Dm/C | G/B | Bb | Dm/A | Eb/G | A7"
    parts = [p.chords(1 + 8 * i, s) for i, s in enumerate((drives, turns, sinks, drives, sinks))]
    a, b, c, a2, c2 = parts
    all_ = sum(parts, [])
    march = "D4q. D4e D4q A3 | D4q. E4e F4h | F4q. F4e Eb4q Db4 | D4h. A3q | G4q. G4e Bb4q A4 | A4q. F4e D4h | Eb4q. G4e Bb4h | A4h C#4"
    second = "A4q. A4e A4q D4 | C5q. A4e F4h | G4q. G4e Bb4q Eb4 | F4h D4 | Bb4q. Bb4e D5q F4 | G4q. A4e Bb4h | Eb5q. D5e Bb4h | A4h E4"
    laments = "A5h F5 | A5h E5 | A5h D5 | B5h G5 | D6h Bb5 | A5h F5 | G5h Bb5 | C#6h A5"

    main = p.layer("main")
    low = p.line((1, 0.70), (16, 0.80), (17, 0.70), (40, 0.86))
    main.play("celli short").rhythm(a + b + a2, ["R!R'R'R'R!R'R'R'R!R'R'R'u!u'R'R'", "R!R'R'R'R!R'R'R'R!R'5!R'3!R'R'R'"], 38, low, 0.6).rhythm(c + c2, "R!R'5'R'3!R'5'R'R!R'5'R'3!R'5'R'", 38, low, 0.6)
    main.play("basses short").rhythm(all_, "R!...R...R!...R.R.", 26, low, 0.9)
    main.play("trombones").tune(1, march, 0.64, up=-12).hold(c, 43, 57, 3, 0.52).tune(25, march, 0.70, up=-12).hold(c2, 43, 57, 3, 0.60)
    main.play("tuba").bass(all_, 26, 0.56)
    main.play("violas").hold(all_, 50, 65, 3, 0.42)
    main.play("clarinet").tune(9, second, 0.58).tune(17, laments, 0.50, up=-12)
    main.play("viola").tune(33, laments, 0.62, up=-12)
    main.beat(1, 40, {"anvil": ["....X.......X...", "....X.......X.x."], "piston": ["x.x.x.x.x.x.x.x.", "x.x.x.xxx.x.x.xx"], "deep": ["X.......x.......", "X.......x.....x."], "lid": "X.......X.......", "spade": ["............x...", "..............x."], "taiko": ["X.....x.X.......", "X.....x.X...x.x."]}, p.line((1, 0.76), (40, 0.94)))

    rage = p.layer("rage")
    hard = p.line((1, 0.78), (16, 0.90), (17, 0.82), (40, 1.0))
    rage.play("horns").tune(1, march, 0.82).tune(9, second, 0.84).hold(c, 50, 65, 3, 0.70).tune(25, march, 0.88).hold(c2, 50, 65, 3, 0.80)
    rage.play("trumpets").tune(9, second, 0.62).tune(25, march, 0.66, up=12).chop(c + c2, "X-.xX-.xX-.xX-xx", 60, 76, 3, 0.62, 0.6)
    rage.play("second violins short").rhythm(all_, "8!8'V8'T!8'V8'8!8'V8'T!8'V8'", 50, 0.60, 0.6)
    rage.play("violins").tune(17, laments, 0.70).tune(33, laments, 0.76)
    rage.play("timpani").rhythm(all_, "R!...R...R!...R.R.", 38, 0.64, 1.0)
    rage.beat(1, 40, {"taiko": ["X.xxX.x.X.xxX.x.", "X.xxX.x.X.xxXxXx"], "taiko two": "..x...x...x...x.", "snares": ["....X.......X...", "....X..x....X.xx"], "small taiko": ["......x.......xx", "......x...x.xxxx"], "chain": "..x...x...x...x."}, hard)
    for bar in range(1, 41, 8):
        rage.hit(bar, 0, "crash", 0.85).rises(bar + 8, 0, 4, 0.75)

    last = p.layer("last")
    last.play("organ").hold(all_, 50, 69, 4, 0.68).bass(all_, 26, 0.68)
    last.play("choir").tune(1, march, 0.72, up=12).hold(b, 57, 74, 4, 0.76).tune(17, laments, 0.84, up=-12).hold(c, 57, 72, 3, 0.66).tune(25, march, 0.80, up=12).hold(a2, 57, 72, 3, 0.62).tune(33, laments, 0.90, up=-12).hold(c2, 57, 72, 3, 0.74)
    last.play("violins shiver").hold(all_, 74, 88, 2, p.line((1, 0.46), (40, 0.74)))
    last.play("bells").tune(17, "D5w | C#5 | C5 | B4 | Bb4 | A4 | G4 | A4", 0.62).tune(33, "D5w | C#5 | C5 | B4 | Bb4 | A4 | G4 | A4", 0.68)
    last.beat(1, 40, {"tom": ["X.x.X.x.X.x.X.xx", "X.x.X.x.X.xxXxXx"], "gong": ["X...............", "................", "................", "................"], "claps": "....x.......x..."}, 0.9)
    return p


@piece
def clear():
    """A room is cleared: the tune's first four notes, in major for once."""
    p = Piece("clear", 92, 2, goes_on=False, rings=3.4, hall=2.4, loud=-20)
    c = p.chords(1, "D:2 A/C#:1 G/B:1 | D")
    x = p.layer("")
    x.play("horns").tune(1, "F#4q. E4e F#4q D4 | D4w", 0.66).tune(1, "D4q. C#4e C#4q B3 | A3w", 0.56)
    x.play("violins").tune(1, "A4h C#5q D5 | F#5w", p.line((1, 0.34), (2, 0.66), (3, 0.40)))
    x.play("second violins").hold(c, 57, 71, 2, p.line((1, 0.34), (2, 0.56), (3, 0.36)))
    x.play("violas").hold(c, 50, 62, 2, 0.46)
    x.play("celli").hold(c, 38, 50, 1, 0.56)
    x.play("basses").bass(c, 26, 0.50)
    x.play("harp").tune(1, "rh. D4s A4 D5 F#5 | A5s D6 F#6 A6 rh.", 0.46)
    x.hit(2, 0, "deep", 0.55).hit(2, 0, "frame drum", 0.5).rises(2, 0, 2, 0.4)
    return p


@piece
def comes():
    """A boss comes out."""
    p = Piece("comes", 72, 2, goes_on=False, rings=2.6, hall=2.6, loud=-17)
    x = p.layer("")
    x.play("trombones").tune(1, "D2q. D2e Eb2h~ | D2w", 0.90).tune(1, "A2q. A2e Bb2h~ | A2w", 0.84)
    x.play("tuba").tune(1, "D2q. D2e Eb2h~ | D2w", 0.84)
    x.play("horns").tune(1, "rh Eb4h~ | F4q. E4e Ab4h", p.line((1, 0.5), (2, 0.95), (3, 0.8))).tune(1, "rh Bb3h~ | D4q. D4e D4h", p.line((1, 0.5), (2, 0.9), (3, 0.8)))
    x.play("choir").tune(1, "rh D4h~ | D4w", p.line((1, 0.4), (2, 0.9), (3, 0.6))).tune(1, "rh Eb4h~ | F4w", p.line((1, 0.4), (2, 0.9), (3, 0.6))).tune(1, "rh A4h~ | Ab4w", p.line((1, 0.4), (2, 0.9), (3, 0.6)))
    x.play("violins shiver").tune(1, "D6w | Eb6w", p.line((1, 0.2), (2, 0.8), (3, 0.5)))
    x.play("basses shiver").tune(1, "D2w | D2w", 0.7)
    x.beat(1, 1, {"deep": "X..X....X.......", "taiko": "X..X....X...rrrr"}, 1.0).beat(2, 1, {"deep": "X...............", "taiko": "X...............", "anvil": "X..............."}, 1.0)
    x.hit(1, 0, "gong", 0.9).hit(2, 0, "crash", 0.9).rises(2, 0, 2, 0.8)
    return p


@piece
def fallen():
    """... and is dead for good."""
    p = Piece("fallen", 104, 4, goes_on=False, rings=3.6, hall=2.6, loud=-17)
    c = p.chords(1, "Bb | C | D | D")
    x = p.layer("")
    x.play("trumpets").tune(1, "D5q. D5e F5h | E5q. E5e G5h | F#5w~ | F#5h", 0.74)
    x.play("horns").tune(1, "F4q. F4e Bb4h | G4q. G4e C5h | A4q. F#4e A4q D5 | D5w", 0.84)
    x.play("trombones").hold(c, 45, 62, 3, 0.74)
    x.play("tuba").bass(c, 26, 0.70)
    x.play("choir").hold(c, 57, 76, 4, p.line((1, 0.60), (3, 0.86), (5, 0.60)))
    x.play("violins").tune(1, "Bb5w | C6w | D6w~ | D6h", 0.74).tune(1, "D5w | E5 | F#5 | F#5h", 0.66)
    x.play("celli").hold(c, 38, 55, 2, 0.70)
    x.play("basses").bass(c, 26, 0.64)
    x.play("harp").tune(3, "D3s F#3 A3 D4 F#4 A4 D5 F#5 A5 D6 F#6 A6 D7q", 0.56)
    x.play("timpani").tune(1, "Bb2q. Bb2e Bb2h | C3q. C3e C3h | D3q. D3e D3q D3e D3 | D3w", 0.72)
    x.beat(1, 2, {"deep": "X.....x.X.......", "taiko": "X.....x.X...x.x.", "snares": "x.....x.x...xxxx"}, 0.9).beat(3, 1, {"deep": "X.......X.....x.", "taiko": "X.....x.X..xx.xx"}, 0.9).hit(4, 0, "deep", 1.0).hit(4, 0, "taiko", 1.0)
    x.hit(1, 0, "crash", 0.7).hit(3, 0, "crash", 0.95).hit(4, 0, "gong", 0.6).rises(3, 0, 3, 0.8)
    return p


@piece
def over():
    """A run has ended."""
    p = Piece("over", 58, 3, goes_on=False, rings=3.4, hall=2.8, loud=-21)
    c = p.chords(1, "D:2 Gm/D:2 | D/F#:2 Gm:2 | D")
    x = p.layer("")
    x.play("cello").tune(1, "F#3h G3q Bb3 | A3q. G3e G3q F3 | F#3w", 0.66)
    x.play("celli").hold(c, 38, 50, 1, 0.44)
    x.play("basses").bass(c, 26, 0.42)
    x.play("violas").hold(c, 53, 65, 2, 0.44)
    x.play("second violins").hold(c, 60, 72, 2, 0.40)
    x.play("violins").tune(1, "A4h Bb4 | A4h D5~ | D5w", p.line((1, 0.34), (2, 0.50), (4, 0.30)))
    x.play("voices").hold(c, 57, 69, 2, 0.34)
    x.play("harp").tune(3, "D3e A3 D4 F#4 A4 D5 F#5 A5", 0.38)
    x.play("great bell").tune(1, "D3w", 0.40)
    return p


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("names", nargs="*", help="which pieces (none: all)")
    ap.add_argument("--to", default=OUT, help="the folder they go to")
    ap.add_argument("--list", action="store_true", help="only say what there is")
    a = ap.parse_args()
    unknown = [n for n in a.names if n not in PIECES]
    if unknown:
        sys.exit("no such piece: " + ", ".join(unknown))
    for n in a.names or PIECES:
        p = PIECES[n]()
        if a.list:
            print(f"{n:10s} {p.seconds:5.1f} s  {p.bpm:g} a minute  {', '.join(k or 'one' for k in p.layers)}")
            continue
        p.save(a.to)
        print(f"wrote {n}: {p.seconds:.1f} s, {len(p.layers)} layers")


if __name__ == "__main__":
    main()
