# Sounds

Every sound the arcade makes is a file in this folder, named after
what it is the sound of. MP3 or WAV (also AIFF and AU); MP3 is
read by the game's own decoder, so no codec is needed.

The files here now, but for the music, are **placeholders** from
Larson's Game, made in code by its `tools/sounds/make_placeholders.py`
(kept in `larsons unfinished game/`) - replace any of them with a
real recording of the same name. The prize counter's voice lines
(`player/<body>/voice_*.mp3`, spoken by the Kokoro text-to-speech voices),
the clown shoes' honk (`player/footstep_clown.mp3`, made in code), the
air hockey table's puck and goals (`air_hockey/`, made in code by
`tools/sounds/air_hockey.py`), the claw machine's motors, claw and
prizes (`claw_machine/`, made in code by `tools/sounds/claw_machine.py`)
and the pinball tables' flippers, bumpers and tunes (`pinball/`, made in
code by `tools/sounds/pinball.py`) are placeholders too. The
sounds of Stay Buried (`looter_shooter/`) are made in code as well
(`tools/sounds/looter_shooter.py` and `looter_monsters.py`), but as
they are meant to stay.

## Naming

Each folder is an object, and each file is named after the
action it plays on:

    player/footstep_stone.mp3         a footstep (each foot, as it comes down)
    player/jump.mp3                   a jump leaving the ground
    player/land.mp3                   landing
    player/feminine/emote_laugh.mp3   her laugh (the laugh emote)
    player/masculine/emote_cry.mp3    his cry (the sad emote)
    music/copper_hearts.mp3           the song "Copper Hearts" (held)
    ui/click.mp3                      any button clicked

A file in a body's own folder is that body's alone and comes
first; one folder up covers both: `player/masculine/land.mp3` is
his landing, `player/land.mp3` both bodies'.

There may be several takes of a sound, which are the same thing
recorded again: `looter_shooter/step_stone.mp3`, `step_stone_2.mp3`,
`step_stone_3.mp3` and so on. Each time one of them is heard, never
the same one twice running.

A held sound (a song, a fire) plays for as long as it is wanted;
anything else plays once as it starts.

`SOUND_KEYS.txt` lists the exact name of every sound in the arcade, by
category.

## Music

`music/` holds the arcade's twenty songs - funky, retro remakes of
Larson's Game's tunes - each named after the song
(`copper_hearts.mp3`). The lobby shuffles them, each once through,
faded in and out and always at exactly its own pitch. Each one is
a MIDI file in the repository's `music/` folder, made into its MP3
by `tools/music/songs.py`; the medieval versions are kept in
`larsons unfinished game/`.

Stay Buried has an orchestra instead
(`looter_shooter/score_*.mp3`): each of its pieces is several
files of the same length, which are played in step, and more
of them are heard the worse a fight gets. They are made by
`tools/music/looter_shooter.py`; whose instruments they are is
written down in `music/README.md`.

## The jukebox

Any MP3 dropped into `jukebox/` (or a folder inside it, or straight
into this folder) is a song on the lobby's jukebox, called exactly
what its file is called: `song.mp3` is listed as "song.mp3". The
arcade's own twenty are on it too. Putting a song in the queue
costs a token, and so does skipping the one playing.

Each player hears a song from their own copy of the game, so give
everyone the same songs: `./gradlew shareZip` packs this whole
folder, the jukebox's songs with it. A song someone's copy does
not have is marked so on their jukebox, and they hear the lobby's
music instead. The jukebox plays every song about as loud as the
arcade's own, and reads its folder again whenever someone walks
up to it, so a song dropped in while the game runs shows up.

## Fresh pitch

Every sound plays at a slightly different pitch each time - the
trick Minecraft uses so a run of footsteps never sounds like a
stuck record. The spread is `pitchVariation` in `soundpack.json`
(0.08 = plus or minus 8%); set it to 0 to play every sound
exactly as recorded.

## Settings

`soundpack.json` holds the volume and pitch the whole pack plays at, and an
`overrides` block for single sounds:

    "overrides": {
      "ui/click":             { "volume": 0.4 },
      "player/feminine/land": { "pitch": 1.1, "varyPitch": false }
    }

Each kind's volume, and the master volume, are in Settings →
Sound. The game picks up new files here the next time it starts.
