package dev.redtile21.wavetableeditor.bitwig;

import bitwig.obf.VPK; // the wavetable atom (see DeviceWavetables)
import bml.actions.ActionContext;
import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;
import bml.notifications.Notifications;

import java.util.Collections;
import java.util.List;

/**
 * <b>Edit Wavetable…</b> and <b>New Wavetable…</b>, in the right-click menus of whatever holds a wavetable: Polymer
 * and Poly Grid devices, a Wavetable oscillator's or Grid module's knobs, Grid modules, the Wavetable LFO. Both open
 * the table in the Wavetable Editor panel; Apply there loads it into the wavetable right-clicked.
 */
public final class WavetableActions implements ActionProvider {

    @Override
    public void declare(Actions actions) {
        Menu[] where = {Menu.DEVICE, Menu.PARAMETER, Menu.selection("module"), Menu.selection("modulator"),
                Menu.selection("component")};

        actions.action("wavetable_editor_edit", "Wavetable Editor: Edit Wavetable")
                .menuLabel("Edit Wavetable…")
                .in(where)
                .menuOnly()
                .visibleWhen(WavetableActions::hasWavetable)
                .onRun(c -> run("Edit Wavetable", () -> EditorSession.INSTANCE.edit(atoms(c))));

        actions.action("wavetable_editor_new", "Wavetable Editor: New Wavetable")
                .menuLabel("New Wavetable…")
                .in(where)
                .menuOnly()
                .visibleWhen(WavetableActions::hasWavetable)
                .onRun(c -> run("New Wavetable", () -> EditorSession.INSTANCE.newTable(atoms(c))));
    }

    private static void run(String what, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            WavetableEditorMod.log(what + " failed", t);
            Notifications.toast("Wavetable Editor: " + what + " failed, see the log");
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
            WavetableEditorMod.log("finding wavetables failed on " + Names.of(target(c)), t);
            return Collections.emptyList();
        }
    }

    private static boolean hasWavetable(ActionContext c) {
        return !atoms(c).isEmpty();
    }
}
