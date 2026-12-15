package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.s1R; // a value (here the tab group's chosen tab, settable)
import bitwig.obf.aCO; // a window's project view
import bitwig.obf.aDt; // the active window's record
import bitwig.obf.aDi; // a project window
import bitwig.obf.akg; // a tab group in the window layout (the lower panel's tabs)
import bitwig.obf.ali; // a panel node in the window layout (tab name: Fhl())
import bml.panels.Views;
import com.bitwig.flt.app.ZCd; // the application
import com.bitwig.ramona.core.hjh; // a document object (layout nodes are too): unz(Class) = nearest ancestor-or-self

import java.util.List;

/**
 * Shows the WigTable panel in the active window, as a click on its bottom-bar button does when it isn't shown.
 * The node comes from Framework: Panels' public {@link Views#nodes}; showing it is Bitwig's own tab choice (what the
 * framework's own tab toggle sets): the tab group's saved choice becomes the node's name. Never hides it.
 */
final class PanelShow {

    private PanelShow() {
    }

    /** True when the panel is shown (or already was); false when this window has no place for it. */
    static boolean show() {
        try {
            aCO view = activeView();
            if (view == null) return false;
            List<Object> nodes = Views.nodes(view, WigTableMod.ID, WavetablePanels.VIEW_ID);
            if (nodes == null || nodes.isEmpty()) return false; // a layout or mode without a lower panel
            for (Object n : nodes) {
                if (!(n instanceof ali node) || !(n instanceof hjh doc)) continue;
                Object g = doc.cyM(akg.class); // the tab group holding it
                if (!(g instanceof akg group)) continue;
                s1R choice = group.sxw(view.sxy()); // its chosen tab, in this window's view settings
                if (choice == null) continue;
                String name = node.xbu(); // the node's tab name
                if (group.Rik() && name.equals(choice.getValue())) return true; // already shown
                choice.setValue(name);
                PanelHeight.ensure(view); // opens at a usable height
                return true;
            }
            return false;
        } catch (Throwable t) {
            WigTableMod.log("showing the editor panel failed", t);
            return false;
        }
    }

    private static aCO activeView() {
        ZCd app = ZCd.z31(); // the application
        if (app == null) return null;
        aDt active = app.tUk(); // the active window
        if (active == null) return null;
        aDi window = active.BEU(); // its project window
        return window == null ? null : window.NlN(); // its current project view
    }
}
