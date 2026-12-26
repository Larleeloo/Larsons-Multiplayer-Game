# Larson's Arcade

**A multiplayer lobby in a big retro arcade.** Up to 16 players walk a
neon-lit 3D arcade together - in first person or over the shoulder - chat,
wave, cheer and dance, and change their look at the mirror: the face (eyes,
brows, nose, mouth, ears, chin and facial hair), hair, clothes, shoes, hats,
glasses and jewellery on Larson's v2 feminine or masculine character. One player hosts from their own computer and everyone else
connects to that address. Every lobby keeps its own **accounts** (a name and
a six-digit PIN) with each player's **tokens, tickets and prizes**: tokens
come every day, and are wagered at the cabinets, whose rounds pay out by
place; tickets unlock cosmetics at the **prize counter** - pets that follow
you round, nameplates, clothes, emotes, voice lines and whole rooms of your
own. The arcade's **air hockey** table is played two at a time, for a wager
if they like, while everyone standing round it watches, and its **skill
crane** gives you twenty seconds a play to steer the claw over a pit of plush:
whatever it carries down the chute is yours, in tickets and a prize. Its three
**pinball** tables play a whole game of three balls for 5 tokens - flippers,
bumpers, a lock, two-ball multiball and its jackpot - paid in tickets by the
score, each table keeping its five best. Through a doorway by the prize counter is a grand **casino**, where the
poker tables deal **Texas hold'em** for up to nine players a table, the
**roulette** wheels spin for five, the 32 **slot machines** pay on five
lines and the **blackjack** tables deal to seven, all bet in tokens - its
craps tables and big wheels still waiting for their games. And **cabinet 3**
has a game of its own: **Stay Buried**, a looter-shooter for one to sixteen
players through tombs, ruins and graveyards full of the dead. Clear a room,
choose a door, and send home what you want to keep before you all go down:
there is no last room. The other cabinets' own games come later; for now each
runs the same stand-in, Lucky Draw, so the wagers can be played for real.

Built in Java on OpenGL 3.3, from the engine of
[Larson's Game](https://github.com/Larleeloo/Larsons-Game), with its own
networking, characters and room. The models come from the
[3D-Modeling](https://github.com/Larleeloo/3D-Modeling) repository
(`multiplayer_lobby/`).

<p align="center">
  <img src="docs/arcade/lobby.png" width="49%" alt="The arcade in first person: rows of cabinets, the casino's doorway, the prize counter, other players with their names over their heads, one of them asking who is up for air hockey">
  <img src="docs/arcade/third-person.png" width="49%" alt="Over the shoulder: the player's character in front, in a flannel shirt and jeans, other players wandering the arcade">
</p>
<p align="center">
  <img src="docs/arcade/launch.png" width="49%" alt="The front screen: Host a lobby, Connect to a host, Host and play, and below them Stay Buried's lit sign, which leads to that game">
  <img src="docs/arcade/wardrobe.png" width="49%" alt="The wardrobe at Top: the list of what can be changed, the tops and their colours on the left, Original first, the character in a flannel shirt, cargo pants and boots before the lit mirror on the right">
</p>
<p align="center">
  <img src="docs/arcade/host.png" width="49%" alt="The host's screen: the players in the lobby with their tokens and Give, Remove and Ban, what has happened, the addresses to give out">
  <img src="docs/arcade/emotes.png" width="49%" alt="The emote wheel over the arcade">
</p>
<p align="center">
  <img src="docs/arcade/casino-door.png" width="49%" alt="Over the shoulder, walking up to the casino's doorway by the prize counter: through the door frame, the casino's red carpet, chandelier and cashier's cage">
  <img src="docs/arcade/casino.png" width="49%" alt="Inside the casino: the red carpet to the domed middle under the great chandelier, tables to either side, the cashier's cage between the two big wheels at the back">
</p>
<p align="center">
  <img src="docs/arcade/poker.png" width="49%" alt="Your turn at a Texas hold'em table after the flop: the flop large in the middle under the pot, your two cards (the ace of spades and the double-headed jack of hearts) large in your hand at the bottom with what you have so far, the other players' badges over their heads and at the sides of the screen, and the betting tray: the clock, Need more time, the quick amounts, the slider, and Fold, Check and Bet 2">
  <img src="docs/arcade/poker-table.png" width="49%" alt="A poker table from across the room at the end of a hand: seven players sitting in its armchairs, their hands on the rail, the cards on the felt, their names over their heads">
</p>
<p align="center">
  <img src="docs/arcade/roulette.png" width="49%" alt="Betting at a roulette table: the felt's layout large at the bottom left with everyone's chips on it in their stools' colours, the corner under the pointer lit with what it pays, the other players' badges and their bets popping up at the side of the screen, and the betting tray: the clock, Need more time, the chips to bet with, Undo, Clear, Same again, Double and Done betting">
  <img src="docs/arcade/roulette-spin.png" width="49%" alt="The spin at a roulette table: the wheel large at the bottom right, the ball settled in its pocket and the number large in the middle of the wheel with its colour, odd or even and high or low, the dolly on the number on the layout, the other players' badges in a row under the table's name saying what each won or lost, the last numbers along the top">
</p>
<p align="center">
  <img src="docs/arcade/slots.png" width="49%" alt="Sitting at a 777 slot machine after a win: three bars on the middle line and a cherry at the left of lines 3 and 5, each winning line drawn through its symbols from its numbered tab to the other in its own colour with what it won at its end, WIN 36 under the window, and the machine's deck along the foot: the TOKENS, BET and WIN meters, the line bet, the five lines, Max bet, Stop auto, Pays and the big Stop button">
  <img src="docs/arcade/slots-bank.png" width="49%" alt="A bank of four slot machines in the casino - 777, Jackpot, Diamonds and Lucky Stars - with three players on their stools, the reels turning behind the glass">
</p>
<p align="center">
  <img src="docs/arcade/air-hockey.png" width="49%" alt="Playing air hockey from the red end: the player's hand on the red mallet, the puck beside it, the player at the blue end leaning over their mallet up the table, the score 4 to 4 along the top of the screen and the table's plaque with Step back at the top right">
  <img src="docs/arcade/air-hockey-watch.png" width="49%" alt="Watching a game of air hockey from the table's side: both players leaning over their ends, a hand on each mallet and the other on the rail, the puck between them, a bot watching from the far side, the score 3 to 2 at the top of the screen with each player's name on their side, the bots' cheers in the chat">
</p>
<p align="center">
  <img src="docs/arcade/claw-machine.png" width="49%" alt="Playing the skill crane, looking in through its glass: the claw carrying a puppy back up over the pit of plush - teddy bears, puppies, kittens, bunnies, narwhals, snails, tigers, space aliens and the golden bear - toward the chute's fence at the front left, Got the puppy! Hang on... at the top of the screen, the machine's plaque with Step back at the top right and what to press along the foot">
  <img src="docs/arcade/claw-machine-win.png" width="49%" alt="A win at the skill crane: the claw open over the chute, You won! A Puppy plush, +100 tickets, +1 prize in the middle of the screen, and the host's note along the foot: You won a Puppy plush from Skill crane: 100 tickets and a prize!">
</p>
<p align="center">
  <img src="docs/arcade/pinball.png" width="49%" alt="Playing Neon Nights in first person: the playfield down from its foot, its pink and purple sunset under the three pop bumpers, the ball by the right inlane, both flippers at the foot, the hands on the cabinet's sides, the score 18,200 and Ball 1 of 3 with its bonus at the top of the screen, the table's plaque with Step back at the top right, the flipper, plunger and nudge keys along the foot, Star Voyager beside it">
  <img src="docs/arcade/pinball-tables.png" width="49%" alt="A player at Neon Nights seen from the arcade's floor, their hands on the cabinet, a bot in headphones watching over their shoulder and another standing by, the backbox lit with the score 38100 and ball 3, Star Voyager and Hot Rod beside it">
</p>
<p align="center">
  <img src="docs/arcade/blackjack.png" width="49%" alt="Your turn at a blackjack table, from the middle stool: the dealer's nine and the card face down large at the top, your ace and seven large at the bottom with Soft 18 and your bet of 10, the four other players' badges on the felt with their totals and Stands on 17 popping up beside one, everyone's cards and chips on the felt, and the tray: the clock, More time, Hit, Stand, Double +10 and Split">
  <img src="docs/arcade/blackjack-table.png" width="49%" alt="A blackjack table from behind the dealer while the dealer draws: five players on its stools leaning on the rail, their cards and chips on the felt in front of them, the dealer's cards by the chip rack, the shoe and the discard holder, two stools free">
</p>
<p align="center">
  <img src="docs/arcade/looter-shooter-flooded.jpg" width="49%" alt="A flooded tomb in Stay Buried, an SMG that glows light blue in hand and fires lightning at a ghost: brick vaults on round columns that stand in dark water, a boat, one zombie on fire that is mirrored in it and one turned to ice, moonlight falling through a hole in the vault, and along the foot of the screen what you carry and the four kinds of ammo">
  <img src="docs/arcade/looter-shooter-graveyard.jpg" width="49%" alt="Stay Buried's graveyard at night, an SMG that glows turquoise in hand: a mummy, a bloated corpse with fire in the cracks of its belly, the gravedigger with his shovel and a lantern at his belt, and a zombie come up the path between the graves, a ghost and a spectre hold balls of cold light behind them, a banshee screams, a rocket launcher lies on the path to be picked up, and beyond the graves stand church towers and ruins against the clouds">
</p>

## Contents

- [The game at a glance](#the-game-at-a-glance)
- [Quick start](#quick-start): running it from IntelliJ or the command line
- [Playing](#playing): the front screen, hosting, joining and signing in, the
  lobby, air hockey, the skill crane, pinball, the casino, Texas hold'em, roulette, slot machines, blackjack, tokens and wagers, the prize counter,
  pets, the jukebox, the wardrobe, the settings, Stay Buried
- [Saves and versions](#saves-and-versions): where the saves are, moving
  them, the version number
- [Controls](#controls): keyboard and mouse, Xbox controller
- [Sharing the game](#sharing-the-game): the zip for friends
- [A lobby with no window](#a-lobby-with-no-window): the dedicated server
- [Trying things out](#trying-things-out): bots, and the command line's options
- [The models](#the-models): the characters, the cosmetics, the pets, the room, the claw machine and its plush, the pinball tables, the casino, the cabinets, Stay Buried's rooms
- [The music](#the-music): the arcade's twenty songs, made as MIDI files, and Stay Buried's orchestra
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
  is in, their ping and tokens, what has happened, the accounts and bans, and
  the addresses to give out; from it the host can give players tokens and
  tickets.
- **An account in every lobby.** Joining asks for your account there - a
  name and a six-digit PIN - or to make one. The host keeps the accounts,
  encrypted, with a hash of each PIN (never the PIN itself).
- **Tokens, tickets and prizes.** The first sign-in of each day brings 50 to
  200 tokens. Sit down at a cabinet, wager some and play: the places are
  paid in tokens, tickets and prizes by the reward table, more the more
  players there are. No wager, no reward: with none you play for fun.
- **The prize counter.** Tickets unlock cosmetics there: pets, a rainbow
  nameplate, a glowing tophat, glowing mesh shirt and pants, light-up
  sneakers, a 10 gallon hat, a sheriff's badge and shirt, clown shoes that
  honk, the finger gun, ballet and dap emotes, three voice lines ("Bruh",
  "Six Seven", and "Taco Bell", which pays you) and three rooms - an office,
  a castle and a beach front - that only you see. The silver, gold and
  platinum nameplates are won by finishing first or second often enough.
  The host can open everything to look at and wear with **1025** on the
  number pad.
- **Pets.** Adopt one at the prize counter and it follows you round the
  lobby: puppies and kittens (ten breeds each, to pet and to feed treats from
  the snack machine), lizards, snails, a full-sized tiger, tiny narwhals that
  swim through the air, tiny stegosaurs and a space alien in twenty glowing
  patterns. Each adoption is a breed or colour you have not got yet, picked
  at random; you choose which one goes out with you.
- **The jukebox.** Behind the dance floor: a token puts a song in its queue,
  a token skips the one playing, and the whole lobby hears it. It plays the
  arcade's own songs and any MP3 dropped into `assets/sounds/jukebox` (or
  straight into `assets/sounds`), each listed by its file's name - drop in
  `song.mp3` and it is "song.mp3" - and `./gradlew shareZip` packs them into
  the game to share.
- **Funky, retro music.** The arcade's twenty songs are disco, funk, soul and
  synth, each a real MIDI file (in `music/`) rendered to the MP3 the game
  plays.
- **The arcade.** A room 30 by 20 metres: 29 arcade cabinets in rows, three
  pinball tables, an air hockey table, a claw machine, a prize counter with its
  shelves of plush, a token machine, a snack machine, a lit dance floor with a
  jukebox behind it, a mirror
  under a STYLE sign, neon signs (LARSON'S ARCADE, HIGH SCORE, GAME ON, PLAYER
  1, PLAYER 2 ...), posters, a carpet straight out of the nineties, and 25
  lamps. Walk up to a cabinet or a machine and press **E** (or **X**).
- **Air hockey.** Step up to an end of the air hockey table and play
  whoever takes the other, first to seven goals, the mallet following the
  mouse (or the left stick) and the puck the host's, so both ends see the
  same game. A wager plays for the cabinets' rewards. Everyone standing round
  the table sees the score, and can watch the game from its side.
- **The skill crane.** Step up to the claw machine and, for 5 tokens a play,
  steer its claw over a pit of thirty plush for twenty seconds, then drop it.
  What it carries back and lets go over the chute is yours: 100 to 500
  tickets by the plush, and a prize - and the golden bear in there is worth
  2,000. The claw is the host's, so everyone sees the same play, and anyone
  can watch it from the machine's side.
- **Pinball.** Three tables - Neon Nights, Star Voyager and Hot Rod - each a
  game of three balls for 5 tokens: flippers, pop bumpers, slingshots, lanes
  that put the bonus multiplier up, drop targets that light the lock,
  two-ball multiball and its jackpot, the extra ball, the skill shot and the
  tilt. A game pays a ticket for every 3,000 points, each table keeps its
  five best scores, and anyone can watch the player's game over their
  shoulder.
- **The casino.** By the prize counter stands a door frame with CASINO in
  lights over it, and through it - only through it: from the side or behind
  it is just a frame - a grand hall of its own, 34 by 28 metres under a
  painted dome: three Texas hold'em tables, four blackjack tables, two craps
  tables, two roulette tables, 32 slot machines, two big wheels, the
  cashier's cage, a lounge bar and a grand piano on a stage.
- **Texas hold'em.** Sit down at one of the three poker tables, up to nine
  to a table, and play no-limit hold'em for tokens: every bet comes straight
  out of your own, every pot you win goes straight back in, and you are seen
  sitting there, cards and chips on the felt in front of you.
- **Roulette.** Sit down on one of the two roulette tables' stools, five to a
  table, and bet on the double-zero wheel: the table's own layout large on
  the screen to put chips on (each stool's chips in a colour of their own),
  the wheel and the ball spinning on the screen and on the table alike, the
  table's odds paid straight into your tokens.
- **Slot machines.** Sit down at any of the 32, one player a machine: five
  themes (777, Jackpot, Diamonds, Lucky Stars, Gold Rush), a line's bet and
  one to five lines, the three reels turning and landing on the machine
  itself, every winning line drawn through its symbols and paid straight
  into your tokens - with big wins, jackpots and Auto.
- **Blackjack.** Sit down on one of the four blackjack tables' stools, seven
  to a table, and play against the dealer from a six-deck shoe: bet, then
  hit, stand, double or split, with insurance when the dealer shows an ace;
  the dealer stands on every 17 and a blackjack pays 3 to 2, straight into
  your tokens. Everyone's cards land on the felt in front of them. The rest
  of the casino's games come later.
- **Moving about.** First person, or over the shoulder (**V** / **Y**).
  Walking, running, sprinting, walking slowly, crouching and jumping, with the
  head bobbing as you walk (it can be turned off) and the view widening a
  little at a sprint.
- **Two characters, one wardrobe.** Larson's v2 feminine and masculine
  characters from the 3D-Modeling repository, with their own hair, faces,
  underwear and animations: idle, walk, run, sprint, crouching, jumping,
  falling, eight emotes and the six to unlock. A face to choose: 5 eye shapes
  in 19 eye colours, 5 eyebrows, 5 noses, 5 mouths, 5 ears, 5 chins and 5
  kinds of facial hair. Things to wear in 12 slots - 10 hairstyles (each
  body's own and 9 more), 6 hats, 4 glasses, earrings, necklaces, watches and
  bangles, 7 tops, undershirts, 6 bottoms, 3 kinds of underwear (each body's
  own and 2 more), 3 socks and 7 shoes, 8 of them unlocked at the prize
  counter - each in a colour of its own; and 22 skin colours, 10 natural tones
  and 12 of the arcade's own (reds, greens, blues ...). The tops, bottoms and
  shoes are Larson's v2 clothes, in the colours they were made in or dyed in
  yours.
- **Together.** Names over heads, chat (with what each player says over their
  head for a few seconds), the players list with everyone's ping, and emotes:
  wave, cheer, dance, laugh, talk, cry, anger and surprise, from a wheel or a
  key each.
- **Controllers.** An Xbox controller (or one laid out like it) plays the
  whole game, menus included, with the layout first-person games use. Every
  key and button can be changed.
- **Settings** like Larson's Game's: Display, Gameplay, Sound, Colour and
  Controls, from any screen (**F10**).
- **Stay Buried**, the game at cabinet 3: a run for up to sixteen players (or
  bots), through room after room with no last one. Seven types of gun put
  together out of parts, four kinds of ammo, powerups and grenades, and a shop
  for the coins you bring home; twelve kinds of monsters and three bosses; and
  crypts, catacombs, chapels, flooded tombs, graveyards, ruins and swamps, from
  a house to five stadiums, put together anew each time. An orchestra plays
  along with the fight, everyone can wager on who does best, and the five best
  runs stand on the cabinet's screen. How well it is drawn goes from graphics
  built into the processor to a card with time to spare, and a speed test says
  what suits this computer.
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

(`gradlew.bat` on Windows.) Settings, the controls and the lobbies you joined
are kept in `config/`; your save (your name, your look, your accounts' last
numbers) and the accounts of the lobbies you host are kept outside the game's
folder, so a new version finds them ([Saves and versions](#saves-and-versions)).
F12 screenshots go to `screenshots/`.

---

## Playing

### The front screen

The arcade loads (a few seconds), then the front screen shows your character
in the arcade behind three choices:

- **Host a lobby**: the lobby runs on this computer and you see the
  **host's screen**: the players in it (name, ping, tokens, how long they
  have been in, buttons to remove or ban one), the addresses players use to
  reach you, a line to say something to everyone, and three lists: **What has
  happened**, the **Accounts** (each one's tokens and tickets, when it was
  last seen, and **Reset PIN** for a player who forgot theirs) and the
  **Bans** (with **Lift the ban**). **Join the lobby** steps you in too.
- **Connect to a host**: type the address and port the host gives you (or
  `address:port` in one). The places you joined before are listed, one click
  away. If the host cannot be reached, the screen says why and what to check.
- **Host and play**: host a lobby and step straight into it. The host's screen
  is in the lobby's menu.

**Your look** opens the wardrobe, **Settings** the settings. The version of
the game is under its name. In a lobby you go by your account's name there:
the lobby asks for it when you join.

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
- What the host's connection has to **upload** is the most in [Stay Buried](#stay-buried):
  with sixteen players on a run about 3 megabits a second, and up to 5 in the
  thick of it. Fewer players need as much less.

The lobby stays open while the game that hosts it runs. **Close the lobby**
(on the host's screen, or in the lobby's menu) sends everyone back to their
front screen with a message saying so (a round being played is called off,
and every wager on it given back).

<p align="center">
  <img src="docs/arcade/accounts.png" width="49%" alt="The host's screen with the Accounts list: each account's tokens, tickets, prizes, when it was last seen, Give and Reset PIN">
  <img src="docs/arcade/give.png" width="49%" alt="The give window over the host's screen: how many tokens and tickets to give a player, with +10, +100 and +1,000, and Give, Take back and Cancel">
</p>

**The accounts** of everyone who plays in lobbies on this computer are kept
here, in one encrypted file (`accounts.vault`) with its key beside it
(`accounts.key`, readable only by your user where the system allows): the
same accounts every time you host, whatever the lobby's name or port, and
whatever the version of the game ([Saves and versions](#saves-and-versions)).
Each PIN is kept as a slow salted hash, so not even you can read it; a player
who forgot theirs asks you, and **Reset PIN** lets them set a new one the
next time they sign in.

**Giving tokens and tickets.** **Give...** on a player's row (or on an
account's row in the Accounts list, whether or not they are in the lobby)
opens a little window: type how many tokens and tickets, or add 10, 100 or
1,000 at a press, then **Give**. **Give everyone...**, over the players, gives
each player in the lobby the same. A player in the lobby is told at once ("The
host gave you 100 tokens and 20 tickets."); one who is away is told the next
time they join. **Take back** takes them away again, for a slip (never below
none). At most 1,000,000 of each at a time; the log says what was given.

**Banning.** **Ban** (pressed twice, to be sure) sends a player away for good:
their account, and the internet address they are connected from, stay out
until **Lift the ban**. That is the only time the lobby keeps anyone's
address - the host's screen, the dedicated server and the logs never show or
keep the players' addresses otherwise. (An address on your own computer is
not kept: banning it would ban you.)

### Joining and signing in

**Connect to a host**, the address and port, **Connect**. While it connects
the screen says what is happening; after a few seconds without an answer it
reminds you to check the address, the port and the host's port forward. If
the lobby is full, it says so; if the host runs another version of the game,
it says both version numbers, and who needs to update.

<p align="center">
  <img src="docs/arcade/signin.png" width="70%" alt="Creating an account to join a lobby: a name, a six-digit PIN twice, and a warning to keep the PIN to this game">
</p>

Then the lobby asks who you are. **Each lobby keeps its own accounts**, so the
first time you join one you make an account there (**I'm new here**): pick a
name (the one everyone sees you by) and a **six-digit PIN**, twice. After that
it is **I have an account here**: the name and PIN. The game remembers the
account you used at each address and fills its name in; never the PIN.

- **Keep your PIN to this game.** Do not use one you use anywhere else - a
  bank card, a phone, a door or an alarm - and nothing personal: no birthday,
  phone number, address or ID number. The PIN guards a game's tokens, nothing
  more, and the host's computer keeps the accounts. (It crosses the internet
  sealed, and the host keeps only a hash of it, but still.)
- A PIN that is one digit six times (`111111`) or a straight run (`123456`)
  is refused: those are the first anyone would guess.
- **Five wrong PINs** in a row and the account rests for five minutes; one
  connection gets eight tries in all. **Forgot it?** The host can reset it
  (the next sign-in sets a new one).
- An account can be in the lobby only once at a time, and a name belongs to
  its account: someone else in the lobby never goes by yours.

### In the lobby

You appear by the entrance, facing into the room. The top left says where you
are, how many players are in and your ping; the foot of the screen, what to
press. Walk up to something and look at it, and its name and what **E** (or
**X**) does show under the middle of the screen:

- **A cabinet**: sit down at its game, with a wager to play for rewards
  ([Tokens and wagers](#tokens-and-wagers)). Its label says how many are there.
- **The air hockey table**: take an end and play whoever takes the other
  ([Air hockey](#air-hockey)); with both ends taken, watch the game from
  its side.
- **The skill crane**: step up to its controls and play ([The skill
  crane](#the-skill-crane)); while someone else is playing, watch from its
  side.
- **A pinball table**: step up to its front and play ([Pinball](#pinball));
  while someone else is playing, watch over their shoulder.
- **The mirror** by the entrance, under the STYLE sign: the wardrobe.
- **The prize counter**, in the back right corner: what tickets unlock
  ([The prize counter](#the-prize-counter)).
- **A puppy or a kitten** - yours or anyone's: pet it, or feed it the treat
  in your hand ([Pets](#pets)).
- **The token machine** says how many tokens you have, and **the snack
  machine** drops a treat for a puppy or a kitten.
- **The casino's doorway**, beside the prize counter: walk through it
  ([The casino](#the-casino)).

Your tokens and tickets show at the top left, and each change - today's
tokens, a wager staked, a reward - pops up as it happens.

**Chat** (Enter, T or RB): what you type goes to everyone, and shows over your
head for a few seconds as well as in the chat box. The host's messages and the
lobby's news (who joined, who left) show in the arcade's pink.

**Emotes**: hold **Q** (or **LB**) for the wheel, move the mouse (or the right
stick) to one and let go; or press **1 - 8** (the d-pad's four on a
controller). In first person the camera swings round in front for the length
of the emote, so you see it too. The emotes and voice lines you unlock at the
prize counter join the wheel after the eight everyone has.

**Who is here**: hold **Tab** (or **View**): everyone's name and ping.

**Look at yourself**: hold **O** or the middle mouse button (or **LT**) and
move the mouse (or the right stick): the camera swings round you, all the way
to the front, while you keep facing where you were. Let go and it comes back.

**The menu** (Esc or Menu): back to the arcade, your look, the settings, the
host's screen (when you host), leave the lobby (or close it, when you host),
quit. It says which account you are signed in to. The lobby carries on around
you while it is open.

### Air hockey

<p align="center">
  <img src="docs/arcade/air-hockey-goal.png" width="70%" alt="A goal at the air hockey table, seen from a corner: both players leaning over their ends, the score board hung over the table lit 3 to 1 in the ends' colours, GOAL! and You scored! large in the middle of the scorer's screen, the score along its top">
</p>

The arcade's air hockey table is for two, an end each - red at one end, blue
at the other, each end's rails lit in its colour round its goal - and the
first to seven goals wins.

- **Taking an end.** Walk up to the table and press **E** (or **X**): you
  step up to the free end nearer you and lean over the table, one hand on
  your mallet and the other on the rail, as everyone sees you. The view
  looks down the table from your end, your goal at the foot of the screen
  and the other end up it (in the view from behind, **V** / **Y**, from a
  little behind and higher). The score is along the top, the table's plaque
  with **Step back** at the top right. With nobody at the other end yet,
  knock the puck about alone until someone comes.
- **The mallet** follows the mouse over the table; **W A S D** move it too,
  and on a controller the left stick pushes it where it is to go in your
  half (let go and it goes back in front of your goal). It never leaves
  your half. The host moves the puck and both mallets, so both ends see the
  same game, and your own mallet answers the moment you move it.
- **A game.** Between games the foot of the screen has the wager (**-5**,
  **-1**, **+1**, **+5**, the mouse wheel over them, or **None**), what a
  win would bring, how the other end stands, and **Ready** (or **Space** /
  **A**). Once both ends are ready a countdown starts. A goal is the puck
  down the slot in the other end's rail: the scorer's number blinks on the
  score board over the table (each end's score lit in its colour), and the
  puck comes back to whoever let it in, at rest in the middle of their half. A puck kept in one half for
  seven seconds goes over to the other side (a few seconds, when nobody is
  at that end to hit it back). First to seven wins.
- **What it pays**, as at the cabinets ([Tokens and wagers](#tokens-and-wagers)):
  each end's wager is taken as the game starts and never given back, and
  the winner gets as many tokens as they wagered and ten times that in
  tickets. No wager, no reward: a game for fun. **Step back** in a game
  loses it (it asks again first); **Esc** in a game opens the menu while the
  game goes on. After a game, **Rematch** readies you for the next one.
- **Watching.** While a game is on, everyone standing near the table sees
  its score at the top of the screen, each player's name on the side their
  end is seen on. With both ends taken, **E** at the table watches it from
  its side, over the heads of those round it (anyone right in front of the
  view is seen through); **E**, **Esc** or a step and you are back to your
  own eyes.

The bots (`--bots=N`) take the other end when a real player stands alone at
the table, wager a few tokens (sometimes none), get ready and play, and step
back once the real players have gone. Others come over to watch a game,
cheering the goals. The table's sounds - the puck off a mallet, off a rail,
a goal - are in `assets/sounds/air_hockey/`, set by **Settings > Sound > Games
in the room**.

### The skill crane

<p align="center">
  <img src="docs/arcade/claw-machine-side.png" width="49%" alt="The skill crane from the side of its pit (V): the player at the controls, a hand on the joystick and one on the button, the claw carrying a kitten up over the plush toward the chute at the front, Got the kitten! Hang on... at the top of the screen">
  <img src="docs/arcade/claw-machine-floor.png" width="49%" alt="The skill crane from the arcade's floor: a player at its controls, the claw carrying a teddy bear up inside the lit glass, two others standing beside the machine watching, SKILL CRANE in lights on its marquee and the PRIZE door below the desk">
</p>

The claw machine by the mirror, SKILL CRANE in lights on its marquee, is
played one player at a time, 5 tokens a play, for the plush in its pit:
teddy bears, puppies, kittens, bunnies, ducks, snails, narwhals, stegosaurs,
tigers, space aliens and one golden bear.

- **Stepping up.** Walk up to the machine and press **E** (or **X**): you
  stand at its controls, a hand on the joystick and the other by the button,
  and look in through the glass at the pit, the claw over its chute in the
  front left corner. The plaque at the top right has **Step back**; along the
  foot of the screen is what is in the machine and what each brings, your
  tokens, and **Play** (or **Space** or **E**; **A** or **X**).
- **A play** takes 5 tokens, and the claw is yours for twenty seconds,
  counted down at the top of the screen and on the machine's own clock: **W A
  S D** (or the left stick) move it over the pit, and **Space** or **E** (**A**
  or **X**) drops it - when the time is up it drops by itself. Down it goes,
  closes on whatever is under it and carries it back over the chute, where
  it lets go: down the chute and out of the PRIZE door. A plush lying clear
  of the others, the claw come down right over its middle, is the one to go
  for; a big one, or one with others lying on it, slips out more often.
  **V** (or **Y**) looks at the pit from its side, to see how far in the
  claw is (the stick then moves it the way the screen shows), and back.
- **What it pays.** A plush down the chute brings its tickets - a teddy
  bear, puppy, kitten or bunny 100, a duck 120, a snail 150, a narwhal or a
  stegosaurus 200, a tiger 300, a space alien 500 and the golden bear 2,000 -
  and a prize, and the host tells the lobby about a big one (500 tickets or
  more). A plush that slips out on the way and rolls down the chute anyway
  counts too. The machine is stocked again after every win, the golden bear
  first when it has gone. A careful player wins about one play in three -
  about ten tickets a token on the whole; a careless one far fewer.
- **Stepping back** (**Step back**, or **Esc** between plays) in a play drops
  the claw where it is, and the play goes on by itself: what it wins is still
  yours, even if you leave the lobby. **Esc** in a play opens the menu, the
  play going on under it.
- **Watching.** While someone is playing, **E** at the machine watches from
  the pit's side; **E**, **Esc** or a step and you are back to your own eyes.
  Nobody else steps up until the play is over.

The bots (`--bots=N`) have a go or three at the machine now and then when no
real player is near it, and come over to watch a real player's play, cheering
a win and groaning at a slip. The machine's sounds - the coin, the carriage's
motor, the claw dropping, closing and going up, a plush won - are in
`assets/sounds/claw_machine/`, set by **Settings > Sound > Games in the
room**.

### Pinball

<p align="center">
  <img src="docs/arcade/pinball-close.png" width="49%" alt="Closer over the playfield (V): Neon Nights from the foot of its playfield to the top of its arch, the three pop bumpers under the sunset, the lock, jackpot and extra ball inserts, the multiplier's 2x to 5x, the slingshots and flippers, the ball by the right slingshot, the score and Ball 1 of 3 at the top of the screen">
  <img src="docs/arcade/pinball-watch.png" width="49%" alt="Watching Larson play Neon Nights from a second game, over their shoulder: the left flipper up, the backbox lit 44000 and ball 2, Larson on Neon Nights, 44,000, ball 2 of 3 at the top of the screen and Watching Neon Nights, E, Esc or a step: back along the foot">
</p>

The arcade's three pinball tables - **Neon Nights**, **Star Voyager** and
**Hot Rod**, the same playfield painted three ways - are played one player a
table, 5 tokens a game of three balls.

- **Stepping up.** Walk up to a table and press **E** (or **X**): you stand at
  its front, a hand on each flipper button, and look down the playfield from
  its foot, the score lit on the backbox at the top. The plaque at the top
  right has **Step back**; between games the foot of the screen shows the
  table's high scores, what a game is and brings, your tokens and **Play**
  (**Space** or **E**; **A** or **X**). **V** (or **Y**) looks closer, the
  playfield from end to end filling the screen, and back. One player a
  table: anyone else who walks up is told who is playing, and can watch.
- **A game** takes 5 tokens as it starts, and is three balls. Each ball is
  served onto the plunger at the right: hold **Space** or **Down** (**A**, or
  the left stick drawn back) to pull it back, and let go to launch the ball
  round the arch at the top - the further back, the harder (a ball left on
  the plunger goes by itself after twenty seconds). The flippers are **Left
  Shift** or **Z** and **Right Shift** or **/** (the arrow keys and the mouse
  buttons too; **LB** or **LT** and **RB** or **RT**). **A**, **D** and **W**
  (the left stick pushed) nudge the table, to shake the ball off a bad line -
  but a nudge within a second of the last is a warning, and the third
  warning tilts it: the flippers go dead and the ball is lost, its bonus
  with it.
- **The rules.** Bumpers, slingshots, lanes and targets score as they are
  hit and add to the ball's bonus. Rolling through all three lanes at the
  top puts the bonus multiplier up, to 5x (the flipper buttons move the lit
  lanes round, toward the one still to go); while a ball waits on the
  plunger one of the three is lit, and a launch straight into it is the
  **skill shot**, 25,000. The three standups on the right are 10,000 when
  all three are lit. Knock down the three drop targets on the left to light
  the **lock**, then shoot the saucer: the ball is locked there and another
  served. Knock the targets down again and the locked ball is kicked out -
  **multiball**, two balls at once, with the **jackpot** lit at the saucer:
  100,000, and 50,000 more each time it is shot. Every third bank of targets
  lights the **extra ball** at the saucer too. A ball lost in its first eight
  seconds is given back (ten seconds from multiball's start). When the last
  ball in play goes down the drain, its bonus, times the multiplier, is
  counted onto the score.
- **What it pays.** A game over is paid in tickets, one for every 3,000
  points: a good game of 150,000 brings 50, and on the whole a game brings
  about ten tickets a token. Each table keeps its five best scores, one a
  player (their best), with the host's accounts; the deck shows them between
  games, and the host tells the lobby when someone sets a table's high score
  over 100,000.
- **Stepping back** in a game (**Step back**, which asks again first) ends it
  there, its score paid as it stands; so does leaving the lobby, or the host
  closing it. **Esc** in a game opens the menu, the game going on under it;
  between games it steps back.
- **Watching.** While someone is playing, **E** at their table watches over
  their shoulder; **E**, **Esc** or a step and you are back to your own eyes.
  The host plays every table, so everyone sees the same ball, flippers and
  lights, and the score on its backbox; the player at it sees their own
  flippers answer the moment they press.

The bots (`--bots=N`) play a game or two at a table now and then when no real
player is near it, give way between games when one comes up, and come over to
watch a real player's game over their shoulder, cheering a jackpot or
multiball and groaning at a ball gone down. The tables' sounds - the
flippers, bumpers, slingshots, targets, lanes, the launch, the drain, the
lock, multiball, the jackpot, the warning and the tilt - are in
`assets/sounds/pinball/` (placeholders made by `tools/sounds/pinball.py`), set
by **Settings > Sound > Games in the room**.

### The casino

The door frame beside the prize counter, with CASINO in lights over it, is a
doorway into somewhere else. From in front you see the casino through it; from
the side, or from behind, it is only a door frame standing in the arcade. Walk
through it and you are in the casino, coming in at its entrance; walk back out
through the entrance and you step out of the door frame, facing the arcade.
Everyone sees everyone through it - players, bots and pets - and someone
halfway through is half in each place. Your pet follows you in, and the bots
wander in now and then.

Inside, a red carpet runs from the entrance between velvet ropes to the middle
of the hall, under the painted dome and the great chandelier. To either side
stand the slot machines, four banks of eight; on the left the two craps tables
and, along the wall, the lounge bar; on the right the two roulette tables and
a grand piano on its stage; in the back corners the poker room's three Texas
hold'em tables and the four blackjack tables; on the back wall the cashier's
cage between the two big wheels. Walk up to a poker, roulette or blackjack
table or a slot machine and press **E** (or **X**) to sit down and play
([Texas hold'em](#texas-holdem), [Roulette](#roulette), [Slot
machines](#slot-machines), [Blackjack](#blackjack)); the other games come
later, so for now each says so.

### Texas hold'em

The poker room's three tables deal no-limit Texas hold'em, up to nine players
at each. The tables differ in their blinds: table 1's are 1 and 2 tokens,
table 2's 2 and 4, table 3's 5 and 10 (walking up to one says which).

- **Sitting down.** Walk up to a table and press **E** (or **X**): you sit
  down in the free chair nearest you - everyone sees you there, your hands on
  the rail - and the view turns to the table. You need at least the big
  blind. The arrow keys or the right stick look round the table; **Enter**
  chats; **Get up** (top right) stands you up again.
- **The hand.** Once everyone sitting there is ready (two or more), the
  dealer deals: the button moves round, the two players after it put in the
  small and the big blind, and everyone gets two cards. Then a round of
  betting, the flop (three cards in the middle), another round, the turn, a
  round, the river, a last round and the showdown: the best five cards of
  each player's two and the five in the middle win the pot.
- **Your turn.** A tray at the bottom right shows your clock and what it
  costs to call. **Fold**, **Check** (nothing to call) or **Call**, and
  **Bet** or **Raise** to any amount from the least raise to all you have:
  pick **Min**, **½ pot**, **¾ pot**, **Pot** or **All in**, type the
  amount, step it a big blind at a time with **-** and **+** (or the mouse
  wheel), or slide it - the slider moves finely through small bets and
  quickly towards all in - and the chips it makes are shown beside it. Each
  button says what it does (**Call 4**, **Raise to 12**, **All in 79**). A
  raise must be at least the last raise; someone all in for less than that
  does not open the betting again.
- **Time.** You have 45 seconds a turn; **Need more time** adds 30 seconds,
  twice a hand (the table sees you asked). The clock ticks over the last five
  seconds; when it runs out you check if you can, else fold.
- **Act in advance.** While someone else is playing, choose your move ahead
  of time - **Check / Fold**, **Check**, **Call 4**, **Call any** or
  **Fold** - and it is made as your turn comes round, if it still stands (a
  check is dropped when someone bets, a call when the bet goes up).
- **Tokens, straight.** Each blind, call and raise comes out of your tokens
  as you make it, and a pot you win goes straight back in; a toast says what
  the hand cost or won you. When someone is all in, the pot is split into a
  main pot and side pots, each won by the best hand among those in it; a tie
  splits a pot (an odd token to the first winner after the button); a bet
  nobody called comes back. A hand everyone else folds to is won without
  showing.
- **What you see.** On the felt: each player's two cards face down in front
  of them (your own too, as at a real table) until the showdown, the flop, turn and river on
  the places printed for them, the bets in chips in front of each player, the
  pot, the dealer's button. On the screen: your two cards large in your hand
  at the bottom (point at them for a closer look), with what you have so far
  over them; the board large in the middle, each card turning over as it
  comes, and the pot in chips with what is going on under it. Over each
  player's head floats their badge: their name, tokens, cards while they are
  in the hand, the dealer's button, their last move (each move pops up as it
  is made), their bet in chips, and a bar running down on their turn; players
  out of view wait at the side of the screen with an arrow pointing their
  way. At the showdown the winning five cards are lifted and lit, and the
  winners' badges glow with what they won and the cards they showed.
- **Between hands.** **Deal me in each hand** is on from the start: you are
  dealt into each hand as it starts. Turn it off to sit out; it turns itself
  off when your time runs out on a turn, so you are not dealt hand after hand
  while away. The next hand waits for everyone sitting at the table, and the
  table says who it is waiting for. A player left with less than the big
  blind gets up. **Get up** in the middle of a hand folds it (what you put in
  stays in the pot), and so does leaving the lobby; **Esc** gets up between
  hands and opens the menu in the middle of one.

The bots (`--bots=N`) come over and sit down at a table a real player sits
at, and play their hands with their own tokens - tightly, by how good their
cards are, with the odd bluff.

### Roulette

<p align="center">
  <img src="docs/arcade/roulette-table.png" width="70%" alt="A roulette table from the dealer's side: five players sitting on its stools, their hands on the rail, the felt's layout in front of them with their chips on it, the wheel at the table's end">
</p>

The casino's two roulette tables spin a double-zero wheel (0, 00 and 1 to
36), five players to a table. Table 1 takes bets of 1 to 100 tokens on any
one spot, table 2 of 5 to 500 (walking up to one says which).

- **Sitting down.** Walk up to a table and press **E** (or **X**): you sit on
  the free stool nearest you - everyone sees you there - and the view turns
  to the wheel. You need at least the table's smallest bet. The arrow keys or
  the right stick look round; **Enter** chats; **Get up** (top right) stands
  you up again.
- **Betting.** The table's layout is large at the bottom left of the screen,
  as it is printed on the felt. Point at it: the bet under the pointer lights
  up with the numbers it covers and what it pays - a number, the line between
  two (a split), the corner where four meet, the outside edge of a row (a
  street) or where two rows meet there (a six line), the trios with the
  zeros and the top line (0, 00, 1, 2, 3) at the zeros' foot, the dozens, the
  columns' "2 to 1", and the even-money bets (1 to 18, even, red, black, odd,
  19 to 36). A click puts a chip down there, a right click takes it up again.
- **The chips.** The tray at the bottom right holds what a click puts down:
  pick a chip from its rack, type the amount, step it with **-** and **+**
  (or the mouse wheel), or slide it. **Undo** takes your last chip back,
  **Clear** takes them all, **Same again** puts last spin's bets down again
  and **Double** doubles everything you have down (each says what it costs).
  Each stool's chips have a colour of their own, on the screen and on the
  felt, so everyone's bets can be told apart; your own show the moment they
  go down.
- **Time.** No clock runs until someone puts a chip down; then everyone has
  45 seconds. **Need more time** adds 30 seconds, twice a spin. Press **Done
  betting** when you are (or **Sit this spin out**): once everyone who has
  bet is done, the rest have 10 seconds to join in ("Last bets!" - unless one
  of them has asked for more time), and once everyone sitting there is done,
  the ball is spun at once. When the clock runs out, the bets down are the
  bets.
- **The spin.** No more bets: the wheel comes up large where the tray was,
  turning one way while the ball runs round the other, slowing, dropping off
  the track onto the diamonds, rattling over the numbers and settling in its
  pocket - the same on every screen, and on the table itself, where the
  wheel turns and the ball runs as well. The number comes up large in the
  middle of the wheel with its colour, odd or even and high or low, and what
  you won; on the layout the dolly is set on it, the losing chips are swept
  away and the winning ones paid. The last numbers stand along the top of the
  screen, the newest the largest.
- **Tokens, straight.** Each chip comes out of your tokens as it goes down,
  and goes back if you take it up again before the spin (getting up gives
  them all back). A winning bet comes back with what it won: 35 to 1 on one
  number, 17 to 1 on a split, 11 to 1 on a street or trio, 8 to 1 on a
  corner, 6 to 1 on the top line, 5 to 1 on a six line, 2 to 1 on a dozen or
  a column and 1 to 1 on the even-money bets; 0 and 00 lose every outside
  bet. A toast says what each spin won or cost you. Once the ball is rolling
  your bets ride even if you get up or leave the lobby, and what they win is
  paid to your account all the same. A player left without the table's
  smallest bet gets up after the spin; **Esc** gets up when nothing of yours
  is riding and opens the menu when something is.
- **The others.** Over each player's head floats their badge in their chips'
  colour: their name, tokens and what they have down, betting, done or
  sitting the spin out; each bet pops up over them as they make it, and at
  the end what they won. Players out of view wait at the side of the screen
  with an arrow pointing their way (while the wheel is up, those to the right
  line up under the table's name, clear of it).

The bots (`--bots=N`) come over to a roulette table a real player sits at,
take the stools beside them and bet a few chips of their own each spin -
mostly red or black, a dozen or a column, now and then a number - and are
done once the real players are.

### Slot machines

<p align="center">
  <img src="docs/arcade/slots-jackpot.png" width="70%" alt="A jackpot at a 777 slot machine: three sevens on the middle line, three cherries on the top line and a cherry on line 4, JACKPOT! over the reels with the win counting up, coins bursting over the screen, the host's shout in the chat, the players at the machines beside at the screen's edge">
</p>

The casino's 32 slot machines stand in four banks of eight, either side of
the red carpet. The 16 on the left take 1 to 10 tokens a line, the 16 on the
right 5 to 50 (walking up to one says which, and who is playing it). Each
has one of five themes, on its glass and its reels, each paying back about
95% over a long run: **777** (three sevens pay 1,000 times a line's bet),
**Jackpot** (three coins, 2,000), **Diamonds** (750), **Lucky Stars** (250,
with small wins often) and **Gold Rush** (three gold bars, 1,200).

- **Sitting down.** Walk up to a machine and press **E** (or **X**): you sit
  on its stool - one player a machine, everyone sees you there - and the
  view settles on its reels. You need at least its smallest bet. The arrow
  keys or the right stick look round; **Enter** chats; **Get up** (top
  right) or **Esc** stands you up again.
- **Betting.** Along the foot is the machine's deck: its meters (TOKENS, BET
  and WIN), what a line is worth (**-** and **+**, or the mouse wheel, from
  the machine's least to its most) and how many lines to play - 1 the middle
  row, 2 the top, 3 the bottom, 4 and 5 the two diagonals, each in its own
  colour, as the numbered tabs either side of the reels have them. Picking
  them draws them over the reels a moment. **Max bet** plays the most on all
  five lines. A spin costs the line's bet times the lines.
- **The spin.** **SPIN** (or **Space** / **A**) pulls the handle: the three
  reels turn and land one after another, on the machine itself, so everyone
  round sees them too. Every line played that pays lights up through its
  symbols, from tab to tab, with what it won at its end, and the win counts
  up under the window. Two of a big win's symbol on a line played and the
  last reel turns on a while longer, lit up. Fifty times a line's bet or more
  is a **BIG WIN!** over the reels, five hundred a **JACKPOT!**, coins and
  all; a hundred or more is shouted to the whole lobby.
- **What pays.** Wins count from the left reel along the lines played, each
  line paying its best. **Pays** opens the machine's card: every line of
  symbols it pays, what each pays at your bet, and the five lines.
- **Auto** plays ten spins by themselves (**STOP** stops them, and so does a
  big win, there to be seen). Along the top are the sitting's spins, the
  newest first, and how it has gone.
- **Tokens, straight.** A spin's tokens come out as the handle is pulled, and
  its wins go straight back in as the reels land. Get up or leave the lobby
  while they turn and they land all the same, paid to your account; nobody
  else sits down until they have. A player left without the machine's
  smallest bet gets up.
- **The others.** Whoever plays the machines beside yours waits at the
  screen's edge, with an arrow their way, their wins popping up beside them.

The bots (`--bots=N`) take a free machine beside one a real player sits at
and play along - mostly the least a line on all five lines, a spin every few
seconds - saying so when they win big, and get up once the real players have
gone.

### Blackjack

<p align="center">
  <img src="docs/arcade/blackjack-split.png" width="70%" alt="The end of a round after splitting eights: the dealer's six, ten and two (18) large at the top with the winners named under it, your two hands large at the bottom - the first doubled to 20 and paid +20, the second 18 and a push - each other player's badge on the felt saying what they won or lost, and the tray with your tokens, You won 20, Same bet each round and when the next round opens">
</p>

The casino's four blackjack tables deal from a six-deck shoe to seven stools
round each table's curve. Table 1 takes bets of 1 to 100 tokens, table 2 of
2 to 200, table 3 of 5 to 500 and table 4 of 10 to 1,000 (walking up to one
says which, and how many are playing).

- **Sitting down.** Walk up to a table and press **E** (or **X**): you sit on
  the free stool nearest you - everyone sees you there - and the view turns
  to the table. You need at least the table's smallest bet. The arrow keys
  or the right stick look round; **Enter** chats; **Get up** (top right)
  stands you up again.
- **Betting.** The tray at the bottom right holds your bet: chips from its
  rack go into your circle, or type the amount, step it with **-** and **+**
  (or the mouse wheel), or slide it. **Clear** takes it up again, **Same
  bet** puts last round's down and **Double** twice that. Press **Deal me
  in** when you are ready (or **Sit this round out**). With **Same bet each
  round** on, last round's bet goes down by itself each round and you are
  dealt in, so all that is left is playing the hands.
- **Time.** No clock runs until someone bets; then everyone has 30 seconds.
  **More time** adds 30 seconds, twice a round (on your turn, and for
  insurance, too). Once everyone who has bet is ready, the rest have 8
  seconds ("Last bets!" - unless one of them has asked for more time), and
  once everyone sitting there is ready the cards come at once. When the
  clock runs out, the bets down are the bets.
- **The deal.** A card to each bet in turn from the dealer's left ("first
  base", the stool on your right as you face the dealer), one to the dealer
  face up, a second to each and the dealer's second face down - from the
  shoe onto the felt in front of each player, where everyone round the table
  sees them. The dealer's card face down is the host's alone until it is
  turned over. The shoe is shuffled when fewer than 78 cards are left in it.
- **Insurance.** With an ace showing, the dealer offers insurance for 15
  seconds: half your bet, paying 2 to 1 if the card face down makes a
  blackjack (with a blackjack of your own, it makes a win whatever that card
  is). With an ace or a ten showing, the dealer looks at the card face down,
  and a blackjack ends the round there: a player's own blackjack is a push,
  every other hand loses.
- **Your turn.** The dealer's cards are large at the top of the screen and
  your hand at the bottom, with what it has against what the dealer shows
  ("Soft 18 against a nine"). **Hit** takes a card, **Stand** keeps what you
  have, **Double** doubles the bet for one card more (on a hand's first two
  cards, split hands too) and **Split** makes two cards of the same value
  two hands, each with the first bet (up to four hands; split aces take one
  card each, and 21 on a split hand is no blackjack). Each split hand is
  played in turn, the one being played lifted and lit. 45 seconds a move,
  and out of time the hand stands; 21 stands by itself, and over 21 is bust.
- **The dealer** turns the card face down over and draws to 16, standing on
  every 17 (soft ones too). Each hand then shows how it came out and what it
  won: a blackjack pays 3 to 2 (rounded up to a whole token), a win 1 to 1,
  a push gives the bet back. The tray says what the round won or cost you.
- **Tokens, straight.** Your bet comes out of your tokens as it goes down,
  and goes back if you take it up or get up before the deal. Once the cards
  are out your hands ride even if you get up or leave the lobby: they stand
  where they are, and what they win is paid to your account all the same. A
  player left without the table's smallest bet gets up after the round;
  **Esc** gets up between rounds and opens the menu while your hands are
  out.
- **The others.** Each player's badge lies on the felt in front of their
  stool: their name, tokens and what they are doing - betting, ready,
  sitting the round out, what their hand has, a clock while it is their
  turn - and each move they make pops up beside it. Players out of view wait
  along the bottom of the screen, on their side.

The bots (`--bots=N`) come over to a blackjack table a real player sits at,
take the stools beside them and bet a little each round, ready once the real
players are; they play their hands by the book (the basic strategy for these
rules: six decks, the dealer standing on soft 17, doubling after a split
allowed), never take insurance, and get up once the real players have gone.
Played by the book, the table keeps about half a percent of what is bet over
a long run.

### Tokens and wagers

**Tokens** are the arcade's money in each lobby. The first time your account
signs in on a day (by the host's calendar) it gets **50 to 200 tokens**, at
random. **Tickets** are won at the cabinets, to unlock cosmetics with at the
prize counter; **prizes** are won too. All three - and what you unlock - belong
to your account in that lobby: the host keeps them.

<p align="center">
  <img src="docs/arcade/cabinet.png" width="70%" alt="Sitting at a cabinet during a round of Lucky Draw: each player's wager and the number they drew, what each place would win, and Leave, which loses the wager">
</p>

**At a cabinet** (walk up, **E**) a panel shows its game, who else is sitting
there, each one's **wager** and whether they are ready, and what each place
would bring with as many players as are there and the wager you set. Set a
wager with the buttons or type it and press **Ready**. A wager is optional,
but **no wager, no reward**: a player who wagers nothing plays for fun and
wins nothing, not even a prize. When everyone sitting there is ready, a few
seconds count down (anyone can change their mind), the wagers are
**staked** - taken from each player's tokens and spent, never given back -
and the round is played. Then each place is paid by the table below and the
panel shows what everyone won; **Ready for the next round** goes again with
the same players. **Get up** (or Esc) leaves.

- Leaving during a round loses what you staked on it.
- Alone at a cabinet you play for fun: nothing is staked or won (rewards for
  playing alone come later).
- If the lobby closes during a round, before it is played out, every wager
  on it is given back: the one time a wager comes back.
- Until each cabinet has its own game, they all run **Lucky Draw**: every
  player draws a number from 1 to 99 (no two the same) and the highest wins.

**The reward table** (TW: the tokens you wagered). The wager was spent when
the round began; what the table gives is all that a place wins - first of
two or three who wagered 10 wins 10 tokens and 100 tickets. A place not
listed wins nothing, and so does a player with no wager (the prizes and the
11+ bonuses too). Every amount is rounded up.

| Place | Players | Tokens | Tickets | Prizes |
|---|---|---|---|---|
| 1st | 2-3 | 1 TW | 10 TW | - |
| 1st | 4-5 | 1.3 TW | 15 TW | 1 |
| 2nd | 4-5 | 1 TW | 10 TW | - |
| 3rd | 4-5 | 0.7 TW | 5 TW | - |
| 1st | 6-10 | 2.5 TW | 35 TW | 2 |
| 2nd | 6-10 | 1.3 TW | 15 TW | 1 |
| 3rd | 6-10 | 1 TW | 10 TW | - |
| 4th | 6-10 | 0.7 TW | 5 TW | - |
| 1st | 11+ | 6 TW + 50 | 200 TW + 200 | 4 |
| 2nd | 11+ | 3 TW + 25 | 100 TW + 100 | 2 |
| 3rd | 11+ | 1.5 TW + 12 | 50 TW + 50 | 1 |
| 4th | 11+ | 1 TW + 5 | 10 TW + 10 | - |
| 5th | 11+ | 0.7 TW | 5 TW | - |
| 6th | 11+ | 0.5 TW | 2 TW | - |

"Players" is how many began the round. A game may bring its own table later
(`tokens/RewardTable`); this one is `tokens/Rewards`.

### The prize counter

Walk up to the counter in the back right corner and press **E**. Its tabs
hold each kind of thing to unlock - **Pets**, **Nameplates**, **Clothing**,
**Emotes**, **Voice lines** and **Room layouts** - with what each costs, what
you have and how near you are to each prize. Your character stands at the
counter trying the chosen one on: wearing it, its nameplate over its head,
playing the emote, saying the line, or standing in the room. **Unlock** asks
the host, who takes the tickets and keeps what you unlocked with your account
(with your tokens and tickets, in the host's accounts file); it goes on at
once, and stays in the wardrobe for later.

| What | Tickets |
|---|---|
| Rainbow shimmering nameplate | 5,000 |
| Glowing tophat, glowing mesh shirt, glowing mesh pants (the glow in the colour you pick) | 10,000 each |
| 10 gallon hat, sheriff's badge (in the necklace slot), sheriff's shirt | 10,000 each |
| Clown shoes (they honk instead of footsteps) | 20,000 |
| Light-up sneakers (the soles flash as you walk) | 30,000 |
| Finger gun, ballet and dap emotes | 20,000 each |
| "Bruh" / "Six Seven" voice lines | 10,000 / 20,000 |
| "Taco Bell" voice line (sponsored) | gives you 10 |
| Office room / medieval castle room / beach front room | 25,000 / 50,000 / 100,000 |
| Silver nameplate | a prize: finish 2nd 100 times |
| Gold nameplate | a prize: finish 1st 100 times |
| Platinum nameplate | a prize: finish 1st 500 times |

The prize nameplates count the places you finish in rounds of two or more
players with a wager (the same rule as the rewards), and are yours the moment
you reach them. The **rooms** change the arcade's floor, walls, ceiling and
light round you - sunlight through office windows, torches on castle stone,
the sea and the sky at the beach - for you alone: everyone else sees the
arcade, or their own room, and the cabinets, machines and walls to bump into
stay where they are for all. A room is put on (and taken off again) at the
counter. The **pets** are below.

**The host's override**: in a lobby you host, type **1025** on the number
pad and everything is open for you to try on and wear, without a ticket
spent - to see what there is. 1025 again (or leaving) turns it off, and you
are back to what your account has. It works only for the host's own game, on
the host's computer.

### Pets

<p align="center">
  <img src="docs/arcade/prize-counter.png" width="49%" alt="The prize counter's Pets tab just after adopting: a Shiba Inu puppy, the third of ten breeds, sitting beside the character, and the toast Adopted: a Shiba Inu puppy!">
  <img src="docs/arcade/pets.png" width="49%" alt="A full-sized tiger following its owner past the claw machine">
</p>

On the prize counter's **Pets** tab, **Adopt** asks the host for one: you get a
breed (or colour, or pattern) of it you have not got yet, picked at random, and
adopting again gets you another, until you have them all. The counter shows the
one chosen standing beside your character: **<** and **>** step through the ones
you have (before you have any, through every one there is, to look at), **Take it
with you** sends the one shown out with you - one pet at a time - and **Leave it
at home** keeps it in. Under the host's override every breed is there to choose.

| Pet | Tickets | Breeds, colours or patterns |
|---|---|---|
| Puppy | 10,000 | 10: Golden Retriever, Black Labrador, Dalmatian, Corgi, Beagle, Husky, Pug, German Shepherd, Dachshund, Shiba Inu |
| Kitten | 10,000 | 10: Orange Tabby, Siamese, Black Cat, Calico, Tuxedo, Russian Blue, Bengal, Sphynx, Scottish Fold, Maine Coon |
| Lizard | 20,000 | 3: Emerald, Sapphire, Ember |
| Snail (it hurries) | 7,500 | 5: Garden, Candy Pink, Ocean Blue, Sunshine, Lilac |
| Tiger (full-sized) | 75,000 | 1: Bengal Tiger |
| Tiny Narwhal (swims through the air beside you) | 200,000 | 3: Arctic, Bubblegum, Lagoon |
| Stegosaurus (tiny) | 500,000 | 3: Fern, Violet, Sunset |
| Space Alien | 1,000,000 | 20 glowing patterns: Nebula, Aurora, Toxic Glow, Galaxy Swirl, Neon Tiger, Holographic, Lava Lamp, Electric Zebra, Cosmic Leopard, Checker Pop, Circuit, Rainbow Bands, Starfield, Plasma, Coral Reef, Frostbite, Gold Leaf, Ultra Camo, Candy Stripe, Void Bloom |

Your pet follows you round the lobby, along the way you went: it walks, trots
or gallops to keep up, comes to your side when you stop, sits after a few
seconds and lies down for a rest after a while, and hops when you jump beside
it. Lose it (a long way off, or up on something) and it comes back to you.
Everyone sees everyone's pet. Walk up to a **puppy or a kitten** - yours or
anyone's - and press **E** (or **X**) to pet it: it turns to you, happy. The
**snack machine** drops a treat; with it in hand, **E** by a puppy or a kitten
feeds it instead. Each pet you adopt will also be yours to play as in the
cabinets' games, once they come.

### The jukebox

<p align="center">
  <img src="docs/arcade/jukebox.png" width="49%" alt="The jukebox against the wall behind the dance floor, between its speakers, under the DANCE sign: an arched crown lit amber, neon tubes up its sides, a record behind its window and a chrome grille">
  <img src="docs/arcade/jukebox-panel.png" width="49%" alt="The jukebox's panel: the song playing, how far in, and Skip it (1 token); two songs up next; and its songs, each called by its MP3 file's name, then the arcade's own">
</p>

The jukebox stands behind the dance floor, between its speakers. Walk up to it
and press **E** (or **X**): the song playing (how far in, and who put it on), the
songs up next, and every song it has. **Play** puts a song in the queue for **1
token**, and **Skip it** skips the one playing - anyone's - for **1 token** too;
the tokens are spent, like a wager. Everyone in the lobby hears the same song at
the same moment (it starts two seconds after its turn comes, while every player's
game reads it), the lobby's own music waits until the queue has played out, and
the song playing shows at the top left, under your tokens.

**Its songs** are the arcade's own twenty and any MP3 dropped into
`assets/sounds/jukebox/` (or a folder in it, or straight into `assets/sounds/`),
each called exactly what its file is called: drop in `song.mp3` and it is listed
as "song.mp3". The host reads the folder again whenever someone walks up to the
jukebox, so a song dropped in while the game runs shows up. Each player hears a
song from their own copy of the game, so everyone needs the same songs:
`./gradlew shareZip` packs them into the zip to share, and says how many went in.
A song someone's copy has not got is marked so on their jukebox, and they hear the
lobby's music while it plays. The jukebox plays every song about as loud as the
arcade's own (measured as broadcasters measure it, ITU-R BS.1770), so a loud MP3
does not blast.

### The wardrobe

From the front screen (**Your look**), the lobby's mirror, or the menu. On the
left: your **name** (the one a new account starts with - in a lobby you go by
your account's), the **body** (feminine or masculine), then the list of what
can be changed - **skin**, **hair**, **eyes**, **eyebrows**, **nose**,
**mouth**, **ears**, **chin**, **facial hair**, **hat**, **glasses**,
**earrings**, **necklace**, **wrist**, **top**, **undershirt**, **bottoms**,
**underwear**, **socks**, **shoes**, then your **nameplate** - a dot by each
one worn or changed. Pick one to see its styles (and "none" or "Default") and
its colours. What the prize counter unlocks shows with a padlock until you
have it. On the right, your character in front of the mirror: drag (or the
right stick) to turn it, the mouse wheel (or the triggers) to come closer.
**Surprise me** picks a whole look at random, **Undo changes** puts the one
you came in with back, **Done** keeps it - and everyone in the lobby sees it
at once.

**The face**: **Eyes** has the eye's shape (Default and five more) and, under
it, the eye colour (19 of them, from hazel and brown to silver grey and an
amber slit); **Eyebrows**, **Nose**, **Mouth**, **Ears** and **Chin** each
have Default and five shapes, which the body's model makes by moving its face
(each body has its own five); **Facial hair** has stubble, a short beard, a
long beard, a mustache and a goatee, on either body. Picking one of these
brings the camera close to the face, and picking something else takes it back.
The nose, mouth, ears and chin are the colour of your skin.

<p align="center">
  <img src="docs/arcade/wardrobe-face.png" width="70%" alt="The wardrobe at Eyes: the eye shapes and colours on the left, the character's face close up on the right">
</p>

**The clothes**: the tops are a pocket tee, an oxford shirt, a fleece hoodie, a
flannel shirt and a sleeveless henley; the bottoms classic jeans, dress chinos,
cargo pants, fleece joggers and wide corduroys; the shoes running shoes, penny
loafers, lace-up boots, canvas high-tops and buckle sandals - and what the
prize counter has of each. Each comes in the colour it was made in:
**Original**, over the other colours, is that one. Any other colour dyes the
cloth and leaves the stitching, the buttons, the soles and the tartan's stripes
as they are. (A look saved before 0.16.0 wears the nearest of these to what it
had on, in the colour picked for it, if one was.)

<p align="center">
  <img src="docs/arcade/clothes.png" width="98%" alt="The clothes on both characters, one outfit each: the pocket tee with classic jeans and running shoes, the oxford shirt with chinos and loafers, the hoodie with joggers and high-tops, the flannel shirt with cargo pants and boots, the henley with corduroys and sandals, and the prize counter's: the sheriff's shirt with clown shoes, and the glowing mesh shirt and pants with the light-up sneakers">
</p>

**Every colour is its own**: the eyebrows, the facial hair and the hair, the
earrings, the necklace and the wrist, the underwear and the undershirt each
take a colour of their own (a look saved before 0.8.0 gives the brows and the
facial hair the hair's colour, and each piece of jewellery the one metal it
had, to start with).

### Settings

**F10** anywhere, or Settings in the menus. LB / RB (or Ctrl+Tab) change tabs.

| Tab | What is in it |
|---|---|
| **Display** | Windowed, borderless or exclusive full screen; the frame rate (30, 60, 120, 144, uncapped) and vsync; smooth edges (multisampling, off to 8x); the resolution the arcade is drawn at (sharper, full, 3/4, half - the menus stay sharp); the field of view (60 to 110 degrees); the neon glow and how strong; how well Stay Buried is drawn (Low, Medium, High, Ultra) and the way to [its page](#stay-buried); which graphics card is drawing. |
| **Gameplay** | First or third person; mouse sensitivity; controller look speed; invert the up-and-down look; head bob; how strongly an Xbox controller shakes in Stay Buried (Windows); names over heads; how long chat stays on screen. |
| **Sound** | The master volume, and the music (the jukebox's and Stay Buried's orchestra too), footsteps, voices, the games in the room (the air hockey table, the claw machine, Stay Buried's shots and monsters) and the menus each on its own. |
| **Colour** | Ready-made looks (Arcade, Natural, Vivid, Soft, Bright, Noir), or brightness, contrast, saturation and gamma by hand; filters for red-, green- and blue-weak colour vision. The panel moves aside so the arcade shows the change. |
| **Controls** | Every action's key and controller button, changed by clicking it and pressing the new one. |

### Stay Buried

Cabinet 3 plays **Stay Buried**, a looter-shooter for one to sixteen players.
Walk up to it in the arcade and press **E** (X or □ on a pad), and you are in. Or take its sign on
the front screen, which leads to its title screen; **Stay Buried** in the
lobby's menu (**Esc**), on the host's screen and under **Settings > Display**
does too, and the lobby carries on meanwhile.

<p align="center">
  <img src="docs/arcade/looter-shooter-page.jpg" width="80%" alt="Stay Buried's title screen: the Pale Reaper before a huge moon, a mummy, a zombie, the gravedigger, a risen guard, a skeleton in a hat and a banshee beside it, the name in letters of cracked gold with candles at their feet; below it Play, a slider for the bots and the switch for a challenge, the five high scores, four rooms to walk round in, the speed test, and along the foot Low, Medium, High and Ultra">
</p>

- **Play** goes straight into the game from a lobby. On the front screen it
  opens a lobby on this computer first, just as Host and play does: you sign
  in to it, and friends can join you there.
- **Bots** play along if you want them to, as many as you say (for whoever
  hosts), and **Challenge** makes the next run one in which ammo has to be
  found.
- **The high scores** are the five best runs there have been in the lobby you
  are in, or, on the front screen, in the one you open on this computer.
- **Four rooms** can be walked round in [without a fight](#four-rooms-to-walk-round-in),
  and the speed test says how fast they are drawn here.

<p align="center">
  <img src="docs/arcade/looter-shooter-cabinet.jpg" width="60%" alt="Stay Buried's cabinet between two of the arcade's plain ones: black oak bound with iron, a lit sign with the Pale Reaper before the moon and the game's name, the title playing on a screen framed in stone, two pistols on chains on its panel, the Barrow Beast on its front, and on top of it a gravestone that says Here lies Player One, a lantern, and a bony hand on its way out">
</p>

The cabinet's own screen shows what the game is like, its high scores, and,
while somebody plays, who is out there and how they are doing.

#### A run

You meet in a gatehouse, choose a door, and go through room after room, each a
little harder than the last. There is no last room: it goes on until everybody
is down at once.

<p align="center">
  <img src="docs/arcade/looter-shooter-run.jpg" width="80%" alt="In the middle of a run: four players on a hill in a graveyard 500 meters wide, a sniper rifle with a brass scope in hand, zombies and a ghost coming up between the graves, a friend firing beside you, and beyond them a castle wall with fires on it, a ruined abbey, chapels with lit windows and hills under a cloudy night sky">
</p>

- **A room** sends its monsters in waves; whatever is far off runs until it is
  near, and the last few are pointed out. Once the last one has fallen, two to
  four doors rise round its edge. Through each you see the next room itself,
  and it says how large that is and what there is twice as much of in there:
  guns, items, ammo or coins. When half of you stand at one door it takes
  everybody along after ten seconds, or after three once all of you stand
  there, and there is no way back.
- **No room comes twice.** The game puts each one together anew: with a roof over
  them **crypts**, **catacombs**, **chapels** and **flooded tombs**, and under
  the sky **graveyards**, **ruins** and **swamps**, on clear, hazy and rainy
  nights. A house (16 meters), a hall (40) and a field (100) are there for
  everyone, a stadium (230) for three or more, and five stadiums (500) for six
  or more. One door in ten leads to a tomb or a graveyard that was built stone
  by stone and is the same every time. From the fourth room on about one in three
  has **fog**, which hides whatever is more than 24 meters away, and **mud**,
  which slows you to two thirds.

  <img src="docs/arcade/looter-shooter-rooms.jpg" width="100%" alt="Six rooms the game has put together: a crypt, its long nave in torchlight with moonlight falling through the broken vault; a catacomb, a tunnel between a wall of stacked bones and shelves for the dead; a chapel's aisle with stained glass and a black and white marble floor; a flooded tomb, a boat in the dark water before brick arches; a ruined abbey beside a moonlit path; and a swamp in fog, a hut on stilts behind a tree on its roots">

- **Twelve kinds of monsters** turn up one after the other over the first ten
  rooms. You can tell them apart by their outlines in fog, their eyes say what
  they are (amber for those out of the graves, green for mummies, pale blue for
  whatever floats, red for those who carry guns), and you hear where each of
  them is. Every one shows what it is about to do before it does it, and there
  is a way out of everything they do. A **shove** throws back whatever is in
  front of you.

  <img src="docs/arcade/looter-shooter-monsters.jpg" width="100%" alt="The twelve monsters in a graveyard at night: a zombie, dried onto its bones; a ghost, a skeleton in a glowing shroud; a crawler, half a zombie on its hands; a skeleton in a hat and boots, taking aim with a rifle; a mummy with green eyes, both arms raised; a grave hound, all ribs and teeth; a bloated corpse, fire in the cracks of its belly; a spectre, a king's robes and an iron crown with nobody in them; the gravedigger, a giant with his shovel raised and a lantern at his belt; a wraith, black and in rags, its claws spread; a banshee with her hair standing on end, screaming; and a risen guard in plate armor with a machine gun and a red light behind its visor">

  | | From room | What it does | What helps |
  |---|---|---|---|
  | **Zombie** | 1 | Walks at you and claws; throws stones where it cannot get to you | Step back from the blow, or shove it |
  | **Ghost** | 1 | Floats over everything and throws cold fire | A step aside: its fire is slow |
  | **Crawler** | 2 | Half a zombie, low and quick | Aim low |
  | **Skeleton** | 3 | Takes aim with an old rifle from far off, then has to load; a bayonet up close | Run across its aim |
  | **Mummy** | 4 | Slow and tough; one blow with both arms | Step back while its arms are up |
  | **Grave hound** | 5 | Runs circles round you almost as fast as you sprint, then leaps | Step aside when it crouches |
  | **Bloated corpse** | 5 | Bursts when it reaches you, or when it is shot, and hurts everyone near it | Shoot it while it is among the others |
  | **Spectre** | 6 | Has an overshield, keeps its distance and sends three bolts, one after the other | Keep moving to one side |
  | **Gravedigger** | 7 | A giant whose shovel comes down before him, or goes all round him | Keep out of its reach; he is slow to turn |
  | **Wraith** | 8 | Has an overshield, is quick, and drains you from a few steps away | Hit it hard, or get something between you |
  | **Banshee** | 9 | Has an overshield, draws breath and screams at everyone within 12 meters | Shoot or shove her before the scream comes |
  | **Risen guard** | 10 | Has an overshield, armor and a machine gun | Run across its fire, and aim for the slit in its helmet |

  An **overshield** is a second bar over a monster's health: burning does
  nothing to it, and electric ammo tears it off.
- **Every tenth room is a boss's lair**, and each door before it says whose. None
  of the three comes back before you have met the others. Each is stronger the
  farther you are and the more of you there are; each has a spot that hurts it
  far more than any other; and every quarter of its health that you take gives
  all of you 60 health and some ammo, and calls some of the dead to its side.

  <img src="docs/arcade/looter-shooter-bosses.jpg" width="100%" alt="The three bosses in the same graveyard: the Pale Reaper, a hooded giant with a scythe and an hourglass; the Barrow Beast, a horned skull on six legs of bone with standing stones and spears on its back; and the Iron Sexton, a walking machine of iron with a chapel's porch for a chest, a gun for one arm and a drill for the other">

  - **The Pale Reaper**, three times your height, sweeps its scythe in wide arcs
    you can slide under, drives it into the ground where it sticks, and sinks
    away to rise behind one of you. Its face is bare under the hood while the
    scythe is up.
  - **The Barrow Beast** has six legs of bone and hide. It charges, leaps, and
    slams the ground, and the wave of that has to be jumped over. A charge that
    misses leaves it dizzy, with its ribs open over what glows between them.
  - **The Iron Sexton** is a gravedigger's walking machine with something dead at
    the levers, a gun on one arm and a drill on the other. The furnace on its
    back is open to whoever gets behind it.
- **Guns** come in seven types: pistol, SMG, shotgun, machine gun, LMG, sniper
  rifle and rocket launcher. A gun's color says what it does: red is damage and
  fire rate, green is accuracy and kick, blue is handling, reload and magazine,
  and the brighter the better, up to a white one, which is very rare. Its
  parts say it too: one that shoots straight has a long barrel, one that holds
  a lot a large magazine. You carry three. A found one shows how it compares
  with the one in your hands; it changes places with that one when you have
  three already, or goes into the bag. Only a rocket hurts whoever fired it.

  <img src="docs/arcade/looter-shooter-guns.jpg" width="60%" alt="The seven types of gun hovering in the tomb, each glowing in its own color under a column of light: above, an orange sniper rifle, a red rocket launcher and a green LMG; below, a purple pistol, a light blue SMG, a golden machine gun and a light blue shotgun">
- **Ammo** comes in four kinds, and every gun takes all of them; change it at
  any time. **Kinetic** knocks back. **Fire** goes on burning. **Ice** slows
  whatever it hits. **Electric** tears off overshields. You have up to 600 of
  each on you; with next to no kinetic left you slowly find a little more, and
  once most of you have run dry a box of it turns up nearby, with an arrow to it.
- **Items**: eight powerups and five grenades. Walk over one to take it. Ten
  slots at the foot of the screen hold three of a kind each, or a spare gun.

  | | |
  |---|---|
  | Reload | Reloads take half as long, 20 seconds |
  | Speed | 30% faster on your feet, 20 seconds |
  | Damage | Half as much damage again, 15 seconds |
  | Element | Whatever you have loaded always takes hold, and harder, 15 seconds |
  | Jump | Jump twice as high and dash twice in the air, 30 seconds |
  | Auto-aim | Your shots find the weak spots, 10 seconds |
  | Health | 60 health at once |
  | Shield | 75 on top of your health, until it is used up |
  | Grenades | A plain blast, or one that burns, freezes, strips overshields or throws everything back |

- **What monsters leave behind.** Ammo and coins go to everyone in the room the
  moment one falls. Items and guns lie there until somebody takes them, and
  every cleared room leaves a gun for each of you.
- **The challenge** is a switch on the title screen, for whoever hosts: ammo does not
  come back by itself then, and nobody is handed any for a monster. It lies
  about in boxes that glow, some there from the start and more where
  monsters fall; whoever walks over one opens it for everyone in the room, and
  when you run low arrows point to the nearest. Points count half as much
  again. It goes for the next run that sets out.

  <img src="docs/arcade/looter-shooter-challenge.jpg" width="60%" alt="A challenge in the tomb: an open box of glowing cartridges on the flagstones, 14 rounds of ammo left, a zombie and a ghost on their way, and marks that point to more boxes and say how far they are">
- **Down is not out.** You have 100 health, and it mends by itself up to 60
  after five quiet seconds. At none you are down for thirty seconds, and a
  friend who holds **E** beside you for three gets you up. If nobody comes you
  watch the others until the next room. Alone, you get up by yourself once in
  a run.
- **What is home is safe.** After every fifth room a shrine rises that sends
  guns, items, ammo and coins home. When a run ends, half of the coins you have
  on you come home too, and everything else on you is lost. What is home waits
  in the chest in the gatehouse, to be taken along on the next run: up to ten
  guns, ten stacks of items, 600 of each kind of ammo and any number of coins.
  It is kept with your account on that host.
- **The shop** stands beside the chest and takes those coins: six guns, new ones
  every time you come home and as bright as what lies in the deepest room you
  have reached, and ammo of each kind. The brighter a gun, the steeper its
  price: 120 coins for a plain one, almost 5,000 for a white one.

  <img src="docs/arcade/looter-shooter-shop.jpg" width="60%" alt="A player with a shotgun before the shop, under the wooden roof in the gatehouse: a dark cabinet edged with brass, six guns in lit niches, each niche in its gun's color, below them a glass of each of the four kinds of ammo, and beside it the chest, light coming out under its lid">
- **In the gatehouse nothing is used up**: your guns, all four kinds of ammo and
  what is in your bag can be tried on its straw men. One of them has an
  overshield. Behind them a way leads over the walls, with gaps to jump and to
  dash across, beams to slide under and ledges to climb.

  <img src="docs/arcade/looter-shooter-gatehouse.jpg" width="60%" alt="The gatehouse at night: a paved way across a castle yard to three gates, one glowing green and one blue, a great fire with benches and tents on the left, on the right the bookmaker's stand with a great glowing token over its counter and the shop under a slate roof, and beyond the walls ruins against the clouds">
- **The score** counts what you beat, the friends you got up and the rooms you
  cleared, each worth more the farther you are. **Tab** shows everybody's.
- **Wagers** work as at [every other cabinet](#tokens-and-wagers). At
  the bookmaker's stand in the gatehouse, on the way to the gates, you put
  tokens on the run, and see what everyone else has put down, what each place
  would win and the high scores. They are staked as you all set out, and with
  two or more of you there is something to win: when the run is over the places
  go by score. Whoever leaves on the way loses their wager, and whoever joins
  on the way plays for fun until the next run.

  <img src="docs/arcade/looter-shooter-bets.jpg" width="60%" alt="The bookmaker's sheet in the gatehouse: on the left the wager, 30 tokens, with buttons for more and less, and what each place would win with it in tokens, tickets and prizes; on the right what each of the eight players has wagered, and the five high scores">
- **The five best runs** of a lobby are kept with its accounts, and stand on the
  cabinet's screen, on the title screen and at the bookmaker's. A new high
  score is called out to the whole arcade.
- **An orchestra plays along**: a tune while nothing moves, a beat as soon as
  something does, drums as it comes close, and the brass when there is hardly
  a way out. Each kind of place has its own piece, and so has each boss. And
  every place sounds like what it is: a crypt's echo, the drip and the splash
  in a flooded tomb, crickets and frogs in a swamp, thunder over the rain.
- **Friends** who come in the middle of a run wait in the gatehouse and join
  you at the next door. **Bots** come along too: the title screen and the
  game's own menu have a slider for them. They wager, go to the door you
  choose, fight, and help you up; one leaves again when a friend finds the
  lobby full.

| | Keyboard and mouse | Xbox controller |
|---|---|---|
| Move, look | W A S D, mouse | Left stick, right stick |
| Sprint | Shift (hold) | Click the left stick |
| Jump | Space | A |
| Climb: up to 2.2 m, whatever you jump at | Space | A |
| Dash: 5 m the way you are going, once in each jump | Space again in the air | A again in the air |
| Crouch | C or Ctrl (hold) | B (hold) |
| Slide | C or Ctrl in a sprint | B in a sprint |
| Shoot, aim | Left mouse, right mouse (hold) | RT, LT (hold) |
| Reload | R | X (tap) |
| The next kind of ammo | F | D-pad up |
| Take a gun, open the chest, the shop or the shrine | E | X (hold) |
| Put a gun you found into the bag instead | B | D-pad down |
| Help a friend up | E (hold) | X (hold) |
| Shove what is in front of you, every three seconds | V | Click the right stick |
| Change guns | 1, 2, 3 | Y |
| Choose an item | Mouse wheel | D-pad left and right |
| Use it, or throw it | Q | LB |
| The bag, and everybody's score (hold) | Tab | View |
| Look at yourself (hold) | O or middle mouse | D-pad down |
| Chat, the menu | Enter or T, Esc | RB, Menu |

All of them can be changed, under **Settings > Controls > In Stay
Buried**. A sprint leaves no hand for aiming, and what you carry slows
you: a rocket launcher more than a pistol. Mud slows everyone. Whoever is
wedged in somewhere gets out by pushing on for a moment: they squeeze through,
or climb out.

#### Four rooms to walk round in

**The tomb**, **The graveyard**, **A flooded tomb** and **A ruined abbey** on the
title screen lead into four of the rooms with nothing to fight in them, to walk round and
look at in peace: at the stone, the light, and - one at a time, right in front
of you - all twelve monsters and the three bosses.

| | Keyboard and mouse | Xbox controller |
|---|---|---|
| Walk, look, run, crouch | As in the lobby | As in the lobby |
| Shoot (a mark in what is hit, its sparks and chips) | Click, or hold | RT |
| The next of the dead to look at: twelve monsters, three bosses, then nobody | E | LB |
| The picture the room is made after (hold; the tomb and the graveyard) | Tab | View |
| Rain, in the graveyard | R | X |
| The next room | G | Y |
| Low, Medium, High, Ultra | 1, 2, 3, 4 | D-pad left and right |
| The menu: the speed test, leave | Esc | Menu |

**How well all of it is drawn** is a setting of its own, along the foot of the
title screen; the lobby's settings do not change it. High is what it is made for.
Medium leaves out what is seen least, Low is for graphics built into the
processor (a smaller picture, no mirrored floors, simpler shadows), and Ultra
is for cards with time to spare. Until you pick one, the game goes by the name
of your graphics card.

**The speed test** walks through all four rooms at each of the four, twenty-three
of the dead of all twelve kinds coming toward it: sixteen walks of eight seconds. It
says how many frames a second each kept, how slow the slowest were, and which
quality suits this computer (sixty a second or more in every room). Run it in
full screen, with nothing else busy. It writes all of it to
`logs/speed-test.txt`.

---

## Saves and versions

**Where the saves are.** Outside the game's folder, so that a new version of
the game - a new zip, unzipped somewhere else - finds them:

| | Windows | macOS | Linux |
|---|---|---|---|
| Folder | `%APPDATA%\Larsons Arcade` | `~/Library/Application Support/Larsons Arcade` | `~/.local/share/larsons-arcade` |

- `player.json`: your name and look, and the lobbies you have accounts in
  (the address, the account's name, and its tokens, tickets and prizes when
  you last played - the host keeps the real numbers). Never a PIN.
- `host/accounts.vault` and `host/accounts.key`: the accounts of the lobbies
  you host (and the high scores of the pinball tables and of Stay Buried). **Keep the two together**: copying both moves the accounts to
  another computer; without the key the accounts cannot be read. Each save
  is written beside itself first and the copy from before kept as `.bak`, so
  a crash halfway never leaves half a file. If the accounts cannot be read
  (the key missing, or another computer's), the lobby does not open and says
  why - it never starts over on top of them.

`--saves=<folder>` (or `-Dlarsons.saves=<folder>`) keeps them somewhere else.

**Between versions.** Every save notes the version of the game that wrote it.
A newer version reads an older save as it is; what a newer version wrote that
an older one does not know is kept and written back untouched; and a save in a
form an older version cannot follow is left alone (the accounts), or kept
aside as a copy (`player.json.from-<version>`) before anything is written.

**The version number** is written once, in `GameVersion.java`; the jar, the
front screen and the saves take it from there. [CHANGELOG.md](CHANGELOG.md)
says what each version brought. A host lets in only players of the same
version, and says both numbers when they differ: share a new zip with
everyone when it changes.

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
| Your mallet, at the air hockey table | Mouse (W A S D too) | Left stick |
| The claw, at the skill crane: move it, drop it (and Play between plays) | W A S D; Space or E | Left stick; A or X |
| The skill crane's pit from its side, and back | V | Y |
| The flippers, at a pinball table | Left Shift or Z, Right Shift or / (the arrow keys and the mouse buttons too) | LB or LT, RB or RT |
| The plunger: hold to pull it back, let go to launch (and Play between games) | Space or Down (hold); Play: Space or E | A (hold), or the left stick drawn back; Play: A or X |
| Nudging the pinball table (too often and it tilts) | A, D, W | Left stick, pushed |
| Closer over the playfield, and back | V | Y |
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
build/distributions/Larsons-Arcade.zip     (about 465 MB)
  Larsons-Arcade/
    larsons-arcade.jar        the game, LWJGL and its natives for Windows, macOS and Linux (x64 and ARM64)
    Play on Windows.bat       double-click to play (checks for Java 21, opens the download page if missing)
    Play on Mac.command
    Play on Linux.sh
    HOW TO PLAY.txt           installing Java, starting, hosting, port forwarding, controls, what to do if ...
    assets/models/            the arcade room, the cabinet, the two characters
    assets/shooter/           Stay Buried's rooms, monsters and guns
    assets/sounds/            the sounds, the music, and the jukebox's songs (assets/sounds/jukebox)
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
`assets/models/arcade_room.glb` (and the casino from `casino_room.glb`), keeps the players' accounts in the same place
as the host's screen does ([Saves and versions](#saves-and-versions); or
`--saves=<folder>`), prints its version, the addresses players use and where
the accounts are, and keeps a log on the console. Its commands:

| Command | What it does |
|---|---|
| `players` | Who is in: id, name, tokens, ping, the cabinet they sit at. |
| `say <text>` | A line to everyone, from the host. |
| `kick <id> [why]` | Send a player away. |
| `ban <id> [why]` | Send a player away for good: their account, and the address they are on. |
| `bans`, `unban <number>` | The bans, numbered, and lifting one. |
| `accounts` | Every account: tokens, tickets, prizes, when it was last seen. |
| `resetpin <name>` | Clear an account's PIN, for a player who forgot it: their next sign-in sets a new one. |
| `give <name> <tokens> <tickets>` | Give an account tokens and tickets (`give Ann 100 0`; a minus takes them back, never below none): they are told at once if they are in the lobby, or when they next join. |
| `giveall <tokens> <tickets>` | The same to everyone in the lobby. |
| `challenge on`, `challenge off` | Make [Stay Buried](#stay-buried)'s next runs challenges, in which ammo has to be found, or ordinary ones. |
| `stop` | Close the lobby. |

---

## Trying things out

**Bots** are players the game runs, for trying a lobby out alone: they join
like anyone (a lobby lets in only four at once from one address, so they come
one after another), signing in to accounts of their own (with PINs only that
host can make), in a look picked at random, then wander the arcade - walking
to a spot, standing a while, now and then waving, dancing, hopping or saying
something. When you sit down at a cabinet, some come over, wager a few tokens
and play. When you go into Stay Buried they come in after you, follow you
from door to door and play along. The host sets how many there are on its title screen too,
and a bot leaves when a friend finds the lobby full.

The command line's options (after `--args=` with Gradle, or after the jar):

| Option | What it does |
|---|---|
| `--screen=launch\|host\|join\|server\|lobby\|wardrobe` | The screen to start on: `lobby` hosts and joins at once, `server` hosts and shows the host's screen. |
| `--screen=looter` | Stay Buried's title screen. |
| `--screen=shooter` | Hosts a lobby and goes into Stay Buried's gatehouse at once (`--open=pause` with its menu up, `--open=around` seen from outside, `--open=bets` at the bookmaker's). |
| `--screen=tomb\|graveyard\|flooded\|abbey\|speedtest` | One of Stay Buried's test rooms, or their speed test begun at once. |
| `--room=house\|hall\|field\|stadium\|five` | With `shooter`: every door leads to a room of that size (or `tomb`, `graveyard`: the two that are the same every time). |
| `--bots=N` | With `lobby`, `server` or `shooter`: N players run by the game (up to 15). |
| `--port=7777` | The port to host on. |
| `--join=host:port` | With `lobby`: join that lobby instead of hosting. |
| `--name=...`, `--look=...` | The player's name and look (as the wardrobe saves them). |
| `--pin=......` | Sign in with that PIN by itself, as `--name` (making the account the first time): for trying things out. |
| `--saves=folder` | Keep the saves (the player's, the host's accounts) there for this run. |
| `--view=first\|third` | The view, for this run. |
| `--open=pause\|chat\|wheel\|players\|settings[:tab]` | A menu open from the start. |
| `--open=cabinet`, `--open=cabinet+ready` | In the lobby: sat down at the nearest cabinet; with `ready`, wagering ten tokens and ready as soon as someone else sits there. |
| `--open=accounts\|bans` | With `server`: the host's screen showing the accounts, or the bans. |
| `--open=give:T:K`, `--open=give-all:T:K` | With `server`: the give window open, T tokens and K tickets typed in, for the first player in the lobby, or for everyone. |
| `--open=gift:T:K` | In a lobby hosted here: the host giving your own player T tokens and K tickets (the note it brings). |
| `--open=orbit\|crouch\|down` | In the lobby: the camera swung round to the front (looking at yourself), crouching, or looking down at your feet; several joined by `+` (`--open=crouch+down`). |
| `--open=override` | In a lobby hosted here: the host's override on (as 1025), for the host and the program's bots, which then wear what can be unlocked. |
| `--open=jukebox`, `--open=jukebox:N`, `--open=jukebox:N:close` | In the lobby: at the jukebox; with N, putting N songs on (a token each) as it opens; with `close`, walking away again once they are on (the song playing shows at the top left). |
| `--open=prizes:<kind>:<n>`, `--open=wheel:N`, `--open=wardrobe:N`, `--open=wardrobe:N:close` | The prize counter at the n-th thing of a kind (`pet`, `clothes`, `room`, `emote` ...), and with `:buy` after it (`--open=prizes:pet:0:buy`) asking the host for it at once (adopting a pet); the emote wheel pointing at its N-th emote; the wardrobe at the N-th thing in its list (0 is the skin, 1 the body's sliders, 2 the face's, 4 the eyes), with `close` already close up (the head and shoulders, or the face for the face's own). |
| `--open=walk\|run\|petting\|treat\|petcam` | In the lobby: going round in a wide circle at a walk or a run (your pet following); turned to your own pet, petting it now and then (`treat`: with a treat in hand, so it is fed); the camera close on your own pet. |
| `--open=casino`, `--open=casino+walk` | In the lobby: walking to the casino's doorway, through it and a few steps in (with `walk`, at a walk), the way the bots go. |
| `--open=poker`, `--open=poker:N`, `+ready`, `+play` | In the lobby: walking into the casino to poker table 1 (or N) and sitting down there; with `ready`, dealt into every hand; with `play`, playing each turn too (checking, calling, folding to big bets). With `--bots=6` the bots come and sit down too, and hands are played. |
| `--open=roulette`, `--open=roulette:N`, `+play` | In the lobby: walking into the casino to roulette table 1 (or N) and sitting down on a stool; with `play`, putting a few of the usual bets down each spin, then Done. With `--bots=4` the bots come and bet too, and the wheel spins. |
| `--open=hockey`, `+play` | In the lobby: walking to the air hockey table and taking its free end nearer you; with `play`, a wager of ten, ready for each game and the mallet played by itself, a bot's way. With `--bots=3` a bot takes the other end and games are played; others come to watch. |
| `--open=watch` | In the lobby: watching the air hockey table from its side. |
| `--open=crane`, `+play` | In the lobby: walking to the skill crane and stepping up to its controls; with `play`, a play after another, the claw steered over a plush that lies clear and dropped, a bot's way. With `--bots=3` the bots come over to watch. `--open=gift:600+crane+play` gives yourself tokens first. |
| `--open=watchcrane` | In the lobby: watching the skill crane from its side (the bots have a go at it now and then when nobody real is near). |
| `--open=pinball`, `--open=pinball:N`, `+play`, `+close` | In the lobby: walking to pinball table 1 (or N, 1 to 3) and stepping up to it; with `play`, a game after another, the plunger and the flippers worked by themselves, a bot's way; with `close`, the view closer over the playfield (as **V**). With `--bots=3` the bots come over to watch. `--open=gift:600+pinball+play` gives yourself tokens first. |
| `--open=watchpinball`, `--open=watchpinball:N` | In the lobby: watching pinball table 1 (or N) over its player's shoulder (the bots play a game now and then when nobody real is near). |
| `--open=slots`, `--open=slots:N`, `+play` | In the lobby: walking into the casino to slot machine 1 (or N, 1 to 32) and sitting down on its stool; with `play`, Auto spinning until stopped. With `--bots=3` the bots take the machines beside it and play too. `--open=gift:600+slots+play` gives yourself tokens first. |
| `--open=blackjack`, `--open=blackjack:N`, `+play` | In the lobby: walking into the casino to blackjack table 1 (or N, 1 to 4) and sitting down on a stool; with `play`, a bet each round (Same bet each round) and the hands played by the book. With `--bots=4` the bots come and sit down too, and rounds are dealt. `--open=gift:600+blackjack+play` gives yourself tokens first. |
| `--open=pause\|speedtest\|rain\|picture\|zombie\|bare` | In a test room: its menu, the speed test's question, rain, the picture it is made after, one of the dead standing before you (`zombie`, `ghost`, `crawler`, `skeleton`, `mummy`, `hound`, `bloated`, `spectre`, `gravedigger`, `wraith`, `banshee`, `guard`, `reaper`, `beast`, `sexton`), or no words on the screen; several joined by `+`. |
| `--camera=x,y,z,yaw,pitch` | The camera put there (metres and degrees), the arcade carrying on; in a test room, stood there. The casino is 100 m away along -z: its entrance's middle is at (0, 0, -86) and its own (x, z) is at (x, z - 100) (`--camera=0,1.75,-95,0,-3` looks from inside it out through its entrance). |
| `--shot=file.png --frames=N` | A picture after N frames, then close (how this README's pictures were taken). |

---

## The models

Everything 3D comes from the **3D-Modeling** repository's `multiplayer_lobby/`
folder, made by scripts run in Blender (5.2, or Blender as a Python module):

| File (in `assets/models/`) | Made by | What it is |
|---|---|---|
| `lobby_feminine.glb`, `lobby_masculine.glb` | `lobby_characters_v2.py` (from `feminine_model_v2/` and `masculine_model_v2/`) | The two characters: about 205,000 triangles each **with the whole wardrobe** - a player wears a small part of it, and only that is drawn. The v2 shirts, pants and shoes among it have their textures beside them, in `wardrobe/` (below). The face's shapes are the v2 models' morph targets: five each for the eyes, nose, mouth, chin and ears on the head, and the brows' five on the brows; the eyes, lashes, brows and facial hair follow the eye, mouth and chin shapes with it. Their clips include `sit`, sitting at a poker table with both hands on its rail. |
| `wardrobe/<item>_color.jpg`, `_normal.jpg`, `_rough.jpg` (54 in all) | `lobby_characters_v2.py` (`lobby_wardrobe_v2.py`, and `lobby_prizes_v2.py` for the prize counter's) | The v2 clothes' textures, the same for both characters: the cloth's colours as Larson made them, its weave and stitching, how rough it is and (in the red of that one) how much of the dye each point of it takes. |
| `arcade_room.glb` | `arcade_room.py` | The room, its decorations, lamps and markers. Among them the air hockey table: its playing surface painted (`textures/arcade_hockey.png`: the air holes, centre line and creases), its rails, each end's in its colour round its goal's slot, the chutes, the score board hung over it with dark windows for the digits, and a `SEAT_` marker at each end where its player stands. And the skill crane: its cabinet painted (`textures/arcade_claw.png`: the marquee, the desk with its joystick and button rings, the coin panel, the backdrop and the sides, made by `arcade_art.py`), its own clear glass, the pit's floor round the chute and the chute's fence, the gantry's rails, its light, the PRIZE door, a `USE_` marker of kind `crane` in the middle of the pit's floor and a `SEAT_` marker where its player stands. And the three pinball tables (their measures in `pinball_layout.py`, the same as the game's `pinball/Playfield`): each cabinet on its legs with its lockdown bar, coin door and backbox, its playfield, sides and backglass painted in its theme (`textures/arcade_pinball_<n>.jpg` and `arcade_pinball_<n>_cab.jpg`, made by `pinball_art.py`), the playfield's walls, posts, lanes, slingshots, the bumpers' bodies, the saucer, the apron, the glass, the backbox's dark windows for the score, a `USE_` marker of kind `pinball` between the flippers (carrying the playfield's measures, for the tests) and a `SEAT_` marker where its player stands. |
| `arcade_theme_office.glb`, `arcade_theme_medieval.glb`, `arcade_theme_beach.glb` | `arcade_room.py` (`arcade_theme_art.py` paints their textures) | The rooms the prize counter unlocks: each a floor, walls, ceiling and lamps in place of the arcade's own, and the light round it. |
| `arcade_cabinet.glb` | `arcade_room.py` | The one cabinet, drawn wherever the room marks one. |
| `casino_room.glb` | `casino_room.py` (`casino_art.py` paints its textures) | The casino: its hall, tables, slot machines, wheels, cage, bar and stage, about 90,000 triangles, with its own markers and lamps (a `SEAT_` marker on each poker chair, roulette stool, blackjack stool and slot machine's stool). The roulette tables' bowls are here; their wheels turn in `poker_props.glb`. Each slot machine's bezel has three openings onto its reels, the lines' numbered tabs either side and its glass; the reels behind them turn in `poker_props.glb`. |
| `poker_props.glb` | `casino_props.py` (`casino_art.py` paints the deck; the poker screen draws the same deck painted four times the size, `assets/casino/poker_cards_large.png`) | What the poker tables deal with: the 52 cards and their back, six colours of chips and the dealer's button, drawn on the felt where the host has dealt them. The cards are laid out as real ones are, so they read either way up: the rank and suit in two corners (the far one upside down), the lower half's pips upside down, the jacks, queens and kings double-headed. And what moves on the roulette tables: the wheel's turning part (its numbered pockets, frets, cone and turret), the ball, the dolly and eight colours of stool chips. The roulette screen draws the same wheel, its bowl, the layout and the chips from `assets/casino/roulette_*.png`. And the slot machines' reels: a tile of drum for each of the 18 symbols (`slot_symbol_<n>`, painted in `slot_symbols.png`, which the slot screen draws too as `assets/casino/slot_symbols.png`) and `slot_blur` for a reel turning too fast to see, laid round each reel's axis where the host's spin has it. And the air hockey table's puck, its mallet (tinted in each end's colour) and the score board's digit segment, which the game lights to make each score. And the skill crane's moving parts (`claw_props.py`): the gantry's bridge, the carriage, the cable, the claw's hub and one finger (drawn three times round it, each opened as far as the host says), its shadow, the joystick and the button; and its eleven plush - a teddy bear, the golden bear (crowned), a puppy, a kitten, a bunny, a duck, a snail, a narwhal, a stegosaurus, a tiger and a space alien (`plush_<kind>`), each its prize's size - laid in the pit where the host has them. And the pinball tables' moving parts (`pinball_props.py`): the ball, a flipper, the plunger and its spring, a pop bumper's cap, a drop target, a standup, a lamp's insert and an arrow, which the game tints in each table's colours, lights and lays on the playfield where the host has them. |
| `pets/pet_<kind>_<n>.glb` (`pet_puppy_0.glb` ... `pet_alien_19.glb`, 55 in all) | `lobby_pets.py` (with `pets_*.py`) | The pets, one file a breed, colour or pattern (`n` counts from 0 in the prize counter's order): about 10,000 triangles each, skinned, with their walk, run, sprint, idle, sit, lie and jump (and, for the puppies and kittens, happy and eat), and their speeds and size in the armature's extras. |

Each is also saved there as a `.blend`, to open and change in Blender. After
running a script again, copy its `.glb` from `multiplayer_lobby/export/` into
`assets/models/` (for the characters, the `wardrobe/` folder too); the tests
check that the characters still have every part and animation the game uses.

To look at the characters up close, the **model sheet** draws a grid of them
as the game does, each in a look, a pose and a framing of its own, into one
picture (it needs a display; `xvfb-run` gives it one on a server):

```
java -cp <the game's classpath> com.larsons.game.tools.ModelSheet spec=sheet.txt out=sheet.png [models=dir] [cols=6] [tile=320x420]
```

Each line of the spec is one picture: `body | look | clip@seconds (or rest) | turn in degrees | framing | label`,
where the look is the wardrobe's (`shirt=hoodie;pants=cargo;shoes=laceup;shoes.color=7a5232;eyes=3;eyes.color=sapphire;chin=2`, with `hide=<part>`
to leave a part out and see what is under it) and the framing is `full`, `upper`, `chest`, `neck`, `waist`, `crotch`,
`feet`, `shoes` (both feet, wide enough for the clown shoes), `lfoot`, `rfoot`, `head`, `face` or `eyes`, and `lit=yes` in the look
lights the light-up sneakers' soles. `models=` points it at freshly built `.glb` files instead of `assets/models/`.
A pet's tile is `pet:pets/pet_puppy_0.glb | variant=0 | clip@seconds | turn | framing | label`, framed `full`,
`top` (from above), `head`, `ears`, `feet` or `@<bone>` (close on that bone, as `@shell`).

**The characters** are Larson's v2 models (`feminine_model_v2/` and
`masculine_model_v2/` in 3D-Modeling), as they are: the body (cut into
regions - head, chest, belly, hips, arms, legs, feet ... - so that clothes can
hide what they cover), its face shapes, eyes (an iris texture painted for each
eye colour), brows, lashes, teeth and tongue, the five kinds of facial hair,
each body's own hairstyle and underwear, the skeleton (Mixamo's bone names and
the face's own bones) and its 25 animations: the idle, the walk, run, sprint,
crouch and jump, the fall, the talk, the laugh, surprise, cry and anger, the
wave, the cheer and the dance, and the prize counter's: the finger gun (with
a wink), the ballet pirouette, the dap, a facepalm for "Bruh", a bell rung and
two thumbs up for "Taco Bell", the weighing hands of "Six Seven", and a pat and
a treat held out for the puppies and kittens.

Their shirts, pants and shoes are the v2 models' own too
(`lobby_wardrobe_v2.py`), made to be worn over one another, any with any:
pockets laid on the cloth, a shirt's hem let out over every waist and moving
with it, the pants' over boots and socks. The prize counter's five are made
from the same pieces (`lobby_prizes_v2.py`), the socks on the v2 feet, and the
necklaces hung over each shirt. The rest of the wardrobe (hairstyles, hats,
glasses, earrings, watches, undershirts, underwear) is the one made for the
earlier characters (`lobby_characters.py`, kept in
`multiplayer_lobby/export/v1/`), carried over onto the v2 bodies by the
script - each garment kept to the skin it lay on, hats and glasses moved
whole - but not made again for them: some of it fits loosely until it is.
Every wardrobe item is a part of
the model named `<slot>_<style>` (`shirt_hoodie`, `hat_beanie` ...), skinned to the
same skeleton, and says which regions it covers; the game shows the worn parts
and the skin nothing covers, and tints each with the player's colours (the
textures are neutral for that; the v2 clothes' have their own colours, and the
player's takes the place of the cloth's own dye, texel by texel).

**The pets** are built in Blender from smooth shapes blended together into one
skin, its coat (or shell, scales or pattern) painted texel by texel with soft
shading in its creases, then rigged and animated by the script: a breed changes
the shape, the coat and the gait. The puppies, kittens, tiger and stegosaurs
share one four-legged body plan, and the lizard, the snail, the narwhal and the
alien each have their own.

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
whatever its copy of the model says. Its floor, walls, ceiling, doors and
posters are one part, `arcade_shell` (with its lamps marked `shell`), which
is what a room from the prize counter takes the place of: that room's model
brings its own surfaces and lamps (`flicker` on a flame's) and, on an empty
named `THEME`, the light round it - the sky and ground light, the fog, the
colour behind everything and, outdoors, the sun.

**The casino** is a model of its own, marked the same way (it has no spawns:
everyone arrives in the arcade; every `USE_*` in it is of kind `casino`), with
its light on an empty named `ENV` (as a room's `THEME`). The two are joined by
a pair of empties: the arcade's `PORTAL_casino`, the middle of the door frame's
sill, and the casino's `PORTAL_arcade`, the middle of its entrance's, each
with the way its front faces (`yaw`), its opening (`width`, `height`) and where
it leads (`to`). The game stands the casino 100 m away from the arcade, along
-z, so the two never overlap, and makes the pair one doorway: walking through
one from in front comes out of the other, going on the same way. The room's
boxes, its things to use and its two rooms and their doorway go to every
player the same way.

**Stay Buried's cabinet** (`assets/models/arcade_cabinet_03.glb`) is a cabinet
of its own, made by `cabinet.py` in the same repository's `looter_shooter/`
folder: the size of the others and in the same place, but of oak and iron, with
a sign that is lit from within, two pistols on chains to play it with, and a
little graveyard on top. `cabinet_art.py` paints its sign, its front and the
title's picture out of photographs taken in the game and the lettering, which
`title.py` renders. What plays on its screen the game draws itself
(`mp/CabinetScreen`): any cabinet whose model has a surface called
`cabinet_screen` can have a picture that moves, and a cabinet gets a model of
its own by a file named after it, `arcade_cabinet_<number>.glb`.

**Stay Buried's rooms** (`assets/shooter/`) are made in the same
repository's `looter_shooter/` folder, and `to_game.py` writes them for the
game. Nearly all of them are put together out of pieces: `kit_crypt.py`,
`kit_catacomb.py`, `kit_chapel.py`, `kit_cistern.py` (the flooded tombs),
`kit_yard.py`, `kit_ruins.py`, `kit_swamp.py`, `kit_gate.py` (the gatehouse)
and `kit_things.py` (what stands about in them) build a family of them each,
462 in all, on one grid and with one set of materials (`masonry.py`), into
`kit/<family>.shapes` and `.json`. Two were built whole, `tomb_hall.py` and
`churchyard.py`: `rooms/<room>.shapes` (every corner and triangle, packed) with
`<room>.json` (its lamps, flames, fog, sky, how thick the grass grows, what each
surface is made of). The parts
the guns are put together from, the items, the shop, the shrine and the boxes of
ammo are in `things/`,
and each surface's colour, bumps and roughness in `surfaces/`. The twelve
monsters and the three bosses are in `monsters/`, one script each (`risen.py`,
the zombie, `ghost.py`, `crawler.py` and so on, to `reaper.py`, `beast.py` and
`sexton.py`); those on two feet move by recordings from Carnegie Mellon
University's motion capture database
(mocap.cs.cmu.edu, created with funding from NSF EIA-0196217). What one walks on,
runs into and shoots at in a room is much plainer than what one sees of it:
`<room>.ground` and `kit/<family>.ground`, in `src/main/resources/shooter/`,
because the host needs it whether or not anything is ever drawn. How light
spreads through the tomb and the graveyard, and how dark their corners are, is
worked out here, once, and kept beside the room in `<room>.light`; for a family
of pieces it is only how open each corner of them lies, in `<family>.open`:

```
./gradlew roomLight                  # all of them (some minutes)
./gradlew roomLight -Proom=tomb      # one, or one family of pieces: -Proom=crypt
```

A finished room that has changed since is worked out again as it loads, more
roughly; pieces that have changed have to go through this again.

---

## The music

The arcade's twenty songs are its own: funky, retro remakes of the songs written
for Larson's Game - the same tunes, played by a disco, funk, soul or synth band
(slap bass, clavinet, wah guitar, horns, strings, organ and drum machines). Each
is a real MIDI file in [`music/`](music/README.md), a track per instrument, named
and ready to open in FL Studio or any DAW, and `tools/music/songs.py` renders it
to the MP3 the game plays (`assets/sounds/music/<id>.mp3`): FluidSynth plays it
through the FluidR3 General MIDI SoundFont, its last chord rings out, and the mix
is mastered to -21 LUFS. The lobby shuffles them, each once through, and the
jukebox has them too. [`music/README.md`](music/README.md) lists them - key,
tempo, length and how each one goes - and how to make them again. The medieval
versions are kept in `larsons unfinished game/`.

**Stay Buried** has an orchestra. Its twelve pieces are written as notes too, in
`tools/music/looter_shooter.py`: one for each kind of place (the gatehouse,
under the ground, among the graves, in the ruins, in the swamp), one for each of
the three bosses, and four short ones for a room that is cleared, a boss that
appears, one that falls, and the end of a run. `tools/music/orchestra.py` plays
them through the MuseScore General sound set into
`assets/sounds/looter_shooter/score_*.mp3`. The long ones come in layers that
all run side by side - the bed, the quiet tune, the beat, the drums, the brass -
and the game fades them in and out by how near the danger is and how you are
doing (`audio/Score`, `mp/ShooterMusic`), so that nothing ever starts over in the
middle of a fight. They are read from their files a piece at a time while they
play, so that they take next to no memory.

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
- **Signing in.** Before anyone is let in, the host sends a fresh X25519 key
  for that connection; the player's game agrees a secret with it and seals
  the name and PIN with AES-256-GCM, so someone watching the line never sees
  the PIN. (It cannot prove which computer is the host - that would take
  certificates - one more reason to keep the PIN to this game.) The host
  checks it against the account's PBKDF2 hash (120,000 rounds, salted) on a
  thread of its own, so the lobby never waits on it.
- **The host keeps the books.** Tokens, wagers and rewards live on the host
  (`tokens/Match` runs a cabinet's rounds, `tokens/Rewards` is the table);
  the players are told their balance and what changed, and a player's game
  can ask for a wager but never set a balance.
- **The host deals.** Each poker table is the host's (`casino/Holdem`: the
  rules; `casino/HandRank`: what five cards of seven are worth): it shuffles,
  deals, takes each bet from the account and pays each pot, and tells each
  player the table as they may see it - their own cards, nobody else's until
  the showdown. Sitting down puts the player in a chair the host holds them
  in (the sitting is part of everyone's copy of them). The roulette tables are
  the host's too (`casino/Roulette`: the rules; `casino/Wheel`: the wheel and
  every bet on its layout): it takes each chip from the account as it goes
  down, draws the pocket and pays the winners; it tells everyone the pocket
  and a seed, and each game works the ball's way into that pocket out for
  itself (`casino/Spin`), so every screen shows the same spin. The slot
  machines are the host's as well (`casino/Slots`: a machine and its
  player; `casino/Reels`: the themes, strips, lines and pays, and how a
  spin looks): it takes a spin's tokens, draws where each reel stops, tells
  everyone where they turn from and to and how far into the spin it is,
  and pays the lines once they have landed - every game turns the reels the
  same way to the same stops on the host's clock (`ReelMotion`). And the
  blackjack tables (`casino/Blackjack`: the shoe, the bets, insurance, the
  moves, the dealer's hand and the pay, and the basic strategy the bots play
  by): it takes each bet from the account as it goes down, deals every card,
  plays the dealer's hand and pays each hand; the dealer's card face down is
  sent as a blank until it is turned over.
- **The host plays the air hockey.** The table's puck and mallets are the
  host's (`hockey/Rink`: the rink, its rules and its physics, with nothing
  random and no clock read; `hockey/AirHockey`: a game of it, played as a
  cabinet's round through `tokens/Match`): each tick it moves each mallet
  toward where its player aims it - the aim rides with their inputs - and
  the puck off the rails, the posts and the mallets, and puts the whole
  rink in every snapshot. A player at an end plays their own aims on from
  the newest snapshot, the way they play their own moves, so their mallet
  and the puck off it answer at once; a difference from the host's word is
  smoothed away. Everyone else sees the host's rink a moment late, with the
  players (`mp/HockeyView`).
- **The host plays the claw.** Each skill crane is the host's (`crane/Crane`:
  the claw, its moves, its grip and the plush's fall, roll and settling;
  `crane/Plush`: what is in the machine and what each brings): it takes a
  play's tokens, moves the claw by its player's stick and button - they ride
  with their inputs - rolls whether the claw holds on to what it closed on
  and where it lets go, pays what goes down the chute, and puts the machine
  in every snapshot (its plush only while they move, and every half a second
  when they lie still). The player at the controls plays their own stick on
  from the newest snapshot, so the claw answers at once; everyone else sees
  the host's claw a moment late (`mp/CraneView`).
- **The host plays the pinball.** Each table is the host's
  (`pinball/Pinball`: the balls, flippers, plunger, bumpers, targets and
  lanes, and a game's rules; `pinball/Playfield`: where everything is):
  it takes a game's tokens, moves the table on by its player's flipper
  buttons, plunger and nudges - they ride with their inputs - with nothing
  random and no clock read, pays the score in tickets, keeps each table's
  high scores with the accounts, and puts every table with a game on in each
  snapshot (and the rest now and then). The player at the table plays their
  own buttons on from the newest snapshot, so the flippers answer at once;
  everyone else sees the host's table a moment late (`mp/PinballView`).
- **Stay Buried has a world of its own** on the host (`shooter/Run`,
  the run from the gatehouse on, and an `Arena` for each room of it, on a
  thread of its own, so the lobby never waits for it; `net/ArenaHost` joins it
  to the lobby), 60 ticks a second like the lobby. A room is never sent: each
  computer makes the same one out of a size and a number, and those behind the
  next doors are made while you are still busy in this one. Each player's
  moves are worked out twice, by their own game at once and by the host a
  moment later, from the same keys through the same sums (`shooter/Motion`,
  `shooter/Hands`), which come out the same to the last bit on every
  computer; so the two only part when a packet comes too late, and then the
  player is put right by a few centimetres. Everyone else and every monster is
  seen a moment late, smoothly. With each tick's keys a player says which
  moment of the host's world they were looking at, and the host judges their
  shot by where the monsters stood in that moment: what you saw yourself hit,
  you hit. Sixteen players and sixty monsters come to about 210 kilobits a
  second for each player, four players seldom to more than 85: what has not
  changed is not sent, and the rest is said in few bytes (`shooter/Pack`).
- **Kind refusals.** A full lobby or a different version of the game (both
  numbers said) is said in words, a wrong PIN says how many tries are left, a
  player who floods the host is let go, and strays on the port are ignored
  (every message starts with the game's own four bytes).

The networking is in `net/` (`Server`, `Client`, `Session`, `Protocol`,
`Wire`, `Link`, `Addresses`), the rules both sides share in `lobby/`, the
accounts and saves in `account/` (`Vault`, `Account`, `Pins`, `SignInSeal`,
`PlayerSave`, `SaveFolder`), the tokens and the cabinets' rounds in `tokens/`,
the casino's games in `casino/`, the air hockey in `hockey/`, the skill crane in `crane/`, the pinball in `pinball/`,
Stay Buried in `shooter/`.
The tests run a host and players on real sockets on the test machine.

---

## Under the hood

- **Drawing.** OpenGL 3.3 core through LWJGL: glTF models with skeletal
  animation (blended between clips, skinned on the graphics card) and morph
  targets (the face's shapes: each part's targets in a buffer texture, up to
  eight of them added to its points on the graphics card before the
  skinning), the clothes' weave and shine from normal maps and roughness, up to 32
  lamps lighting each frame, sky-and-ground fill light, fog, the neon's bloom,
  multisampling, and the arcade drawn into a picture of its own (at the
  resolution the settings say) and then fitted to the window with the colour
  settings, the menus drawn sharp over it. Only what the camera sees is drawn.
- **The doorway.** The room the camera is in is drawn as it always was; when
  the casino's doorway is in front of the camera and in sight, its opening is
  marked in the stencil buffer and the other room is drawn into it alone - moved
  to stand behind the opening, with its own lamps and light, clipped to what
  lies beyond the doorway's plane. Anyone halfway through is drawn in both,
  each part clipped at the plane. The camera itself goes through with the
  player (over the shoulder, it can be in the room behind them), and its view
  of the walls, the names over heads and the footsteps heard all go through too
  (`Stage`, `Renderer`).
- **Stay Buried's rooms** have a renderer of their own (`g3d/world/`;
  `WorldRenderer` is where a frame is put together, `Quality` everything that
  Low to Ultra change). The room's depth is drawn first and then each point
  of it lit once, by the lamps of its own cell of a grid cut through what the
  camera sees (`LampCells`), each with a shadow from one large map of them
  (`Shadows`, `Tiles`). Where a room has more lamps than that map has room for,
  the ones that count most where you stand have their places, and they change
  over as you walk (`LampPlaces`). A lamp's faint far light, and all the light
  that bounces off the walls, comes from a grid worked out beforehand
  (`RoomLight`). Fog fills a grid too, lit by lamps and moon, shadows and all
  (`Fog`); wet floors look for what they mirror in the picture itself;
  corners darken by what stands round them. Rain, sparks, smoke and flames
  come after (`Particles`, `Rain`), then bloom and the tone curve. Each frame
  looks from a hair to the side of the last and is laid over it (`Settle`),
  which is what keeps twigs and wet stones still. Grass is only sown when a
  room is read; the card makes its blades itself, bends them in the wind and
  away from whoever stands in it, and leaves more of them out the farther off
  they are (`Grass`).
- **Rooms out of pieces.** Each piece is on the graphics card once, and a room
  is a list of where copies of it stand (`Kit`, `Copies`): some 800 of them in a
  hall, several thousand in five stadiums. The light that bounces round in
  such a room is worked out while it is got ready, from the plain shapes one
  walks on (`RoomLightMaker`), on threads that keep out of the way; so are its
  lamps, its land (`ShooterLand`) and its grass. A hall takes about three
  seconds, and the players are busy in the room before it meanwhile.
- **Doors that show the next room.** Once they have risen, a second renderer
  takes a picture of what is behind each, and of how far off everything in it is
  (`Glimpse`, `ShooterGlimpses`), so that the gate can show it as it looks from
  wherever you stand; at High and Ultra the nearest one is drawn anew every
  second or third frame. The light that falls out of it is that room's.
- **Stay Buried's dead** walk, limp, run, strike and throw by
  recordings of people, bent into what a dead man makes of them (`Bodied`,
  `Walker`). What nobody could record is worked out bone by bone: a crawler on
  its hands, a hound at a gallop, six legs, whatever floats, a machine that
  walks (`Crawler`, `Hound`, `Beast`, `Floater`, `Sexton`). The game sets
  their feet where the ground is (`Steps`), gives them what they carry into both
  hands (`Held`), lets their rags and shrouds swing (`Rags`), bends them where
  they are hit, and when they fall works out each joint of the fall itself
  (`Fall`), or each piece of one that comes apart (`Pieces`).
- **What they do** is the host's to say: each kind has habits of its own
  (`shooter/Habits`, `shooter/Bosses`), and which kinds come into a room, and
  how many, goes by how far the party is and how many they are
  (`shooter/Company`). A blow is an area and a moment (`shooter/Blow`: a circle,
  an arc, a wave that runs out over the ground), so that one can be out of it in
  time, or over it, or under it. What can be hit of one is a few rods
  (`shooter/Shape`), and some of these are only open now and then: the weak
  spots of the bosses.
- **Its sounds** are heard from where they are made: the mixer turns each to
  the ear it comes to, softens it by how far off it is and dulls it by the wall
  that stands between, and what goes to the room's walls comes back from them
  (`audio/SoundMixer`, `audio/Echo`, `ShooterEars`). Each monster has a voice,
  steps and an end of its own (`ShooterVoices`). All of them are made in code, by
  `tools/sounds/looter_shooter.py` and `looter_monsters.py`.
- **Stay Buried's rooms are planned** by the program, out of a size and a
  number (`shooter/Layout`), the same to the last bit on every computer: none
  is ever sent or kept. With a roof over them (`Indoors`) halls, aisles, cells
  and passages are laid out on a grid (`Plan`) that says which wall, pier, arch
  and vault goes where, and each part gets a purpose and the furniture for it
  (`Furniture`); in a flooded one the floor is taken away for basins with
  quays, steps and islands. Under the sky (`Outdoors`) places are chosen first
  (`Places`: a crypt with its yard, a sunken court, a pond; `Ruins`; `Swamp`),
  then the ways between them (`Trails`), then the land is shaped to both
  (`Land`) and filled with graves, thickets and walls, and more of it goes on
  past the edge. A room that turns out to have a door nobody reaches, or a spot
  nobody gets away from, is never used: the next number is taken instead. What is
  stood on, run into, climbed and shot at is plain shapes of their own
  (`shooter/Ground`, a tree of them in `g3d/world/Bvh`), so slopes, stairs and
  rubble need nothing made for them. The host feels its way all over a new
  room once, half a metre at a time, for where one can stand and how one gets
  from there to the next spot, on foot, down over an edge or climbing
  (`shooter/Paths`); while a room is played it works out again and again how
  far it is to the nearest player from everywhere, and each monster goes
  downhill on that. A gun is a single number, and its color is worked out from
  that (`shooter/Gun`), which of its type's parts it is put together from too
  (`Parts`). A grenade or a rocket flies in its thrower's own time, on their
  computer at once and on the host in the same way (`shooter/Charge`). The
  screen is `ShooterScreen` (`ShooterLook`: a room and its lamps for the
  renderer; `ShooterCast`: everyone in it, their guns, shots and sounds;
  `ShooterHud`: what is written over it; `ShooterPockets`: the bag, the guns
  and the ammo on it; `ShooterCard`: what a gun is and does; `ShooterPanels`:
  the chest, the shop, the shrine, the scores and the end of a run), and the
  players' own characters are drawn in the new light with their arms worked out
  to hold a gun (`Fighter`, `Limbs`, `Handling`). Its bots play with the keys a
  player has (`shooter/Wits`).
- **Its fire, ice and lightning** are drawn out of a few simple things in large
  numbers: strips of light that always face you (`Streaks`: tracers, sparks,
  arcs, tongues of flame), clouds with a light in them (`Puffs`), marks on
  walls and floors (`Stains`), shells of glass (`Bubbles`); what burns or
  freezes a monster is worked out on its own skin (`Figure`, `Glsl.TAKEN`).
  `ShooterShots`, `ShooterBlasts`, `ShooterCharges`, `ShooterElements`,
  `ShooterPowers` and `ShooterGains` put them together.
- **Speed.** Models load on two threads behind the loading screen and go to
  the graphics card one a frame. The frame pacer holds the chosen frame rate
  (or vsync) evenly, the collector (ZGC) never stops a frame for more than a
  fraction of a millisecond, and a hang or crash writes a report of what the
  game was doing (`logs/`).
- **The code.** The arcade is `mp/` (the loop and its screens: `Arcade`,
  `LaunchScreen`, `HostScreen`, `JoinScreen`, `ConnectingScreen` (signing
  in), `ServerScreen`, `LobbyScreen`, `CabinetPanel`, `HoldemPanel` (with
  `TableArt`, its cards, chips and badges, and `Betting`, its quick amounts,
  slider and moves made in advance), `RoulettePanel` (with `RouletteArt`, its
  wheel, layout and chips), `SlotPanel` (with `SlotArt`, its symbols, lines
  and meters), `BlackjackPanel` (the dealer's cards and yours, the other
  players' badges on the felt, the betting tray and the moves), `HockeyPanel`
  (the air hockey's score, wager, Ready and the view down the table),
  `CranePanel` (the skill crane's clock, Play, what is in the machine, a win,
  the view in through the glass and from the pit's side), `PinballPanel`
  (the pinball's score, ball and bonus, what just happened, the high scores,
  Play, the view down the playfield and closer over it),
  `WardrobeScreen`, `ArcadeSettings`; the characters and their clothes:
  `Avatar`, `Cosmetics`, `Crowd`, `Reach` (a hand reaching for something,
  leaning over to it); the room: `Stage`, `RoomLayout`, `Assets`,
  `TableProps` (the cards and chips on the poker tables), `WheelProps` and
  `WheelMotion` (the roulette wheels turning, their balls and chips), `SlotProps` and `ReelMotion` (the slot
  machines' reels turning), `BlackjackProps` (the cards and chips on the
  blackjack tables, dealt from the shoe), `HockeyView` and `HockeyProps` (the air hockey
  table as each player sees it: played on at once at an end, the host's
  a moment late round it; its puck, mallets and lit score board), `CraneView` and `CraneProps` (the
  skill crane as each player sees it, its claw, plush, clock and lit button), `PinballView` and
  `PinballProps` (the pinball tables as each player sees them: their balls, flippers, plunger, bumpers,
  targets, lights and the score on the backbox); `Bot`, `Paths` (the
  bots' way round things), `DedicatedServer`), the networking is `net/`, the
  rules both sides share `lobby/`, the accounts and saves `account/`, tokens
  and the cabinets' rounds `tokens/`, the casino's games `casino/`, the air
  hockey's rink, game and computer-played mallet `hockey/`, the skill crane's
  claw, plush and the bots' aim `crane/`, the pinball tables' playfield, game
  and computer-played flippers `pinball/`, the
  version `GameVersion`, the 3D renderer `g3d/` (Stay Buried's rooms
  `g3d/world/`), Stay Buried's moves, guns, monsters and network
  `shooter/` (in `mp/`: its title screen `ShooterPage`, the game itself
  `ShooterScreen`, its cabinet's picture `CabinetScreen`, its echo and air
  `ShooterEars`, its music `ShooterMusic`, the test
  rooms' `TestRoomScreen` and their `SpeedTest`). The
  window, input (keyboard, mouse, controllers, the rebindable controls),
  interface, sound and settings are Larson's Game's, with the arcade's look
  (neon) and actions added.
- **Larson's unfinished game.** The rest of what came over from Larson's
  Game - its world, scenes, sprites, fighting, cards, editor and the tests of
  them, its assets (buildings, levels, scenery, close-ups, the sounds the
  arcade never plays), its medieval songs (their MIDI and MP3s) and its tools - is kept in
  [`larsons unfinished game/`](larsons%20unfinished%20game/README.md), laid
  out as it was here: the engine the mini-games can draw on. The build does
  not compile or test it; its README says how to bring a piece back.
- **The tests.** `./gradlew test`: 756 tests, all of them the arcade's - the
  host and players over real sockets (joining, moving, chat, a change of
  clothes, a full lobby, another version, closing the lobby, removing a
  player), the casino's tables and machines over real sockets (hold'em,
  roulette, the slot machines, blackjack) and their rules (blackjack's
  basic strategy, and what a table keeps played by it, among them), the air
  hockey table's rink
  (the puck off the rails, posts and mallets, goals, the puck sent over from
  a half it stays in, a game to seven, the same on both sides of the wire)
  and a game of it over real sockets with the whole lobby watching, the skill
  crane (a pile settled within reach, the claw steered within the glass and
  dropped by the button or the clock, the fingers closing round what the claw
  came down on, a plush down the chute won and the machine stocked again,
  the pit still again after every play, the same claw on both sides of the
  wire, what plays bring to a careful player and a careless one) and a play
  of it over real sockets (one player at a time, the tokens, the claw the
  same on every screen, what it wins paid, a player who leaves mid-play paid
  all the same), pinball (the ball served and launched round the arch, the
  flippers up and back, a ball on a flipper shot up the table, a ball lost
  early given back, the bonus, the next ball and the game over, a table left
  alone moving on, the lanes and the multiplier, the lock, multiball and its
  jackpot, the extra ball, the tilt, the tickets, the same table on both
  sides of the wire, the ball never through a wall over many games) and
  games of it over real sockets (the same game on every screen, paid in
  tickets, a player who leaves mid-game paid all the same, the high scores),
  accounts over real sockets (making one, signing in, the daily
  tokens once a day, wrong PINs resting an account, a reset PIN, an account
  in use, bans, running out of tries, a round with wagers paid by the table,
  the accounts kept when the lobby closes mid-round), the prize counter over
  real sockets (tickets spent, the sponsored line paying, prizes turned
  away, unlocks kept with the account, a look showing only what its player
  owns, the host's override, each pet adopted a breed not had yet until there
  are none left), the jukebox over real sockets (a token to play a song, a
  token to skip one, everyone told, a player with no tokens turned away), its
  songs read from the sound folder by their files' names, its queue and its
  clock, a song as each player's game plays it (after the lead-in, to its end,
  faded in part-way and out when skipped), the loudness meter against the
  standard's test signal, the counter's catalogue and prices, every pet's model (each
  breed's file, its clips, its speeds and size),
  every room's model and light, every line of the
  reward table and its rounding, a cabinet's rounds (stakes, places,
  leaving mid-round, playing alone), PINs, the sealed sign-in, the
  encrypted accounts file (the wrong key, a missing key, a changed file, a
  newer version's fields kept), the player's save, the version against the
  changelog, the pinball tables' high scores kept, bots sitting down to
  play (and playing pinball and watching a real player's game), the movement
  and prediction, the room read
  from its model (spawns in the open, every cabinet playable, the lamps the
  renderer can light, the skill crane and the place to play it from, the
  pinball tables, their playfields' measures and the place to play each
  from), the casino joined to it (one doorway, by the prize
  counter, its opening clear, a walk from where players arrive into the casino
  and back, its tables, machines and wheels to use, each blackjack table's
  seven stools round its curve, its own lamps and light),
  walking through a doorway (from in front only, the same on every computer,
  over the wire), the characters' models against the wardrobe (every part,
  face shape and animation there, every shoe following its own foot, the
  clothes in the colours the wardrobe says, their textures there), looks from
  before the v2 clothes wearing the nearest of them, the
  models' face shapes read (sparse ones too), the settings file,
  Stay Buried's rooms (each there whole, a way to walk through it that
  touches nothing, walls that stop you and steps that do not, the light that
  bounces in a plain room against the sum done by hand, a lamp's near and far
  light adding up to all of it, which lamps light which part of the picture
  and which of them throw shadows, marks cut to what was hit, the speed test's sums and its way through a
  room), its movement measured
  against its rules (running, stairs, slopes, jumps, the dash, climbing,
  slides, mud, aiming; players who wander and climb about its rooms at random
  and never fall out or stay stuck; the same keys leading to the same place on
  every computer), its rooms (every piece they need there and as large as it
  looks, rooms of every kind and size the same on every computer, every
  door reached on foot, nothing standing in a doorway, the land the same height
  as what is drawn of it, grass only where it may grow, one room unlike the
  next), the gatehouse and the way over its walls, its monsters finding their
  way (up stairs to platforms far
  too tall to climb, along narrow edges, through ten rooms picked at random,
  and stones for whoever stands where nobody can walk to), its guns, what
  their color says and which parts it picks, the four kinds of ammo and what
  each does to a monster, every powerup and grenade, rockets, the bag, each kind
  of monster's attack and the way out of it, which kinds come into which room, the
  three bosses (their weak spots, what a quarter of their health brings, a door to
  each of them), bots who know how to fight them, what
  monsters leave behind, the shop and its prices, the rules of a run (who goes
  through a door and when, going down and being helped up, what a room pays,
  who gets the gun, the shrine, the chest, what is lost at the end), the
  models of all of it no heavier than they may be and with every part and bone the
  game asks for, sixteen players and sixty
  monsters over a bad line (nobody put right on a good one, hits judged as
  they were seen, packets of nonsense dropped), bots playing room after room
  over such a line, a party setting out in a lobby over real sockets and what
  it brings home kept in its accounts, its wagers (staked as a party sets out,
  paid by score when its run ends, whoever left or came later left out of it) and
  the five best runs, its music (every layer as long as the others, which of
  them play when, no break where a piece begins again), the echo of each kind of
  room, its cabinet as large as the others and all the pictures its screen shows
  there, an Xbox controller's shaking,
  the camera's collision with the walls (and through the doorway), bots
  joining a real lobby, and every
  sound the arcade plays having its file.

---

## What comes next

- **The other cabinets' own games**, after Stay Buried at cabinet 3: walk up to
  one, press E, and play - alone or against the others in the lobby.
- **The rest of the casino's games**: craps and the big wheels, at their
  tables in the casino.
- **Each of the other cabinets its own art**, painted on the template or, like
  cabinet 3's, a model of its own.
- **The rest of the wardrobe made again for the v2 bodies** (the hats,
  hairstyles, glasses and undershirts carried over from the earlier characters
  fit them loosely).
- **Pets as characters to play** in the cabinets' games:
  each pet adopted is yours to play as there.
- Rewards for playing alone, and each game's own reward table where it needs
  one.
- Real sounds for the skill crane and the pinball tables (those in
  `assets/sounds/claw_machine/` and `assets/sounds/pinball/` are placeholders
  made in code).
