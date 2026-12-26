package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.gfx.Window;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.tokens.Unlockables;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Being in the lobby: walking round the arcade in first person (or from
 * behind, V / Y), everyone else drawn where the host says they are, their
 * names over their heads and what they say in the chat - emotes, the
 * cabinets and machines to walk up to and use (sitting down at a cabinet
 * opens its game and the wager: {@link CabinetPanel}; at one of the casino's
 * poker tables, its hand of Texas hold'em: {@link HoldemPanel}, the player
 * seen sitting in their chair; on a roulette table's stool, its wheel and its
 * layout to bet on: {@link RoulettePanel}; on a slot machine's stool, close
 * on its reels, its deck to bet and spin at: {@link SlotPanel}; at an end of
 * the air hockey table, the game, looking down the table: {@link HockeyPanel} -
 * and standing round it, the game seen as it goes, or watched from its side;
 * at the claw machine's controls, the claw, looking in at its pit: {@link
 * CranePanel} - and round it, the play seen as it goes, or watched from its
 * side; at a pinball table, its playfield from its foot: {@link PinballPanel}
 * - and round it, the game seen as it goes, or watched over the player's
 * shoulder; the jukebox, its songs: {@link JukeboxPanel}),
 * the mirror to change one's look at, the player's tokens, and the pause menu.
 *
 * <p>The keyboard and mouse: WASD to move, the mouse to look, Space to jump,
 * C or Ctrl to crouch, Shift to sprint, Alt to walk, E to use, Enter or T to
 * chat, Q (held) for the emote wheel, 1-8 for an emote at once, Tab (held)
 * for who is here, Esc for the menu. An Xbox controller as first-person
 * games lay it out: the left stick moves (click it to sprint), the right
 * stick looks, A jumps, B crouches, X uses, Y switches the view, LB (held)
 * the emote wheel, RB the chat, the d-pad four emotes, View who is here,
 * Menu the menu. Every one can be changed in Settings, Controls.
 */
final class LobbyScreen extends Screen {

    /** The emote wheel's emotes everyone has, clockwise from the top (what the player unlocks follows them). */
    static final Emote[] WHEEL = {Emote.WAVE, Emote.CHEER, Emote.DANCE, Emote.LAUGH, Emote.TALK, Emote.SAD,
            Emote.ANGRY, Emote.SURPRISE};

    private double yaw, pitch;
    private boolean lookSet;
    private boolean third;
    private double eye = Move.EYE, bobPhase, bobAmount, fovKick, emoteView, camDist = 2.6;
    private boolean paused, chatOpen, wheelOpen, confirmLeave;
    private final Field chat = Field.text("", Protocol.MAX_CHAT);
    private boolean sprintLatch;
    private double wheelX, wheelY;
    private int wheelPick = -1;
    /** The wheel as it is now: everyone's emotes, then those the player has unlocked here. */
    private Emote[] wheel = WHEEL;
    private World.Usable usable;
    /** The player whose pet is in reach to pet (-1: none), and whether a treat from the snack machine is in hand. */
    private int petOwner = -1;
    private boolean treat;
    private double time;
    /** The cabinet the player sits at (null: none). */
    private CabinetPanel cabinetPanel;
    /** The jukebox, while the player is at it (null: not). */
    private JukeboxPanel jukeboxPanel;
    /** The poker table the player sits at (null: none), and the cards and chips on every table. */
    private HoldemPanel holdemPanel;
    private final TableProps tableProps = new TableProps();
    /** The roulette table the player sits at (null: none), and the wheels, balls and chips on every roulette table. */
    private RoulettePanel roulettePanel;
    private final WheelProps wheelProps = new WheelProps();
    /** The slot machine the player plays (null: none), and the reels turning in every machine. */
    private SlotPanel slotPanel;
    private final SlotProps slotProps = new SlotProps();
    /** The blackjack table the player sits at (null: none), and the cards and chips on every blackjack table. */
    private BlackjackPanel blackjackPanel;
    private final BlackjackProps blackjackProps = new BlackjackProps();
    /**
     * The air hockey tables as this player sees them (each puck, mallet and board), the end the player plays at
     * (null: none), and the table watched from its side (null: none).
     */
    private final HockeyView hockeyView = new HockeyView();
    private final HockeyProps hockeyProps = new HockeyProps();
    private HockeyPanel hockeyPanel;
    /** The thing watched from its side: the air hockey table, a claw machine, a pinball table (null: none). */
    private String watching;
    /**
     * The claw machines as this player sees them (each claw, its plush, the hands on its controls), and the one the
     * player plays at (null: none).
     */
    private final CraneView craneView = new CraneView();
    private final CraneProps craneProps = new CraneProps();
    private CranePanel cranePanel;
    /**
     * The pinball tables as this player sees them (each table's balls, flippers, plunger and lights, the hands on
     * its buttons), and the one the player plays at (null: none).
     */
    private final PinballView pinballView = new PinballView();
    private final PinballProps pinballProps = new PinballProps();
    private PinballPanel pinballPanel;
    /** Whether the player stood at an end of an air hockey table last frame (stepping up turns the view down it). */
    private boolean wasAtTable;
    /** Whether the player sat in a chair last frame (sitting down turns the view to the table). */
    private boolean wasSeated;
    /** A menu the command line opened ({@code --open=...}), kept open for its picture. */
    private boolean opened, holdWheel, holdPlayers, holdOrbit, holdCrouch;
    /**
     * Into Stay Buried as soon as it is open ({@link #goesIn}, {@code --screen=shooter}): its title is up instead of the lobby
     * until then. And for how long the host has been asked to let the player in, in seconds (below 0: not yet).
     */
    private boolean straightIn;
    private double knocks = -1;
    /** {@code --open=walk} or {@code run}: the player going round in a wide circle (a walk, or a run). */
    private int holdCircle;
    /** {@code --open=petting}: the player turned to their own pet, petting it now and then (a treat: feeding it). */
    private boolean holdPetting;
    /** {@code --open=casino}: the player walking to the casino's doorway and on through it, a few metres in. */
    private boolean holdCasino;
    /**
     * {@code --open=poker[:N]}: the player walking to poker table N (1: the first) and sitting down there;
     * and with ready, ready for each hand (play: playing their turns too). {@code --open=roulette[:N]}: the
     * same at roulette table N (play: a few bets each spin, then done); {@code --open=slots[:N]} at slot machine
     * N (play: spinning till stopped).
     */
    private String holdTable;
    private int tableAuto;
    /** --open=pinball+close: the view closer over the playfield as the player steps up to a pinball table. */
    private boolean closePinball;
    private double tableBest = Double.MAX_VALUE, tableStuck;
    private final Paths.Follow tableWay = new Paths.Follow();
    private double pettingAgain = 2.5;
    private int holdWheelPick = 2;
    /**
     * Looking at yourself (LOBBY_ORBIT held): the camera swung round the player by the right stick or
     * the mouse, all the way to the front, while where they look - and so the way the body faces -
     * stays put. How far round (0: behind), how high, and how far it has swung in (0..1).
     */
    private boolean orbiting;
    private double orbitYaw, orbitPitch = ORBIT_PITCH, orbitView;
    // --open=petcam: the camera close on the player's own pet (screenshots)
    private boolean petCam;
    private static final double ORBIT_PITCH = -0.18;
    /** So long after the host was asked to let the player into Stay Buried it is taken not to do so: the gatehouse is full, and it has said so. Seconds. */
    private static final double KNOCKS = 3;
    /** Metres the body is drawn behind a first-person camera (more as its head leans forward). */
    private static final double FIRST_PERSON_BACK = 0.17;
    /** In a chair: how high the eyes are, and how far ahead of where the player sits (the sitting clip's head). */
    private static final double SEATED_EYE = 1.17, SEATED_AHEAD = 0.17;
    /**
     * On a slot machine's stool: the eyes this high and this far back from where the player sits, looking
     * level - the reels large in the middle of the screen, the machine's deck along its foot.
     */
    private static final double SLOT_EYE = 1.32, SLOT_BACK = 0.06, SLOT_PITCH = 0.0;
    /** The colour of the shade under the HUD's words in a bright room. */
    private static final float[] SHADE = {0.02f, 0.01f, 0.05f, 1f};

    LobbyScreen(Arcade arcade) {
        super(arcade);
        // (--view picks it for this run alone)
        String view = arcade.options().view();
        third = view != null ? "third".equals(view) : arcade.lobby().thirdPerson();
        straightIn = "shooter".equals(arcade.options().screen());
    }

    /** The player goes into Stay Buried, from its page or at its cabinet: as soon as it is open (it takes a moment to be, after the lobby is). */
    void goesIn() {
        straightIn = true;
        knocks = -1;
    }

    /** Its music plays to its title. */
    @Override
    public boolean quiet() {
        return straightIn;
    }

    @Override
    public void enter() {
        // (the air hockey tables, the claw machines and the pinball tables move on just before everyone is drawn:
        // the players' hands on their mallets, on the claws' controls, on the flipper buttons)
        arcade.crowd().hands(dt -> {
            hockeyView.update(arcade.session(), dt, arcade.stage());
            craneView.update(arcade.session(), dt, arcade.stage());
            pinballView.update(arcade.session(), dt, arcade.stage());
        }, (id, st) -> {
            double[] h = hockeyView.hand(id, st);
            if (h == null) h = craneView.hand(id, st);
            return h != null ? h : pinballView.hand(id, st);
        });
        // (coming back from the wardrobe or the host's screen: carry on looking where the player was)
        if (lookSet) return;
        Session s = arcade.session();
        if (s != null && s.joined()) {
            yaw = arcade.lastInput().yaw;
            pitch = 0;
            lookSet = true;
        }
        Sounds.play(SoundKeys.ui("round_start"), 0.7);
    }

    @Override
    public void leave() {
        wheelOpen = false;
        chatOpen = false;
    }

    @Override
    public boolean playing() {
        if (paused || chatOpen || straightIn) return false;
        // (in a game of air hockey, the panel is up but the gamepad's stick is the mallet's; at a claw machine's
        // controls, the stick and the buttons are the machine's; at a pinball table, the flippers' and the plunger's)
        if (hockeyPanel != null) return hockeyPanel.inGame(arcade.session());
        if (cranePanel != null || pinballPanel != null) return true;
        return !panelOpen();
    }

    /**
     * Whether a panel is up over the lobby: a cabinet's, a poker, roulette or blackjack table's, a slot machine's,
     * the air hockey table's, a claw machine's, a pinball table's, the jukebox's.
     */
    private boolean panelOpen() {
        return cabinetPanel != null || jukeboxPanel != null || holdemPanel != null || roulettePanel != null
                || slotPanel != null || hockeyPanel != null || blackjackPanel != null || cranePanel != null
                || pinballPanel != null;
    }

    @Override
    public boolean mouseLook() {
        return !paused && !chatOpen && !straightIn && !panelOpen() && arcade.session() != null && arcade.session().joined();
    }

    @Override
    public float toastLift() {
        // (at a poker table: over its cards, at the foot of the screen)
        if (holdemPanel != null) return ui.height() - holdemPanel.top() + 12;
        // (at a roulette table: over its layout)
        if (roulettePanel != null) return ui.height() - roulettePanel.top() + 12;
        // (at a blackjack table: over the player's own hands and the betting)
        if (blackjackPanel != null) return ui.height() - blackjackPanel.top() + 12;
        // (at a slot machine: over its deck)
        if (slotPanel != null) return ui.height() - slotPanel.top() + 12;
        // (at the air hockey table: over its wager, or its hints; at a claw machine: over its deck)
        if (hockeyPanel != null) return ui.height() - hockeyPanel.top() + 12;
        if (cranePanel != null) return ui.height() - cranePanel.top() + 12;
        // (at a pinball table: over its high scores, or its hints)
        if (pinballPanel != null) return ui.height() - pinballPanel.top() + 12;
        return underPanel() ? ui.height() - panelBottom() - 54 : 150;
    }

    @Override
    public int toastRoom() {
        return holdemPanel != null || roulettePanel != null || slotPanel != null || hockeyPanel != null
                || blackjackPanel != null || cranePanel != null || pinballPanel != null || underPanel() ? 2 : 4;
    }

    /** Where the panel up (a cabinet's, the jukebox's) ends, or the screen's foot with none. */
    private float panelBottom() {
        return cabinetPanel != null ? cabinetPanel.bottom() : jukeboxPanel != null ? jukeboxPanel.bottom()
                : ui.height();
    }

    /** Whether the toasts go under the panel up: there is room there for two. */
    private boolean underPanel() {
        return (cabinetPanel != null || jukeboxPanel != null) && ui.height() - panelBottom() >= 94;
    }

    // ------------------------------------------------------------------ input

    @Override
    public void update(double dt) {
        time += dt;
        Session s = arcade.session();
        if (s == null || !s.joined()) return;
        if (s.inArena()) {
            // (the host has let the player into Stay Buried, from wherever they were in the arcade: that is what there
            // is to see until they are out)
            cabinetPanel = null;
            jukeboxPanel = null;
            holdemPanel = null;
            roulettePanel = null;
            slotPanel = null;
            blackjackPanel = null;
            hockeyPanel = null;
            cranePanel = null;
            pinballPanel = null;
            watching = null;
            straightIn = false;
            paused = false;
            arcade.show(new ShooterScreen(arcade, this));
            return;
        }
        String trouble = s.takeArenaTrouble();
        if (trouble != null) arcade.toast(trouble, Theme.WARNING);
        if (straightIn && knocks < 0) {
            if (s.arena() != null && s.arena().open()) {
                knocks = 0;
                s.sitDown(Server.ARENA_CABINET);
            }
        } else if (straightIn && (trouble != null || (knocks += dt) > KNOCKS)) {
            straightIn = false;
        }
        PlayerState now = s.meNow();
        if (!lookSet) {
            yaw = arcade.lastInput().yaw;
            lookSet = true;
        }
        if (!opened) {
            opened = true;
            openAsAsked(arcade.options().open());
        }
        Input in = ui.input();
        LobbySettings ls = arcade.lobby();
        if (!Field.anyTyping()) {
            if (watching != null && !paused && !chatOpen && in.pressed(Action.PAUSE)) {
                // (watching the air hockey, a claw machine or a pinball table from its side: Esc is back to the eyes)
                in.consume(Action.PAUSE);
                watching = null;
                Sounds.play(SoundKeys.ui("back"), 0.6);
            }
            if ((!panelOpen() || paused) && in.pressed(Action.PAUSE)) {
                in.consume(Action.PAUSE);
                if (wheelOpen) {
                    wheelOpen = false;
                } else if (paused) {
                    resume();
                } else {
                    paused = true;
                    confirmLeave = false;
                    Sounds.play(SoundKeys.ui("pause"));
                }
            }
            // (the chat: anywhere but over a cabinet's or the jukebox's panel - at a poker table too; in a game of
            // pinball, not from the controller, whose bumpers are the flippers)
            boolean pinballing = pinballPanel != null && pinballPanel.inGame();
            if (!paused && !chatOpen && cabinetPanel == null && jukeboxPanel == null && in.pressed(Action.CHAT)
                    && !(pinballing && in.padPressed(Action.CHAT))) {
                in.consume(Action.CHAT);
                chatOpen = true;
                chat.text = "";
                chat.focus(ui);
            }
            if (!paused && !chatOpen && in.pressed(Action.HIDE_HUD)) arcade.setHideHud(!arcade.hideHud());
            if (!paused && !chatOpen && in.pressed(Action.VIEW_TOGGLE)) {
                if (cranePanel != null && now != null && now.atTable) {
                    // (at a claw machine's controls: from the pit's side, and back - the view chosen stays as it is)
                    cranePanel.toggleSide();
                } else if (pinballPanel != null && now != null && now.atTable) {
                    // (at a pinball table: closer over the playfield, and back)
                    pinballPanel.toggleView();
                } else {
                    third = !third;
                    ls.view = third ? "third" : "first";
                    ls.save();
                }
            }
        }
        boolean menus = paused || chatOpen || panelOpen();
        PlayerInput want = arcade.steer();
        seated(s, now);
        atTable(s, now);
        if (watching != null && !menus && !Field.anyTyping() && (in.pressed(Action.PLAY)
                || in.value(Action.MOVE_FORWARD) + in.value(Action.MOVE_BACK) + in.value(Action.MOVE_LEFT)
                + in.value(Action.MOVE_RIGHT) > 0.3 || in.pressed(Action.JUMP))) {
            // (watching the air hockey, a claw machine or a pinball table: a step, or E, and back to the eyes)
            in.consume(Action.PLAY);
            watching = null;
            Sounds.play(SoundKeys.ui("back"), 0.6);
        }
        orbiting = !menus && !wheelOpen && (in.down(Action.LOBBY_ORBIT) || holdOrbit);
        if (holdOrbit) {
            // (--open=orbit: in front of the character, whichever way it stands)
            Avatar mine = arcade.crowd().avatar(s.myId());
            if (mine != null) orbitYaw = mine.facing() + Math.PI - yaw;
        }
        if (!menus) look(dt, in, ls);
        else if ((holdemPanel != null || roulettePanel != null || slotPanel != null || blackjackPanel != null)
                && !paused && !chatOpen) {
            seatedLook(dt, in, ls, now);
        }
        want.yaw = (float) yaw;
        want.pitch = (float) pitch;
        if (menus) {
            want.moveX = 0;
            want.moveZ = 0;
            want.buttons = 0;
            wheelOpen = false;
            // (at the air hockey table, the mallet: where the pointer, the stick or the keys put it; at a claw
            // machine, its joystick and its button)
            if (hockeyPanel != null && !paused) hockeyPanel.control(s, in, dt, want);
            if (cranePanel != null && !paused) cranePanel.control(s, in, dt, want);
            // (at a pinball table: the flippers, the plunger and the nudges)
            if (pinballPanel != null && !paused) pinballPanel.control(s, in, dt, want);
            return;
        }
        double mx = in.value(Action.MOVE_RIGHT) - in.value(Action.MOVE_LEFT);
        double mz = in.value(Action.MOVE_FORWARD) - in.value(Action.MOVE_BACK);
        if (holdCircle > 0 && !holdCasino) {
            mz = 1;
            yaw = Math.IEEEremainder(yaw + dt * (holdCircle == 1 ? 0.3 : 0.55), 2 * Math.PI);
            want.yaw = (float) yaw;
        }
        if (holdTable != null && now != null && s.world() != null) {
            // (--open=poker, roulette, slots: the way bots go, to behind a free chair or stool, then sitting down
            // there)
            World.Usable table = s.world().usable(holdTable);
            double[] to = table == null ? null : approach(s, table, now);
            double d = to == null ? 0 : Math.hypot(to[0] - now.x, to[1] - now.z);
            if (d < tableBest - 0.05) {
                tableBest = d;
                tableStuck = 0;
            } else {
                tableStuck += dt;
            }
            if (table == null) {
                holdTable = null;
            } else if (d < 0.5 || tableStuck > 2) {
                holdTable = null;
                use(table);
            } else {
                double[] way = tableWay.next(s.world(), now.x, now.z, to[0], to[1]);
                double turn = Math.IEEEremainder(Math.atan2(way[0] - now.x, way[1] - now.z) - yaw, 2 * Math.PI);
                yaw += turn * Math.min(1, dt * 5);
                want.yaw = (float) yaw;
                mz = Math.abs(turn) < 1.2 ? 1 : 0;
            }
        }
        if (holdCasino && now != null) {
            // (--open=casino: the way bots go - square in front of the doorway, through it, then a few metres in)
            double[] way = intoCasino(s.world(), now);
            if (way != null) {
                double turn = Math.IEEEremainder(Math.atan2(way[0] - now.x, way[1] - now.z) - yaw, 2 * Math.PI);
                yaw += turn * Math.min(1, dt * 5);
                want.yaw = (float) yaw;
                mz = Math.abs(turn) < 1.2 ? 1 : 0;
            } else {
                mz = 0;
            }
        }
        want.moveX = (float) Math.max(-1, Math.min(1, mx));
        want.moveZ = (float) Math.max(-1, Math.min(1, mz));
        int b = 0;
        if (in.down(Action.JUMP)) b |= PlayerInput.JUMP;
        if (in.down(Action.LOBBY_CROUCH) || holdCrouch) b |= PlayerInput.CROUCH;
        // sprint: held on the keyboard; the left stick clicked on a gamepad, until the stick is let go
        if (in.padPressed(Action.LOBBY_SPRINT)) sprintLatch = !sprintLatch;
        if (Math.hypot(mx, mz) < 0.3) sprintLatch = false;
        if (in.down(Action.LOBBY_SPRINT) || sprintLatch) b |= PlayerInput.SPRINT;
        if (in.down(Action.LOBBY_WALK) || holdCircle == 1) b |= PlayerInput.WALK;
        want.buttons = b;

        // emotes: one at once, or the wheel while it is held
        Emote quick = in.pressed(Action.WAVE) ? Emote.WAVE : in.pressed(Action.DANCE) ? Emote.DANCE
                : in.pressed(Action.CHEER) ? Emote.CHEER : in.pressed(Action.LAUGH) ? Emote.LAUGH
                : in.pressed(Action.CRY) ? Emote.SAD : in.pressed(Action.SURPRISE) ? Emote.SURPRISE
                : in.pressed(Action.ANGER) ? Emote.ANGRY : in.pressed(Action.TALK) ? Emote.TALK : null;
        if (quick != null) want.emote = quick.id;
        if (in.down(Action.EMOTE_WHEEL) || holdWheel) {
            if (!wheelOpen) {
                wheelOpen = true;
                wheel = wheel(s);
                wheelX = wheelY = 0;
                wheelPick = holdWheel ? Math.min(wheel.length - 1, holdWheelPick) : -1;
            } else if (holdWheel) {
                // (--open=wheel:N: what the host's override opens joins it as it comes)
                wheel = wheel(s);
                wheelPick = Math.min(wheel.length - 1, holdWheelPick);
            }
        } else if (wheelOpen) {
            wheelOpen = false;
            if (wheelPick >= 0 && wheelPick < wheel.length) want.emote = wheel[wheelPick].id;
        }

        // what is in reach and looked at - a machine, or a puppy or kitten to pet - and using it
        World w = s.world();
        usable = w == null || now == null ? null : w.usableAt(now.x, now.z, yaw);
        if (holdPetting && now != null) {
            // (--open=petting: turned to their own pet, looking down at it, petting it every few seconds)
            Pet own = arcade.crowd().pet(s.myId());
            if (own != null && own.placed()) {
                yaw = Math.atan2(own.x() - now.x, own.z() - now.z);
                pitch = -0.55;
                want.yaw = (float) yaw;
                want.pitch = (float) pitch;
            }
        }
        // (not on the move: a pet trotting alongside is not to be petted every step)
        petOwner = now == null || Math.hypot(now.vx, now.vz) > 1.0 ? -1
                : arcade.crowd().petNear(now.x, now.z, yaw, PET_REACH);
        boolean autoPet = false;
        if (holdPetting && petOwner >= 0 && (pettingAgain -= dt) <= 0) {
            pettingAgain = 4.5;
            autoPet = true;
        }
        if (petOwner >= 0 && usable != null) {
            Pet p = arcade.crowd().pet(petOwner);
            if (Math.hypot(usable.x() - now.x, usable.z() - now.z) < Math.hypot(p.x() - now.x, p.z() - now.z)) {
                petOwner = -1;
            } else {
                usable = null;
            }
        }
        if (petOwner >= 0 && (autoPet || in.pressed(Action.PLAY))) {
            in.consume(Action.PLAY);
            // (the host tells everyone, so everyone's copy of the pet turns to the player, happy or eating)
            s.pet(petOwner, treat ? Protocol.PET_FEED : Protocol.PET_STROKE);
            want.emote = (treat ? Emote.FEED : Emote.PET).id;
            treat = false;
        } else if (usable != null && in.pressed(Action.PLAY)) {
            in.consume(Action.PLAY);
            use(usable);
        }
    }

    /**
     * Where {@code --open=casino} heads next (x, z), or null once it is in the casino, four metres past the
     * doorway (or there is no casino).
     */
    static double[] intoCasino(World w, PlayerState me) {
        int casino = w == null ? -1 : w.room("casino");
        World.Portal in = casino < 0 ? null : w.portalIn(casino);
        if (in == null) return null;
        double tx = in.x() + in.nx() * 4, tz = in.z() + in.nz() * 4;
        if (w.roomAt(me.x, me.z) == casino && Math.hypot(tx - me.x, tz - me.z) < 0.4) return null;
        return Bot.waypoint(w, me.x, me.z, tx, tz);
    }

    /**
     * Where to walk to, to sit down at casino table {@code table}: behind a free chair (poker) or stool (roulette),
     * or a slot machine's stool.
     */
    private static double[] approach(Session s, World.Usable table, PlayerState now) {
        if (Table.KIND.equals(table.kind())) return Bot.hockeyApproach(s, table.id(), now.x, now.z);
        if (Machine.KIND.equals(table.kind())) return Bot.craneApproach(s.world(), table.id());
        if (PinballTable.KIND.equals(table.kind())) return Bot.pinballApproach(s.world(), table.id());
        if (table.id().startsWith("slots_")) return Bot.slotApproach(s.world(), table);
        if (table.id().startsWith("roulette_")) {
            Session.Wheel w = s.wheel(table.id());
            return Bot.stoolApproach(s.world(), w == null ? null : w.state(), table, now.x, now.z);
        }
        if (table.id().startsWith("blackjack_")) {
            Session.Blackjack b = s.blackjack(table.id());
            return Bot.blackjackApproach(s.world(), b == null ? null : b.state(), table, now.x, now.z);
        }
        Session.Table at = s.table(table.id());
        return Bot.chairApproach(s.world(), at == null ? null : at.state(), table, now.x, now.z);
    }

    /** How near a pet must be to be petted, metres. */
    static final double PET_REACH = 1.7;

    /**
     * In a chair at a poker table (or on a roulette or blackjack table's stool, or a slot machine's), or not: sitting down
     * turns the view to the table (and a player the host has sat - coming back from the wardrobe, say - gets
     * the table's panel again); standing up from it, the panel goes.
     */
    private void seated(Session s, PlayerState now) {
        boolean seat = now != null && now.seated;
        if (seat && !wasSeated) {
            yaw = now.seatYaw;
            pitch = slotPanel != null || s.mySlot() != null ? SLOT_PITCH : SEATED_PITCH;
        }
        wasSeated = seat;
        if (seat && holdemPanel == null && roulettePanel == null && slotPanel == null && cabinetPanel == null
                && blackjackPanel == null) {
            Session.Table t = s.myTable();
            Session.Wheel at = t == null ? s.myWheel() : null;
            Session.Slot machine = t == null && at == null ? s.mySlot() : null;
            Session.Blackjack bj = t == null && at == null && machine == null ? s.myBlackjack() : null;
            if (bj != null) {
                blackjackPanel = new BlackjackPanel(arcade, bj.state().id(), bj.state().label());
                if (tableAuto > 1) blackjackPanel.autoPlay();
            } else if (machine != null) {
                slotPanel = new SlotPanel(arcade, machine.state().id(), machine.state().label(), slotProps);
                if (tableAuto > 1) slotPanel.autoPlay();
            } else if (t != null) {
                holdemPanel = new HoldemPanel(arcade, t.state().id(), t.state().label());
                if (tableAuto > 0) holdemPanel.autoReady(tableAuto > 1);
            } else if (at != null) {
                roulettePanel = new RoulettePanel(arcade, at.state().id(), at.state().label(), wheelProps);
                if (tableAuto > 1) roulettePanel.autoPlay();
            }
        }
    }

    /**
     * At an end of an air hockey table (or a claw machine's controls, a pinball table's front), or not: stepping up
     * there turns the view down the table (in at the pit, down the playfield), and a player the host has put there -
     * coming back from the wardrobe, say - gets the panel again; stepped back, the panel stays down until the host
     * has them back on their feet.
     */
    private void atTable(Session s, PlayerState now) {
        boolean at = now != null && now.atTable;
        if (at && !wasAtTable) {
            yaw = now.seatYaw;
            pitch = -0.45;
            watching = null;
        }
        wasAtTable = at;
        if (!at) steppedBack = false;
        if (at && !steppedBack && hockeyPanel == null && cabinetPanel == null && holdemPanel == null
                && roulettePanel == null && slotPanel == null && blackjackPanel == null && cranePanel == null
                && pinballPanel == null) {
            for (Table t : hockeyView.tables()) {
                if (HockeyView.endOf(t, now) < 0) continue;
                hockeyPanel = new HockeyPanel(arcade, t.id(), t.label(), hockeyView);
                if (tableAuto > 1) hockeyPanel.autoPlay();
                break;
            }
            Machine m = hockeyPanel == null && cranePanel == null ? craneView.standingAt(now) : null;
            if (m != null) {
                cranePanel = new CranePanel(arcade, m.id(), m.label(), craneView);
                if (tableAuto > 1) cranePanel.autoPlay();
            }
            PinballTable pt = hockeyPanel == null && cranePanel == null ? pinballView.standingAt(now) : null;
            if (pt != null) {
                pinballPanel = new PinballPanel(arcade, pt.id(), pt.label(), pinballView);
                if (tableAuto > 1) pinballPanel.autoPlay();
                if (closePinball) pinballPanel.toggleView();
            }
        }
    }

    /**
     * Whether the player stepped back from an air hockey table (or a claw machine, a pinball table) and the host has
     * not yet had them step off it.
     */
    private boolean steppedBack;

    /** Where a seated player looks first: down at the table. */
    private static final double SEATED_PITCH = -0.34;

    /** Seated, the mouse is the panel's: the right stick and the arrow keys turn the head, round from the chair. */
    private void seatedLook(double dt, Input in, LobbySettings ls, PlayerState now) {
        if (now == null || !now.seated) return;
        double sx = in.value(Action.CAMERA_RIGHT) - in.value(Action.CAMERA_LEFT);
        double sy = in.value(Action.CAMERA_UP) - in.value(Action.CAMERA_DOWN);
        double rate = ls.padRadiansPerSecond() * 0.6;
        double inv = ls.invertY ? -1 : 1;
        double off = Math.IEEEremainder(yaw - curve(sx) * rate * dt - now.seatYaw, 2 * Math.PI);
        yaw = now.seatYaw + Math.max(-1.75, Math.min(1.75, off));
        pitch = Math.max(-1.2, Math.min(0.6, pitch + curve(sy) * rate * 0.7 * dt * inv));
    }

    /** Turn the view: the mouse, the right stick, the arrow keys (and, with the wheel up, choose on it instead). */
    private void look(double dt, Input in, LobbySettings ls) {
        Window win = arcade.window();
        double dx = win.mouseLook() ? in.mouseDX() : 0, dy = win.mouseLook() ? in.mouseDY() : 0;
        double sx = in.value(Action.CAMERA_RIGHT) - in.value(Action.CAMERA_LEFT);
        double sy = in.value(Action.CAMERA_UP) - in.value(Action.CAMERA_DOWN);
        if (wheelOpen) {
            // the wheel: the mouse moves a pointer on it, the right stick points
            wheelX += dx;
            wheelY += dy;
            double r = Math.hypot(wheelX, wheelY);
            if (r > 60) {
                wheelX *= 60 / r;
                wheelY *= 60 / r;
            }
            double px = wheelX, py = wheelY;
            if (Math.hypot(sx, sy) > 0.5) {
                px = sx;
                py = -sy;
            }
            if (Math.hypot(px, py) > (px == wheelX ? 18 : 0.5)) {
                double a = Math.atan2(px, -py);              // 0 at the top, clockwise
                int pick = (int) Math.floorMod(Math.round(a / (2 * Math.PI / wheel.length)), wheel.length);
                if (pick != wheelPick) Sounds.play(SoundKeys.ui("hover"), 0.6);
                wheelPick = pick;
            }
            return;
        }
        double k = ls.mouseRadiansPerPixel();
        double inv = ls.invertY ? -1 : 1;
        if (orbiting) {
            // round the player, not where they look
            double rate = ls.padRadiansPerSecond();
            orbitYaw -= dx * k + curve(sx) * rate * dt;
            orbitPitch -= dy * k * inv - curve(sy) * rate * 0.7 * dt * inv;
            orbitPitch = Math.max(-1.2, Math.min(0.5, orbitPitch));
            orbitYaw = Math.IEEEremainder(orbitYaw, 2 * Math.PI);
            return;
        }
        yaw -= dx * k;
        pitch -= dy * k * inv;
        double rate = ls.padRadiansPerSecond();
        yaw -= curve(sx) * rate * dt;
        pitch += curve(sy) * rate * 0.7 * dt * inv;
        pitch = Math.max(-1.45, Math.min(1.45, pitch));
        yaw = Math.IEEEremainder(yaw, 2 * Math.PI);
    }

    /** A stick's push, gentle near the middle for aiming and full at the rim. */
    static double curve(double v) {
        double a = Math.abs(v);
        return Math.signum(v) * (0.35 * a + 0.65 * a * a * a);
    }

    private void use(World.Usable u) {
        if (PinballTable.KIND.equals(u.kind())) {
            // a pinball table: the host stands the player at its front; someone else there, watch their game
            Session s = arcade.session();
            if (s == null) return;
            PinballView.Shown sh = pinballView.shown(u.id());
            int who = sh == null ? 0 : sh.player();
            if (who != 0 && who != s.myId()) {
                watching = u.id();
                Sounds.play(SoundKeys.ui("select"), 0.7);
                return;
            }
            Sounds.play(SoundKeys.ui("select"));
            s.sitDown(u.id());
            steppedBack = false;
            pinballPanel = new PinballPanel(arcade, u.id(), u.label(), pinballView);
            if (tableAuto > 1) pinballPanel.autoPlay();
            if (closePinball) pinballPanel.toggleView();
            return;
        }
        if (Machine.KIND.equals(u.kind())) {
            // a claw machine: the host stands the player at its controls; someone else's play on, watch it
            Session s = arcade.session();
            if (s == null) return;
            CraneView.Shown sh = craneView.shown(u.id());
            int who = sh == null ? 0 : sh.player();
            if (who != 0 && who != s.myId()) {
                watching = u.id();
                Sounds.play(SoundKeys.ui("select"), 0.7);
                return;
            }
            Sounds.play(SoundKeys.ui("select"));
            s.sitDown(u.id());
            steppedBack = false;
            cranePanel = new CranePanel(arcade, u.id(), u.label(), craneView);
            if (tableAuto > 1) cranePanel.autoPlay();
            return;
        }
        if (Table.KIND.equals(u.kind())) {
            // the air hockey table: the host stands the player at the free end nearer them; both taken, watch it
            Session s = arcade.session();
            if (s == null) return;
            HockeyView.Shown sh = hockeyView.shown(u.id());
            if (sh != null && sh.here(0) && sh.here(1)) {
                watching = u.id();
                Sounds.play(SoundKeys.ui("select"), 0.7);
                return;
            }
            Sounds.play(SoundKeys.ui("select"));
            s.sitDown(u.id());
            steppedBack = false;
            hockeyPanel = new HockeyPanel(arcade, u.id(), u.label(), hockeyView);
            if (tableAuto > 1) hockeyPanel.autoPlay();
            return;
        }
        if ("casino".equals(u.kind()) && u.id().startsWith("poker_")) {
            // a poker table: the host sits the player in the free chair nearest them (or says why not)
            Session s = arcade.session();
            if (s == null) return;
            Sounds.play(SoundKeys.ui("select"));
            s.sitAtTable(u.id());
            holdemPanel = new HoldemPanel(arcade, u.id(), u.label());
            if (tableAuto > 0) holdemPanel.autoReady(tableAuto > 1);
            return;
        }
        if ("casino".equals(u.kind()) && u.id().startsWith("roulette_")) {
            // a roulette table: the host sits the player on the free stool nearest them (or says why not)
            Session s = arcade.session();
            if (s == null) return;
            Sounds.play(SoundKeys.ui("select"));
            s.sitAtTable(u.id());
            roulettePanel = new RoulettePanel(arcade, u.id(), u.label(), wheelProps);
            if (tableAuto > 1) roulettePanel.autoPlay();
            return;
        }
        if ("casino".equals(u.kind()) && u.id().startsWith("blackjack_")) {
            // a blackjack table: the host sits the player on the free stool nearest them (or says why not)
            Session s = arcade.session();
            if (s == null) return;
            Sounds.play(SoundKeys.ui("select"));
            s.sitAtTable(u.id());
            blackjackPanel = new BlackjackPanel(arcade, u.id(), u.label());
            if (tableAuto > 1) blackjackPanel.autoPlay();
            return;
        }
        if ("casino".equals(u.kind()) && u.id().startsWith("slots_")) {
            // a slot machine: the host sits the player on its stool (or says why not: someone is playing it...)
            Session s = arcade.session();
            if (s == null) return;
            Sounds.play(SoundKeys.ui("select"));
            s.sitAtTable(u.id());
            slotPanel = new SlotPanel(arcade, u.id(), u.label(), slotProps);
            if (tableAuto > 1) slotPanel.autoPlay();
            return;
        }
        switch (u.kind()) {
            case "wardrobe" -> {
                Sounds.play(SoundKeys.ui("open"));
                arcade.show(new WardrobeScreen(arcade, this));
            }
            case "cabinet" -> {
                Session s = arcade.session();
                if (s == null) return;
                Sounds.play(SoundKeys.ui("select"));
                if (Server.ARENA_CABINET.equals(u.id())) {
                    goesIn();
                    return;
                }
                s.sitDown(u.id());
                cabinetPanel = new CabinetPanel(arcade, u.id(), u.label());
            }
            case "jukebox" -> openJukebox();
            default -> {
                if ("prizes".equals(u.id())) {
                    Sounds.play(SoundKeys.ui("open"));
                    arcade.show(new ShopScreen(arcade, this));
                    return;
                }
                Sounds.play(SoundKeys.ui("select"));
                if ("vending".equals(u.id())) {
                    // a treat, for a puppy or a kitten (anyone's)
                    String key = ui.input().label(Action.PLAY);
                    arcade.toast(treat ? "You have a treat already: give it to a puppy or a kitten (" + key
                            + " beside one)." : "Clunk - a treat drops out. Give it to a puppy or a kitten: " + key
                            + " beside one.", Theme.BRASS_LIGHT);
                    treat = true;
                    return;
                }
                Protocol.Wallet wallet = arcade.session() == null ? null : arcade.session().wallet();
                long tokens = wallet == null ? 0 : wallet.tokens();
                arcade.toast(switch (u.id()) {
                    case "tokens" -> "You have " + Tokens.count(tokens, "token") + ". The first sign-in of each day brings "
                            + Tokens.DAILY_LEAST + " to " + Tokens.DAILY_MOST + " more.";
                    default -> "casino".equals(u.kind()) ? u.label() + ": the casino's games are coming soon."
                            : u.label() + ": coming soon!";
                }, Theme.BRASS_LIGHT);
            }
        }
    }

    /** Up to the jukebox: its panel, and the host reads its folder again (songs dropped in since show up). */
    private JukeboxPanel openJukebox() {
        Session s = arcade.session();
        if (s == null) return null;
        Sounds.play(SoundKeys.ui("open"));
        s.jukeboxLook();
        jukeboxPanel = new JukeboxPanel(arcade);
        return jukeboxPanel;
    }

    /**
     * {@code --open=pause|chat|wheel|players|orbit|crouch|down|walk|run|casino|petting|treat|petcam|cabinet|poker|roulette|blackjack|slots|hockey|watch|crane|watchcrane|pinball|watchpinball|ready|play|close|override|prizes|jukebox}
     * (several joined by {@code +}): that menu up from the start; orbit: the player seen from in front; crouch:
     * crouching; walk, run: going round in a wide circle (a pet following); casino: walking through the doorway
     * into the casino and a few metres on (with walk: walking, not running); petting: petting their own pet now and then
     * (treat: a treat in hand first, so it is fed); petcam: the camera close on the player's own pet; down:
     * looking down at the feet; cabinet: sitting down at the nearest cabinet; ready (after cabinet): wagering ten
     * and ready there; poker ({@code poker:N}): walking to the casino's first poker table (the N-th) and sitting
     * down, and with ready, ready for every hand (play: playing each turn too: checking, calling, folding to
     * big bets); roulette ({@code roulette:N}): the same at the first roulette table (the N-th), and with
     * play, a few bets each spin, then done; blackjack ({@code blackjack:N}): the same at the first blackjack
     * table (the N-th), and with play, a bet each round and Deal, each turn played by the book; slots
     * ({@code slots:N}): the same at the first slot machine (the
     * N-th), and with play, spinning by itself till stopped; hockey: walking to the air hockey table and taking
     * its free end nearer the player (with play: playing by itself, a bot's way, wagering ten and ready for each
     * game); watch: watching the air hockey table from its side; crane: walking to the claw machine and stepping
     * up to its controls (with play: playing it by itself, a bot's way, one play after another); watchcrane:
     * watching the claw machine from its side; pinball ({@code pinball:N}): walking to the first pinball table (the
     * N-th) and stepping up to it (with play: playing by itself, a bot's way, one game after another; with close: the
     * view closer over the playfield, as V); watchpinball
     * ({@code watchpinball:N}): watching the first pinball table (the N-th) over its player's shoulder;
     * {@code wheel:N}: the emote wheel pointing at its N-th emote; override: the host's override on
     * (1025); {@code prizes:<kind>:<n>}: the prize counter open at the n-th thing of a kind (from 0), and
     * {@code prizes:<kind>:<n>:buy} asking the host for it at once (adopting a pet, unlocking the rest);
     * jukebox: at the jukebox, and {@code jukebox:N} putting N songs on (a token each) as it opens
     * ({@code jukebox:N:close}: and closing it again once they are on, to see the lobby with a song playing);
     * {@code gift:T:K} (hosting here): the host giving its own player T tokens and K tickets, as from the host's screen.
     */
    private void openAsAsked(String asked) {
        if (asked == null) return;
        for (String what : asked.split("[+,]")) switch (what) {
            case "pause" -> paused = true;
            case "chat" -> {
                chatOpen = true;
                chat.focus(ui);
                chat.text = "anyone up for air hockey?";
            }
            case "wheel" -> holdWheel = true;
            case "override" -> {
                // the host's override (as 1025 on the number pad), for the host's player and the program's bots
                if (arcade.server() != null) arcade.override(true, true);
            }
            case "players" -> holdPlayers = true;
            case "orbit" -> {
                holdOrbit = true;
                orbitYaw = Math.PI;
                orbitView = 1;
            }
            case "crouch" -> holdCrouch = true;
            case "walk" -> holdCircle = 1;
            case "petting" -> holdPetting = true;
            case "casino" -> holdCasino = true;
            case "treat" -> treat = true;
            case "petcam" -> petCam = true;
            case "run" -> holdCircle = 2;
            case "down" -> pitch = -1.0;
            case "cabinet" -> {
                // sit down at the cabinet nearest the player
                Session s = arcade.session();
                PlayerState now = s == null ? null : s.meNow();
                World.Usable best = null;
                if (s != null && s.world() != null && now != null) {
                    for (World.Usable u : s.world().usables()) {
                        if (!"cabinet".equals(u.kind())) continue;
                        if (best == null || Math.hypot(u.x() - now.x, u.z() - now.z)
                                < Math.hypot(best.x() - now.x, best.z() - now.z)) best = u;
                    }
                }
                if (best != null) use(best);
            }
            case "ready" -> {
                // (after cabinet: a wager of ten and ready, once someone else sits there; after poker: ready)
                if (cabinetPanel != null) cabinetPanel.autoReady(10);
                tableAuto = Math.max(tableAuto, 1);
            }
            case "play" -> tableAuto = 2;
            case "poker" -> holdTable = "poker_1";
            case "roulette" -> holdTable = "roulette_1";
            case "blackjack" -> holdTable = "blackjack_1";
            case "slots" -> holdTable = "slots_01";
            case "hockey" -> holdTable = "air_hockey";
            case "watch" -> watching = "air_hockey";
            case "crane" -> holdTable = "claw";
            case "watchcrane" -> watching = "claw";
            case "pinball" -> holdTable = "pinball_1";
            case "watchpinball" -> watching = "pinball_1";
            case "close" -> closePinball = true;
            case "jukebox" -> openJukebox();
            default -> {
                if (what.startsWith("gift:") && arcade.server() != null && arcade.session() != null) {
                    // the host gives its own player tokens (and tickets), as from the host's screen: the toast it brings
                    String[] p = what.substring(5).split(":");
                    try {
                        arcade.server().give(arcade.session().account(), Long.parseLong(p[0]),
                                p.length > 1 ? Long.parseLong(p[1]) : 0);
                    } catch (NumberFormatException e) {
                        arcade.server().give(arcade.session().account(), 100, 0);
                    }
                } else if (what.startsWith("jukebox:")) {
                    // at the jukebox, putting songs on as it opens (and with ":close", walking away after)
                    String[] p = what.substring(8).split(":");
                    int n;
                    try {
                        n = Integer.parseInt(p[0]);
                    } catch (NumberFormatException e) {
                        n = 1;
                    }
                    JukeboxPanel panel = openJukebox();
                    if (panel != null) panel.autoPlay(n, p.length > 1 && p[1].equals("close"));
                } else if (what.startsWith("poker:")) {
                    holdTable = "poker_" + what.substring(6);
                } else if (what.startsWith("roulette:")) {
                    holdTable = "roulette_" + what.substring(9);
                } else if (what.startsWith("blackjack:")) {
                    holdTable = "blackjack_" + what.substring(10);
                } else if (what.startsWith("pinball:")) {
                    holdTable = "pinball_" + what.substring(8);
                } else if (what.startsWith("watchpinball:")) {
                    watching = "pinball_" + what.substring(13);
                } else if (what.startsWith("slots:")) {
                    try {
                        holdTable = String.format(Locale.ROOT, "slots_%02d", Integer.parseInt(what.substring(6)));
                    } catch (NumberFormatException e) {
                        holdTable = "slots_01";
                    }
                } else if (what.startsWith("wheel:")) {
                    // the wheel up, pointing at this one (counted from the top, clockwise)
                    holdWheel = true;
                    try {
                        holdWheelPick = Integer.parseInt(what.substring(6));
                    } catch (NumberFormatException e) {
                        holdWheelPick = 2;
                    }
                } else if (what.startsWith("wardrobe")) {
                    // the wardrobe, at the N-th thing in its list (wardrobe:N:close: come close to the face)
                    String[] p = what.split(":");
                    int n = 0;
                    try {
                        n = p.length > 1 ? Integer.parseInt(p[1]) : 0;
                    } catch (NumberFormatException e) {
                        n = 0;
                    }
                    WardrobeScreen w = new WardrobeScreen(arcade, this).at(n);
                    if (p.length > 2 && p[2].equals("close")) w.closeUp();
                    arcade.show(w);
                } else if (what.startsWith("prizes")) {
                    // the prize counter: prizes:<kind>:<n>[:buy], the n-th thing of that kind chosen (from 0)
                    String[] p = what.split(":");
                    Unlockables.Kind kind = Unlockables.Kind.PET;
                    for (Unlockables.Kind k : Unlockables.Kind.values()) {
                        if (p.length > 1 && (k.name().equalsIgnoreCase(p[1]) || k.label.equalsIgnoreCase(p[1]))) kind = k;
                    }
                    int n = 0;
                    try {
                        n = p.length > 2 ? Integer.parseInt(p[2]) : 0;
                    } catch (NumberFormatException e) {
                        n = 0;
                    }
                    ShopScreen shop = new ShopScreen(arcade, this, kind, n);
                    arcade.show(p.length > 3 && p[3].equals("buy") ? shop.buyNow() : shop);
                }
            }
        }
    }

    private void resume() {
        paused = false;
        confirmLeave = false;
        Sounds.play(SoundKeys.ui("resume"));
    }

    // ------------------------------------------------------------------ drawing

    /** On the way into Stay Buried: its title, and what is waited for. */
    private void goingIn(double dt) {
        Input in = ui.input();
        ui.begin();
        arcade.shooterLook();
        arcade.shooterTitle().draw(ui, dt);
        arcade.shooterTitle().waits(ui, knocks < 0 ? "Opening the gates" : "Building the gatehouse", in.label(Action.PAUSE) + ": back");
        ui.letters(null);
        ui.end();
        if (!in.pressed(Action.PAUSE)) return;
        in.consume(Action.PAUSE);
        straightIn = false;
        if (knocks >= 0 && arcade.session() != null) arcade.session().getUp();
        Sounds.play(SoundKeys.ui("back"));
    }

    @Override
    public void render(double dt) {
        if (straightIn) {
            goingIn(dt);
            return;
        }
        Session s = arcade.session();
        if (s == null || !s.joined()) return;
        PlayerState me = s.me();
        if (me == null) return;
        Stage stage = arcade.stage();
        Window win = arcade.window();
        LobbySettings ls = arcade.lobby();
        int fw = win.framebufferWidth(), fh = win.framebufferHeight();
        double aspect = fw / (double) Math.max(1, fh);

        // the eye: lower crouching, bobbing a little as the player walks
        eye += ((me.crouching ? Move.CROUCH_EYE : Move.EYE) - eye) * Math.min(1, dt * 12);
        double speed = Math.hypot(me.vx, me.vz);
        boolean grounded = me.onGround;
        bobAmount += ((grounded && speed > 0.5 && ls.headBob ? Math.min(1, speed / Move.RUN_SPEED) : 0) - bobAmount)
                * Math.min(1, dt * 8);
        bobPhase += speed * dt / 1.25;
        fovKick += ((me.sprinting ? 7 : 0) - fovKick) * Math.min(1, dt * 6);
        boolean emoting = me.emote != 0 && me.emoteLeft > 0;
        emoteView += ((emoting && !third ? 1 : 0) - emoteView) * Math.min(1, dt * 4);

        Avatar mine = arcade.crowd().avatar(s.myId());
        double facing = mine == null ? yaw : mine.facing();
        double fx = Math.sin(yaw) * Math.cos(pitch), fy = Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double cx, cy, cz, cyaw = yaw, cpitch = pitch;
        World world = stage.world();
        // (each camera's place is reached from the player's head: through the casino's doorway, when the way
        // there goes through it, it is in the other room - Stage.carry - and its rays go on through it)
        double headX = me.x, headY = me.y + (me.seated ? SEATED_EYE - 0.05 : me.crouching ? 1.15 : 1.55), headZ = me.z;
        // (on a slot machine's stool, the view is close on its reels, in either view)
        boolean atSlot = slotPanel != null && me.seated;
        // (at an end of the air hockey table, the view down it; watching it, from its side)
        Table hockeyAt = null;
        int hockeyEnd = -1;
        if (hockeyPanel != null && me.atTable) {
            for (Table t : hockeyView.tables()) {
                int e = HockeyView.endOf(t, me);
                if (e >= 0) {
                    hockeyAt = t;
                    hockeyEnd = e;
                }
            }
        }
        Table watched = watching == null || hockeyAt != null ? null : Table.find(hockeyView.tables(), watching);
        // (at a claw machine's controls, the view in at its pit - or from its side; watching one, from its side)
        Machine craneAt = cranePanel != null && me.atTable ? craneView.standingAt(me) : null;
        Machine craneWatched = watching == null || craneAt != null || hockeyAt != null ? null
                : Machine.find(craneView.machines(), watching);
        // (at a pinball table, the view down its playfield - or closer over it; watching one, over its player's
        // shoulder)
        PinballTable pinballAt = pinballPanel != null && me.atTable ? pinballView.standingAt(me) : null;
        PinballTable pinballWatched = watching == null || pinballAt != null || craneAt != null || hockeyAt != null ? null
                : PinballTable.find(pinballView.tables(), watching);
        double fovY = 2 * Math.atan(Math.tan(Math.toRadians(ls.fov) / 2) / aspect);
        double tableFov = 0;
        if (hockeyAt != null) {
            double[] c = HockeyPanel.camera(hockeyAt, hockeyEnd, third,
                    2 * Math.atan(Math.tan(Math.toRadians(ls.fov) / 2) / aspect));
            cx = c[0];
            cy = c[1];
            cz = c[2];
            cyaw = c[3];
            cpitch = c[4];
            tableFov = c[5];
        } else if (craneAt != null) {
            double[] c = CranePanel.camera(craneAt, third, cranePanel.side(), fovY, world);
            cx = c[0];
            cy = c[1];
            cz = c[2];
            cyaw = c[3];
            cpitch = c[4];
            tableFov = c[5];
        } else if (pinballAt != null) {
            double[] c = PinballPanel.camera(pinballAt, third, pinballPanel.close(), fovY);
            cx = c[0];
            cy = c[1];
            cz = c[2];
            cyaw = c[3];
            cpitch = c[4];
            tableFov = c[5];
        } else if (pinballWatched != null) {
            double[] c = PinballPanel.watchCamera(pinballWatched, me, fovY);
            cx = c[0];
            cy = c[1];
            cz = c[2];
            cyaw = c[3];
            cpitch = c[4];
            tableFov = c[5];
        } else if (watched != null) {
            double[] c = watchCamera(watched, me);
            cx = c[0];
            cy = c[1];
            cz = c[2];
            cyaw = c[3];
            cpitch = c[4];
        } else if (craneWatched != null) {
            double[] c = CranePanel.watchCamera(craneWatched, me, Math.max(fovY, Math.toRadians(58)), world);
            cx = c[0];
            cy = c[1];
            cz = c[2];
            cyaw = c[3];
            cpitch = c[4];
            tableFov = c[5];
        } else if (atSlot) {
            cx = me.x - Math.sin(me.seatYaw) * SLOT_BACK;
            cy = me.y + SLOT_EYE;
            cz = me.z - Math.cos(me.seatYaw) * SLOT_BACK;
        } else if (third) {
            // behind, over the right shoulder, pulled in short of the walls
            double px = me.x, py = headY, pz = me.z;
            double rx = -Math.cos(yaw) * 0.38, rz = Math.sin(yaw) * 0.38;
            double ox = px + rx, oz = pz + rz;
            double free = Stage.castThrough(world, ox, py, oz, -fx, -fy, -fz, 3.2);
            camDist += (Math.max(0.4, Math.min(2.7, free - 0.25)) - camDist) * Math.min(1, dt * (free < camDist ? 20 : 4));
            cx = ox - fx * camDist;
            cy = py - fy * camDist;
            cz = oz - fz * camDist;
        } else if (me.seated) {
            // in a chair: the eyes where the sitting body's are, a little ahead of where it sits
            cx = me.x + Math.sin(me.seatYaw) * SEATED_AHEAD;
            cy = me.y + SEATED_EYE;
            cz = me.z + Math.cos(me.seatYaw) * SEATED_AHEAD;
        } else {
            double bob = Math.sin(bobPhase * Math.PI * 2) * 0.028 * bobAmount;
            double sway = Math.cos(bobPhase * Math.PI) * 0.018 * bobAmount;
            cx = me.x - Math.cos(yaw) * sway;
            cy = me.y + eye + bob;
            cz = me.z + Math.sin(yaw) * sway;
            if (emoteView > 0.001) {
                // an emote seen from in front, then back to the eyes
                double e = emoteView * emoteView * (3 - 2 * emoteView);
                double tx = me.x + Math.sin(facing) * 2.3, tz = me.z + Math.cos(facing) * 2.3, ty = me.y + 1.35;
                double hit = Stage.castThrough(world, me.x, ty, me.z, Math.sin(facing), 0, Math.cos(facing), 2.3);
                tx = me.x + Math.sin(facing) * Math.max(0.6, hit - 0.25);
                tz = me.z + Math.cos(facing) * Math.max(0.6, hit - 0.25);
                cx += (tx - cx) * e;
                cy += (ty - cy) * e;
                cz += (tz - cz) * e;
                double lookYaw = facing + Math.PI;
                cyaw = yaw + Math.IEEEremainder(lookYaw - yaw, 2 * Math.PI) * e;
                cpitch = pitch + (-0.12 - pitch) * e;
            }
        }
        // looking at yourself: the camera swung round the player to wherever the stick takes it
        orbitView += ((orbiting ? 1 : 0) - orbitView) * Math.min(1, dt * 6);
        if (!orbiting && orbitView < 0.01) {
            orbitYaw = 0;
            orbitPitch = ORBIT_PITCH;
        }
        if (orbitView > 0.001) {
            double e = orbitView * orbitView * (3 - 2 * orbitView);
            double oyaw = yaw + orbitYaw, op = orbitPitch;
            double dx = Math.sin(oyaw) * Math.cos(op), dy = Math.sin(op), dz = Math.cos(oyaw) * Math.cos(op);
            double tx = me.x, ty = me.y + (me.crouching ? 0.7 : 1.0), tz = me.z;
            double free = Stage.castThrough(world, tx, ty, tz, -dx, -dy, -dz, 3.0);
            double dist = Math.max(0.5, Math.min(2.5, free - 0.25));
            cx += (tx - dx * dist - cx) * e;
            cy += (ty - dy * dist - cy) * e;
            cz += (tz - dz * dist - cz) * e;
            cyaw += Math.IEEEremainder(oyaw - cyaw, 2 * Math.PI) * e;
            cpitch += (op - cpitch) * e;
        }
        double[] real = Stage.carry(world, headX, headY, headZ, cx, cy, cz);
        cx = real[0];
        cy = real[1];
        cz = real[2];
        Pet myPet = petCam ? arcade.crowd().pet(s.myId()) : null;
        if (myPet != null && myPet.placed()) {
            // in front of the pet and a little to its left, looking down at it (a still's camera: it turns as the
            // pet does)
            // (closer to small ones; further back from big ones, looking at their heads)
            double size = Math.max(0.08, myPet.body().size), near = Math.min(1, size / 0.3);
            double big = Math.max(0, Math.min(1, (size - 0.5) / 0.6));
            double f = myPet.facing() + 0.6, d = 0.28 * near + size * (1.25 + 0.75 * big);
            cx = myPet.x() + Math.sin(f) * d;
            cy = myPet.y() + 0.12 * near + size * (0.45 + 0.2 * big);
            cz = myPet.z() + Math.cos(f) * d;
            double ax = myPet.x() - cx, ay = myPet.y() + size * (0.3 + 0.3 * big) - cy, az = myPet.z() - cz;
            cyaw = Math.atan2(ax, az);
            cpitch = Math.atan2(ay, Math.hypot(ax, az));
        }
        stage.camera.x = cx;
        stage.camera.y = Math.min(stage.ceiling(cx, cz), cy);
        stage.camera.z = cz;
        stage.camera.yaw = cyaw;
        stage.camera.pitch = cpitch;
        stage.camera.horizontalFov(ls.fov + fovKick, aspect);
        if (tableFov > 0) stage.camera.fovY = tableFov;
        double[] fixed = arcade.options().camera();
        if (fixed != null) {
            stage.camera.x = fixed[0];
            stage.camera.y = fixed[1];
            stage.camera.z = fixed[2];
            stage.camera.yaw = Math.toRadians(fixed[3]);
            stage.camera.pitch = Math.toRadians(fixed[4]);
        }
        arcade.crowd().listener(stage.camera.x, stage.camera.y, stage.camera.z, stage.camera.yaw);

        boolean craneSide = craneAt != null && cranePanel.side();
        boolean pinballClose = pinballAt != null && pinballPanel.close();
        boolean firstPerson = (!third || atSlot) && emoteView < 0.3 && orbitView < 0.3 && fixed == null
                && watched == null && craneWatched == null && !craneSide && pinballWatched == null;
        // (through the player's own eyes at the air hockey table, their hand is put on the mallet as they see it)
        if (firstPerson && hockeyAt != null) hockeyView.eyes(s.myId(), cx, cy, cz);
        else hockeyView.eyes(0, 0, 0, 0);
        // the room this player has unlocked and uses, as the host has their look (only they see it)
        stage.theme(mine == null ? null : mine.look().get(Unlockables.ROOM));
        // the cards and chips on the casino's tables, as the host has dealt them
        Assets assets = arcade.assets();
        // (and the roulette wheels turning, their balls, the chips on their layouts; the slot machines' reels)
        wheelProps.update(s, dt);
        slotProps.update(s, dt);
        stage.onTables(r -> {
            tableProps.draw(r, assets.pokerProps(), world, s);
            wheelProps.draw(r, assets.pokerProps(), world, s);
            slotProps.draw(r, assets.pokerProps(), world, s, stage);
            blackjackProps.draw(r, assets.pokerProps(), world, s);
        });
        arcade.playCabinet(dt);
        stage.begin(dt, fw, fh);
        // (watching the air hockey from its side, over the heads of those standing round it: those near the
        // camera seen through)
        double clear = watched != null ? WATCH_CLEAR : 0;
        arcade.crowd().draw(stage, s.myId(), -1, null, clear);
        // the air hockey tables' pucks, mallets and boards, and the claw machines' claws and plush, as this player
        // sees them
        hockeyProps.draw(stage.renderer(), assets.pokerProps(), hockeyView, s, stage, time);
        craneProps.draw(stage.renderer(), assets.pokerProps(), craneView, stage, time);
        // (and the pinball tables' balls, flippers, plungers, lights and scores)
        pinballProps.draw(stage.renderer(), assets.pokerProps(), pinballView, stage, time);
        if (mine != null) {
            if (firstPerson && (me.seated || hockeyAt != null || craneAt != null || pinballAt != null && !pinballClose)) {
                // sitting: the body where it sits (in its chair, its hands on the table), without its head; at the
                // air hockey table, standing at its end, its hand on the mallet
                stage.place(mine.x(), mine.y(), mine.z(), Avatar.REACH,
                        () -> mine.draw(stage.renderer(), p -> !Avatar.headPart(p), 1));
            } else if (pinballClose && fixed == null) {
                // (closer over a pinball table's playfield: the body left out - the camera is over its arms and
                // in front of its head, and even seen through it would cover the flippers)
            } else if ((hockeyAt != null || craneAt != null && !craneSide || pinballAt != null) && fixed == null) {
                // (from behind at the air hockey table, a claw machine or a pinball table: the body seen through,
                // the game not hidden by it)
                stage.place(mine.x(), mine.y(), mine.z(), Avatar.REACH, () -> mine.draw(stage.renderer(), null, 0.45f));
            } else if (firstPerson) {
                // the body under the eyes, a little behind them, without its head: as far behind as its
                // head is ahead of where it stands (crouching, it leans forward), so the eyes are never in it
                double back = FIRST_PERSON_BACK;
                double[] head = mine.bone("Head");
                if (head != null) {
                    double ahead = (head[0] - me.x) * Math.sin(facing) + (head[2] - me.z) * Math.cos(facing);
                    back += Math.max(0, ahead);
                }
                double bx = -Math.sin(facing) * back, bz = -Math.cos(facing) * back;
                stage.place(mine.x() + bx, mine.y(), mine.z() + bz, Avatar.REACH,
                        () -> mine.draw(stage.renderer(), p -> !Avatar.headPart(p), 1, bx, bz));
            } else {
                float alpha = clear > 0 ? Crowd.seenThrough(stage, mine.x(), mine.y(), mine.z(), clear) : 1;
                stage.place(mine.x(), mine.y(), mine.z(), Avatar.REACH, () -> mine.draw(stage.renderer(), null, alpha));
            }
        }
        stage.end(fw, fh);

        ui.begin();
        if (!arcade.hideHud()) hud(s, me, firstPerson);
        if (wheelOpen) wheel();
        if (cabinetPanel != null && !paused && !cabinetPanel.draw(s, dt)) cabinetPanel = null;
        if (jukeboxPanel != null && !paused && !jukeboxPanel.draw(s, dt)) jukeboxPanel = null;
        if (holdemPanel != null && !paused && !holdemPanel.draw(s, dt)) holdemPanel = null;
        if (roulettePanel != null && !paused && !roulettePanel.draw(s, dt)) roulettePanel = null;
        if (slotPanel != null && !paused && !slotPanel.draw(s, dt)) slotPanel = null;
        if (blackjackPanel != null && !paused && !blackjackPanel.draw(s, dt)) blackjackPanel = null;
        if (hockeyPanel != null && !paused && !hockeyPanel.draw(s, dt)) {
            hockeyPanel = null;
            steppedBack = true;
        }
        if (cranePanel != null && !paused && !cranePanel.draw(s, dt)) {
            cranePanel = null;
            steppedBack = true;
        }
        if (pinballPanel != null && !paused && !pinballPanel.draw(s, dt)) {
            pinballPanel = null;
            steppedBack = true;
        }
        if (holdemPanel != null && holdemPanel.takeMenu() || roulettePanel != null && roulettePanel.takeMenu()
                || slotPanel != null && slotPanel.takeMenu() || hockeyPanel != null && hockeyPanel.takeMenu()
                || blackjackPanel != null && blackjackPanel.takeMenu() || cranePanel != null && cranePanel.takeMenu()
                || pinballPanel != null && pinballPanel.takeMenu()) {
            // (Esc in the middle of a hand, with bets riding a spin, reels turning, blackjack hands out, a claw on
            // its way, or a game of pinball: the menu, the game going on under it)
            paused = true;
            confirmLeave = false;
            Sounds.play(SoundKeys.ui("pause"));
        }
        if (paused) pauseMenu(s);
        ui.end();
    }

    /**
     * The camera watching air hockey table {@code t} from its long side nearer {@code me}: back from the table and
     * over it (short of a wall behind), looking at its middle - both ends and their players in sight.
     */
    /** Watching the air hockey: those this near the camera (along the floor) are seen through, metres. */
    static final double WATCH_CLEAR = 1.4;

    private double[] watchCamera(Table t, PlayerState me) {
        double side = t.v(me.x, me.z) >= 0 ? 1 : -1;
        // (the way across the table, in the room: its v)
        double vx = -t.az() * side, vz = t.ax() * side;
        double up = 1.35, back = 2.05;
        double free = Stage.castThrough(arcade.stage().world(), t.x(), t.y() + up, t.z(), vx, 0, vz, back + 0.3);
        back = Math.max(1.2, Math.min(back, free - 0.25));
        double x = t.x() + vx * back, z = t.z() + vz * back, y = t.y() + up;
        return new double[]{x, y, z, Math.atan2(-vx, -vz), -Math.atan2(up - 0.1, back)};
    }

    /**
     * The game at the air hockey table nearest the player, for those standing round it (or watching it from
     * its side): the score along the top, as the players have it, each end on the side it is seen on.
     */
    private void spectate(Session s, PlayerState me) {
        Stage stage = arcade.stage();
        Table best = watching == null ? null : Table.find(hockeyView.tables(), watching);
        if (best == null) {
            double bestD = 7;
            for (Table t : hockeyView.tables()) {
                double[] seen = stage.seen(t.x(), t.y(), t.z());
                if (seen == null) continue;
                double d = Math.hypot(seen[0] - stage.camera.x, seen[2] - stage.camera.z);
                if (d < bestD) {
                    bestD = d;
                    best = t;
                }
            }
        }
        HockeyView.Shown sh = best == null ? null : hockeyView.shown(best.id());
        if (sh == null || sh.host == null || !(sh.here(0) && sh.here(1)) && !sh.host.scoring()) {
            if (cranePanel == null && pinballPanel == null && !watchCrane(s)) watchPinball(s);
            return;
        }
        Table t = best;
        // (each end on the side of the screen it is seen on)
        double rx = -Math.cos(stage.camera.yaw), rz = Math.sin(stage.camera.yaw);
        World.Seat e0 = t.ends()[0], e1 = t.ends()[1];
        int left = (e0.x() - e1.x()) * rx + (e0.z() - e1.z()) * rz <= 0 ? 0 : 1;
        String[] names = new String[2];
        for (int e = 0; e < 2; e++) {
            int id = HockeyView.playerAt(s, t, e);
            Session.Person p = id == 0 ? null : s.person(id);
            names[e] = p == null ? (sh.here(e) ? "Someone" : "Nobody") : p.name + (id == s.myId() ? " (you)" : "");
        }
        Session.Cabinet c = s.cabinet(t.id());
        int phase = c == null ? Match.Phase.GATHERING.ordinal() : c.state().phase();
        Rink r = sh.host;
        String status;
        if (phase == Match.Phase.RESULTS.ordinal() || r.phase() == Rink.Phase.OVER && r.winner() >= 0) {
            status = r.winner() < 0 ? "Game over" : names[r.winner()].replace(" (you)", "") + " wins!";
        } else if (phase == Match.Phase.PLAYING.ordinal()) {
            status = Math.max(r.score(0), r.score(1)) == Rink.TO_WIN - 1 ? "Game point  ·  first to " + Rink.TO_WIN
                    : t.label() + "  ·  first to " + Rink.TO_WIN;
        } else if (phase == Match.Phase.COUNTDOWN.ordinal()) {
            status = "A game is about to start";
        } else {
            status = t.label() + "  ·  warming up";
        }
        float k = Math.max(0.8f, Math.min(2f, Math.min(ui.width() / 1280f, ui.height() / 720f)));
        HockeyPanel.scoreboard(ui, k, ui.width() / 2f, 14 * k, names[left], names[1 - left], left, 1 - left, sh, status,
                time);
    }

    /**
     * The claw machine nearest the player, for those standing round it (or watching it from its side): who is
     * playing it and how long they have to aim, or what they have just won - along the top. False: none shown.
     */
    private boolean watchCrane(Session s) {
        Stage stage = arcade.stage();
        CraneView.Shown best = watching == null ? null : craneView.shown(watching);
        if (best == null) {
            double bestD = 6;
            for (CraneView.Shown sh : craneView.all()) {
                double[] seen = stage.seen(sh.machine.x(), sh.machine.y(), sh.machine.z());
                if (seen == null) continue;
                double d = Math.hypot(seen[0] - stage.camera.x, seen[2] - stage.camera.z);
                if (d < bestD) {
                    bestD = d;
                    best = sh;
                }
            }
        }
        if (best == null || best.host == null) return false;
        boolean won = best.sinceWin < 5 && best.wonKind != null;
        if (!best.busy() && !won) return false;
        Session.Person by = best.player() == 0 ? null : s.person(best.player());
        Session.Person winner = best.wonBy == 0 ? null : s.person(best.wonBy);
        String playing = by == null ? "Someone is playing the claw machine"
                : by.id == s.myId() ? "Your play at the claw machine" : by.name + " is playing the claw machine";
        String wonBy = winner == null ? null : winner.id == s.myId() ? "You" : winner.name;
        float k = Math.max(0.8f, Math.min(2f, Math.min(ui.width() / 1280f, ui.height() / 720f)));
        CranePanel.banner(ui, k, ui.width() / 2f, 14 * k, best, playing, wonBy);
        return true;
    }

    /**
     * The pinball table nearest the player, for those standing round it (or watching it over its player's
     * shoulder): who is playing it, their score and ball, the big moments - along the top.
     */
    private void watchPinball(Session s) {
        Stage stage = arcade.stage();
        PinballView.Shown best = watching == null ? null : pinballView.shown(watching);
        if (best == null) {
            double bestD = 4;
            for (PinballView.Shown sh : pinballView.all()) {
                PinballTable t = sh.table;
                double[] seen = stage.seen(t.worldX(0, 0.3, 0), t.y(), t.worldZ(0, 0.3, 0));
                if (seen == null) continue;
                double d = Math.hypot(seen[0] - stage.camera.x, seen[2] - stage.camera.z);
                if (d < bestD) {
                    bestD = d;
                    best = sh;
                }
            }
        }
        if (best == null || best.host == null) return;
        if (!best.busy() && !(best.sinceOver < 5 && best.overScore > 0)) return;
        int who = best.busy() ? best.player() : best.overBy;
        Session.Person by = who == 0 ? null : s.person(who);
        String playing = by == null ? best.table.label() + ": someone's game"
                : by.id == s.myId() ? "Your game on " + best.table.label()
                : by.name + " on " + best.table.label();
        float k = Math.max(0.8f, Math.min(2f, Math.min(ui.width() / 1280f, ui.height() / 720f)));
        PinballPanel.banner(ui, k, ui.width() / 2f, 14 * k, best, playing);
    }

    /** Over Stay Buried's cabinet, while somebody is in it: that they are, seen from afar. */
    private void arenaSign(Session s, float w, float h) {
        Protocol.ArenaState a = s.arena();
        World.Usable u = a == null || a.count() == 0 || s.world() == null ? null : s.world().usable(a.cabinet());
        Stage stage = arcade.stage();
        // (the cabinet stands ahead of where one plays it)
        double[] seen = u == null ? null : stage.seen(u.x() + Math.sin(u.facing()) * 0.8, u.y() + 2.2, u.z() + Math.cos(u.facing()) * 0.8);
        float[] at = seen == null ? null : stage.camera.project(seen[0], seen[1], seen[2], w, h);
        if (at == null || at[2] > 1) return;
        double dist = Math.hypot(seen[0] - stage.camera.x, seen[2] - stage.camera.z);
        float shown = (float) Math.max(0.4, Math.min(1, 2.4 - dist / 16));
        // (how far it is, for it is seen through all that stands before it: the cabinets have rows)
        String t = "Stay Buried  \u00b7  " + a.count() + " in it" + (dist > 3 ? "  \u00b7  " + Math.round(dist) + " m" : "");
        float tw = ui.small.width(t) + 26;
        // (dark enough to be read before the arcade's neon)
        ui.rounded(at[0] - tw / 2, at[1] - 26, tw, 26, 13, Theme.withAlpha(Theme.SOOT, 0.95f * shown));
        ui.text(ui.small, t, at[0] - tw / 2 + 13, at[1] - 26 + (26 - ui.small.lineHeight()) / 2, Theme.withAlpha(Theme.TITLE, shown));
    }

    private void hud(Session s, PlayerState me, boolean firstPerson) {
        Input in = ui.input();
        float w = ui.width(), h = ui.height();
        LobbySettings ls = arcade.lobby();
        // names over heads, and what each has just said
        List<Session.Line> lines = s.chat();
        long now = System.currentTimeMillis();
        if (ls.showNames) {
            for (Session.Person p : s.people()) {
                if (p.id == s.myId()) continue;
                PlayerState st = arcade.crowd().state(p.id);
                if (st == null) continue;
                // (where they are seen: in this room, or through the casino's doorway; at the air hockey table,
                // over the head bowed over it)
                double hx = st.x, hy = st.y, hz = st.z, over = st.seated ? 1.5 : st.crouching ? 1.45 : 2.0;
                Avatar body = st.atTable ? arcade.crowd().avatar(p.id) : null;
                double[] head = body == null ? null : body.bone("Head");
                if (head != null) {
                    hx = head[0];
                    hy = head[1];
                    hz = head[2];
                    over = 0.42;
                }
                double[] seen = arcade.stage().seen(hx, hy, hz);
                if (seen == null) continue;
                Stage stg = arcade.stage();
                double[] eye = {stg.camera.x, stg.camera.y, stg.camera.z};
                double dist = Math.hypot(seen[0] - eye[0], seen[2] - eye[2]);
                if (dist > 28) continue;
                float[] at = stg.camera.project(seen[0], seen[1] + over, seen[2], w, h);
                if (at == null || at[2] > 1) continue;
                float a = (float) Math.max(0.25, Math.min(1, 1.6 - dist / 14));
                // (at a poker or roulette table, the table's badge over each player there says their name; at a
                // slot machine, the badges of those beside it; at the air hockey table, the score along the top)
                if ((holdemPanel == null || !holdemPanel.drawsName(p.id))
                        && (roulettePanel == null || !roulettePanel.drawsName(p.id))
                        && (slotPanel == null || !slotPanel.drawsName(p.id))
                        && (blackjackPanel == null || !blackjackPanel.drawsName(p.id))
                        && (hockeyPanel == null || !hockeyPanel.drawsName(s, p.id))) {
                    float nw = Plates.width(ui.small, p.name);
                    Plates.draw(ui, ui.small, p.name, Plates.of(p.look), at[0] - nw / 2, at[1] - 22, nw, 22, a,
                            Theme.ITEM_SELECTED);
                }
                Session.Line said = null;
                for (int i = lines.size() - 1; i >= 0; i--) {
                    Session.Line l = lines.get(i);
                    if (now - l.when() > 6000) break;
                    if (l.from() == p.id) {
                        said = l;
                        break;
                    }
                }
                if (said != null && dist < 16) {
                    String t = Neon.fit(ui, said.text(), 300);
                    float bw = ui.small.width(t) + 20;
                    float by = at[1] - 54;
                    ui.plate(at[0] - bw / 2, by, bw, 26, Theme.BRASS_LIGHT);
                    ui.text(ui.small, t, at[0] - bw / 2 + 10, by + 4, Theme.withAlpha(Theme.TITLE, a));
                }
            }
        }
        if (!panelOpen()) arenaSign(s, w, h);
        // the middle: a dot to aim with (not over a slot machine's reels), and what can be used
        if (firstPerson && !paused && slotPanel == null && hockeyPanel == null && cranePanel == null
                && pinballPanel == null) {
            ui.disc(w / 2, h / 2, 3.5f, Theme.withAlpha(Theme.SOOT, 0.6f));
            ui.disc(w / 2, h / 2, 2, Theme.withAlpha(Theme.TITLE, 0.85f));
        }
        Pet pet = petOwner >= 0 ? arcade.crowd().pet(petOwner) : null;
        if ((usable != null || pet != null) && !paused && !chatOpen && !panelOpen()) {
            String key = in.label(Action.PLAY);
            String verb, what;
            if (pet != null) {
                Session.Person owner = s.person(petOwner);
                verb = treat ? "Give a treat to" : "Pet";
                what = (petOwner == s.myId() ? "your " : owner == null ? "the " : owner.name + "'s ")
                        + pet.label().toLowerCase(Locale.ROOT);
            } else {
                boolean poker = "casino".equals(usable.kind()) && usable.id().startsWith("poker_");
                boolean roulette = "casino".equals(usable.kind()) && usable.id().startsWith("roulette_");
                boolean slots = "casino".equals(usable.kind()) && usable.id().startsWith("slots_");
                boolean blackjack = "casino".equals(usable.kind()) && usable.id().startsWith("blackjack_");
                boolean hockey = Table.KIND.equals(usable.kind());
                HockeyView.Shown rink = hockey ? hockeyView.shown(usable.id()) : null;
                int ends = rink == null ? 0 : (rink.here(0) ? 1 : 0) + (rink.here(1) ? 1 : 0);
                boolean crane = Machine.KIND.equals(usable.kind());
                CraneView.Shown claw = crane ? craneView.shown(usable.id()) : null;
                int clawPlayer = claw == null ? 0 : claw.player();
                boolean clawTaken = clawPlayer != 0 && clawPlayer != s.myId();
                boolean pinball = PinballTable.KIND.equals(usable.kind());
                PinballView.Shown pin = pinball ? pinballView.shown(usable.id()) : null;
                int pinPlayer = pin == null ? 0 : pin.player();
                boolean pinTaken = pinPlayer != 0 && pinPlayer != s.myId();
                verb = poker || roulette || blackjack ? "Sit down at" : slots ? "Play" : hockey ? (ends == 2 ? "Watch" : "Play")
                        : crane ? (clawTaken ? "Watch" : "Play") : pinball ? (pinTaken ? "Watch" : "Play")
                        : switch (usable.kind()) {
                    case "cabinet" -> "Play";
                    case "wardrobe" -> "Change your look";
                    case "jukebox" -> "Choose a song";
                    default -> "prizes".equals(usable.id()) ? "Shop" : "vending".equals(usable.id()) ? "Get a treat"
                            : "Use";
                };
                boolean arena = Server.ARENA_CABINET.equals(usable.id());
                what = "wardrobe".equals(usable.kind()) ? "" : arena ? "Stay Buried" : usable.label();
                if (arena && s.arena() != null && s.arena().challenge()) what += "  \u00b7  challenge";
                if (arena && s.arena() != null && s.arena().count() > 0) what += "  \u00b7  " + s.arena().count() + " in it";
                Protocol.JukeboxState box = "jukebox".equals(usable.kind()) ? s.jukebox() : null;
                if (box != null && box.waiting() > 0) what += "  ·  " + box.waiting() + " waiting";
                Session.Cabinet at = "cabinet".equals(usable.kind()) ? s.cabinet(usable.id()) : null;
                if (at != null) what += "  ·  " + at.state().seats().size() + " here";
                Session.Table table = poker ? s.table(usable.id()) : null;
                if (table != null) {
                    int here = 0;
                    for (Protocol.TableSeat seat : table.state().seats()) if (!seat.has(Protocol.SEAT_LEFT)) here++;
                    what += "  ·  blinds " + table.state().small() + "/" + table.state().big()
                            + (here > 0 ? "  ·  " + here + " playing" : "");
                }
                Session.Blackjack bj = blackjack ? s.blackjack(usable.id()) : null;
                if (bj != null) {
                    int here = 0;
                    for (Protocol.BlackjackSeat seat : bj.state().seats()) if (!seat.has(Protocol.BJS_LEFT)) here++;
                    what += "  ·  bets " + bj.state().least() + " to " + String.format(Locale.ROOT, "%,d",
                            bj.state().most()) + (here > 0 ? "  ·  " + here + " playing" : "");
                }
                Session.Wheel wheel = roulette ? s.wheel(usable.id()) : null;
                if (wheel != null) {
                    int here = 0;
                    for (Protocol.WheelSeat seat : wheel.state().seats()) if (!seat.has(Protocol.WSEAT_LEFT)) here++;
                    what += "  ·  bets " + wheel.state().least() + " to " + wheel.state().most()
                            + (here > 0 ? "  ·  " + here + " playing" : "");
                }
                if (rink != null && rink.table != null) {
                    String[] atEnd = new String[2];
                    for (int e = 0; e < 2; e++) {
                        int id = HockeyView.playerAt(s, rink.table, e);
                        Session.Person p = id == 0 ? null : s.person(id);
                        atEnd[e] = p == null ? "someone" : p.name;
                    }
                    what += ends == 2 ? "  ·  " + atEnd[0] + " v " + atEnd[1] + (rink.host.scoring() ? "  ·  "
                            + rink.host.score(0) + "–" + rink.host.score(1) : "")
                            : ends == 1 ? "  ·  " + (rink.here(0) ? atEnd[0] : atEnd[1]) + " is at one end: take the other"
                            : "  ·  first to " + Rink.TO_WIN + " goals";
                }
                if (crane) {
                    Session.Person by = clawTaken ? s.person(clawPlayer) : null;
                    what += clawTaken ? "  ·  " + (by == null ? "someone" : by.name) + " is playing"
                            : "  ·  " + Tokens.count(Crane.PRICE, "token") + " a play";
                }
                if (pinball) {
                    Session.Person by = pinTaken ? s.person(pinPlayer) : null;
                    List<Protocol.HighScore> best = s.highScores(usable.id());
                    what += pinTaken ? "  ·  " + (by == null ? "someone" : by.name) + " is playing"
                            : "  ·  " + Tokens.count(Pinball.PRICE, "token") + " a game"
                            + (best.isEmpty() ? "" : String.format(Locale.ROOT, "  ·  high score %,d",
                            best.get(0).score()));
                }
                Session.Slot machine = slots ? s.slot(usable.id()) : null;
                if (machine != null) {
                    Protocol.SlotState m = machine.state();
                    Session.Person by = m.player() == 0 || m.gone() ? null : s.person(m.player());
                    what += "  ·  " + m.least() + " to " + m.most() + " a line"
                            + (by != null ? "  ·  " + by.name + " is playing" : "");
                }
            }
            float kw = ui.body.width(key) + 18;
            float tw = ui.body.width(verb) + (what.isEmpty() ? 0 : ui.small.width("  " + what));
            float pw = kw + tw + 28, px = (w - pw) / 2, py = h / 2 + 48;
            ui.plate(px, py, pw, 38, Theme.ACCENT);
            ui.rect(px + 8, py + 6, kw, 26, Theme.withAlpha(Theme.ACCENT, 0.25f));
            ui.outline(px + 8, py + 6, kw, 26, 1, Theme.ACCENT);
            ui.text(ui.body, key, px + 17, py + 8, Theme.TITLE);
            ui.text(ui.body, verb, px + kw + 20, py + 8, Theme.ITEM_SELECTED);
            if (!what.isEmpty()) ui.text(ui.small, what, px + kw + 20 + ui.body.width(verb) + 8, py + 11, Theme.HINT);
        }

        // the top left: where the player is
        var welcome = s.welcome();
        String place = welcome == null ? "Lobby" : welcome.serverName();
        Session.Person self = s.person(s.myId());
        String sub = s.people().size() + (s.people().size() == 1 ? " player" : " players")
                + (self != null && self.pingMs >= 0 ? "  ·  ping " + self.pingMs + " ms" : "")
                + (arcade.server() != null ? "  ·  hosting" : "");
        Protocol.Wallet wallet = s.wallet();
        String money = wallet == null || panelOpen() ? null      // (the panel up says it there)
                : Tokens.count(wallet.tokens(), "token") + "  ·  " + Tokens.count(wallet.tickets(), "ticket")
                + (wallet.prizes() > 0 ? "  ·  " + (wallet.prizes() == 1 ? "1 prize" : wallet.prizes() + " prizes")
                : "") + (treat ? "  ·  a treat in hand" : "");
        // the jukebox's song, and who put it on
        Session.Playing playing = s.jukeboxPlaying();
        String tune = playing == null || playing.elapsed() < 0 || cabinetPanel != null || jukeboxPanel != null ? null
                : Neon.fit(ui, "\u266A " + playing.entry().title() + "  \u00B7  " + (playing.entry().by() == s.myId()
                ? "you" : playing.entry().byName()), 460);
        float tuneY = money == null ? 58 : 80;
        boolean themed = arcade.stage().themeShown() != null;
        if (themed) {
            // a room of the player's own can be bright (the beach's sky, the office's ceiling): words on a shade
            float bw = Math.max(ui.body.width(place), Math.max(ui.tiny.width(sub), Math.max(money == null ? 0
                    : ui.small.width(money), tune == null ? 0 : ui.small.width(tune)))) + 20;
            shade(9, 8, bw, (tune != null ? tuneY + ui.small.lineHeight() : money == null ? 40 + ui.tiny.lineHeight()
                    : 58 + ui.small.lineHeight()) - 2);
        }
        Neon.text(ui, ui.body, place, 18, 14, Theme.BRASS_LIGHT);
        ui.text(ui.tiny, sub, 19, 40, Theme.HINT);
        if (money != null) ui.text(ui.small, money, 19, 58, Theme.ITEM_SELECTED);
        if (tune != null) ui.text(ui.small, tune, 19, tuneY, Theme.ACCENT);

        chatBox(s, lines, now);
        if ((in.down(Action.PLAYERS) || holdPlayers) && !paused && !chatOpen) players(ui, s);
        // the air hockey near by, for those standing round it
        if (hockeyPanel == null && !paused) spectate(s, me);

        // the foot: what to press (watching the air hockey: how to stop)
        if (watching != null && !chatOpen && !paused && !panelOpen()) {
            PinballTable pin = PinballTable.find(pinballView.tables(), watching);
            String hints = (Machine.find(craneView.machines(), watching) != null ? "Watching the claw machine"
                    : pin != null ? "Watching " + pin.label() : "Watching the air hockey") + "  ·  "
                    + in.label(Action.PLAY) + ", " + in.label(Action.PAUSE) + " or a step: back";
            float hw = ui.small.width(hints);
            shade((w - hw) / 2 - 10, h - 31, hw + 20, ui.small.lineHeight() + 6);
            ui.text(ui.small, hints, (w - hw) / 2, h - 28, Theme.withAlpha(Theme.HINT, 0.9f));
        } else if (!chatOpen && !paused && !panelOpen()) {
            String hints = in.usingPad()
                    ? in.label(Action.PLAY) + " use  ·  " + in.label(Action.JUMP) + " jump  ·  "
                    + in.label(Action.LOBBY_CROUCH) + " crouch  ·  " + in.label(Action.EMOTE_WHEEL) + " emotes  ·  "
                    + in.label(Action.CHAT) + " chat  ·  " + in.label(Action.VIEW_TOGGLE) + " view  ·  "
                    + "hold " + in.label(Action.LOBBY_ORBIT) + " look at yourself  ·  " + in.label(Action.PAUSE) + " menu"
                    : in.labels(Action.MOVE_FORWARD, Action.MOVE_LEFT, Action.MOVE_BACK, Action.MOVE_RIGHT)
                    + " move  ·  " + in.label(Action.JUMP) + " jump  ·  " + in.label(Action.PLAY) + " use  ·  "
                    + in.label(Action.CHAT) + " chat  ·  " + in.label(Action.EMOTE_WHEEL) + " emotes  ·  "
                    + in.label(Action.VIEW_TOGGLE) + " view  ·  hold " + in.label(Action.LOBBY_ORBIT) + " look at yourself  ·  "
                    + in.label(Action.PLAYERS) + " players  ·  " + in.label(Action.PAUSE) + " menu";
            hints = Neon.fit(ui, hints, w - 40);
            float hw = ui.tiny.width(hints);
            if (themed) shade((w - hw) / 2 - 10, h - 27, hw + 20, ui.tiny.lineHeight() + 6);
            ui.text(ui.tiny, hints, (w - hw) / 2, h - 24, Theme.withAlpha(Theme.HINT, 0.75f));
        }
    }

    /** A soft dark shade (its edges fading) for words to stand on over a bright room. */
    private void shade(float x, float y, float w, float h) {
        for (int i = 4; i >= 0; i--) {
            ui.rect(x - i * 2, y - i * 2, w + i * 4, h + i * 4, Theme.withAlpha(SHADE, 0.08f));
        }
    }

    /** The chat: the last few lines, fading; all of them, and a line to type, while it is open. */
    private void chatBox(Session s, List<Session.Line> lines, long now) {
        // (narrower at a poker table: the player's own cards are at the foot, a little left of the middle; at a
        // roulette table, standing on its layout; at a slot machine, on its deck, left of its reels)
        float w = slotPanel != null ? Math.min(330, ui.width() * 0.26f)
                : blackjackPanel != null ? BlackjackPanel.chatWidth(ui)
                : holdemPanel != null || roulettePanel != null ? Math.min(420, ui.width() * 0.32f)
                : Math.min(560, ui.width() * 0.42f), x = 16,
                foot = roulettePanel != null ? roulettePanel.layoutTop() - 10
                : slotPanel != null ? slotPanel.deckTop() - 10 : ui.height() - 52;
        chatOpen = chatBox(ui, s, lines, now, arcade.lobby().chatSeconds, chat, chatOpen, x, foot, w);
    }

    /**
     * The chat, its foot at {@code foot}: the last few lines, each for {@code seconds}, or ({@code open}) more of them and
     * the line being typed. Returns whether it stays open: not once that is sent, or left.
     */
    static boolean chatBox(Ui ui, Session s, List<Session.Line> lines, long now, double seconds, Field chat, boolean open,
                           float x, float foot, float w) {
        int most = open ? 14 : 7;
        List<Session.Line> show = new ArrayList<>();
        for (int i = lines.size() - 1; i >= 0 && show.size() < most; i--) {
            Session.Line l = lines.get(i);
            if (!open && now - l.when() > seconds * 1000) break;
            show.add(0, l);
        }
        float lh = ui.small.lineHeight() + 4;
        float boxH = show.size() * lh + (open ? 52 : 8);
        float top = foot - boxH;
        if (open || !show.isEmpty()) {
            ui.rect(x, top, w, boxH, Theme.withAlpha(Theme.SOOT, open ? 0.72f : 0.35f));
            if (open) ui.glow(x, top, w, boxH, Theme.PANEL_EDGE, 0.6f);
        }
        float y = top + 4;
        for (Session.Line l : show) {
            float a = open ? 1 : (float) Math.max(0, Math.min(1, (seconds * 1000 - (now - l.when())) / 1500.0));
            boolean host = l.from() == Protocol.FROM_HOST;
            String who = host ? "" : l.name() + ": ";
            float[] wc = host ? Theme.ACCENT : l.from() == s.myId() ? Theme.BRASS_LIGHT : Theme.ITEM_SELECTED;
            ui.text(ui.small, who, x + 8, y, Theme.withAlpha(wc, a));
            ui.text(ui.small, Neon.fit(ui, l.text(), w - 20 - ui.small.width(who)), x + 8 + ui.small.width(who), y,
                    Theme.withAlpha(host ? Theme.ACCENT : Theme.ITEM, a));
            y += lh;
        }
        if (!open) return false;
        boolean sent = chat.draw(ui, x + 6, foot - 44, w - 12, 38, "Say something to everyone (Enter sends)");
        if (sent) {
            String text = chat.text.strip();
            if (!text.isEmpty()) s.say(text);
            chat.text = "";
            return false;
        }
        return chat.typing();                           // (not: Esc, or a click elsewhere)
    }

    /** Who is here (held): each player's name and ping. */
    static void players(Ui ui, Session s) {
        List<Session.Person> people = new ArrayList<>(s.people());
        float w = Math.min(440, ui.width() - 40), rh = 30, h = 70 + people.size() * rh;
        float x = (ui.width() - w) / 2, y = Math.max(20, (ui.height() - h) / 2 - 40);
        ui.panel(x, y, w, h);
        var welcome = s.welcome();
        Neon.text(ui, ui.body, welcome == null ? "Lobby" : welcome.serverName(), x + 18, y + 14, Theme.TITLE);
        ui.text(ui.small, people.size() + " / " + (welcome == null ? "?" : String.valueOf(Protocol.MAX_PLAYERS)),
                x + w - 70, y + 18, Theme.HINT);
        float ry = y + 52;
        for (Session.Person p : people) {
            boolean me = p.id == s.myId();
            String plate = Plates.of(p.look);
            if (plate != null) {
                float pw = Plates.width(ui.body, p.name);
                Plates.draw(ui, ui.body, p.name, plate, x + 12, ry - 3, pw, rh - 4, 1, Theme.ITEM);
                if (me) ui.text(ui.small, "(you)", x + 20 + pw, ry + 3, Theme.BRASS_LIGHT);
            } else {
                ui.text(ui.body, p.name + (me ? "  (you)" : ""), x + 18, ry, me ? Theme.BRASS_LIGHT : Theme.ITEM);
            }
            String ping = p.pingMs < 0 ? "-" : p.pingMs + " ms";
            ui.text(ui.small, ping, x + w - 18 - ui.small.width(ping), ry + 3,
                    p.pingMs > 150 ? Theme.WARNING : p.pingMs >= 0 && p.pingMs < 60 ? Theme.OK : Theme.ITEM);
            ry += rh;
        }
    }

    /** The wheel's emotes for the player now: everyone's, then those unlocked here, in the catalogue's order. */
    private static Emote[] wheel(Session s) {
        List<Emote> out = new ArrayList<>(List.of(WHEEL));
        for (Emote e : Emote.values()) {
            if (e.unlock != null && e.picked() && s.owned().has(e.unlock)) out.add(e);
        }
        return out.toArray(new Emote[0]);
    }

    /** The emote wheel: the emotes round a circle, the one pointed at lit (more emotes: a wider ring). */
    private void wheel() {
        int n = wheel.length;
        float cx = ui.width() / 2f, cy = ui.height() / 2f;
        float disc = n <= 8 ? 40 : n <= 11 ? 36 : 33;
        float r = Math.max(150, (float) ((disc + 6) / Math.sin(Math.PI / n)));
        r = Math.min(r, ui.height() / 2f - disc - 50);
        ui.disc(cx, cy, r + disc + 6, Theme.withAlpha(Theme.SOOT, 0.55f));
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            float x = cx + (float) Math.sin(a) * r, y = cy - (float) Math.cos(a) * r;
            boolean on = i == wheelPick;
            boolean unlocked = wheel[i].unlock != null;
            float[] fill = on ? Theme.withAlpha(Theme.ACCENT, 0.85f)
                    : unlocked ? Theme.withAlpha(Theme.BUTTON_HOVER, 0.95f) : Theme.withAlpha(Theme.BUTTON, 0.92f);
            ui.disc(x, y, disc, fill);
            if (on) ui.disc(x, y, disc + 6, Theme.withAlpha(Theme.ACCENT, 0.2f));
            else if (unlocked) ui.disc(x, y, disc + 3, Theme.withAlpha(Theme.BRASS_LIGHT, 0.12f));
            String label = wheel[i].label;
            com.larsons.game.gfx.Font f = ui.small.width(label) <= disc * 2 - 6 ? ui.small : ui.tiny;
            ui.text(f, label, x - f.width(label) / 2, y - f.lineHeight() / 2, on ? Theme.TITLE : Theme.ITEM);
        }
        String mid = wheelPick >= 0 && wheelPick < n ? wheel[wheelPick].label : "Emotes";
        Neon.centred(ui, ui.body, mid, cx, cy - ui.body.lineHeight() / 2, Theme.BRASS_LIGHT);
        String how = ui.input().usingPad() ? "Point with the right stick, let go to play" : "Move the mouse, let go to play";
        ui.text(ui.tiny, how, cx - ui.tiny.width(how) / 2, cy + r + disc + 16, Theme.HINT);
    }

    /** Esc / Menu: back to the game, the wardrobe, the settings, the looter-shooter's page, the host's screen, leaving, quitting. */
    private void pauseMenu(Session s) {
        ui.scrim();
        boolean hosting = arcade.server() != null;
        float w = 380, bh = 46, gap = 10;
        boolean hockey = hockeyPanel != null, crane = cranePanel != null, pinball = pinballPanel != null;
        int n = (hosting ? 7 : 6) + (hockey ? 1 : 0) + (crane ? 1 : 0) + (pinball ? 1 : 0);
        float h = 96 + n * (bh + gap) + (confirmLeave ? 40 : 0);
        float x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        Neon.centred(ui, ui.large, "Paused", x + w / 2, y + 18, Theme.TITLE);
        Protocol.Wallet wallet = s.wallet();
        String who = (s.account() == null ? "The lobby carries on around you" : "Signed in as " + s.account()
                + (wallet == null ? "" : "  ·  " + Tokens.count(wallet.tokens(), "token")));
        ui.text(ui.tiny, who, x + (w - ui.tiny.width(who)) / 2, y + 54, Theme.HINT);
        float by = y + 82, bx = x + 30, bw = w - 60;
        if (ui.button("Back to the arcade", bx, by, bw, bh)) resume();
        by += bh + gap;
        if (hockey) {
            // (at the air hockey table, in a game: stepping back loses it)
            boolean on = hockeyPanel.inGame(s);
            if (ui.button(on ? "Step back from the table (lose the game)" : "Step back from the table", bx, by, bw, bh)) {
                hockeyPanel.stepBack(s);
                hockeyPanel = null;
                steppedBack = true;
                resume();
            }
            by += bh + gap;
        }
        if (crane) {
            // (at a claw machine, in a play: it drops where it is and goes on by itself, what it wins still theirs)
            boolean on = cranePanel.inPlay();
            if (ui.button(on ? "Step back from the claw (it drops now)" : "Step back from the claw machine", bx, by, bw,
                    bh)) {
                cranePanel.stepBack(s);
                cranePanel = null;
                steppedBack = true;
                resume();
            }
            by += bh + gap;
        }
        if (pinball) {
            // (at a pinball table, in a game: it ends there, its score paid)
            boolean on = pinballPanel.inGame();
            if (ui.button(on ? "Step back from the table (the game ends)" : "Step back from the pinball table", bx, by,
                    bw, bh)) {
                pinballPanel.stepBack(s);
                pinballPanel = null;
                steppedBack = true;
                resume();
            }
            by += bh + gap;
        }
        if (ui.button("Your look", bx, by, bw, bh)) {
            paused = false;
            arcade.show(new WardrobeScreen(arcade, this));
        }
        by += bh + gap;
        if (ui.button("Settings", bx, by, bw, bh)) arcade.settingsMenu().open(null);
        by += bh + gap;
        if (ui.button("Stay Buried", bx, by, bw, bh)) {
            paused = false;
            arcade.show(new ShooterPage(arcade, this));
        }
        by += bh + gap;
        if (hosting) {
            if (ui.button("Host's screen", bx, by, bw, bh)) {
                paused = false;
                arcade.show(new ServerScreen(arcade));
            }
            by += bh + gap;
        }
        if (confirmLeave) {
            String q = hosting ? "Close the lobby for everyone?" : "Leave the lobby?";
            ui.text(ui.small, q, bx, by, Theme.WARNING);
            by += 26;
            if (ui.button(hosting ? "Yes, close it" : "Yes, leave", bx, by, bw / 2 - 5, bh)) {
                arcade.leaveLobby();
                if (hosting) arcade.stopServer();
                arcade.show(new LaunchScreen(arcade, hosting ? "You closed the lobby." : null));
                return;
            }
            if (ui.button("Stay", bx + bw / 2 + 5, by, bw / 2 - 5, bh)) confirmLeave = false;
        } else if (ui.button(hosting ? "Close the lobby" : "Leave the lobby", bx, by, bw, bh)) {
            confirmLeave = true;
        }
        by += bh + gap;
        if (ui.button("Quit the game", bx, by, bw, bh)) arcade.quit();
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "lobby (yaw %.2f, pitch %.2f)", yaw, pitch);
    }
}
