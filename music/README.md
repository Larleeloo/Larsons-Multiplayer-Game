# Music

The arcade's twenty songs as MIDI files, to open, play with and rearrange in
FL Studio (or any DAW). They are funky, retro remakes of the twenty songs
Larson's Game had: the same tunes and chords, now played by a disco, funk,
soul or synth band from the seventies and eighties. Each one is shaped like a
pop song (an intro, verses, a chorus that comes back bigger, a break) and
ends with a held last chord rather than looping. Made for this game and not
for sale.

The arcade plays them as MP3s, made from these files: `assets/sounds/music/`
has one for each. The lobby plays them shuffled, and the jukebox has them all.

| File | Song | Key, tempo, length | How it goes |
|---|---|---|---|
| `lanterns_over_brasswick.mid` | Lanterns Over Brasswick, a disco anthem | D major, 118 bpm, 2:02 | four on the floor, chicken-scratch guitar, a Rhodes and a string section; the alto sax sings the tune, the trumpet takes the second verse |
| `the_millers_daughter.mid` | The Miller's Daughter, a soul-jazz waltz | G major in 3/4, 132 bpm, 1:16 | brushes and an upright bass, the flute and the alto sax trading the tune, the vibraphone on the bridge |
| `copper_hearts.mid` | Copper Hearts, a slow jam | A minor, 76 bpm, 2:06 | a fretless bass under the Rhodes and slow strings, the alto sax singing |
| `clockwork_heart.mid` | Clockwork Heart, an electro-funk dance | E minor, 118 bpm, 1:47 | a drum machine, a square-wave riff alone at the start, a saw lead's verse and synth brass in the chorus |
| `ride_out_at_dawn.mid` | Ride Out at Dawn, an Italo-disco gallop | B minor, 136 bpm, 1:40 | an octave-jumping synth bass at a gallop, an arpeggio, the saw lead, synth brass on the second verse |
| `moonlit_market.mid` | Moonlit Market, a sly clavinet funk | F major, 100 bpm, 2:07 | slap bass, the clavinet and the guitar locked together, the tenor sax, the trumpet in the chorus, a clavinet break |
| `ember_and_ash.mid` | Ember and Ash, a soul ballad | C minor, 70 bpm, 2:17 | the Rhodes and the strings, a soprano sax over a slow beat |
| `tavern_lights.mid` | Tavern Lights, a disco singalong | C major, 124 bpm, 1:32 | the trumpet's verse, horn stabs, and a choir singing the last chorus |
| `the_long_road_home.mid` | The Long Road Home, a laid-back soul groove | G major, 92 bpm, 1:44 | a clean guitar and the Rhodes, the harmonica and the alto sax |
| `sky_portals.mid` | Sky Portals, a space-funk march | D minor, 106 bpm, 1:50 | a synth bass, the clavinet, synth strings and a choir, a saw lead and synth brass |
| `starlit_courtyard.mid` | Starlit Courtyard, a jazz-funk lullaby | E flat major, 74 bpm, 2:09 | brushes, the flute and the vibraphone over the Rhodes and a warm pad |
| `iron_and_ivy.mid` | Iron and Ivy, a chiptune funk chase | E major, 160 bpm, 1:25 | square waves flat out: a chiptune lead, an arpeggio and a bouncing bass |
| `dancing_on_the_drawbridge.mid` | Dancing on the Drawbridge, a string-section disco romp | A minor, 120 bpm, 1:46 | four on the floor, the strings playing the chorus up high, synth brass on the verse |
| `golden_fields.mid` | Golden Fields, a sunny seventies groove | A major, 92 bpm, 1:44 | an easy groove, the flute and the vibraphone |
| `the_crystal_cave.mid` | The Crystal Cave, a spy-film mystery | F sharp minor, 96 bpm, 1:42 | a prowling bass, the organ and the vibraphone, a muted trumpet and the flute |
| `two_candles.mid` | Two Candles, a doo-wop love song | B flat major, 72 bpm, 2:13 | a piano in triplets, a choir's "ooh", the tenor sax |
| `steam_and_sails.mid` | Steam and Sails, a hand-clap stomp | D minor, 104 bpm, 1:50 | hand claps and a tambourine, the organ off the beat, the trumpet, a choir for the last chorus |
| `heroes_of_the_hollow.mid` | Heroes of the Hollow, an eighties funk anthem | E major, 116 bpm, 1:39 | big drums, synth brass and a choir for the last chorus |
| `feather_and_flame.mid` | Feather and Flame, a bouncy synth-funk | G minor, 122 bpm, 1:36 | a drum machine, a square lead, a glockenspiel break |
| `farewell_fair_moon.mid` | Farewell, Fair Moon, a late-night slow jam | F major, 74 bpm, 2:09 | the flute and the tenor sax, slow, to close the night |

Each file has markers naming its sections (Intro, Verse, Chorus ...), in the
order the song's plan in `tools/music/songs.py` lists them.

## The band

One track per part, each on its own MIDI channel with a General MIDI sound
(and the GS variations of them: the slap bass, the synth brass, the TR-808
kit): the bass, the drums, the rhythm guitar, the keys (Rhodes, piano,
clavinet, organ), the horns, the strings, the synths, and the lead, which
plays the tune. Not every song has every one. Swap in better instruments in
FL Studio: the notes stay the same.

## Making them again

`tools/music/songs.py` writes these files and their MP3s. It needs Python 3
with `mido` and `numpy`, FluidSynth, the FluidR3 GM SoundFont and ffmpeg (on
Ubuntu: `pip install mido numpy` and `apt install fluidsynth fluid-soundfont-gm
ffmpeg`):

```sh
python3 tools/music/songs.py                # all twenty: music/*.mid and assets/sounds/music/*.mp3
python3 tools/music/songs.py moonlit_market # one song
python3 tools/music/songs.py --midi         # the MIDI files alone
python3 tools/music/songs.py --list         # each song's key, tempo and length
```

Each MP3 is mastered to the same loudness (-21 LUFS, peaks under -3 dB),
so the songs sit at one level in the lobby and on the jukebox.

The medieval versions, and their MIDI files, are in `larsons unfinished
game/` (its `music/` and `assets/sounds/music/`).

## The looter-shooter's orchestra

The looter-shooter has music of its own, in `assets/sounds/looter_shooter/`
(`score_*.mp3`): an orchestra with a choir, big drums, and coffin lids, bones,
spades and chains among the drums. Each piece is several files of the same
length, its layers, and the game plays them in step (`audio/Score`): how loud
each of them is goes by what happens in the room (`mp/ShooterMusic`), so a
fight does not start another song - more of the orchestra joins in, and leaves
again. The twenty songs above and the jukebox are not heard in there.

| Piece | Where | Tempo, length | Layers |
|---|---|---|---|
| `gate` | the gatehouse | 66 bpm, 1:27 | what always plays, a tune while it is quiet, a beat once somebody waits at the door |
| `stone` | crypts and catacombs | 112 bpm, 1:43 | what always plays, a tune while it is quiet, the beat, the drums, the brass and the choir |
| `water` | chapels and flooded tombs | 72 bpm, 1:47 | the same five |
| `sky` | graveyards and ruins | 138 bpm, 1:37 | the same five |
| `swamp` | the swamp | 84 bpm, 1:31 | the same five |
| `reaper` | the Pale Reaper, a waltz | 172 bpm in 3/4, 1:40 | what always plays, more once it is hurt, all of it for its last quarter |
| `beast` | the Barrow Beast | 150 bpm, 1:42 | the same three |
| `sexton` | the Iron Sexton | 98 bpm, 1:38 | the same three |
| `clear`, `comes`, `fallen`, `over` | a room is cleared, a boss appears, a boss has fallen, the run is over | 5 to 12 seconds | one |

All of it is in D, as the game's own bells are, and one tune goes through it:
it begins with the first four notes of the Dies irae, which has been sung over
the dead for eight hundred years, and then goes its own way.

`tools/music/looter_shooter.py` writes them, note by note, and
`tools/music/orchestra.py` is who plays them: where each section sits, how
loudly it plays, the drums (made in code) and the hall. They need what the
songs need, and the MuseScore General SoundFont (on Ubuntu:
`apt install musescore-general-soundfont-lossless`):

```sh
python3 tools/music/looter_shooter.py               # all of it, about ten minutes
python3 tools/music/looter_shooter.py stone reaper  # two of the pieces
python3 tools/music/looter_shooter.py --list
```

The instruments are those of the **MuseScore General SoundFont** (MIT license):
adaptation for MuseScore General © 2018-2021 S. Christian Collins, Fluid (R3)
Mono © 2014-2017 Michael Cowgill, Fluid (R3) GM © 2000-2002, 2008 Frank Wen;
its ensemble strings are from Versilian Studios' VSCO 2 Community Edition (CC0).
