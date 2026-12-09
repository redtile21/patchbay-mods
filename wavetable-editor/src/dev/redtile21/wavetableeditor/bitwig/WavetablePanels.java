package dev.redtile21.wavetableeditor.bitwig;

import bml.panels.PanelProvider;
import bml.panels.Panels;

/**
 * Declares the Wavetable Editor panel with Framework: Panels: a lower-panel tab (or a view of the stack with Panel:
 * Streamlined Views), with its button in the bottom bar and a Show action, {@code wavetable_editor_show_editor}.
 */
public final class WavetablePanels implements PanelProvider {

    static final String VIEW_ID = "editor";

    @Override
    public void declare(Panels panels) {
        panels.view(VIEW_ID, "Wavetable Editor")
                .icon("wavetable_editor_icon")
                .content(EditorView::create);
    }
}
