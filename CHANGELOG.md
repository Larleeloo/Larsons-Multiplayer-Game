# Changelog

What each version of Larson's Arcade brought. The version is written once, in
`src/main/java/com/larsons/game/GameVersion.java`; the build, the jar, the
game's screens and every save take it from there, and a test checks that the
newest heading here is that number.

A host lets in only players with the same version as its own: share a new zip
with everyone when the number changes. The last number goes up for fixes, the
middle one for new things to do, the first for a big change.

## 0.24.0

**Cabinet 3 has its game: Stay Buried, the looter-shooter, finished. Its own
cabinet, an orchestra, wagers and high scores.**

- **Stay Buried** is its name now, and it plays at **cabinet 3** for good, instead
  of Lucky Draw: walk up, press **E**, and you are in. The host has nothing to
  open any more.
- **A cabinet of its own** stands there: black oak bound with iron, a lit sign,
  two pistols on chains, and a little graveyard on top. Its screen is alive: the
  game's title, pictures of it, the high scores, and, while somebody plays, who
  is out there and how they are doing.
- **A title screen.** Its sign on the front screen leads there, and so does the
  lobby's menu: play, how many bots come along, a challenge, the high scores,
  four rooms to walk round in, and the speed test.
- **Music, by an orchestra that follows the fight**: a tune while nothing moves, a
  beat as soon as something does, drums as it comes close, and the brass when
  there is hardly a way out. Each kind of place has its own piece and so has
  each of the three bosses, with short ones for a cleared room, a boss that
  appears or falls, and the end of a run. All of it was written for this game.
- **Every place sounds like what it is.** A crypt, a chapel, a flooded tomb and
  a graveyard each have their own echo and their own air: water dripping,
  rain on the roof, thunder, crickets and frogs.
- **Wagers.** At the bookmaker's stand in the gatehouse you put tokens on the
  run, as at the other cabinets, and see what everyone has put down and what
  each place would win. When the run is over the places go by score.
- **High scores.** The five best runs of a lobby are kept with its accounts and
  stand on the cabinet's screen, on the title screen and at the bookmaker's.
- **No waiting about.** Monsters that are far off run until they are near, the
  waves in the largest rooms come closer together, and as many of the last
  monsters are pointed out as there are players: sixteen of you clear a stadium
  in about a fifth less time than before. When most of you have run dry, a box
  of ammo turns up nearby, in any run. The banshee's scream hurts a little less.
- **The speed test** sends all twelve kinds of the dead at the camera now, 23 in
  each room, instead of zombies and ghosts alone. So its numbers cannot be
  compared with those of earlier versions.
- **Less memory.** A run keeps a third less of it than before, about 500 MB.
- **Fixed:** with many players in a large room the number of monsters left stood
  still at 255 for a while, the roofs of the gatehouse's corner towers were open
  from below, and the line of keys at the foot of the screen there was cut off
  before it said how to leave.

## 0.23.0

**The looter-shooter's dead are complete: twelve kinds of monsters and three
bosses, each with a look, a voice, a way of fighting and an end of its own.**

- **Ten more kinds of monsters**, one after the other over the first ten rooms.
  Up close: crawlers, mummies, grave hounds that circle you and leap, and the
  gravedigger, a giant whose shovel hits everything around him. From afar:
  skeletons with old rifles, spectres that send three bolts at a time, wraiths
  that drain you, and from the tenth room risen guards in armor with machine
  guns. And two that hit an area: the bloated corpse bursts, and the banshee
  screams.
- **There is a way out of everything they do.** Each shows what it is about to do
  first: run across a rifle's aim, step out from under the shovel, stop the
  banshee while she draws breath, get something between you and a wraith. A
  bloated corpse that is shot among the others takes them along.
- **Three bosses, one in every tenth room.** The doors before it say whose lair is
  behind them, so you choose: the **Pale Reaper**, three times your height, with
  its scythe; the **Barrow Beast** on its six legs, whose charges you want to
  miss; or the **Iron Sexton**, a gravedigger's walking machine with a gun and a
  drill. Each has a weak spot, each grows with how far you are and how many you
  are, and every quarter of its health you take gives all of you health and
  ammo. None comes back before you have met the others.
- **You can tell them apart in the fog**, by their outlines and by their eyes:
  amber, green, pale blue, and red for those who carry guns.
- **Each ends in its own way**: a skeleton falls to a heap of bones, a spectre's
  robe falls empty and its crown rolls away, a wraith tears apart into smoke, a
  banshee gives out her light, and the Sexton's boiler bursts.
- **80 new sounds**, most of them in several variations, all made for this game:
  every monster breathes, walks, cries and strikes in its own way, and you hear
  a blow coming.
- **Look at them in peace.** In the rooms to walk round in, **E** (LB) now brings
  all twelve and the three bosses before you, one after the other.
- **Overshields** belong to the spectres, the wraiths, the banshees, the guards and
  the bosses now, and no longer to ghosts.
- **The bots** know how to get out of the way of all of it, and how to beat each
  boss.
- **Fixed:** in rain, haze and fog the flash of your own gun lit up all the air
  before you, and you saw nothing else while you fired.
- **Fixed:** seen from the side, a ghost's shroud showed straight edges, and a fold
  of it turned into a white wall.
- **Fixed:** some of the towers on the hills far off hung a little above them.

## 0.22.0

**Every room of the looter-shooter is finished stone, wood and earth now: seven
kinds of places, from a house to five stadiums, built anew each time.**

- **Seven kinds of places.** Crypts, catacombs with their shelves of bones,
  chapels with stained glass, and tombs flooded with dark water; graveyards on
  their hills, ruined abbeys and castles, and swamps you cross on planks. The
  game puts each one together out of 461 pieces made for it - walls, vaults,
  stairs, headstones, crypts, dead trees - and never the same way twice. The
  finished tomb and graveyard are still among them.
- **From a house of 16 meters to 500 meters under the sky.** Whatever lies
  outdoors goes on past its outer walls: hills, trees, ruins, lit windows and
  the next graveyard. Some nights are clear, some hazy, and in some it rains.
- **One room is not like the next.** The doors lead to what is least like the
  rooms you have just been through, and least like each other.
- **A door shows you the next room before you step through.** Once it has risen
  you see that very room in it, its light falls through onto the floor, and
  the view shifts as you walk past.
- **Fog and mud.** From the fourth room on about one room in three has both: fog
  hides whatever is more than 24 meters away, and mud slows you to two thirds.
  Every swamp is like that, and so are some of the tombs.
- **The gatehouse is a castle yard**: a great fire, three gates, the shop and your
  chest under one roof, straw men to shoot at, and a way over the walls to try
  your moves on, with gaps to jump and dash across, beams to slide under and
  ledges to climb.
- **Nobody gets stuck.** Push on for a moment where you are wedged in, and you
  squeeze through or climb out.
- **You never wait at a door.** The rooms behind the doors are got ready while you
  are still busy in this one.
- **Two more rooms to walk round in and to measure**: a flooded tomb, and a ruined
  abbey in the rain, 230 meters wide. The speed test walks through all four.
- **Fixed: at Ultra some lights could be missing** in the graveyard - a ghost's, a
  gun's muzzle flash, a door's - where more lamps met than there was room for.

## 0.21.0

**All seven types of gun, four kinds of ammo, powerups and grenades, and a shop
to spend your coins in.**

- **Five more types of gun**: the SMG, the machine gun, the LMG, the sniper
  rifle with its scope and the rocket launcher, which does not ask who fired
  it. Every gun is put together from parts that swap, 86 of them, and its
  color picks them: one that shoots straight has a long barrel, one that holds
  a lot a large magazine, one that is quickly up a light stock. Hardly two look
  alike, and only a white one has the best of everything.
- **Four kinds of ammo, and every gun takes all of them.** Kinetic knocks back,
  fire goes on burning, ice slows whatever it hits, and electric tears off
  overshields. **F** (D-pad up) loads the next kind at any time, and nothing is
  lost by it.
- **Overshields.** From the sixth room on some ghosts carry one, a shell of
  leaded glass round them that has to go first.
- **Items.** Eight powerups - reload, speed, damage, element, jump, auto-aim,
  health and shield - and five grenades, a plain one and one for each kind of
  ammo. Walk over one to take it. Ten slots at the foot of the screen hold
  three of a kind each, or a spare gun. The mouse wheel (D-pad left and right)
  chooses, **Q** (LB) uses or throws, and **Tab** (View) shows the whole bag.
- **What monsters leave behind**: ammo of all four kinds and coins for everyone
  at once, items, and now and then a gun. A found gun shows how it compares
  with the one in your hands before you take it; **B** puts it into the bag
  instead. A fourth sign over the doors promises twice the items.
- **A shop in the gatehouse.** Six guns, new ones every time you come home and
  as bright as what lies in the deepest room you have reached, and ammo of each
  kind, for the coins you brought home. The chest beside it keeps ten guns, ten
  stacks of items, 600 of each kind of ammo and all your coins. What was in it
  before is still there.
- **In the gatehouse nothing is used up.** Try your guns, all four kinds of ammo
  and what is in your bag on the straw men. One of them has an overshield.
- **The screen** is laid out anew: your health and overshield, the bag, your
  three guns as they look from the side and how much of each kind of ammo is
  left, at the size your screen calls for.
- **To see and hear**: muzzle flashes, tracers and hits of every kind of ammo,
  explosions, burning, frozen and shattering monsters, coins that fly to you,
  and 47 new sounds.
- **The bots** fight with all seven guns, take what they find and use it.
- **Fixed:** a zombie that was struck down in the moment you changed the
  graphics quality stood there with its arms spread before it fell.

## 0.20.1

**The screen no longer goes black when a ghost is about, and nobody slides out
of the room.**

- **In the rooms that are still plain gray** the picture could turn black from
  the tip of a ghost's finger on, a little more with every frame. Four tiny
  flat spots there did not say which way they face, so the light on them came
  out as no number at all, and the game mixed that into every picture after it.
  They have a direction now. And should a sum ever go wrong like that again,
  somewhere else, it costs one dot for one frame and no longer spreads.
- **Whoever slid over the edge of an open grave** could vanish from the room, and
  the run could not go on without them. The game asked how steep the edge is,
  and something upright has no answer to that. It takes such an edge for level
  now, wherever there is one.

## 0.20.0

**The looter-shooter's first finished rooms: a tomb and a graveyard, two
monsters and two guns, the way the whole game is going to look, move and
sound.**

- **A tomb and a graveyard to fight in.** Four vaulted halls round a grave in
  the moonlight, with a bone house, a chapel, a coffin maker's workshop and a
  flooded crypt between them; and a walled churchyard, 92 meters across, with
  a chapel, a ruined cloister, a pond, open graves and grass that bends in the
  wind and under your feet. One door of every room leads to one of the two,
  from the first room on. The other rooms are still plain gray.
- **The zombie** climbs out of its own grave, walks, limps and runs the way
  people do, reaches for you, picks up a stone and throws it, staggers back
  when you shove it, falls the way it was shot and burns away to embers. No
  two are dressed alike.
- **The ghost** rises out of the mist, a skeleton in a torn shroud that trails
  behind it, with a cold light where its heart was. It throws that light at
  you, flickers when it is hit and burns away from the hem up.
- **The pistol and the shotgun**, in your hands and in everybody else's: black
  iron, brass and walnut, with glass that glows in the gun's own color. They
  kick, eject and are reloaded one shell at a time, and a shot lights up the
  room and leaves smoke and sparks. On the ground they hover in a soft light.
- **Doors, the shrine and the boxes of ammo** have got their final shapes too.
  Through an open door you look down a lit passage, under a sign that says
  what there is more of.
- **You hear where things are.** 72 new sounds, each from where it is made:
  duller behind a wall, with the echo of the room you are in, and a shot close
  by drowns out the rest for a moment.
- **The screen** has one typeface everywhere, which now comes with the game.
- **The speed test walks through the new rooms**, with eighteen zombies and
  five ghosts coming toward it in each. In the test rooms **E** (LB) puts a
  zombie or a ghost in front of you to look at in peace.

## 0.19.1

**A challenge for the looter-shooter: no ammo comes back by itself, you have to
find it.**

- **The challenge** is a switch on the looter-shooter's page, under the bots.
  While it is on, ammo no longer comes back when you have next to none, and
  nobody is handed any for a monster that falls. It lies about instead, in
  boxes that glow blue: some are there when you come in, more fall where the
  monsters do, and a door with more ammo behind it leads to twice as much.
- **Walk over a box to open it**, and everyone in the room gets what is in it.
  When you run low, arrows point to the nearest ones and say how far they are.
  When nobody has anything left and there is no box either, another one turns
  up somewhere you have to run to.
- **Points count half as much again**, and the end of the run says that it was
  a challenge. Whoever sets out has at least 300 ammo, whatever was shot at
  the straw men.
- **The host decides**, before a run or in the middle of one: it goes for the
  next run that sets out. The gatehouse and the page say so to everybody. The
  switch stays as it was left; on a server without a window it is `looter
  challenge on`.
- **Bots fetch ammo too**, when they run low and when there is nobody left to
  fight.

## 0.19.0

**The looter-shooter's first run: play it from start to end, alone or up to
sixteen together, in plain gray shapes.**

- **A run** starts in a gatehouse and goes through room after room, with no
  last one. Monsters come in waves; when the last one has fallen, doors rise
  round the edge of the room, and each says what it leads to: how large the
  room is, whether there is fog and mud in it, and what there is twice as much
  of (guns, ammo or coins). Once half of you stand at one door it takes
  everybody along, and there is no way back. Every room is laid out anew by
  the game, in five sizes from a house to half a kilometre, and each is a
  little harder than the last.
- **Two monsters.** Zombies come on foot, up stairs, over ledges and round
  walls, and bite; where they cannot get to you they throw stones. Ghosts
  float, keep their distance and throw cold fire that can be stepped out of
  the way of.
- **They find their way now**, to platforms far too tall to climb as well. In
  the last version they walked straight at you and got stuck below.
- **Two guns**, a pistol and a shotgun, in place of the two stand-ins: no two
  of them alike, and the color says what each one does. They run out, are
  reloaded (**R**, X), and three can be carried. Each cleared room leaves a
  gun for each of you.
- **Health, and getting each other up.** At none you are down; a friend who
  holds **E** (X) beside you for three seconds gets you up again. Alone, you
  get up once by yourself. When everybody is down at once the run is over.
- **A shrine after every fifth room** sends guns, ammo and coins home, where
  they are safe: in the chest in the gatehouse, kept with your account on that
  host, to be taken along on the next run. What you have on you when a run
  ends is lost, but for half of the coins.
- **A score** for what you beat, for friends you got up and for rooms you
  cleared; **Tab** (View) shows everybody's.
- **A yard behind the gatehouse** to practice in while you wait: straw men,
  stairs, ledges, gaps, beams, slopes and mud. Friends who come in the middle
  of a run wait there and join at the next door.
- **Bots play a run with you**: they go to the door you choose, fight, step
  out of the way of what is thrown at them, take better guns and help you up.
- **On the screen**: your health and your guns, how many monsters are left and
  where the last five are, who is down and how far away, what a gun on the
  floor does beside the one in your hand.
- **New stand-in sounds** for all of it, 29 of them, still made in code.
- **Whoever leaves is gone for everyone.** On a home network somebody who had
  left could stay standing there for some of the others.
- The plain room of the last version is gone; its course is the gatehouse's
  yard now. As before, the host's switch opens the game at cabinet 3, which
  plays Lucky Draw while it is off, and there is nothing to wager in it yet.

## 0.18.0

**The looter-shooter moves: a plain gray room to run, dash, slide, climb and
shoot in, up to sixteen together.**

- **The plain room**, half a kilometre across: a course of stairs, slopes,
  ledges, gaps, beams, rubble and mud, a house and a tower, and hills with
  ruins round it. Sprint, jump, dash in the air (five metres, once in each
  jump), slide out of a sprint, climb whatever you jump at up to 2.2 m, aim,
  and shove everything near you away. Two gray guns to try, a light one and a
  heavy one with a scope, against sixty gray monsters that come at you and
  strike. Nobody is ever out and there is nothing to win yet: guns that wear
  out, loot and rooms come with the next phases.
- **As your own character**, in either body and in your own look, a gun in
  both hands. Hold **O** (D-pad down) to see yourself.
- **One page for all of it**: **Looter-shooter** on the front screen, and
  **The looter-shooter** in the lobby's menu, on the host's screen and under
  Settings > Display. The plain room, the tomb, the graveyard, the speed test
  and how well they are drawn (Low to Ultra) are all there; the test rooms
  used to be hard to find.
- **A switch of the host's** opens the plain room to everyone in the lobby, at
  cabinet 3 and from that page. While it is off, which it is until the host
  turns it on, cabinet 3 plays Lucky Draw as before.
- **Bots**, up to fifteen, for company: they come in after you, find their way
  round the course and fight. A bot leaves again when a friend finds the lobby
  full. (They wander about the lobby too, as `--bots` always had them.)
- **Its own keys and buttons**, laid out for a shooter and listed under
  Settings > Controls; a key can be one thing in the lobby and another there.
  An Xbox controller shakes with the shots, the landings and the blows, on
  Windows; how strongly is under Settings > Gameplay.
- **A world of its own on the host**, so the lobby runs as smoothly as before.
  Your own moves show at once, and a shot is judged by what you saw when you
  fired. Sixteen players and sixty monsters take about 180 kilobits a second
  for each player.
- **What moves is as smooth as what stands still**: people, monsters and the
  gun in your hands no longer have rough edges, in the tomb and the graveyard
  too.
- **Stand-in sounds** for shots, hits and moves, made in code like the pinball
  tables', with a volume of their own.
- **E works from right up against a cabinet**: standing too close to one, and a
  little to its side, used to make the hint go away.
- The zip to share has the plain room in it (it takes no files); the tomb and
  the graveyard still stay out unless `-Pshooter` puts them in.

## 0.17.0

**The looter-shooter begins: its tomb and its graveyard, to walk round in,
drawn by a renderer of their own.**

- **Two test rooms**, under **Settings > Display > Its test rooms** (**F10**
  anywhere; the lobby carries on meanwhile): a torchlit tomb with its
  sarcophagus under a hole in the roof, and a graveyard before a chapel under
  the moon. Walk, run, crouch, shoot at the walls (marks, sparks and chips
  for stone, wood, iron and earth), make it rain; hold **Tab** to see the
  picture a room is made after in the same place. There is nothing to play in
  them yet: the game itself is still being made, and until it is done every
  cabinet runs Lucky Draw as before.
- **A new renderer** for them: bumps, shine, dirt, dust and moss on every
  surface; shadows from every lamp, by the hundred; the light that bounces off
  the walls; fog that lies near the ground and glows round the lanterns,
  shafts of moonlight, smoke, embers and rain; a night sky with a moon and
  clouds that drift; wet floors that mirror the room; simpler models far away;
  and a picture smoothed over several frames, so nothing crawls or flickers.
- **Low, Medium, High and Ultra**, beside it in the settings: High is what the
  rooms are made for, Low is for graphics built into the processor. Until you
  pick one, the game goes by the name of your graphics card.
- **A speed test**, there too: a short walk through both rooms at each quality
  (a good minute in all), then how many frames a second each of them kept and
  which one suits this computer. It is written to `logs/speed-test.txt` as
  well.
- **Made in 3D-Modeling**, in its `looter_shooter/` folder, by scripts in
  Blender; how light spreads through a room is worked out beforehand by
  `./gradlew roomLight`.
- **The zip to share leaves the test rooms out** (65 MB) while the game is
  being made; `./gradlew shareZip -Pshooter` puts them in.

## 0.16.0

**New clothes: Larson's v2 shirts, pants and shoes take the place of the ones
that were there.**

- **Fifteen new pieces**, made for the v2 characters, on both bodies. Tops:
  the pocket tee, the oxford shirt, the fleece hoodie, the flannel shirt and
  the sleeveless henley. Bottoms: classic jeans, dress chinos, cargo pants,
  fleece joggers and wide corduroys. Shoes: running shoes, penny loafers,
  lace-up boots, canvas high-tops and buckle sandals. Up close their cloth
  shows: the denim's twill and orange stitching, the corduroy's ribs, the
  fleece, the flannel's tartan, the leather's shine.
- **In their own colours, or in yours.** A new player's clothes are in the
  colours Larson made them in, and **Original**, over the colours of the
  tops, bottoms and shoes, puts any of them back in its own. Picking a colour
  dyes the cloth and leaves the rest as it is: green jeans keep their orange
  stitching, red high-tops their white toes, and a blue flannel is still a
  tartan.
- **The prize counter's five clothes are made again from the new pieces**: the
  glowing mesh shirt and pants, the sheriff's shirt (with a western yoke,
  piping, two flap pockets and pearl snaps), the light-up sneakers (now black
  until you pick a colour) and the clown shoes (with bigger, rounder toes).
  Whoever has one unlocked still has it.
- **What you had on** becomes the nearest of the new pieces the first time
  this version sees it: the tee the pocket tee, the long sleeves the oxford
  shirt, the tank top the henley, the sweatshirt the hoodie, the jacket the
  flannel, the crop top the pocket tee, jeans the classic jeans, joggers and
  leggings the fleece joggers, shorts the cargo pants, sneakers the running
  shoes, high-tops the canvas ones, boots the lace-up ones. A colour you had
  picked stays; the ones everything started in give way to the pieces' own.
- **What goes with them**: the socks are made again to fit in the new shoes,
  the chain, the pendant and the sheriff's badge hang over each shirt or
  under its collar, long hair lies over a shirt's back and goes into the
  hoodie's hood, and everyone stands on their soles instead of a finger's
  breadth into the floor.
- **Drawn better**: the game draws the clothes' weave, stitching and shine
  (a normal map and a roughness for each piece), which both characters share
  from `assets/models/wardrobe/`; and a soft light from in front shows them at
  the wardrobe's mirror and at the prize counter.
- **Made in 3D-Modeling** from `feminine_model_v2/` and `masculine_model_v2/`
  by `lobby_characters_v2.py`, with `lobby_wardrobe_v2.py` (the clothes) and
  `lobby_prizes_v2.py` (the prize counter's). The hats, glasses, hairstyles
  and undershirts are still the ones carried over from the earlier
  characters.

## 0.15.0

**Pinball: the arcade's three pinball tables are played, a player at a
table, a whole game of three balls - and everyone sees the same ball.**

- **Stepping up.** Walk up to a pinball table - Neon Nights, Star Voyager or
  Hot Rod - and press **E** (or **X**): you stand at its front, a hand on
  each flipper button, everyone sees you there, and the view looks down the
  playfield from its foot to the score lit on the backbox. The plaque at the
  top right has **Step back**; between games, along the foot, are the
  table's high scores, what a game is and brings, your tokens and **Play**
  (**Space** or **E**, **A** or **X**). **V** (or **Y**) looks closer over
  the playfield, and back. One player a table: anyone else who walks up is
  told who is playing, and can watch.
- **A game** is 5 tokens, taken as it starts, and three balls. Hold
  **Space** or **Down** (**A**, or the left stick drawn back) to pull the
  plunger back, and let go to launch the ball round the arch. The flippers
  are **Left Shift** or **Z** and **Right Shift** or **/** (the arrow keys
  and the mouse buttons too; **LB** or **LT** and **RB** or **RT**). **A**,
  **D** and **W** (the left stick pushed) nudge the table - a nudge within a
  second of the last is a warning, and the third warning tilts it: the
  flippers go dead and the ball is lost, its bonus with it.
- **The playfield**: three pop bumpers, two slingshots, three top lanes (all
  three put the bonus multiplier up, to 5x; the flippers move the lit lanes
  round), the skill shot (a launch straight into the lane lit then,
  25,000), three drop targets (all down, they light the lock at the saucer:
  lock a ball there, knock them down again and it is **multiball**, two
  balls at once, with the **jackpot** lit - 100,000, and 50,000 more each
  time it is shot), three standups, the saucer (where every third bank of
  targets lights the **extra ball** too), inlanes and outlanes, and the
  ball save: a ball lost in its first eight seconds is given back. After
  each ball its bonus, times the multiplier, is counted onto the score.
- **What it pays**: a ticket for every 3,000 points of a game's score -
  about ten tickets a token on the whole. Each table keeps its five best
  scores, one a player (their best), with the host's accounts, shown on the
  table's deck between games; the host tells the lobby when someone sets a
  table's high score over 100,000, and a new best on a table counts as a
  win on the account.
- **The host plays the tables**, so every screen shows the same game: it
  moves the balls by the player's flipper buttons, plunger and nudges, which
  ride with their inputs, with nothing random and no clock read - so the
  player's own game plays their buttons on from the host's newest word, and
  their flippers answer the moment they press. Everyone else sees the
  host's table a moment late.
- **Stepping back** in a game (it asks again first) ends it there, its score
  paid as it stands; so do leaving the lobby and the host closing it.
  **Esc** in a game opens the menu, the game going on under it; between
  games it steps back.
- **Watching.** While someone is playing, **E** at their table watches over
  their shoulder; **E**, **Esc** or a step is back to your own eyes.
- **Bots** (`--bots=N`) play a game or two at a table now and then when no
  real player is near it, give way between games when one comes up, and
  come over to watch a real player's game, cheering a jackpot or multiball
  and groaning at a ball gone down.
- **Sounds**: the flippers, the bumpers, slingshots, targets and lanes, the
  launch, the saucer, the lock, multiball, the jackpot, the extra ball, the
  drain, the bonus counted, the warning, the tilt and the game over, in
  `assets/sounds/pinball/` (placeholders made by `tools/sounds/pinball.py`,
  to be swapped for real ones), set by **Settings > Sound > Games in the
  room**.
- **Made by hand in 3D-Modeling**: the three tables remade to be played -
  each cabinet on its legs with its lockdown bar, coin door and backbox, its
  playfield, sides and backglass painted in its theme
  (`textures/arcade_pinball_<n>.jpg` and `arcade_pinball_<n>_cab.jpg`, made
  by `pinball_art.py`), and the playfield's walls, posts, lanes, slingshots,
  bumpers, saucer, apron and glass, built from the same measures as the
  game's playfield (`pinball_layout.py`, `arcade_room.py`,
  `arcade_room.glb`); and the ball, a flipper, the plunger and its spring, a
  bumper's cap, the targets, the lamp inserts and an arrow
  (`poker_props.glb`, `casino_props.py`, `pinball_props.py`).
- `--open=pinball` (`pinball:N`, `+play`, `+close`): walking to a pinball
  table and stepping up to it; with `play`, a game after another, played a
  bot's way; with `close`, the view closer over the playfield.
  `--open=watchpinball` (`watchpinball:N`) watches one over its player's
  shoulder.
- A lobby's host and players need 0.15.0 together: share a new zip.

## 0.14.0

**The skill crane: the arcade's claw machine is played, a player at a time,
for the plush in it - and everyone sees the same claw.**

- **Stepping up.** Walk up to the claw machine by the mirror and press **E**
  (or **X**): you stand at its controls, a hand on the joystick and the
  other by the button, everyone sees you there, and the view looks in
  through the glass at the pit, the claw over its chute. The plaque at the
  top right has **Step back**; along the foot is what is in the machine and
  what each brings, your tokens, and **Play** (**Space** or **E**, **A** or
  **X**). One player at a time: anyone else who walks up is told who is
  playing, and can watch.
- **A play** is 5 tokens, taken as it starts. Then the claw is yours for
  twenty seconds, counted down at the top of the screen and on the
  machine's own clock: **W A S D** (or the left stick) move it over the pit,
  and the button (**Space** or **E**, **A** or **X**) drops it - when the
  time is up it drops by itself. It goes down onto whatever is under it,
  closes, goes up and carries what it has back over the chute, and lets go:
  down the chute and out of the PRIZE door. A plush lying clear of the
  others, the claw right over its middle, is the one to go for; a big one,
  or one with others lying on it, slips out more often. **V** (or **Y**)
  looks at the pit from its side, to see how far in the claw is.
- **The plush.** Thirty in the pit: teddy bears, puppies, kittens and
  bunnies (100 tickets each), ducks (120), snails (150), narwhals and
  stegosaurs (200), tigers (300), space aliens (500) and one golden bear
  (2,000). A plush down the chute brings its tickets and a prize, and the
  host tells the lobby about a big one (500 tickets or more); a plush that
  slips out and rolls down the chute anyway counts too. The machine is
  stocked again after every win, the golden bear first once it has gone. A
  careful player wins about one play in three, about ten tickets a token on
  the whole.
- **The host plays the claw**, so every screen shows the same play: it
  moves the claw by the stick and the button, rolls whether the claw keeps
  hold of what it closed on, and pays what goes down the chute. The player
  at the controls sees their own stick move the claw at once.
- **Stepping back** in a play (or leaving the lobby) drops the claw where it
  is, and the play goes on by itself: what it wins is still yours, paid to
  your account. **Esc** in a play opens the menu, the play going on under
  it; between plays it steps back. A play the host closes the lobby on
  before the claw has won anything gives its tokens back.
- **Watching.** While someone is playing, **E** at the machine watches the
  play from the pit's side; **E**, **Esc** or a step is back to your own
  eyes.
- **Bots** (`--bots=N`) have a go or three now and then when no real player
  is near the machine, give way when one comes up, and come over to watch a
  real player's play, cheering a win and groaning at a slip.
- **Sounds**: the coin, the carriage's motor, the claw dropping, closing
  and going up, letting go, a plush slipping, a win and a big win, and the
  clock's last seconds, in `assets/sounds/claw_machine/` (placeholders made
  by `tools/sounds/claw_machine.py`, to be swapped for real ones). **Settings
  > Sound > Games in the room** (it was "Air hockey") sets how loud they and
  the air hockey table are.
- **Made by hand in 3D-Modeling**: the claw machine remade to be played -
  its cabinet painted (the SKILL CRANE marquee with its clock, the desk's
  joystick and button, the coin panel, the backdrop and the sides), its own
  clear glass, the pit's floor round the chute, the chute's fence, the
  gantry, its light and the PRIZE door (`arcade_room.glb`, `arcade_room.py`,
  `arcade_art.py`, `textures/arcade_claw.png`); the claw and its gantry, the
  joystick and the button, and eleven plush - the ten kinds and the golden
  bear (`poker_props.glb`, `casino_props.py`, `claw_props.py`).
- `--open=crane` (`+play`): walking to the claw machine and stepping up;
  with `play`, a play after another, steered a bot's way.
  `--open=watchcrane` watches it from its side.
- A lobby's host and players need 0.14.0 together: share a new zip.

## 0.13.0

**Blackjack: the casino's four blackjack tables are played, in the style of
the poker and roulette tables.**

- **Sitting down.** Walk up to a blackjack table and press **E** (or **X**):
  you sit on the free stool nearest you (seven stools round the felt's
  curve), everyone sees you there, and the view turns to the table. Table 1
  takes bets of 1 to 100 tokens, table 2 of 2 to 200, table 3 of 5 to 500
  and table 4 of 10 to 1,000 (walking up says which, and how many are
  playing). **Get up** (top right) stands you up again.
- **The shoe.** Six decks of the casino's real cards, shuffled when fewer
  than 78 are left in it. They are dealt a card at a time from the dealer's
  left ("first base") and land on the felt in front of each player, for
  everyone round the table to see: the dealer's first card face up, the
  second face down until it is turned over (no player's game is told it
  before then).
- **Betting.** The tray at the bottom right: chips from its rack go into
  your circle, or type the amount, step it with **-** and **+** (or the
  mouse wheel) or slide it; **Clear**, **Same bet** (last round's) and
  **Double**. **Deal me in** when you are ready, or **Sit this round out**.
  **Same bet each round** puts last round's bet down for you every round and
  deals you in, so all that is left is playing the hands.
- **The clock.** No clock runs until someone bets; then 30 seconds. **More
  time** adds 30 seconds, twice a round (on your turn and for insurance
  too). Once everyone who has bet is ready, the rest have 8 seconds ("Last
  bets!"), and once everyone sitting there is ready the cards come at once.
- **Insurance.** With an ace showing, the dealer offers insurance for 15
  seconds: half your bet, paying 2 to 1 if the card face down makes a
  blackjack (with a blackjack of your own, insurance makes it a win whatever
  that card is). With an ace or a ten showing, the dealer looks at the card
  face down, and a blackjack ends the round there: your own blackjack is a
  push, every other hand loses.
- **Your turn.** The dealer's cards are large at the top of the screen and
  yours at the bottom, with what you have against what the dealer shows
  ("Soft 18 against a nine"). **Hit**, **Stand**, **Double** (the bet doubled
  for one card more, on a hand's first two cards, split hands too) and
  **Split** (two cards of the same value made two hands, up to four; split
  aces take one card each). 45 seconds a move, and out of time the hand
  stands. 21 stands by itself.
- **The dealer** turns the card face down over and draws to 16, standing on
  every 17 (soft ones too). A blackjack pays 3 to 2 (rounded up to a whole
  token), a win 1 to 1, and a push gives the bet back. Each hand says how it
  came out and what it won, and the tray what the round won or cost you.
- **Tokens, straight.** Your bet comes out of your tokens as it goes down,
  and goes back if you take it up or get up before the deal. Once the cards
  are out your hands ride even if you get up or leave the lobby: they stand
  where they are, and what they win is paid to your account. A player left
  without the table's smallest bet gets up after the round. **Esc** gets up
  between rounds and opens the menu while your hands are out.
- **The others.** Each player's badge lies on the felt in front of their
  stool: their name, tokens and what they are doing (betting, ready, what
  their hand has, a clock on their turn), and each move they make pops up
  beside it.
- **Bots** (`--bots=N`) come over to a blackjack table a real player sits
  at, take the stools beside them, bet a little each round and play their
  hands by the book (basic strategy); they never take insurance, and get up
  once the real players have gone.
- **Made by hand in 3D-Modeling**: each table's seven stools round its
  curve, with a `SEAT_` marker on each (`casino_room.glb`,
  `casino_room.py`); the cards and chips that lay on the felt for show are
  gone, now that the game deals its own.
- `--open=blackjack` (`blackjack:N`, `+play`): walking to blackjack table 1
  (or N) and sitting down; with `play`, a bet each round and the hands
  played by the book.
- A lobby's host and players need 0.13.0 together: share a new zip.

## 0.12.0

**Air hockey: the arcade's air hockey table is played, two at a time, and
watched by everyone standing round it.**

- **Taking an end.** Walk up to the air hockey table and press **E** (or
  **X**): you step up to the free end nearer you - red or blue, each lit in
  its colour - and the view looks down the table from your end, your goal
  at the foot of the screen and the other end up it (from a little behind
  and higher in the view from behind). Everyone sees you there, leaning over
  the table with one hand on your mallet and the other on the rail. **Step
  back** (top right) or **Esc** between games walks you back from it.
- **Your mallet** follows the mouse over the table (or **W A S D**, or the
  left stick: push it where the mallet is to go in your half, let go and it
  goes back in front of your goal). It cannot leave your half. The host
  moves the puck and both mallets for everyone, so what you see is what the
  other end sees; your own mallet answers at once, without waiting on the
  host.
- **A game.** Choose a wager (**-5 -1 +1 +5**, the mouse wheel, or
  **None**) and press **Ready** (or **Space** / **A**): once both ends are
  ready a countdown starts, and the first to **seven goals** wins. A goal
  drops down the chute, the scorer's number blinks on the board over the
  table (each end's score lit in its colour), and the puck comes back on
  the side of whoever let it in, at rest in the middle of their half. A puck kept in one half for seven seconds goes over
  to the other side. Between games, and with nobody at the other end, the
  puck is knocked about for fun and nothing counts.
- **Tokens and tickets**, as at the cabinets: wagers are taken as the game
  starts and never given back; the winner gets as many tokens as they
  wagered and ten times that in tickets, the loser nothing. No wager, no
  reward. Stepping back in a game loses it (Step back asks twice).
  **Rematch** readies you for the next one.
- **Watching.** The score - each player's name on the side of the screen
  their end is seen on, what is happening under it - is up for everyone
  standing near the table while a game is on. With both ends taken, **E**
  at the table watches it from its side, over the heads of those round it
  (those close to the camera are seen through); **E**, **Esc** or a step
  is back to your own eyes.
- **Bots** (`--bots=N`) take the other end when a real player is alone at
  the table, wager a few tokens (sometimes none) and play, and step back
  when the real players have gone; others stand round it to watch a game
  and cheer the goals.
- **Sounds**: the puck off a mallet, off a rail, and a goal, in
  `assets/sounds/air_hockey/` like the other sounds (placeholders made by
  `tools/sounds/air_hockey.py`, to be swapped for real ones). **Settings >
  Sound > Air hockey** sets how loud they are.
- **Made by hand in 3D-Modeling**: the table remade to be played on - its
  painted surface with the air holes, centre line and creases, neon rails,
  each end's in its colour round its goal's slot, the chutes, and a score
  board hung over it whose digits the game lights (`arcade_room.glb`,
  `arcade_room.py`, `textures/arcade_hockey.png`); the puck, the mallet and
  the board's digit segment (`poker_props.glb`, `casino_props.py`).
- `--open=hockey` (`+play`): walking to the air hockey table and taking an
  end; with `play`, a wager of ten and a computer-played mallet.
  `--open=watch` watches the table from its side.
- A lobby's host and players need 0.12.0 together: share a new zip.

## 0.11.0

**Slot machines: the casino's 32 slot machines are played, in the poker and
roulette tables' style.**

- **Sitting down.** Walk up to a slot machine and press **E** (or **X**): you
  sit on its stool, one player a machine, everyone sees you there, and the
  view settles on its reels. The machines on the left take 1 to 10 tokens a
  line, those on the right 5 to 50 (walking up says which, and who is
  playing). **Get up** (top right) or **Esc** stands you up again.
- **Five themes**, painted on each machine's glass and its reels, each paying
  back about 95% over a long run: **777** (three sevens pay 1,000 times a
  line's bet), **Jackpot** (three coins, 2,000), **Diamonds** (750),
  **Lucky Stars** (250, but small wins often) and **Gold Rush** (three gold
  bars, 1,200). Every stop of a reel is as likely as any other.
- **Lines and bets.** Pick what a line is worth (**-** and **+**, or the
  mouse wheel) and how many lines to play: 1 the middle row, 2 the top, 3 the
  bottom, 4 and 5 the two diagonals - each in its own colour, as the tabs
  either side of the reels have them, and drawn over the reels as you pick
  them. **Max bet** plays the most on all five. A spin costs the line's bet
  times the lines, shown on the meters (TOKENS, BET, WIN) and under them.
- **The spin.** **SPIN** (or **Space** / **A**) pulls the handle: the three
  reels turn and land one after another - on the machine itself, so
  everyone round sees them too - and every line played that pays lights up
  through its symbols from tab to tab, with what it won at its end, while
  the win counts up under the window. Two of a big win's symbol on a line
  and the last reel turns on longer, lit up ("Come on, come on..."). Fifty
  times a line's bet or more is a **BIG WIN!** over the reels, five hundred
  a **JACKPOT!**, coins and all; a hundred or more is shouted to the whole
  lobby.
- **Auto** plays ten spins by themselves (**STOP** stops them, and so does a
  big win, to be seen). **Pays** opens the machine's pays card: what every
  line of symbols pays at your bet, the five lines, and what it gives back.
  Along the top, the sitting's spins, the newest first, and how it has gone.
- **Tokens, straight.** A spin's tokens come out as the handle is pulled,
  and its wins go straight back in as the reels land. Get up or leave the
  lobby while they turn and they land all the same, paid to your account. A
  player left without the machine's smallest bet gets up.
- **The others.** Whoever plays the machines beside yours waits at the
  screen's edge with their name, their wins popping up beside it.
- **Bots** (`--bots=N`) take a free machine beside a real player's and play
  along - mostly the least a line on all five lines, a spin every few
  seconds - saying so when they win big, and get up when the real players
  have gone.
- **Made by hand in 3D-Modeling**: the reels' tiles, one for each of the 18
  symbols and a blur for a reel turning fast (`poker_props.glb`,
  `casino_props.py`); each machine's bezel with three openings onto its
  reels and the lines' numbered tabs, the glass and the stool in front of it
  (`casino_room.glb`); the symbols' pictures (`assets/casino/slot_symbols.png`,
  `casino_art.py`), which the screen draws too.
- `--open=slots` (`slots:N`, `+play`): walking to slot machine 1 (or N) and
  sitting down; with `play`, Auto spins until stopped.
- A lobby's host and players need 0.11.0 together: share a new zip.

## 0.10.0

**Roulette: the casino's two roulette tables are played, the way the poker
tables are.**

- **Sitting down.** Walk up to a roulette table and press **E** (or **X**):
  you sit on the free stool nearest you (five stools a table), everyone sees
  you there, and the view turns to the wheel. Table 1 takes bets of 1 to 100
  tokens on any one spot, table 2 of 5 to 500 (walking up says which, and how
  many are playing). **Get up** (top right) stands you up again.
- **The layout, large.** The table's own felt fills the bottom left of the
  screen. Point at it and the bet under the pointer lights up - a number, the
  line between two (a split), where four meet (a corner), the edge of a row
  (a street) or of two (a six line), the zeros' trios and the top line, the
  dozens, the columns, red or black, odd or even, 1 to 18 or 19 to 36 - with
  the numbers it covers lit and what it pays. A click puts a chip down there,
  a right click takes it back.
- **The chips.** Choose what a click puts down: a chip from the rack (1, 5,
  25, 100 ... within the table's limits), the amount typed in, stepped with
  **-** and **+** (or the mouse wheel), or slid. **Undo** takes the last chip
  back, **Clear** all of them, **Same again** puts last spin's bets down
  again, **Double** doubles what you have down. Each stool has its own colour
  of chips, on the screen and on the table's felt, so everyone's bets can be
  told apart.
- **The clock, and more time.** No clock runs until the first chip goes
  down; then 45 seconds. **Need more time** adds 30 seconds, twice a spin.
  Press **Done betting** when you are (or **Sit this spin out**); once
  everyone who has bet is done, the rest have 10 seconds ("Last bets!" -
  unless one of them asked for more time), and once everyone sitting there is
  done the ball is spun at once.
- **The spin.** No more bets: the wheel comes up large where the betting was,
  turning one way while the ball runs round the other, drops over the
  diamonds, rattles over the numbers and settles in its pocket - the same on
  every screen, and on the table itself, where the wheel turns and the ball
  runs too. The number comes up large in the middle of the wheel with its
  colour, odd or even, high or low; the dolly goes on it on the layout; the
  losing chips are swept away and the winners paid.
- **The others.** Over each player's head, their badge in their chips'
  colour: their name, tokens, what they have down, and whether they are done;
  each bet pops up over them as they make it ("+5 on red"), and at the end
  what they won. Players out of sight wait at the screen's edge with an
  arrow (while the wheel is up, those to the right line up under the
  table's name). Along the top, the last numbers, the newest the largest.
- **Tokens, straight.** Every chip comes out of your tokens as it goes down
  and back in if you take it up again before the spin (getting up gives them
  all back). A win pays the table's odds with the bet back - 35 to 1 on one
  number, 17 to 1 a split, 11 to 1 a street or trio, 8 to 1 a corner, 6 to 1
  the top line (0, 00, 1, 2, 3), 5 to 1 a six line, 2 to 1 a dozen or a
  column, 1 to 1 the rest; 0 and 00 lose every outside bet. A toast says what
  each spin won or cost. Once the ball is rolling your bets ride even if you
  get up or leave the lobby, and a win is paid to your account all the same.
  A player left without the table's smallest bet gets up after the spin.
- **Bots** (`--bots=N`) come over to a roulette table a real player sits at,
  take the stools beside them and bet a few chips each spin - mostly red or
  black, a dozen or a column, now and then a number - done once the player is.
- **Made by hand in 3D-Modeling**: the wheel's turning part (its numbers,
  frets, cone and turret), the ball, the dolly and the stools' chips
  (`poker_props.glb`, `casino_props.py`); the roulette tables' bowls,
  diamonds and stools (`casino_room.glb`); the wheel, its bowl, the layout and
  the chips the screen draws (`assets/casino/roulette_*.png`, `casino_art.py`).
- `--open=roulette` (`roulette:N`, `+play`): walking to roulette table 1 (or
  N) and sitting down; with `play`, a few bets each spin, then Done.
- A lobby's host and players need 0.10.0 together: share a new zip.

## 0.9.1

**Real playing cards: every card reads the same either way up.**

- **The cards are laid out as real ones are.** Each card has its rank and
  suit in the top left corner and again, upside down, in the bottom right,
  so it reads the same whichever way round it lies - the cards in front of
  the players across the table too. The pips sit where a real deck's do,
  those in the lower half upside down, and each ace has one big pip.
- **The jacks, queens and kings are double-headed**: the top half of the
  court drawn again, upside down, below a line across the middle. Kings are
  crowned and bearded and hold a sword, queens hold a rose, jacks wear a
  feathered cap and hold a halberd, and each suit's courts have colours of
  their own.
- The same faces everywhere a card is seen: your hand and the board on the
  screen, the cards dealt on the poker tables' felt, and the loose cards on
  the casino's other tables (`assets/casino/poker_cards.png` and
  `poker_cards_large.png`, `poker_props.glb` and `casino_room.glb`, from
  3D-Modeling's `casino_art.py`). The README's poker picture
  (`docs/arcade/poker.png`) is retaken with them.
- A lobby's host and players need 0.9.1 together: share a new zip.

## 0.9.0

**The poker tables, made over: your cards big, the players round the table,
a new way to bet, and more time when you need it.**

- **Your cards, big.** Your two cards come into your hand at the bottom of
  the screen, large and fanned, turning over as they are dealt (point at
  them to lift them for a closer look); what you have so far ("Pair of
  threes") sits over them. The flop, the turn and the river land large in
  the middle of the screen, each turning over as it comes. At the showdown
  the five cards that win are lifted and lit in gold, the rest dimmed. The
  deck is painted again at four times the size for it
  (`assets/casino/poker_cards_large.png`). On the felt your two cards now lie
  face down like everyone else's, as at a real table, until the showdown.
- **The players round the table.** The list of seats is gone: each player's
  badge floats over their head where they sit - their name (or prize
  nameplate), their tokens, two small card backs while they are in the
  hand, the dealer's button, and what they last did. A move pops up over
  them as they make it ("Raise to 12", "Fold"), their bet sits under them
  in chips, and a bar runs down while it is their turn. Players out of view
  wait at the side of the screen with an arrow pointing their way. The
  winner's badge glows gold with what they won and the cards they showed;
  so does everyone's who showed.
- **The pot in the middle**, in chips, with what is going on under it
  ("Flop · Neon's turn", "Joy raises to 12"); at the end of the hand who won
  what, and with which hand.
- **Betting, made over.** On your turn a tray at the bottom right: your
  clock, what it costs to call, then quick amounts - **Min**, **½ pot**,
  **¾ pot**, **Pot** and **All in** - the chips your bet makes, the amount
  (type one in), **-** and **+** a big blind at a time (or the mouse wheel),
  and a slider that moves finely through small bets and quickly towards all
  in. Then **Fold**, **Check** or **Call 4**, and **Bet 10**, **Raise to
  12** or **All in 79**: each button says what it does.
- **Act in advance.** While someone else is playing, choose your move ahead
  of time: **Check / Fold**, **Check**, **Call 4**, **Call any** or
  **Fold**. It is made as your turn comes round, if it still stands (a
  check is dropped when someone bets, a call when the bet goes up).
- **More time.** A turn is 45 seconds now (it was 30), and **Need more
  time** adds 30 seconds, twice a hand; everyone at the table sees you asked.
  The clock ticks over the last five seconds.
- **Deal me in each hand**, on from the start: you are dealt into each hand
  as it starts, with no Ready to press every time; turn it off to sit out.
  When your time runs out on a turn it turns itself off, so someone who has
  walked away isn't dealt hand after hand to time out on; as before, the
  next hand waits for everyone sitting at the table, and the table says who
  it is waiting for ("Waiting for Neon to be dealt in") until they press
  **Deal me in** or get up.
- **Fixed:** the ½ in "½ pot" showed as a question mark.
- A lobby's host and players need 0.9.0 together: share a new zip.

## 0.8.0

**Larson's v2 characters, with faces to choose: eye shapes, chins and facial
hair, and every cosmetic in a colour of its own.**

- **The v2 characters.** Both bodies are now Larson's redesigned v2 models
  from the 3D-Modeling repository (`feminine_model_v2/`,
  `masculine_model_v2/`): their bodies, faces, eyes, brows, lashes, teeth,
  hair, underwear, skeleton and animations, as they are. Each body's own
  hairstyle is new in the wardrobe (**Long side part** and **Short side
  part**), and so is its own underwear (the feminine body's **Fitted
  briefs** and **Bralette**, the masculine body's **Boxer briefs**); a new
  player starts in them.
- **Eyes**: one place for the eyes - their **shape** (Default and five more:
  Almond upturned, Doe round, Hooded sultry, Wide-set bright and Soft
  downturned on the feminine body; Sharp hunter, Open expressive, Deep
  hooded, Wide-set alert and Soft warm on the masculine) and, under it, the
  **eye colour**, 19 of them.
- **Eyebrows, Nose, Mouth, Ears** and the new **Chin** each have Default and
  five shapes of the body's own (Chiseled square, Strong broad, Tapered
  athletic, Soft oval and Long angular chins, Delicate V-heart to Elongated
  oval ...), made by the model moving its face, so they show on everyone in
  the lobby, in every animation.
- **Facial hair**, new: stubble, a short beard, a long beard, a mustache or a
  goatee, on either body, in a colour of its own.
- **Every colour is its own.** The eyebrows no longer take the hair's colour,
  nor the undershirt the underwear's, nor the earrings, necklace and wrist
  one metal between them: each has its own swatches. A look saved before
  starts with the colours it had (the brows and facial hair the hair's), to
  change one at a time.
- **The camera comes to the face** when you pick the eyes, eyebrows, nose,
  mouth, ears, chin or facial hair in the wardrobe, and goes back when you
  pick something else (the wheel or the triggers still go closer and
  farther).
- **The rest of the wardrobe is carried over, not yet made again.** The
  clothes, shoes, hats, glasses, jewellery and the other hairstyles were made
  for the earlier characters; they are moved onto the v2 bodies (each
  garment kept to the skin it lay on, hats, glasses and shoes moved whole),
  and some fit loosely until they are made for v2.
- A lobby's host and players need 0.8.0 together: share a new zip.

## 0.7.0

**Texas hold'em at the casino's poker tables, its seats fixed, and the host
giving out tokens and tickets.**

- **Texas hold'em at the casino's three poker tables**, up to nine players
  at each. Walk up to one and press **E** (or **X**): you sit down in the
  free chair nearest you, and everyone sees you sitting there, your hands on
  the rail (a new sitting animation for both bodies). Once everyone sitting
  there is ready - two or more - the hand is dealt: the blinds, two cards
  each, a round of betting before the flop, after it, after the turn and
  after the river, then the showdown. No limit: **Fold**, **Check** or
  **Call**, **Bet** or **Raise** (any amount from the least raise to all you
  have, on a slider or Least, ½ pot, Pot) and **All in**. A raise must be at
  least the last one; side pots when someone is all in; a tie splits the
  pot. Each player has 30 seconds a turn (then checks if they can, else
  folds). After the hand everyone says they are ready again.
- **Tokens are bet straight from your own.** Each blind, call and raise
  comes out of your tokens as you make it, and a pot you win goes straight
  back in (a toast says what the hand cost or won you). Table 1's blinds are
  1 and 2 tokens, table 2's 2 and 4, table 3's 5 and 10; you need the big
  blind to sit down, and a player left with less gets up after the hand.
  **Get up** in the middle of a hand folds it (what you put in stays in the
  pot); so does leaving the lobby.
- **On the table**: the cards are dealt onto the felt (your own face up for
  you alone, everyone else's face down until the showdown shows them), the
  flop, turn and river on the places printed for them, the bets and the pot
  in chips, the dealer's button. On the screen: your cards and the board,
  the pot, what you have so far ("Two pair, kings and nines"), who sits
  where with their tokens and what they did, whose turn it is and how long
  is left. The arrow keys or the right stick look round the table; **Enter**
  chats; **Esc** gets up between hands (in one, it opens the menu).
- **The bots play too**: with `--bots=N`, bots come over and sit down at a
  table a real player sits at and play their hands with their own tokens -
  tightly, by how good their cards are, with the odd bluff. Bots now find
  their way round tables and machines instead of walking into them.
  `--open=poker` (or `poker:N`, with `+ready` or `+play`) walks you to a
  table and sits you down there, for trying it out.
- **Every seat in the casino has a back you can see.** The stools at the
  blackjack and roulette tables, the slot machines and the bar, and the
  armchairs round the poker tables showed their backs only from behind:
  from the front, where you sit down, the back was not there. Each back is
  now padded on the side you lean against, with a wooden shell behind it
  and closed at the top, the bottom and both ends, so it shows from every
  side.
- **The host can give out tokens and tickets.** On the host's screen,
  **Give...** on a player's row (or on an account's row in Accounts, in the
  lobby or not) opens a little window: type how many tokens and tickets, or
  add 10, 100 or 1,000 at a press, then **Give**. **Give everyone...** gives
  each player in the lobby the same. A player in the lobby is told at once
  ("The host gave you 100 tokens and 20 tickets."); one who is away is told
  the next time they join. **Take back** takes them away again, for a slip
  (never below none). At most 1,000,000 of each at a time, and the log says
  what was given. A lobby with no window does the same with
  `give <name> <tokens> <tickets>` and `giveall <tokens> <tickets>`.
- A lobby's host and players need 0.7.0 together: share a new zip.

## 0.6.0

**The casino: a doorway by the prize counter into a grand casino.**

- **A doorway by the prize counter**: a free-standing door frame of
  mahogany, marble and gold, with CASINO in lights over it. Look through it
  from in front and the casino is there behind it; from the side or from
  behind, it is only a door frame. Walk through and you are in the casino;
  walk back out through its entrance and you come out of the door frame in
  the arcade. The camera, other players, bots and pets are seen through it
  as you would expect, and someone halfway through is half in each place.
- **The casino** is a hall of its own: red damask walls, marble columns and
  paintings in gilt frames, a coffered ceiling with a painted dome and
  crystal chandeliers, and a red carpet from the entrance between velvet
  ropes. In it: three Texas hold'em tables in the poker room, four
  blackjack tables, two craps tables, two roulette tables, thirty-two slot
  machines in four banks, two big wheels (the Big Six), the cashier's cage,
  a lounge bar, and a grand piano on a little stage.
- **The games come later.** Each table, machine and wheel can be walked up
  to and named (press E), and says its game is coming soon.
- **Your pet follows you in**, and the bots wander in now and then (about a
  third of them are in the casino at a time) and back out again.
- The arcade is otherwise as it was, in its own look and in the office,
  castle and beach rooms: the doorway is the only thing added to it.
- Trying it out: `--open=casino` walks you through the doorway and a few
  steps in (`--open=casino+walk` at a walk).
- A lobby's host and players need 0.6.0 together: share a new zip.

## 0.5.0

**The jukebox, and the arcade's music made funky.**

- **A jukebox** stands behind the dance floor, between its speakers. Walk
  up to it and press E (or X): a token puts a song in its queue, and a
  token skips the one playing - anyone's. The tokens are spent, like a
  wager. Everyone in the lobby hears the same song at the same moment (it
  starts two seconds after its turn comes, while every player's game reads
  it), the lobby's own music waits until the queue has played out, and the
  song playing shows at the top left, under your tokens.
- **Songs of your own.** Drop an MP3 into `assets/sounds/jukebox` (or a
  folder in it, or straight into `assets/sounds`) and it is on the jukebox,
  called exactly what its file is called: `song.mp3` is listed as
  "song.mp3". The arcade's own twenty are on it too. The host reads the
  folder again whenever someone walks up to the jukebox, so a song dropped
  in while the game runs shows up.
- **In the zip.** Each player hears a song from their own copy of the game:
  `./gradlew shareZip` packs the jukebox's songs into the game to share,
  and says how many went in. A song someone's copy has not got is marked so
  on their jukebox, and they hear the lobby's music while it plays.
- **As loud as the arcade's own.** Every song is played at about the level
  the arcade's songs are mastered to (-21 LUFS, measured as broadcasters
  measure it), so a loud MP3 does not blast and a quiet one is not lost.
- **Funky, retro music.** The twenty songs are remade as disco, funk, soul
  and synth: the same tunes, played by a slap bass, clavinet, wah guitar,
  horns, strings, organ and drum machines. Each is a real MIDI file in
  `music/` (a track per instrument, for FL Studio or any DAW), rendered to
  its MP3 by `tools/music/songs.py`, and played once through to its last
  chord ringing out; the lobby shuffles them. The medieval versions are
  kept in `larsons unfinished game/`.
- The Music volume in Settings > Sound covers the jukebox too.
- A lobby's host and players need 0.5.0 together: share a new zip.

## 0.4.0

**Pets: adopt one at the prize counter, and it follows you round the lobby.**

- **Eight kinds to adopt**, on the prize counter's first tab: a puppy
  (10,000 tickets) in ten breeds - Golden Retriever, Black Labrador,
  Dalmatian, Corgi, Beagle, Husky, Pug, German Shepherd, Dachshund and Shiba
  Inu; a kitten (10,000) in ten - Orange Tabby, Siamese, Black Cat, Calico,
  Tuxedo, Russian Blue, Bengal, Sphynx, Scottish Fold and Maine Coon; a
  lizard (20,000) in three colours; a snail (7,500) in five, which hurries
  to keep up; a full-sized tiger (75,000); a tiny narwhal (200,000) in three
  colours, swimming through the air beside you; a tiny stegosaurus (500,000)
  in three; and a space alien (1,000,000) in twenty glowing patterns.
- **A surprise each time.** Adopting gives you a breed or colour of that pet
  you have not got yet, picked at random by the host, and adopting again
  another, until you have them all. The host keeps them with your account.
- **One out with you at a time.** The counter shows the one chosen beside
  your character: step through the ones you have with < and >, and take the
  one shown out with you, or leave it at home. Under the host's override
  (1025) every breed is there to choose.
- **It follows you.** Along the way you went, at a walk, a trot or a gallop
  to keep up; it comes to your side when you stop, sits, then lies down for
  a rest, and hops when you jump beside it. Everyone sees everyone's pet.
- **Petting and treats.** Walk up to a puppy or a kitten (yours or anyone's)
  and press E (or X) to pet it: it turns to you, happy. The snack machine
  drops a treat; with it in hand, E feeds a puppy or a kitten instead.
- The models are mid-poly (about 10,000 triangles each) and fully animated:
  walk, run, sprint, idle, sit, lie and jump, and for the puppies and
  kittens happy and eat.
- A lobby's host and players need 0.4.0 together.

## 0.3.0

**The prize counter: cosmetics for tickets and for winning.**

- **The prize counter opens.** Walk up to it (back right corner) and press E:
  a tab for each kind of thing to unlock - pets, nameplates, clothing, emotes,
  voice lines and room layouts - each with its price, what you have, and how
  near you are to each prize. Your character stands at the counter trying the
  chosen one on: wearing it, its nameplate over its head, playing the emote,
  saying the line, standing in the room. Unlocking asks the host, who takes the
  tickets; what you unlock goes on at once and stays in the wardrobe, where
  what you have not unlocked shows a padlock.
- **Kept by the host.** What each account has unlocked is kept with its
  tokens and tickets in the host's sealed accounts file, and the host checks
  everything a player wears: no one is shown wearing what they have not got.
- **Nameplates.** A rainbow shimmering plate (5,000 tickets), and three won
  as prizes: silver (finish 2nd 100 times), gold (1st 100 times) and platinum
  (1st 500 times). Places count in rounds of two or more players with a
  wager, the same rule as the rewards. The plate shows over your head, in the
  players list and at the cabinets.
- **Clothing.** A glowing tophat, a glowing mesh shirt and mesh pants (each
  glowing in the colour you pick, the mesh see-through), light-up sneakers
  whose soles flash as you walk, a 10 gallon hat, a sheriff's badge (in the
  necklace slot), a sheriff's western shirt (collar, pockets, placket and pearl
  snaps), and clown shoes that honk instead of footsteps - on both characters.
- **Emotes and voice lines.** The finger gun (with a wink), a ballet
  pirouette and the dap; "Bruh", "Six Seven" and the sponsored "Taco Bell",
  which gives you 10 tickets instead of costing any - each line said in the
  feminine or masculine voice, with its own gesture. What you unlock joins the
  emote wheel after the eight everyone has.
- **Rooms of your own.** An office (25,000 tickets) with sunlight through its
  windows across the floor and up the walls, a medieval castle (50,000) with
  flickering torches, banners and stained glass, and a beach front (100,000)
  under the open sky and sun. Your room takes the place of the arcade's floor,
  walls, ceiling and lamps for you alone; everyone walks the same arcade, its
  cabinets and machines where they always are.
- **The host's override.** In a lobby you host, 1025 on the number pad opens
  everything for you to look at and wear, without a ticket spent; 1025 again
  turns it off. Only the host's own game, on the host's computer.
- **Pets coming next.** Puppies, kittens, lizards, snails, a tiger, a tiny
  narwhal, a stegosaurus and a space alien are on the counter's first tab,
  marked coming soon: they arrive with the next update.
- **Fixes.** A lamp straight behind what you were looking at could leave a
  black dot ringed in glow; it no longer does. The words at the top left and
  the foot of the screen sit on a soft shade in a bright room.
- A lobby's host and players need 0.3.0 together: the game talks a new
  version of its protocol.

## 0.2.1

**Wagers and rewards.**

- **No wager, no reward.** A player who wagers nothing at a cabinet plays
  for fun and wins nothing: no tokens, tickets or prizes, and none of the
  bonuses for 11 or more players either. (0.2.0 gave the prizes and those
  bonuses without a wager.)
- **A wager is spent.** It is taken when the round starts and never given
  back; what the reward table gives is all that a place wins. (0.2.0
  counted it this way too, but the cabinet's panel and the help called the
  first tokens "the wager back"; they now say it plainly.) The one time a
  wager still comes back is a lobby closing in the middle of a round.

## 0.2.0

**Tokens, tickets, prizes and accounts.**

- **An account in every lobby.** Joining a lobby now asks for an account's
  name and six-digit PIN, or to make one there ("I'm new here"). Each lobby
  keeps its own accounts on the host's computer. The PIN is never kept as
  typed: the host keeps a slow salted hash of it (PBKDF2), inside a file
  sealed with AES-256 whose key sits beside it, readable only by the host's
  own user. The PIN crosses the internet sealed too. Making an account warns
  not to use a PIN from anywhere else (a bank card, a phone, a door) or
  anything personal. Five wrong PINs rest the account for five minutes; a
  connection gets eight tries. A forgotten PIN is reset by the host
  (Accounts on the host's screen, or `resetpin` on the dedicated server).
- **Tokens.** The first time an account signs in each day (the host's
  calendar) it gets 50 to 200 tokens, at random.
- **Wagers at the cabinets.** Sitting down at a cabinet shows its game, who
  else is there, a wager (none at all is fine) and Ready. The wagers are
  staked when the round starts, and each place is paid by the reward table:
  tokens, tickets (for cosmetics, later) and prizes (for the prize counter,
  later), every amount rounded up. Leaving during a round loses the stake; a
  lobby closing during one gives every stake back. Alone, a player plays for
  fun. Until each cabinet has its own game they all run **Lucky Draw**: every
  player draws a number from 1 to 99 and the highest wins.
- **Bans.** The host can ban a player who is in the lobby: their account,
  and the internet address they are on, stay out until the ban is lifted.
  That is the only time a lobby keeps anyone's address: it is no longer
  shown on the host's screen, printed by the dedicated server or written in
  any log.
- **Saves outside the game's folder,** so a new version of the game finds
  them: the player's (`player.json`: their name, look, and the lobbies they
  have accounts in) and the host's (`host/accounts.vault` and
  `host/accounts.key`), in the computer's own place for a program's data
  (`%APPDATA%\Larsons Arcade` on Windows, `~/Library/Application
  Support/Larsons Arcade` on macOS, `~/.local/share/larsons-arcade` on Linux)
  or `--saves=<folder>`. Each save notes the version that wrote it; a newer
  version reads an older save as it is, and what a newer version wrote that
  an older one does not know is kept and written back untouched.
- **Version numbers.** This file, the version on the front screen, and the
  host checking that a joining player's game is the same version - saying
  both numbers, and which side needs the update, when it is not.
- The dedicated server's new commands: `accounts`, `ban`, `bans`, `unban`,
  `resetpin`. The host's screen has Accounts and Bans tabs.
- Bots sign in like anyone, and sit down at a cabinet where a real player
  is, wagering a few tokens, so the wagers can be tried alone.

## 0.1.0

The first version: the arcade lobby.

- Host a lobby, connect to one, or host and play; up to 16 players.
- A 3D arcade to walk around in first person or over the shoulder, with
  chat, emotes and the players list.
- Two characters and a wardrobe of 43 things to wear, with the colours, the
  face and the skin to choose.
- Xbox controllers, the settings from Larson's Game, the zip to share, and
  a lobby with no window (the dedicated server).
