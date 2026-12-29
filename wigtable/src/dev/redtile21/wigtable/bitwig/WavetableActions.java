package dev.redtile21.wigtable.bitwig;

import bitwig.obf.cZl; // the wavetable atom (see DeviceWavetables)
import bml.actions.ActionContext;
import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;
import bml.notifications.Notifications;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * <b>Edit Wavetable…</b> and <b>New Wavetable…</b>, in the right-click menus of whatever holds a wavetable: Polymer
 * and Poly Grid devices, a Wavetable oscillator's or Grid module's knobs, Grid modules, the Wavetable LFO. Both open
 * the table in the WigTable panel; Apply there loads it into the wavetable right-clicked. <b>Open in
 * WigTable</b>, on a .wt, .wav or .flac file in the browser, opens (or imports) that file; <b>Insert as Current
 * WigTable Frame</b>, on a Bitwig curve, replaces the selected frame; with several curves, <b>Add to WigTable as
 * Frames</b> adds them after it.
 */
public final class WavetableActions implements ActionProvider {

    @Override
    public void declare(Actions actions) {
        Menu[] where = {Menu.DEVICE, Menu.PARAMETER, Menu.selection("module"), Menu.selection("modulator"),
                Menu.selection("component")};

        actions.action("wigtable_edit", "WigTable: Edit Wavetable")
                .menuLabel("Edit Wavetable…")
                .in(where)
                .menuOnly()
                .visibleWhen(WavetableActions::hasWavetable)
                .onRun(c -> run("Edit Wavetable", () -> EditorSession.INSTANCE.edit(atoms(c))));

        actions.action("wigtable_new", "WigTable: New Wavetable")
                .menuLabel("New Wavetable…")
                .in(where)
                .menuOnly()
                .visibleWhen(WavetableActions::hasWavetable)
                .onRun(c -> run("New Wavetable", () -> EditorSession.INSTANCE.newTable(atoms(c))));

        actions.category("wigtable", "WigTable");

        // For the Commander and a shortcut: the current track's selected device.
        actions.action("wigtable_edit_selected", "WigTable: Edit Selected Device's Wavetable")
                .category("wigtable")
                .onRun(c -> run("Edit Selected Device's Wavetable", () -> {
                    List<cZl> atoms = selectedAtoms();
                    if (atoms.isEmpty()) {
                        Notifications.toast("WigTable: select a device with a wavetable (Polymer, Poly Grid, "
                                + "a Wavetable LFO) first.");
                        return;
                    }
                    EditorSession.INSTANCE.edit(atoms);
                }));

        actions.action("wigtable_open_file", "WigTable: Open in WigTable")
                .menuLabel("Open in WigTable")
                .in(Menu.BROWSER_ITEM)
                .menuOnly()
                .visibleWhen(c -> browserFile(c) != null)
                .onRun(c -> run("Open in WigTable", () -> {
                    File f = browserFile(c);
                    if (f != null) EditorSession.INSTANCE.openFile(f);
                }));

        actions.action("wigtable_curve_as_current", "WigTable: Insert Curve as Current Frame")
                .menuLabel("Insert as Current WigTable Frame")
                .in(Menu.BROWSER_ITEM)
                .menuOnly()
                .visibleWhen(c -> browserCurves(c).size() == 1)
                .onRun(c -> run("Insert as Current WigTable Frame",
                        () -> EditorSession.INSTANCE.addCurves(browserCurves(c))));

        actions.action("wigtable_add_curves", "WigTable: Add Curves as Frames")
                .menuLabel("Add to WigTable as Frames")
                .in(Menu.BROWSER_ITEM)
                .menuOnly()
                .visibleWhen(c -> browserCurves(c).size() > 1)
                .onRun(c -> run("Add to WigTable as Frames",
                        () -> EditorSession.INSTANCE.addCurves(browserCurves(c))));

        // Frame commands the user can put on keys of their choice.
        frameAction(actions, "wigtable_frame_left", "Move Frame Left", EditorKeys.Command.MOVE_LEFT);
        frameAction(actions, "wigtable_frame_right", "Move Frame Right", EditorKeys.Command.MOVE_RIGHT);
        frameAction(actions, "wigtable_frame_blank", "Insert Blank Frame", EditorKeys.Command.INSERT_BLANK);
        frameAction(actions, "wigtable_frame_between", "Insert Frame Between", EditorKeys.Command.INSERT_BETWEEN);
        frameAction(actions, "wigtable_frame_duplicate", "Duplicate Frame", EditorKeys.Command.DUPLICATE);
        editorAction(actions, "wigtable_import_curve", "Import Curve as Current Frame",
                c -> EditorSession.INSTANCE.importCurve((bitwig.obf.dws) c.widget()));
    }

    private static void frameAction(Actions actions, String id, String label, EditorKeys.Command command) {
        editorAction(actions, id, label, c -> EditorKeys.frameCommand(command, EditorSession.INSTANCE.model()));
    }

    /**
     * An action for a shortcut or the Commander that is bound on the editor's own views: it runs only while one of them
     * has keyboard focus, so its key keeps Bitwig's meaning everywhere else.
     */
    private static void editorAction(Actions actions, String id, String label,
            java.util.function.Consumer<ActionContext> what) {
        actions.action(id, "WigTable: " + label)
                .category("wigtable")
                .bindOn(WaveCanvas.class, FrameStrip.class, Table3D.class)
                .onRun(c -> run(label, () -> what.accept(c)));
    }

    /** The Bitwig curve files among the browser items selected (or just the one right-clicked). */
    private static List<File> browserCurves(ActionContext c) {
        List<?> items = c.items();
        return BrowserFiles.curves(items == null || items.isEmpty() ? Collections.singletonList(c.item()) : items);
    }

    private static List<cZl> selectedAtoms() {
        Object device = null;
        try {
            device = DeviceWavetables.selectedDevice();
            return device == null ? Collections.emptyList() : DeviceWavetables.find(device);
        } catch (Throwable t) {
            WigTableMod.log("finding the selected device's wavetables failed on " + Names.of(device), t);
            return Collections.emptyList();
        }
    }

    /** The .wt, .wav or .flac file of the browser item right-clicked, or null. */
    private static File browserFile(ActionContext c) {
        return BrowserFiles.of(c.item());
    }

    private static void run(String what, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            WigTableMod.log(what + " failed", t);
            Notifications.toast("WigTable: " + what + " failed, see the log");
        }
    }

    /** What the menu was opened on: the device, the knob or the selection. */
    private static Object target(ActionContext c) {
        if (c.device() != null) return c.device();
        if (c.parameter() != null) return c.parameter();
        return c.selection();
    }

    private static List<cZl> atoms(ActionContext c) {
        try {
            return DeviceWavetables.find(target(c));
        } catch (Throwable t) {
            WigTableMod.log("finding wavetables failed on " + Names.of(target(c)), t);
            return Collections.emptyList();
        }
    }

    private static boolean hasWavetable(ActionContext c) {
        return !atoms(c).isEmpty();
    }
}
