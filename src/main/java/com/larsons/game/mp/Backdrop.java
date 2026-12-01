package com.larsons.game.mp;

import com.larsons.game.gfx.Window;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.PlayerState;

/**
 * Behind the menus: the arcade seen from just inside its doors, the camera
 * drifting a little, and the player's own character standing in front of it
 * in their look - or, while the player is in a lobby, the lobby itself with
 * everyone in it.
 */
final class Backdrop {

    private final Arcade arcade;
    private Avatar avatar;
    private final PlayerState pose = new PlayerState();
    private double time;

    /** Where the character stands, in front of the camera and to its right, the room behind. */
    static final double AT_X = 1.0, AT_Z = 6.2;

    /** A soft light on the character from in front (the room's lamps are overhead). */
    private final com.larsons.game.g3d.Renderer.Light key = new com.larsons.game.g3d.Renderer.Light();

    Backdrop(Arcade arcade) {
        this.arcade = arcade;
    }

    /** Draw it ({@code character}: the player's own character in front). */
    void draw(double dt, boolean character) {
        time += dt;
        Stage stage = arcade.stage();
        Window w = arcade.window();
        int fw = w.framebufferWidth(), fh = w.framebufferHeight();
        double aspect = fw / (double) Math.max(1, fh);
        double sway = Math.sin(time * 0.13) * 0.35, bob = Math.sin(time * 0.09) * 0.05;
        stage.look(0.55 + sway, 1.42 + bob, 9.55, -1.3 + sway * 0.4, 1.05, 1.2);
        double[] cam = arcade.options().camera();
        if (cam != null) {
            stage.camera.x = cam[0];
            stage.camera.y = cam[1];
            stage.camera.z = cam[2];
            stage.camera.yaw = Math.toRadians(cam[3]);
            stage.camera.pitch = Math.toRadians(cam[4]);
        }
        stage.camera.horizontalFov(Math.max(60, Math.min(100, arcade.lobby().fov)) - 6, aspect);
        arcade.crowd().listener(stage.camera.x, stage.camera.y, stage.camera.z, stage.camera.yaw);
        stage.begin(dt, fw, fh);
        if (arcade.session() != null && arcade.session().joined()) {
            arcade.crowd().draw(stage.renderer(), -1, -1, null);
        } else if (character) {
            Appearance look = arcade.lobby().look;
            Avatar.Body body = arcade.assets().body(look.body());
            if (body != null) {
                if (avatar == null || avatar.body() != body) avatar = new Avatar(body, look);
                avatar.setLook(look);
                pose.x = AT_X;
                pose.z = AT_Z;
                pose.y = 0;
                pose.onGround = true;
                // facing the camera, turned a little toward the room
                pose.yaw = (float) (Math.atan2(stage.camera.x - AT_X, stage.camera.z - AT_Z) - 0.45);
                avatar.update(dt, pose);
                float k = 34 * com.larsons.game.g3d.Renderer.WATTS;
                stage.renderer().light(key.set((float) AT_X - 0.9f, 2.1f, (float) AT_Z + 1.6f, k, k * 0.93f, k * 0.86f, 6));
                avatar.draw(stage.renderer(), null, 1);
            }
        }
        stage.end(fw, fh);
    }
}
