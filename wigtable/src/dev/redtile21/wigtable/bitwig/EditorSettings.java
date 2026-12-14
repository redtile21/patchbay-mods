package dev.redtile21.wigtable.bitwig;

import bml.api.Settings;
import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.Section;
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.FrameOps;
import dev.redtile21.wigtable.core.Grid;

/**
 * The editor's settings, in a <b>WigTable</b> section on Bitwig's Behaviour page (Framework: Settings). Values
 * are kept in the mod's own settings, so they last across restarts and work with the framework turned off.
 * Option positions are what is stored: add new options at the end.
 */
public final class EditorSettings implements PreferenceProvider {

    private static final String[] SIZES = {"256", "512", "1024", "2048"};
    private static final String[] STARTS = {"Sine to saw", "Sine", "Saw", "Square", "Triangle"};
    private static final FrameOps.Shape[] START_SHAPES = {null, FrameOps.Shape.SINE, FrameOps.Shape.SAW,
            FrameOps.Shape.SQUARE, FrameOps.Shape.TRIANGLE};

    @Override
    public void declare(Preferences p) {
        Section s = p.section(Page.BEHAVIOUR, "wigtable", "WigTable");
        p.choice("save_format", "Save samples as", "As opened", "16-bit", "32-bit float").in(s)
                .value(() -> index("save_format", 0, 3), v -> put("save_format", v));
        p.dropdown("new_frame_size", "New table frame size", SIZES).in(s)
                .value(() -> index("new_frame_size", 3, SIZES.length), v -> put("new_frame_size", v));
        p.number("new_frames", "New table frames", 1, EditorModel.MAX_FRAMES).wholeNumbers().in(s)
                .value(() -> newFrames(), v -> put("new_frames", (int) Math.round(v)));
        p.dropdown("new_start", "New tables start as", STARTS).in(s)
                .value(() -> index("new_start", 0, STARTS.length), v -> put("new_start", v));
        p.dropdown("import_frame_size", "WAV frame size when the file has none", SIZES).in(s)
                .value(() -> index("import_frame_size", 3, SIZES.length), v -> put("import_frame_size", v));
        p.choice("new_kind", "New tables are for", "Audio", "LFO", "Filter", "Shaper").in(s)
                .value(() -> index("new_kind", 0, 4), v -> put("new_kind", v));
    }

    // ----- values (read by the editor) -----

    static EditorModel.SaveFormat saveFormat() {
        return EditorModel.SaveFormat.values()[index("save_format", 0, 3)];
    }

    static int newFrameSize() {
        return EditorModel.FRAME_SIZES[index("new_frame_size", 3, SIZES.length)];
    }

    static int newFrames() {
        return Math.max(1, Math.min(EditorModel.MAX_FRAMES, get("new_frames", 16)));
    }

    /** The shape a new table starts from; null for the sine-to-saw morph. */
    static FrameOps.Shape newStart() {
        return START_SHAPES[index("new_start", 0, STARTS.length)];
    }

    static String newStartLabel() {
        return STARTS[index("new_start", 0, STARTS.length)].toLowerCase(java.util.Locale.ROOT);
    }

    /** What new tables are for: Audio, LFO, Filter or Shaper (in {@link EditorModel.TableMode}'s order). */
    static EditorModel.TableMode newKind() {
        return EditorModel.TableMode.values()[index("new_kind", 0, 4)];
    }

    static int importFrameSize() {
        return EditorModel.FRAME_SIZES[index("import_frame_size", 3, SIZES.length)];
    }

    // ----- remembered from the panel (not on the settings page) -----

    static int gridX() {
        return Grid.valid(get("grid_x", Grid.DEFAULT_X), Grid.X_DIVISIONS, Grid.DEFAULT_X);
    }

    static void setGridX(int v) {
        put("grid_x", v);
    }

    static int gridY() {
        return Grid.valid(get("grid_y", Grid.DEFAULT_Y), Grid.Y_DIVISIONS, Grid.DEFAULT_Y);
    }

    static void setGridY(int v) {
        put("grid_y", v);
    }

    /** The 3D view of the table beside the frame (on unless turned off). */
    static boolean show3d() {
        return get("show_3d", 1) != 0;
    }

    static void setShow3d(boolean on) {
        put("show_3d", on ? 1 : 0);
    }

    static boolean snap() {
        return get("snap", 0) != 0;
    }

    static void setSnap(boolean on) {
        put("snap", on ? 1 : 0);
    }

    static double smoothWidth() {
        int w = get("smooth_width", (int) EditorModel.SMOOTH_WIDTH);
        return w >= SMOOTH_MIN && w <= SMOOTH_MAX ? w : EditorModel.SMOOTH_WIDTH;
    }

    static void setSmoothWidth(double v) {
        put("smooth_width", (int) Math.rint(v));
    }

    static final int SMOOTH_MIN = 1;
    static final int SMOOTH_MAX = 64;

    // ----- storage -----

    private static Settings settings() {
        return WigTableMod.mod().settings();
    }

    private static int get(String key, int fallback) {
        try {
            return settings().getInt(key, fallback);
        } catch (Throwable t) {
            WigTableMod.log("reading setting " + key + " failed", t);
            return fallback;
        }
    }

    /** A stored option position, or {@code fallback} when it is missing or out of range. */
    private static int index(String key, int fallback, int count) {
        int i = get(key, fallback);
        return i >= 0 && i < count ? i : fallback;
    }

    private static void put(String key, int value) {
        try {
            settings().putInt(key, value);
        } catch (Throwable t) {
            WigTableMod.log("saving setting " + key + " failed", t);
        }
    }
}
