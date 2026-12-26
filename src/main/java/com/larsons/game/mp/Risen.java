package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A zombie as one sees it. How it walks, hurries, runs, strikes, throws and is thrown back are recordings of people, bent into
 * a dead man's gait in the workshop (3D-Modeling, {@code looter_shooter/risen.py}); there are three manners of it.
 */
final class Risen extends Walker {

    static final class Kin extends Walker.Kin {
        final Clip strike, grab, hurl, flown;

        Kin(Model model) {
            super(model, 1, (kin, world) -> new Risen((Kin) kin, world), new String[][]{{"walk a", "jog a", "run a"}, {"walk b", "jog b", "run b"}, {"walk c", "jog c", "run c"}}, SPEEDS);
            strike = clip("strike");
            grab = clip("grab");
            hurl = clip("throw");
            flown = clip("flown");
        }
    }

    /** How fast each manner walks, hurries and runs as it was recorded, metres a second. */
    private static final double[][] SPEEDS = {{0.77, 2.40, 3.52}, {0.36, 2.58, 3.54}, {0.77, 2.40, 3.52}};
    /** The colours its skin and its clothes are tinted with, each some of them. */
    static final float[][] SKINS = {{1, 1, 1}, {0.86f, 0.93f, 0.88f}, {1.04f, 0.94f, 0.82f}, {0.80f, 0.80f, 0.84f}, {0.94f, 1.0f, 0.86f}};
    static final float[][] LINENS = {{1, 1, 1}, {0.72f, 0.78f, 0.86f}, {0.92f, 0.70f, 0.58f}, {0.70f, 0.74f, 0.58f}, {0.82f, 0.80f, 0.80f}};
    static final float[][] WOOLS = {{1, 1, 1}, {0.78f, 0.86f, 1.05f}, {1.12f, 0.88f, 0.70f}, {0.84f, 0.94f, 0.76f}, {0.70f, 0.68f, 0.70f}};
    /** Its light, as what is left of it burns away: the colour of its eyes. */
    static final float[] EMBER = {1.0f, 0.42f, 0.08f};

    private final Kin kin;

    Risen(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        figure.middle = 0.95f;
        figure.reach = 1.75f;
        figure.ember = EMBER;
        String[] skirts = {"back left 1", "back right 1", "side left 1", "side right 1", "front left 1", "front right 1", "hair 1"};
        rags = new Rags(sk, skirts, new double[]{0.18, 0.18, 0.18, 0.18, 0.18, 0.18, 0.16}, new double[]{16, 16, 22, 22, 20, 20, 60});
        for (int s = 0; s < 2; s++) rags.off(limbs.thigh[s], limbs.shin[s], 0.115).off(limbs.shin[s], limbs.foot[s], 0.085);
        rags.off(limbs.hips, limbs.spine[1], 0.135);
    }

    @Override
    void dresses(Random n) {
        super.dresses(n);
        int dress = n.nextInt(100);
        float[] skin = SKINS[n.nextInt(SKINS.length)], linen = LINENS[n.nextInt(LINENS.length)], wool = WOOLS[n.nextInt(WOOLS.length)], trousers = WOOLS[n.nextInt(WOOLS.length)];
        boolean hairy = n.nextInt(100) < 70;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            float[] tint = switch (p.name) {
                case "Body" -> skin;
                case "Trousers" -> trousers;
                case "Coat" -> dress < 48 ? wool : null;
                case "Shirt" -> dress >= 48 && dress < 82 ? linen : null;
                case "Hair" -> hairy ? ONE : null;
                case "Eyes" -> eyes;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 0.95f;
    }

    @Override
    void begins() {
        switch (state) {
            case Monster.STRIKE -> acts((int) (own * 7 + time) % 5 < 3 ? kin.strike : kin.grab, 0.11, 1);
            case Monster.THROW -> acts(kin.hurl, 0.14, 1);
            case Monster.FLOWN -> acts(kin.flown, 0.05, 1);
            default -> {}
        }
    }

    /** Its jaw hangs, and drops farther as it strikes. */
    @Override
    double gapes() {
        return act == kin.strike || act == kin.grab ? 0.52 : state == Monster.FLOWN || state == Monster.HURT ? 0.42 : super.gapes();
    }
}
