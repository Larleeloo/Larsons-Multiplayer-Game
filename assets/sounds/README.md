# Sounds

Every sound the arcade makes is a file in this folder, named after
what it is the sound of. MP3 or WAV (also AIFF and AU); MP3 is
read by the game's own decoder, so no codec is needed.

The files here now, but for the music, are **placeholders** from
Larson's Game, made in code by its `tools/sounds/make_placeholders.py`
(kept in `larsons unfinished game/`) - replace any of them with a
real recording of the same name. The prize counter's voice lines
(`player/<body>/voice_*.mp3`, spoken by the Kokoro text-to-speech voices)
and the clown shoes' honk (`player/footstep_clown.mp3`, made in code) are
placeholders too.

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

A held sound (a song) loops for as long as it plays; anything
else plays once as it starts.

`SOUND_KEYS.txt` lists the exact name of every sound in the arcade, by
category.

## Music

`music/` holds the songs - Larson's Game's, for now - each named
after the song (`copper_hearts.mp3`), faded in and out and always
played at exactly its own pitch; the arcade shuffles them. Make a
song as one seamless loop. Each one's MIDI, and the script that
renders it (`tools/music/originals.py`), are in
`larsons unfinished game/`.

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
