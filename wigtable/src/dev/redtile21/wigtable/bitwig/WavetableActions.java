package dev.redtile21.wigtable.bitwig;

import bitwig.obf.CT; // a result in the browser's list
import bitwig.obf.VPK; // the wavetable atom (see DeviceWavetables)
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
 * WigTable</b>, on a .wt or .wav file in the browser, opens (or imports) that file.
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

        // For the Commander and a shortcut: the current track's selected device.
        actions.action("wigtable_edit_selected", "WigTable: Edit Selected Device's Wavetable")
                .onRun(c -> run("Edit Selected Device's Wavetable", () -> {
                    List<VPK> atoms = selectedAtoms();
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
    }

    private static List<VPK> selectedAtoms() {
        Object device = null;
        try {
            device = DeviceWavetables.selectedDevice();
            return device == null ? Collections.emptyList() : DeviceWavetables.find(device);
        } catch (Throwable t) {
            WigTableMod.log("finding the selected device's wavetables failed on " + Names.of(device), t);
            return Collections.emptyList();
        }
    }

    /** The .wt or .wav file of the browser result right-clicked, or null. */
    private static File browserFile(ActionContext c) {
        try {
            if (!(c.item() instanceof CT row)) return null;
            com.bitwig.base.io.Lpf path = row.mEL(); // the result's file, when it has one
            File f = path == null ? null : path.beI();
            if (f == null || !f.isFile()) return null;
            String n = f.getName().toLowerCase(java.util.Locale.ROOT);
            return n.endsWith(".wt") || n.endsWith(".wav") ? f : null;
        } catch (Throwable t) {
            WigTableMod.log("reading a browser result's file failed on " + Names.of(c.item()), t);
            return null;
        }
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

    private static List<VPK> atoms(ActionContext c) {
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
