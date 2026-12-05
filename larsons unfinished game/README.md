# Larson's unfinished game

Larson's Arcade was built from a copy of
[Larson's Game](https://github.com/Larleeloo/Larsons-Game) (all of it but the
2D sprite sheets). This folder holds everything from that copy that the
arcade does not use: Larson's Game's code and its tests, its assets, its
songs' MIDI and its tools. They were moved here, not deleted, so that the rest
of the repository is the arcade alone.

Nothing in this folder is built, run or tested: the Gradle build reads
`src/` at the top of the repository, and IntelliJ shows this folder as plain
files. The arcade runs exactly as it did before the move. Its tests and a
headless run of every screen checked that.

## How it is laid out

Every file sits where it was in the repository, with `larsons unfinished
game/` in front of its path. `larsons unfinished game/src/main/java/com/larsons/game/world/World.java`
was `src/main/java/com/larsons/game/world/World.java`.

| Here | What it is |
|---|---|
| `src/main/java/com/larsons/game/` | Larson's Game's own code (237 files): the world and its renderer (`world/`), the people and animals (`actor/`, `ambient/`), the buildings, the fighting and the cards (`building/`, `combat/`, `cards/`), the cutscenes and the story (`cutscene/`, `story/`), the levels, Creative Mode and the overworld (`level/`, `editor/`, `overworld/`), the 2D sprites (`sprite/`), its scenes (`scene/`: the menus, the demo, the horde game, the pause menu ...), the colour grading, the importer and the saves (`grade/`, `importer/`, `save/`), its loop (`core/Game`, `Boot`, `LoadingScreen`, `Scene`, `Autopilot`), and the parts of the shared packages only it uses (`audio/WorldSounds`, `AnimationSound`, `SoundEmitter`, `MusicPreview`; `gfx/Images`, `GradeFilter`, `LookFilter`, `RenderTarget`, `TextureArray`; `math/Frustum`, `Pchip`; `ui/FilePicker`, `Pointers`, `PointerArt`, `MenuList`, `CardFace`, `BuffPlates`, `ImportPanel`; `tools/BrassVale`, `Land`, `London`, `PackSprites`, `SampleSprites`). |
| `src/test/java/com/larsons/game/` | Their tests (98 files), with `SpriteArt`, the helper that skipped the sprite-art tests when the sprite sheets were missing. |
| `assets/` | Its assets: `buildings/`, `cards/`, `closeups/`, `closeups_masculine/`, `combat/`, `cutscenes/`, `forge/`, `horde/`, `levels/`, `overworld/`, `scenery/`, `ui/`, `wardrobe_closeups/`, `wardrobe_closeups_masculine/`, and the sounds the arcade never plays (`assets/sounds/`: the weapons, creatures, chests, items, the world, the weather, fishing, the horde, the voices it has no use for, the interface sounds of its inventory, editor, cards, shops and quests, and the twenty medieval songs in `assets/sounds/music/`, which the arcade played until version 0.5.0). |
| `music/` | The twenty medieval songs as MIDI, to open in FL Studio. Their MP3s are in `assets/sounds/music/` here: since version 0.5.0 the arcade plays funky, retro remakes of them instead (its own `music/` and `tools/music/songs.py`). |
| `tools/` | Its Python tools: the card art, the pickups, the horde maps, the overworld, the sprites, the pointers, the inventory's background, the placeholder sounds (`tools/sounds/make_placeholders.py`, which made the arcade's placeholder sounds too) and the songs (`tools/music/`). |

## The files the arcade trimmed

Five of the arcade's own files were Larson's Game's with parts the arcade
does not use. The arcade keeps its part of each, and the whole file, as
Larson's Game had it, is here:

- `src/main/java/com/larsons/game/core/Settings.java`: its walls setting
  (`indoors()`, `outdoors()`) and the inventory's size from `world/Inventory`.
- `src/main/java/com/larsons/game/audio/SoundKeys.java`: the whole sound
  catalogue. The arcade's has only its own sounds: the interface, the
  footsteps, jumps, landings and emotes, and the songs.
- `src/main/java/com/larsons/game/audio/SoundPack.java`: the sound folder's
  README and key list as Larson's Game wrote them. The ones it wrote are
  `assets/sounds/README.md` and `assets/sounds/SOUND_KEYS.txt` here.
- `src/test/java/com/larsons/game/audio/MusicTest.java`: with the main
  menu's song and the music preview.
- `src/test/java/com/larsons/game/gfx/ShaderSourceTest.java`: with the
  world's shaders.

The old `audio/SoundKeysTest.java` is here too. The arcade has a new one that
checks its own sounds.

## Its Gradle tasks

These were in `build.gradle.kts`. They ran code that is now here, so the
build no longer has them:

```kotlin
// The first of the main lands, laid out in code: a level for each destination of the
// Brass Vale's map, written as Creative Mode saves one (and opened there to be changed).
//   ./gradlew makeBrassVale            → assets/levels/<id>/
tasks.register<JavaExec>("makeBrassVale") {
    group = "application"
    description = "Write the Brass Vale's levels into assets/levels"
    mainClass = "com.larsons.game.tools.BrassVale"
    classpath = sourceSets["main"].runtimeClasspath
    jvmArgs("-Djava.awt.headless=true")
    workingDir = projectDir
}

// Old London, a demo level of the city buildings: the Thames and its bridges, the West End, the City,
// the docks - laid out in code as Creative Mode would save it (and opened there to be changed).
//   ./gradlew makeLondon               → assets/levels/london/
//   ./gradlew makeLondon -Pplan        → and build/london-plan.png, the plan from above
tasks.register<JavaExec>("makeLondon") {
    group = "application"
    description = "Write the Old London demo level into assets/levels/london"
    mainClass = "com.larsons.game.tools.London"
    classpath = sourceSets["main"].runtimeClasspath
    jvmArgs("-Djava.awt.headless=true")
    workingDir = projectDir
    args(listOfNotNull("assets/levels", if (project.hasProperty("plan")) "build/london-plan.png" else null))
}

// A stand-in "Blender" sprite set rendered from the fallback puppet — body, a
// cap and the sword on separate held-out layers — for trying the real-sheet
// path and the drag-and-drop importer before the real renders exist.
//   ./gradlew sampleSprites            → build/sample-sprites/ (256 px frames)
//   ./gradlew sampleSprites -Psize=512
tasks.register<JavaExec>("sampleSprites") {
    group = "application"
    description = "Render a sample layered sprite set into build/sample-sprites"
    mainClass = "com.larsons.game.tools.SampleSprites"
    classpath = sourceSets["main"].runtimeClasspath
    jvmArgs("-Djava.awt.headless=true")
    args(layout.buildDirectory.dir("sample-sprites").get().asFile.path,
            (findProperty("size") as String?) ?: "256")
}
```

## Bringing a piece back

Move it back to the same path without the folder's name in front:

```sh
git mv "larsons unfinished game/src/main/java/com/larsons/game/math/Frustum.java" src/main/java/com/larsons/game/math/Frustum.java
```

A class that needs others from here needs them back too, and anything that
uses the walls setting or the whole sound catalogue needs the full
`Settings.java` or `SoundKeys.java` from here in place of the arcade's. The
compiler names what is missing. Then run `./gradlew test` to see that the
arcade still passes.

The Python tools write next to themselves (`tools/music/originals.py` writes
`music/` and `assets/sounds/music/` in this folder). Copy what they make into
the arcade's `assets/`, or give `tools/sounds/make_placeholders.py`
`--out assets/sounds` and the names of the sounds to make.

The whole of Larson's Game, with its sprite sheets, is its own repository:
[Larleeloo/Larsons-Game](https://github.com/Larleeloo/Larsons-Game).
