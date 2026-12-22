package com.larsons.game.shooter;

import java.util.function.IntFunction;

/** A player in the yard behind the gatehouse, driven by keys: what the shooter's movement tests stand on. */
final class Course {

    static final Layout ROOM = Layout.of(Site.GATEHOUSE);

    final Ground ground;
    final Ground.Feel feel = new Ground.Feel();
    final Body body = new Body();
    /** The highest and the most it rose in one tick since the start. */
    double highest, leap;

    Course(Ground ground, double x, double z, double yaw) {
        this.ground = ground;
        ground.near(feel, x - 1, ground.lowest - 1, z - 1, x + 1, ground.highest + 1, z + 1);
        if (!ground.under(feel, x, z, ground.highest + 1, ground.lowest - 1, Motion.FOOT)) throw new IllegalArgumentException("no ground there");
        body.stand(x, feel.height, z, yaw);
        highest = body.y;
    }

    Course(double x, double z, double yaw) {
        this(ROOM.ground(), x, z, yaw);
    }

    /** With {@code g} in hand, loaded, instead of what everyone is given. */
    Course with(Gun g) {
        body.guns[0] = g;
        body.loaded[0] = g.magazine;
        return this;
    }

    static Keys keys(double side, double ahead, double yaw, int buttons) {
        Keys k = new Keys();
        k.side = (float) side;
        k.ahead = (float) ahead;
        k.yaw = (float) yaw;
        k.buttons = buttons;
        return k.round();
    }

    /** So many ticks of what {@code keys} says for each. */
    Course run(int ticks, IntFunction<Keys> keys) {
        for (int t = 0; t < ticks; t++) {
            double was = body.y;
            Motion.step(ground, feel, body, keys.apply(t), null);
            highest = Math.max(highest, body.y);
            leap = Math.max(leap, body.y - was);
        }
        return this;
    }

    Course run(int ticks, double side, double ahead, double yaw, int buttons) {
        return run(ticks, t -> keys(side, ahead, yaw, buttons));
    }
}
