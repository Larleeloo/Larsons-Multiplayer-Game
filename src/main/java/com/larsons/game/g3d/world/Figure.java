package com.larsons.game.g3d.world;

import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;

import java.util.List;

/**
 * Somebody with bones in the room: a model, the pose it is in, and what of it is worn and in which colours. A player's own
 * character from the arcade is one. Where they stand and how may change every frame; {@link People} draws them.
 */
public final class Figure {

    /**
     * One part of the model as it is worn: the colour it is tinted or dyed with (null: as it was made), and which of its
     * shapes are blended in, and how far each.
     */
    public record Worn(Model.Part part, float[] tint, int[] shapes, float[] by) {}

    public final Model model;
    /** From the model's own axes to the room's (column after column). */
    public final float[] matrix = M4.identity();
    /** The pose: sixteen numbers a bone, as {@link com.larsons.game.g3d.Skeleton#skin} leaves them. */
    public final float[] bones;
    /** What of the model is there, and what of that the camera sees: a player does not see their own head, but it throws a shadow. */
    public List<Worn> worn = List.of(), seen = List.of();
    /** Whether they are drawn at all, and whether they throw shadows. */
    public boolean shown = true, casts = true;
    /** How much of them has crumbled away, 0 to 1, and the light at the edge of what is left (null: none). */
    public float gone;
    public float[] ember;
    /**
     * Somebody one sees through: the colour they shine in, which part of the model is their shroud (the red of its roughness picture says
     * how much of it there is), and where in their own rest space a light burns in them, and how far that reaches.
     */
    public record Spirit(float r, float g, float b, Model.Part shroud, float x, float y, float z, float far) {}

    /** What they are, if they are not solid (null: they are); how strongly they shine, and how strongly the light in them burns. */
    public Spirit spirit;
    public float shines = 1, burns = 1;
    /** What has hold of them, each 0 to 1: how cold they are, how burnt, how much lightning runs over them; and a number of their own. */
    public final float[] taken = new float[4];
    /** Light that runs along their edges: its colour, and how strong it is. */
    public final float[] aura = new float[4];
    /** A ball that everything of them is in: how high its middle is over where they stand, and how far it reaches, metres. */
    public float middle = 0.9f, reach = 1.5f;
    /** Where their bones begin among this frame's, and where they began among the last one's (less than 0: they are not in it). */
    int first = -1, before = -1;
    /** The last frame they were in ({@link People#send}). */
    long frame = -1;

    /** Of {@code model}, in the pose it was made in. */
    public Figure(Model model) {
        this.model = model;
        int n = model.skeleton == null ? 0 : model.skeleton.size();
        bones = new float[n * 16];
        for (int i = 0; i < n; i++) M4.identity(bones, i * 16);
    }

    /** Where the middle of that ball is in the room. */
    void middle(float[] out) {
        for (int r = 0; r < 3; r++) out[r] = matrix[4 + r] * middle + matrix[12 + r];
    }
}
