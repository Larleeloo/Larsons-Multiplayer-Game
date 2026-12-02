# Larson's Arcade

**A multiplayer lobby in a big retro arcade.** Up to 16 players walk a
neon-lit 3D arcade together - in first person or over the shoulder - chat,
wave, cheer and dance, and change their look at the mirror: hair, clothes,
shoes, hats, glasses and jewellery on a mid-poly feminine or masculine
character. One player hosts from their own computer and everyone else
connects to that address. The arcade cabinets are where the mini-games will
go; for now the room is full of one cabinet model, ready for its art.

Built in Java on OpenGL 3.3, from the engine of
[Larson's Game](https://github.com/Larleeloo/Larsons-Game), with its own
networking, characters and room. The models come from the
[3D-Modeling](https://github.com/Larleeloo/3D-Modeling) repository
(`multiplayer_lobby/`).

<p align="center">
  <img src="docs/arcade/lobby.png" width="49%" alt="The arcade in first person: rows of cabinets, the prize counter, other players with their names over their heads">
  <img src="docs/arcade/third-person.png" width="49%" alt="Over the shoulder: the player's character in front, other players wandering the arcade">
</p>
<p align="center">
  <img src="docs/arcade/launch.png" width="49%" alt="The front screen: Host a lobby, Connect to a host, Host and play">
  <img src="docs/arcade/wardrobe.png" width="49%" alt="The wardrobe: the list of what can be worn on the left, the character in front of the mirror on the right">
</p>
<p align="center">
  <img src="docs/arcade/host.png" width="49%" alt="The host's screen: the players in the lobby, what has happened, the addresses to give out">
  <img src="docs/arcade/emotes.png" width="49%" alt="The emote wheel over the arcade">
</p>

## Contents

- [The game at a glance](#the-game-at-a-glance)
- [Quick start](#quick-start): running it from IntelliJ or the command line
- [Playing](#playing): the front screen, hosting, joining, the lobby, the
  wardrobe, the settings
- [Controls](#controls): keyboard and mouse, Xbox controller
- [Sharing the game](#sharing-the-game): the zip for friends
- [A lobby with no window](#a-lobby-with-no-window): the dedicated server
- [Trying things out](#trying-things-out): bots, and the command line's options
- [The models](#the-models): the characters, the cosmetics, the room, the cabinet
- [How the multiplayer works](#how-the-multiplayer-works)
- [Under the hood](#under-the-hood): drawing, speed, the code, the tests
- [What comes next](#what-comes-next)

---

## The game at a glance

- **Host, connect, or both.** The game opens on a prompt: **Host a lobby**
  (run one on this computer for others to join), **Connect to a host** (join
  someone else's), or **Host and play** (host it and step in). A lobby is
  hosted on the player's own internet address, on a port of four digits that
  the host forwards on their router (TCP and UDP). The host's screen shows who
  is in, their ping, what has happened, and the addresses to give out.
- **The arcade.** A room 30 by 20 metres: 29 arcade cabinets in rows, three
  pinball tables, an air hockey table, a claw machine, a prize counter with its
  shelves of plush, a token machine, a snack machine, a lit dance floor, a mirror
  under a STYLE sign, neon signs (LARSON'S ARCADE, HIGH SCORE, GAME ON, PLAYER
  1, PLAYER 2 ...), posters, a carpet straight out of the nineties, and 24
  lamps. Walk up to a cabinet or a machine and press **E** (or **X**).
- **Moving about.** First person, or over the shoulder (**V** / **Y**).
  Walking, running, sprinting, walking slowly, crouching and jumping, with the
  head bobbing as you walk (it can be turned off) and the view widening a
  little at a sprint.
- **Two characters, one wardrobe.** A feminine and a masculine mid-poly
  character, made from the 3D-Modeling repository's generic models with the
  same skeleton and proportions, so the generic models' animations carry
  over: idle, walk, run, sprint, crouching, jumping, falling, and eight
  emotes. 43 things to
  wear in 12 slots - 9 hairstyles, 4 hats, 4 glasses, earrings, necklaces,
  watches and bangles, 6 tops, 2 undershirts, 4 bottoms, 2 kinds of underwear,
  3 socks and 3 shoes - each in the colours you pick; a face to choose (17 eye
  colours, 3 eyebrows, 3 noses, 3 mouths, 3 ears); and 22 skin colours, 10
  natural tones and 12 of the arcade's own (reds, greens, blues ...).
- **Together.** Names over heads, chat (with what each player says over their
  head for a few seconds), the players list with everyone's ping, and emotes:
  wave, cheer, dance, laugh, talk, cry, anger and surprise, from a wheel or a
  key each.
- **Controllers.** An Xbox controller (or one laid out like it) plays the
  whole game, menus included, with the layout first-person games use. Every
  key and button can be changed.
- **Settings** like Larson's Game's: Display, Gameplay, Sound, Colour and
  Controls, from any screen (**F10**).
- **As close to real time as it gets.** The host runs the lobby 60 times a
  second; your own moves show the moment you make them (the game predicts
  them and corrects quietly if the host disagrees), and everyone else is
  drawn about 30 ms behind the newest news of them, so they move smoothly.
- **A zip to share** (an IntelliJ profile): the game as one jar for Windows,
  macOS and Linux, a launcher to double-click on each, and HOW TO PLAY.txt.
  Friends need Java 21 and nothing else.

---

## Quick start

You need a **JDK 21** (or newer) and a graphics card with **OpenGL 3.3**.

**IntelliJ IDEA**: open the folder. IntelliJ imports the Gradle build, and the
run-configuration dropdown has:

| Profile | What it does |
|---|---|
| **Run Game (GPU)** | The game, on the graphics card (the discrete one on a laptop that has two). |
| **Try the Lobby (bots)** | Straight into a lobby of your own, with five players the game runs. |
| **Run Dedicated Server** | A lobby with no window; type `help` in the Run window for its commands. |
| **Build Game to Share (zip)** | `build/distributions/Larsons-Arcade.zip`, the game to send to friends. |
| **Tests** | The unit tests (no graphics card needed). |

**The command line** does the same:

```sh
./gradlew runGpu                                   # the game
./gradlew runGpu --args="--screen=lobby --bots=5"  # a lobby of your own, with bots
./gradlew runServer                                # a lobby with no window
./gradlew shareZip                                 # the zip to share
./gradlew test                                     # the tests
```

(`gradlew.bat` on Windows.) Settings, the controls, your look and the lobbies
you joined are kept in `config/`; F12 screenshots go to `screenshots/`.

---

## Playing

### The front screen

The arcade loads (a few seconds), then the front screen shows your character
in the arcade behind three choices:

- **Host a lobby**: the lobby runs on this computer and you see the
  **host's screen**: the players in it (name, address, ping, how long they
  have been in, a button to remove one), everything that has happened, the
  addresses players use to reach you, and a line to say something to everyone.
  **Join the lobby** steps you in too.
- **Connect to a host**: type the address and port the host gives you (or
  `address:port` in one). The places you joined before are listed, one click
  away. If the host cannot be reached, the screen says why and what to check.
- **Host and play**: host a lobby and step straight into it. The host's screen
  is in the lobby's menu.

**Your look** opens the wardrobe, **Settings** the settings. Your name is
asked for when you join or host and play, and kept.

### Hosting

The host screen asks for the lobby's **name**, a **welcome message** (the
first thing every player reads), how many players it takes (**2 to 16**) and
the **port**: four digits, 1024 to 9999 (7777 unless you change it). The lobby
listens on that port on every network the computer is on.

- **Players on your network** (the same home Wi-Fi) use your **local address**,
  shown on the host's screen (like 192.168.1.20).
- **Players anywhere else** use your **internet address** (also shown), and
  your router has to send them on to your computer: forward the port, **TCP
  and UDP**, to your computer's local address in the router's settings (usually
  at http://192.168.1.1 or http://192.168.0.1, under "Port forwarding",
  "Virtual server" or "NAT"). That is done once, on the router; the game does
  not change it. If UDP does not get through, the game carries everything over
  TCP by itself, a little less smoothly.
- The first time, Windows asks whether Java may use the network: allow it on
  **Private and Public** networks, or nobody can join. macOS asks whether Java
  may accept incoming connections: allow it.

The lobby stays open while the game that hosts it runs. **Close the lobby**
(on the host's screen, or in the lobby's menu) sends everyone back to their
front screen with a message saying so.

### Joining

**Connect to a host**, the address and port, your name, **Connect**. While it
connects the screen says what is happening (connecting, waiting to be let in);
after a few seconds without an answer it reminds you to check the address, the
port and the host's port forward. If the lobby is full, or the host and you
run different versions of the game, it says so. A name already in the lobby
gets a number after it.

### In the lobby

You appear by the entrance, facing into the room. The top left says where you
are, how many players are in and your ping; the foot of the screen, what to
press. Walk up to something and look at it, and its name and what **E** (or
**X**) does show under the middle of the screen:

- **A cabinet**: its game is coming in a later version.
- **The mirror** by the entrance, under the STYLE sign: the wardrobe.
- **The machines** (the prize counter, the token machine, the snack machine,
  the claw machine, the pinball tables, the air hockey table): there to look at
  for now.

**Chat** (Enter, T or RB): what you type goes to everyone, and shows over your
head for a few seconds as well as in the chat box. The host's messages and the
lobby's news (who joined, who left) show in the arcade's pink.

**Emotes**: hold **Q** (or **LB**) for the wheel, move the mouse (or the right
stick) to one and let go; or press **1 - 8** (the d-pad's four on a
controller). In first person the camera swings round in front for the length
of the emote, so you see it too.

**Who is here**: hold **Tab** (or **View**): everyone's name and ping.

**Look at yourself**: hold **O** or the middle mouse button (or **LT**) and
move the mouse (or the right stick): the camera swings round you, all the way
to the front, while you keep facing where you were. Let go and it comes back.

**The menu** (Esc or Menu): back to the arcade, your look, the settings, the
host's screen (when you host), leave the lobby (or close it, when you host),
quit. The lobby carries on around you while it is open.

### The wardrobe

From the front screen (**Your look**), the lobby's mirror, or the menu. On the
left: your **name**, the **body** (feminine or masculine), then the list of what
can be changed - **skin**, **hair**, **eyes**, **eyebrows**, **nose**,
**mouth**, **ears**, **hat**, **glasses**, **earrings**, **necklace**,
**wrist**, **top**, **undershirt**, **bottoms**, **underwear**, **socks**,
**shoes** - a dot by each one worn. Pick one to see its styles (and
"none") and its colours. On the right, your character in front of the mirror:
drag (or the right stick) to turn it, the mouse wheel (or the triggers) to come
closer. **Surprise me** picks a whole look at random, **Undo changes** puts the
one you came in with back, **Done** keeps it - and everyone in the lobby sees
it at once.

Some colours are shared: the earrings, necklace and wrist take one metal, the
underwear and undershirt one colour, the hair and the brows another.

### Settings

**F10** anywhere, or Settings in the menus. LB / RB (or Ctrl+Tab) change tabs.

| Tab | What is in it |
|---|---|
| **Display** | Windowed, borderless or exclusive full screen; the frame rate (30, 60, 120, 144, uncapped) and vsync; smooth edges (multisampling, off to 8x); the resolution the arcade is drawn at (sharper, full, 3/4, half - the menus stay sharp); the field of view (60 to 110 degrees); the neon glow and how strong; which graphics card is drawing. |
| **Gameplay** | First or third person; mouse sensitivity; controller look speed; invert the up-and-down look; head bob; names over heads; how long chat stays on screen. |
| **Sound** | The master volume, and the music, movement, voices and interface each on its own. |
| **Colour** | Ready-made looks (Arcade, Natural, Vivid, Soft, Bright, Noir), or brightness, contrast, saturation and gamma by hand; filters for red-, green- and blue-weak colour vision. The panel moves aside so the arcade shows the change. |
| **Controls** | Every action's key and controller button, changed by clicking it and pressing the new one. |

---

## Controls

| Action | Keyboard and mouse | Xbox controller |
|---|---|---|
| Move | W A S D | Left stick |
| Look around | Mouse (arrow keys too) | Right stick |
| Sprint | Shift (hold) | Click the left stick |
| Walk slowly | Left Alt (hold) | - |
| Crouch | C or Ctrl (hold) | B (hold) |
| Jump | Space | A |
| Use (a cabinet, a machine, the mirror) | E | X |
| First person / over the shoulder | V | Y |
| Chat | Enter or T | RB (brings up the on-screen keyboard) |
| Emote wheel | Q (hold) | LB (hold), right stick to choose |
| Wave, dance, cheer, laugh | 1, 2, 3, 4 | D-pad up, right, down, left |
| Cry, surprise, anger, talk | 5, 6, 7, 8 | - |
| Who is here | Tab (hold) | View |
| Look at yourself (the camera swings round to the front) | O or middle mouse (hold), mouse to swing | LT (hold), right stick to swing |
| Menu | Esc | Menu |
| Hide the HUD | H | - |
| Settings | F10 | - |
| Full screen | F11 or Alt+Enter | - |
| Screenshot | F12 | - |
| Performance numbers | F8 | - |

In menus the d-pad or the left stick moves between buttons, A presses, B goes
back, and LB / RB change tabs; a text box brings up the on-screen keyboard.
The mouse is captured while you play and freed whenever a menu is up.

---

## Sharing the game

Run the IntelliJ profile **Build Game to Share (zip)** (or `./gradlew
shareZip`). In under a minute the Run window prints where it is:

```
build/distributions/Larsons-Arcade.zip     (about 60 MB)
  Larsons-Arcade/
    larsons-arcade.jar        the game, LWJGL and its natives for Windows, macOS and Linux (x64 and ARM64)
    Play on Windows.bat       double-click to play (checks for Java 21, opens the download page if missing)
    Play on Mac.command
    Play on Linux.sh
    HOW TO PLAY.txt           installing Java, starting, hosting, port forwarding, controls, what to do if ...
    assets/models/            the arcade room, the cabinet, the two characters
    assets/sounds/            the sounds and the music
```

Upload it to Google Drive, OneDrive or Dropbox and send the link. Friends need
**Java 21** and nothing else - no IDE. The jar relaunches itself once with the
game's settings for Java (memory, the collector, the graphics card), in its own
folder, and keeps what it prints in `logs/latest.log` for sending feedback; a
freeze or a crash leaves a report in `logs/` too.

---

## A lobby with no window

For a computer left running (no graphics card needed): the IntelliJ profile
**Run Dedicated Server**, `./gradlew runServer`, or from the shared zip:

```sh
java -jar larsons-arcade.jar --server
java -jar larsons-arcade.jar --server --port=7777 --name="Friday Night" --welcome="Hi all" --max=8
./gradlew runServer --args="--port=7777 --max=8"
```

Without options it takes the port, name, welcome message and size the game's
host screen saved last (`config/lobby.json`). It reads the same room from
`assets/models/arcade_room.glb`, prints the addresses players use and keeps a
log on the console. Its commands: `players` (who is in: id, name, address,
ping), `say <text>`, `kick <id> [why]`, `stop`.

---

## Trying things out

**Bots** are players the game runs, for trying a lobby out alone: they join
like anyone (a lobby lets in only four at once from one address, so they come
one after another), in a look picked at random, then wander the arcade -
walking to a spot, standing a while, now and then waving, dancing, hopping or
saying something.

The command line's options (after `--args=` with Gradle, or after the jar):

| Option | What it does |
|---|---|
| `--screen=launch\|host\|join\|server\|lobby\|wardrobe` | The screen to start on: `lobby` hosts and joins at once, `server` hosts and shows the host's screen. |
| `--bots=N` | With `lobby` or `server`: N players run by the game (up to 15). |
| `--port=7777` | The port to host on. |
| `--join=host:port` | With `lobby`: join that lobby instead of hosting. |
| `--name=...`, `--look=...` | The player's name and look (as the wardrobe saves them). |
| `--view=first\|third` | The view, for this run. |
| `--open=pause\|chat\|wheel\|players\|settings[:tab]` | A menu open from the start. |
| `--open=orbit\|crouch\|down` | In the lobby: the camera swung round to the front (looking at yourself), crouching, or looking down at your feet; several joined by `+` (`--open=crouch+down`). |
| `--camera=x,y,z,yaw,pitch` | The camera put there (metres and degrees), the arcade carrying on. |
| `--shot=file.png --frames=N` | A picture after N frames, then close (how this README's pictures were taken). |

---

## The models

Everything 3D comes from the **3D-Modeling** repository's `multiplayer_lobby/`
folder, made by scripts run in Blender (5.2, or Blender as a Python module):

| File (in `assets/models/`) | Made by | What it is |
|---|---|---|
| `lobby_feminine.glb`, `lobby_masculine.glb` | `lobby_characters.py` | The two characters: about 120,000 triangles each **with the whole wardrobe** - a player wears a small part of it, and only that is drawn. |
| `arcade_room.glb` | `arcade_room.py` | The room, its decorations, lamps and markers. |
| `arcade_cabinet.glb` | `arcade_room.py` | The one cabinet, drawn wherever the room marks one. |

Each is also saved there as a `.blend`, to open and change in Blender. After
running a script again, copy its `.glb` from `multiplayer_lobby/export/` into
`assets/models/`; the tests check that the characters still have every part
and animation the game uses.

To look at the characters up close, the **model sheet** draws a grid of them
as the game does, each in a look, a pose and a framing of its own, into one
picture (it needs a display; `xvfb-run` gives it one on a server):

```
java -cp <the game's classpath> com.larsons.game.tools.ModelSheet spec=sheet.txt out=sheet.png [models=dir] [cols=6] [tile=320x420]
```

Each line of the spec is one picture: `body | look | clip@seconds (or rest) | turn in degrees | framing | label`,
where the look is the wardrobe's (`shirt=tee;pants=jeans;shoes=boots;shoes.color=7a5232`, with `hide=<part>`
to leave a part out and see what is under it) and the framing is `full`, `upper`, `crotch`, `feet`,
`lfoot`, `rfoot` or `eyes`. `models=` points it at freshly built `.glb` files instead of `assets/models/`.

**The characters** are mid-poly versions of the generic feminine and masculine
models: the same skeleton (Mixamo's bone names), proportions and UVs, the
body's skin at about half its triangles, cut into regions (head, chest, belly,
hips, arms, legs, feet ...) so that clothes can hide what they cover. Their 16
animations are made on that skeleton with the generic models' own animation
machinery: the idle, the fall, the talk, the laugh, surprise, cry and anger
are the generic models' own actions, carried over; the walk, run, sprint,
crouch and jump are their gaits made again with the hands empty (Larson's
Game's hold a sword and shield); the wave, the cheer and the dance are new.
Every wardrobe item is a part of
the model named `<slot>_<style>` (`shirt_tee`, `hat_beanie` ...), skinned to the
same skeleton, and says which regions it covers; the game shows the worn parts
and the skin nothing covers, and tints each with the player's colours (the
textures are neutral for that).

**The cabinet** is one model the room repeats: a cabinet's side art and its
screen are two textures (`arcade_cabinet_art.png`, `arcade_cabinet_screen.png`
in `multiplayer_lobby/textures/`), and `cabinet_template.png` beside them shows
where each part of the cabinet falls on them, to paint over. Painted art is
kept when the script runs again (`--new-art` makes new placeholder art).

**The room** marks what the game needs with empties the game reads: `COL_*`
(a solid box), `SPAWN_*` (where a player appears, and which way they face),
`CABINET_*` (where a cabinet stands), `USE_*` (something to use, with its kind,
label, reach and facing), and its lamps. The host sends the room's boxes to
every player as they join, so the movement is the same on every computer
whatever its copy of the model says.

---

## How the multiplayer works

- **One port, two channels.** A host listens on one port number for **TCP**
  and **UDP**. Joining, leaving, chat and changes of look go over TCP (they
  must arrive, in order); the players' inputs and the host's snapshots of
  where everyone is go over UDP, 60 times a second, where a lost packet is
  simply replaced by the next one. If UDP does not get through (a router that
  forwards only TCP), both sides fall back to the TCP connection by
  themselves.
- **The host decides.** The host runs every player's inputs through the same
  movement code the players have (`lobby/Move`: walking, running, sprinting,
  crouching, jumping, steps, the room's boxes) on one thread, 60 ticks a
  second, never more than one input a tick on average (so nobody moves faster
  by sending faster), and sends every player a snapshot of everyone.
- **Your moves don't wait.** Each player plays their own inputs at once on
  their own copy, checks it against every snapshot, and replays what the host
  has not seen yet when they differ - smoothly, so a correction is not a jump
  (`lobby/Predictor`).
- **Everyone else moves smoothly.** Other players are drawn a little in the
  past, between two snapshots: one snapshot's time plus twice the jitter the
  line shows, about 30 ms on a good line (`lobby/Interpolator`).
- **Looks travel as one line** of text (`body=feminine;hair=bob;hair.color=...`),
  checked against the catalogue on arrival, so nobody can make another player
  draw something that is not in the wardrobe.
- **Kind refusals.** A full lobby or a different version of the game is said
  in words, a name already taken gets a number, a player who floods the host
  is let go, and strays on the port are ignored (every message starts with the
  game's own four bytes).

The networking is in `net/` (`Server`, `Client`, `Session`, `Protocol`,
`Wire`, `Link`, `Addresses`), the rules both sides share in `lobby/`. The
tests run a host and players on real sockets on the test machine.

---

## Under the hood

- **Drawing.** OpenGL 3.3 core through LWJGL: glTF models with skeletal
  animation (blended between clips, skinned on the graphics card), up to 32
  lamps lighting each frame, sky-and-ground fill light, fog, the neon's bloom,
  multisampling, and the arcade drawn into a picture of its own (at the
  resolution the settings say) and then fitted to the window with the colour
  settings, the menus drawn sharp over it. Only what the camera sees is drawn.
- **Speed.** Models load on two threads behind the loading screen and go to
  the graphics card one a frame. The frame pacer holds the chosen frame rate
  (or vsync) evenly, the collector (ZGC) never stops a frame for more than a
  fraction of a millisecond, and a hang or crash writes a report of what the
  game was doing (`logs/`).
- **The code.** The arcade is `mp/` (the loop and its screens: `Arcade`,
  `LaunchScreen`, `HostScreen`, `JoinScreen`, `ConnectingScreen`,
  `ServerScreen`, `LobbyScreen`, `WardrobeScreen`, `ArcadeSettings`; the
  characters and their clothes: `Avatar`, `Cosmetics`, `Crowd`; the room:
  `Stage`, `RoomLayout`, `Assets`; `Bot`, `DedicatedServer`), the networking is
  `net/`, the rules both sides share `lobby/`, the 3D renderer `g3d/`. The
  window, input (keyboard, mouse, controllers, the rebindable controls),
  interface, sound and settings are Larson's Game's, with the arcade's look
  (neon) and actions added. The rest of Larson's Game's code is here too, as it
  was copied - the engine the mini-games can draw on - but the arcade does not
  run it.
- **The tests.** `./gradlew test`: 877 tests, the arcade's among them - the
  host and players over real sockets (joining, moving, chat, a change of
  clothes, a full lobby, another version, the same name twice, closing the
  lobby, removing a player), the movement and prediction, the room read
  from its model (spawns in the open, every cabinet playable, the lamps the
  renderer can light), the characters' models against the wardrobe (every part
  and animation there, every shoe following its own foot), the settings file,
  the camera's collision with the walls, and bots joining a real lobby. The
  tests of Larson's Game's 2D sprite art are skipped, as its sprite sheets were
  left out of this repository.

---

## What comes next

- **The mini-games**: walk up to a cabinet, press E, and play - alone or
  against the others in the lobby.
- **Each cabinet its own art**, painted on the template.
- **Arcade music**: the music is still Larson's Game's for now.
- Tokens and tickets for the prize counter, and the machines working.
