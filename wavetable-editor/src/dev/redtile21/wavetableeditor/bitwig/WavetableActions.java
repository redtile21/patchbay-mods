package dev.redtile21.wavetableeditor.bitwig;

import bitwig.obf.VPK; // the wavetable atom (see DeviceWavetables)
import bml.actions.ActionContext;
import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;
import bml.notifications.Notifications;
import dev.redtile21.wavetableeditor.core.FrameOps;
import dev.redtile21.wavetableeditor.core.Wavetable;
import dev.redtile21.wavetableeditor.core.WtCodec;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * M1 spike actions, in the right-click menus of devices, knobs, Grid modules and modulators that hold a wavetable:
 * <ul>
 * <li><b>Show Wavetable Path</b>: logs and toasts the current table of each wavetable found.</li>
 * <li><b>Apply Test Table</b>: writes a sine-to-saw test table to the user library and loads it. Each use flips the
 * direction (sine to saw, then saw to sine) and writes the <i>same</i> file, so a second use shows whether Bitwig
 * reloads a table whose file changed under the same path.</li>
 * </ul>
 * Menu-only: these are diagnostics, not shortcuts. Replaced by Edit/New Wavetable in M2.
 */
public final class WavetableActions implements ActionProvider {

    static final String TEST_FILE = "WE Test Table.wt";
    private static int applies;

    @Override
    public void declare(Actions actions) {
        Menu[] where = {Menu.DEVICE, Menu.PARAMETER, Menu.selection("module"), Menu.selection("modulator"),
                Menu.selection("component")};

        actions.action("wavetable_editor_show_path", "Wavetable Editor: Show Wavetable Path")
                .in(where)
                .menuOnly()
                .visibleWhen(WavetableActions::hasWavetable)
                .onRun(WavetableActions::showPath);

        actions.action("wavetable_editor_apply_test", "Wavetable Editor: Apply Test Table")
                .in(where)
                .menuOnly()
                .visibleWhen(WavetableActions::hasWavetable)
                .onRun(WavetableActions::applyTest);
    }

    /** What the menu was opened on: the device, the knob or the selection. */
    private static Object target(ActionContext c) {
        if (c.device() != null) return c.device();
        if (c.parameter() != null) return c.parameter();
        return c.selection();
    }

    private static List<VPK> atoms(ActionContext c) {
        try {
            return DeviceWavetables.find(target(c));
        } catch (Throwable t) {
            WavetableEditorMod.log("finding wavetables failed on " + Names.of(target(c)), t);
            return Collections.emptyList();
        }
    }

    private static boolean hasWavetable(ActionContext c) {
        return !atoms(c).isEmpty();
    }

    private static void showPath(ActionContext c) {
        try {
            List<VPK> found = atoms(c);
            WavetableEditorMod.log("show path: menu " + c.menu() + ", target " + Names.of(target(c)) + ", "
                    + found.size() + " wavetable(s)");
            List<String> lines = new ArrayList<>();
            for (VPK a : found) {
                String d = DeviceWavetables.describe(a);
                WavetableEditorMod.log("  " + d);
                lines.add(d);
            }
            Notifications.toast("Wavetable Editor: " + String.join(" | ", lines));
        } catch (Throwable t) {
            WavetableEditorMod.log("show path failed", t);
            Notifications.toast("Wavetable Editor: failed, see the log");
        }
    }

    private static void applyTest(ActionContext c) {
        try {
            List<VPK> found = atoms(c);
            if (found.isEmpty()) return;
            File folder = WavetableEditorMod.tableFolder();
            if (folder == null) {
                Notifications.toast("Wavetable Editor: Bitwig has no user library folder");
                return;
            }
            boolean reversed = (applies++ & 1) == 1;
            Wavetable table = FrameOps.sineToSaw(2048, 64);
            if (reversed) table = reverse(table);
            File file = new File(folder, TEST_FILE);
            WtCodec.write(table, file.toPath());

            VPK atom = found.get(0);
            WavetableEditorMod.log("apply test: " + (reversed ? "saw to sine" : "sine to saw") + " -> " + file
                    + " into " + DeviceWavetables.describe(atom) + " (" + found.size() + " found)");
            DeviceWavetables.load(atom, file);
            WavetableEditorMod.log("apply test: now " + DeviceWavetables.describe(atom));
            Notifications.toast("Wavetable Editor: loaded test table, frame 1 is "
                    + (reversed ? "a saw" : "a sine") + (found.size() > 1 ? " (first of " + found.size() + ")" : ""));
        } catch (Throwable t) {
            WavetableEditorMod.log("apply test failed", t);
            Notifications.toast("Wavetable Editor: loading the test table failed, see the log");
        }
    }

    private static Wavetable reverse(Wavetable w) {
        List<float[]> frames = new ArrayList<>(w.frames());
        Collections.reverse(frames);
        List<float[]> copies = new ArrayList<>();
        for (float[] f : frames) copies.add(f.clone());
        return new Wavetable(w.frameSize(), copies);
    }
}
