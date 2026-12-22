package com.larsons.game.mp;

import com.larsons.game.ui.Theme;

/** While the models load: the arcade's name over a retro sunset, and how far along the loading is. */
final class BootScreen extends Screen {

    private double time, shown;

    BootScreen(Arcade arcade) {
        super(arcade);
    }

    @Override
    public void update(double dt) {
        time += dt;
        Assets a = arcade.assets();
        if (a.ready()) {
            shown += dt;
            // (a moment at full, so it is seen to finish)
            if (shown > 0.25) {
                for (String p : a.problems()) arcade.toast(p, Theme.WARNING);
                arcade.booted();
            }
        }
    }

    @Override
    public boolean ready() {
        return false;
    }

    @Override
    public void render(double dt) {
        ui.begin();
        Neon.sunset(ui, time);
        float cx = ui.width() / 2f, y = ui.height() * 0.28f;
        float w = ui.title.width("LARSON'S") + 18 + ui.title.width("ARCADE");
        Neon.logo(ui, cx - w / 2, y, (float) Math.min(1, time * 2));
        Neon.centred(ui, ui.body, "A multiplayer lobby", cx, y + ui.title.lineHeight() + 8, Theme.HINT);
        float bw = Math.min(460, ui.width() - 80), bx = cx - bw / 2, by = ui.height() * 0.5f;
        ui.bar(bx, by, bw, 12, arcade.assets().progress(), Theme.BRASS);
        String what = arcade.assets().loading();
        Neon.centred(ui, ui.small, what.isEmpty() ? "Ready" : "Loading " + what.replace(".glb", "").replace('_', ' '),
                cx, by + 22, Theme.ITEM);
        ui.end();
    }
}
