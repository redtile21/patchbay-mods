package dev.redtile21.wavetableeditor.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.JW; // a value (here the tab group's chosen tab, settable)
import bitwig.obf.aCZ; // a window's project view
import bitwig.obf.aDE; // the active window's record
import bitwig.obf.aDs; // a project window
import bitwig.obf.akJ; // a tab group in the window layout (the lower panel's tabs)
import bitwig.obf.alJ; // a panel node in the window layout (tab name: Fhl())
import bml.panels.Views;
import com.bitwig.flt.app.Hvv; // the application
import com.bitwig.ramona.core.ytz; // a document object (layout nodes are too): unz(Class) = nearest ancestor-or-self

import java.util.List;

/**
 * Shows the Wavetable Editor panel in the active window, as a click on its bottom-bar button does when it isn't shown.
 * The node comes from Framework: Panels' public {@link Views#nodes}; showing it is Bitwig's own tab choice (what the
 * framework's own tab toggle sets): the tab group's saved choice becomes the node's name. Never hides it.
 */
final class PanelShow {

    private PanelShow() {
    }

    /** True when the panel is shown (or already was); false when this window has no place for it. */
    static boolean show() {
        try {
            aCZ view = activeView();
            if (view == null) return false;
            List<Object> nodes = Views.nodes(view, WavetableEditorMod.ID, WavetablePanels.VIEW_ID);
            if (nodes == null || nodes.isEmpty()) return false; // a layout or mode without a lower panel
            for (Object n : nodes) {
                if (!(n instanceof alJ node) || !(n instanceof ytz doc)) continue;
                Object g = doc.unz(akJ.class); // the tab group holding it
                if (!(g instanceof akJ group)) continue;
                JW choice = group.beI(view.yX3()); // its chosen tab, in this window's view settings
                if (choice == null) continue;
                String name = node.Fhl(); // the node's tab name
                if (group.Gak() && name.equals(choice.getValue())) return true; // already shown
                choice.setValue(name);
                return true;
            }
            return false;
        } catch (Throwable t) {
            WavetableEditorMod.log("showing the editor panel failed", t);
            return false;
        }
    }

    private static aCZ activeView() {
        Hvv app = Hvv.mEL(); // the application
        if (app == null) return null;
        aDE active = app.cCV(); // the active window
        if (active == null) return null;
        aDs window = active.tWW(); // its project window
        return window == null ? null : window.dYz(); // its current project view
    }
}
