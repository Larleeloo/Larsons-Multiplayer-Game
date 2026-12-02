# Changelog

What each version of Larson's Arcade brought. The version is written once, in
`src/main/java/com/larsons/game/GameVersion.java`; the build, the jar, the
game's screens and every save take it from there, and a test checks that the
newest heading here is that number.

A host lets in only players with the same version as its own: share a new zip
with everyone when the number changes. The last number goes up for fixes, the
middle one for new things to do, the first for a big change.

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
