package dev.redtile21.wavetableeditor.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.CNg; // an observable boolean (a toggle's or checkbox's state)
import bitwig.obf.dAW; // a checkbox
import bitwig.obf.dBC; // a toggle button
import bitwig.obf.dBz; // a push button: label + action
import bitwig.obf.cjx; // a fixed size, in layout units
import bitwig.obf.dXL; // a row or column of widgets
import bitwig.obf.doV; // padding around a widget
import bitwig.obf.dwy; // a label
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.edN; // a text field
import bitwig.obf.egG; // a named colour (a widget background)
import bitwig.obf.eem; // binds a text field to a text value
import bitwig.obf.xEo; // a text value of our own
import bml.panels.ViewContext;
import dev.redtile21.wavetableeditor.core.EditorModel;
import dev.redtile21.wavetableeditor.core.FrameOps;
import dev.redtile21.wavetableeditor.core.Grid;
import dev.redtile21.wavetableeditor.core.Morph;

/**
 * The Wavetable Editor panel: what it edits and applies to, a question row when one is pending, the tool tabs (Draw,
 * Harmonics) with the grid and Snap beside them and the current tab's options under them, the waveform (or its
 * harmonics), the frames, frame commands, key frames with morphing and processing, and the name with Save / Save as
 * New Name / Apply. One of these per place the panel is shown; they all show the one {@link EditorSession}.
 */
final class EditorView {

    private final ViewContext context;
    private final EditorSession session = EditorSession.INSTANCE;
    private final EditorModel model = session.model();

    private final dXL root;
    private final dwy title;
    private final dwy targetLabel;
    private final dXL targetBar;
    private EditorSession.Link shownLink;
    private final dBz nextTarget;
    private final WaveCanvas wave;
    private final FrameStrip strip;
    private final dwy frameLabel;
    private final dXL promptRow;
    private dXL promptBand;
    private EditorSession.Prompt shownPrompt;
    private final dwy statusLabel;
    private final xEo nameValue = new xEo("");
    private final CNg freehand = new CNg(true);
    private final CNg line = new CNg(false);
    private final CNg snap = new CNg(EditorSettings.snap());
    private final CNg drawTab = new CNg(true);
    private final CNg harmonicsTab = new CNg(false);
    private final dXL drawOptions;
    private final dXL harmonicsOptions;
    private final CNg spectral = new CNg(true);
    private final CNg crossfade = new CNg(false);
    private final CNg allFrames = new CNg(false);
    private boolean settingTools;
    private boolean settingName;
    private String shownName;

    static Object create(ViewContext context) {
        try {
            EditorView v = new EditorView(context);
            EditorSession.INSTANCE.addView(v);
            v.refresh();
            return v.root;
        } catch (Throwable t) {
            WavetableEditorMod.log("building the editor panel failed", t);
            return dwy.GwM("Wavetable Editor failed to start; see the Patchbay log.");
        }
    }

    private EditorView(ViewContext context) {
        this.context = context;
        root = dXL.unz(4); // column

        // What is being edited, and where Apply goes.
        dXL header = dXL.BBg(8); // row
        header.unz(0.5f);
        title = dwy.LYs("");
        header.beI(title, 1.0f);
        root.IvP(doV.beI(header, 8, 8, 6, 0));

        // A pending question (discard unsaved changes? overwrite?), at the top on a bright band; hidden otherwise.
        promptRow = dXL.BBg(6);
        promptRow.unz(0.5f);
        promptBand = bar(promptRow, PROMPT_FILL);
        promptBand.t_(false); // until a question comes
        root.IvP(doV.beI(promptBand, 8, 8, 2, 2));

        // Where Apply goes, on a bar coloured by its state (linked, removed, none).
        targetBar = dXL.BBg(8);
        targetBar.unz(0.5f);
        targetLabel = dwy.LYs("");
        targetBar.beI(targetLabel, 1.0f);
        nextTarget = button("Next Wavetable", session::nextTarget);
        targetBar.IvP(nextTarget);
        root.IvP(doV.beI(bar(targetBar, LINK_NONE), 8, 8, 0, 0));

        // Tool tabs, with the grid and Snap (shared by every tool) beside them.
        dXL tabs = dXL.BBg(4);
        tabs.unz(0.5f);
        tabs.IvP(toggle("Draw", drawTab));
        tabs.IvP(toggle("Harmonics", harmonicsTab));
        tabs.IvP(dwy.GwM("      "));
        tabs.IvP(dAW.beI("Snap", snap)); // a checkbox on our own value
        Amount gridX = Amount.choice("Grid X", Grid.X_DIVISIONS, Grid.DEFAULT_X).width(96L);
        Amount gridY = Amount.choice("Grid Y", Grid.Y_DIVISIONS, Grid.DEFAULT_Y).width(96L);
        tabs.IvP(gridX);
        tabs.IvP(gridY);
        tabs.ocs();
        tabs.IvP(button("Undo", model::undo));
        tabs.IvP(button("Redo", model::redo));
        root.IvP(doV.beI(tabs, 8, 8, 0, 0));

        // The current tab's options.
        drawOptions = dXL.BBg(4);
        drawOptions.unz(0.5f);
        drawOptions.IvP(toggle("Freehand", freehand));
        drawOptions.IvP(toggle("Line", line));
        drawOptions.IvP(dwy.GwM("   Frame:"));
        drawOptions.IvP(button("Sine", () -> model.setShape(FrameOps.Shape.SINE)));
        drawOptions.IvP(button("Saw", () -> model.setShape(FrameOps.Shape.SAW)));
        drawOptions.IvP(button("Square", () -> model.setShape(FrameOps.Shape.SQUARE)));
        drawOptions.IvP(button("Triangle", () -> model.setShape(FrameOps.Shape.TRIANGLE)));
        drawOptions.ocs();
        harmonicsOptions = dXL.BBg(4);
        harmonicsOptions.unz(0.5f);
        harmonicsOptions.IvP(dwy.GwM("Drag across the bars to set each harmonic's level; their phases are kept. "
                + "With Snap, levels land on the grid's rows."));
        harmonicsOptions.ocs();
        harmonicsOptions.t_(false);
        dXL options = dXL.unz(0); // column: one of the two shows
        options.IvP(drawOptions);
        options.IvP(harmonicsOptions);
        root.IvP(doV.beI(options, 8, 8, 0, 0));

        wave = WaveCanvas.create(model);
        root.beI(doV.beI(wave, 8, 8, 0, 0), 1.0f);
        strip = FrameStrip.create(model);
        root.IvP(doV.beI(strip, 8, 8, 0, 0));

        // Frame and table commands.
        dXL frames = dXL.BBg(4);
        frames.unz(0.5f);
        frameLabel = dwy.GwM("");
        frames.IvP(frameLabel);
        frames.IvP(button("Duplicate Frame", () -> {
            if (!model.duplicateFrame()) setStatusText("A table holds at most " + EditorModel.MAX_FRAMES + " frames.");
        }));
        frames.IvP(button("Delete Frame", () -> {
            if (!model.deleteFrame()) setStatusText("A table needs at least one frame.");
        }));
        frames.ocs();
        frames.IvP(dwy.GwM("Size:"));
        for (int size : EditorModel.FRAME_SIZES) frames.IvP(button(String.valueOf(size), () -> model.setFrameSize(size)));
        frames.IvP(button("Normalize", model::normalizeTable));
        frames.IvP(button("Remove DC", model::removeDc));
        root.IvP(doV.beI(frames, 8, 8, 0, 0));

        // Key frames and morphing; processing the frame or the table.
        dXL morph = dXL.BBg(4);
        morph.unz(0.5f);
        morph.IvP(button("Key Frame", model::toggleKeyframe));
        morph.IvP(button("Morph", this::morph));
        morph.IvP(toggle("Spectral", spectral));
        morph.IvP(toggle("Crossfade", crossfade));
        morph.ocs();
        morph.IvP(button("Reverse", () -> model.process(EditorModel.Process.REVERSE, allFrames.getBoolValue())));
        morph.IvP(button("Invert", () -> model.process(EditorModel.Process.INVERT, allFrames.getBoolValue())));
        Amount smoothWidth = Amount.range("Width", EditorSettings.SMOOTH_MIN, EditorSettings.SMOOTH_MAX,
                EditorModel.SMOOTH_WIDTH).whole().width(92L)
                .onChange(EditorSettings::setSmoothWidth);
        smoothWidth.set(EditorSettings.smoothWidth());
        morph.IvP(button("Smooth", () -> model.process(EditorModel.Process.SMOOTH, allFrames.getBoolValue(),
                smoothWidth.value())));
        morph.IvP(smoothWidth);
        morph.IvP(dAW.beI("All Frames", allFrames));
        root.IvP(doV.beI(morph, 8, 8, 0, 0));

        // A pending question (overwrite? discard?), hidden otherwise; rebuilt for each question.

        // The name, saving and applying.
        dXL save = dXL.BBg(6);
        save.unz(0.5f);
        save.IvP(dwy.GwM("Name:"));
        edN nameField = edN.beI(new eem(nameValue));
        nameField.a_(new cjx(260L)); // width
        nameField.Gef(new cjx(18L)); // height: one line (the editor is multi-line and would take any height)
        save.IvP(fieldBox(nameField));
        save.IvP(button("Save", session::save));
        save.IvP(button("Save as New Name", session::saveAsNewName));
        save.IvP(button("Apply to Device", session::apply));
        save.ocs();
        root.IvP(doV.beI(save, 8, 8, 0, 2));
        statusLabel = dwy.LYs("");
        dXL status = dXL.BBg(0);
        status.unz(0.5f);
        status.beI(statusLabel, 1.0f);
        root.IvP(doV.beI(bar(status, STATUS_FILL), 8, 8, 2, 8));

        freehand.addListener(e -> chooseTool(WaveCanvas.Tool.FREEHAND));
        line.addListener(e -> chooseTool(WaveCanvas.Tool.LINE));
        wave.snap = snap.getBoolValue();
        wave.gridX = EditorSettings.gridX();
        wave.gridY = EditorSettings.gridY();
        gridX.set(wave.gridX);
        gridY.set(wave.gridY);
        snap.addListener(e -> {
            wave.snap = snap.getBoolValue();
            EditorSettings.setSnap(wave.snap);
        });
        gridX.onChange(v -> {
            wave.gridX = (int) v;
            EditorSettings.setGridX(wave.gridX);
            wave.repaint();
        });
        gridY.onChange(v -> {
            wave.gridY = (int) v;
            EditorSettings.setGridY(wave.gridY);
            wave.repaint();
        });
        drawTab.addListener(e -> chooseDisplay(WaveCanvas.Display.WAVE));
        harmonicsTab.addListener(e -> chooseDisplay(WaveCanvas.Display.HARMONICS));
        spectral.addListener(e -> chooseMorph(Morph.Mode.SPECTRAL));
        crossfade.addListener(e -> chooseMorph(Morph.Mode.CROSSFADE));
        nameValue.addListener(e -> {
            if (settingName) return;
            EditorSession.run("renaming", () -> {
                String typed = nameValue.f_() == null ? "" : nameValue.f_().trim();
                if (!typed.isEmpty()) shownName = typed; // before setName refreshes: the field is already right
                model.setName(typed);
            });
        });
    }

    boolean shown() {
        try {
            return context.shown();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Puts the session's state on screen. */
    void refresh() {
        String from = model.sourceReadOnly() ? "   (Bitwig's own table: saving makes a copy)" : "";
        double peak = model.peak();
        String loud = peak > 1.0005 ? String.format(java.util.Locale.ROOT, "   ·   peak %.2f, over full scale", peak) : "";
        title.dvk(model.name() + (model.dirty() ? " *" : "") + "   ·   " + model.table().frameCount() + " frames × "
                + model.table().frameSize() + " samples" + from + loud);
        targetLabel.dvk(session.targetText());
        EditorSession.Link link = session.link();
        if (link != shownLink) {
            shownLink = link;
            targetFrame.unz(link == EditorSession.Link.LINKED ? LINK_OK : link == EditorSession.Link.REMOVED
                    ? LINK_GONE : LINK_NONE);
        }
        nextTarget.t_(session.hasSeveralTargets());
        frameLabel.dvk("Frame " + (model.selected() + 1) + " of " + model.table().frameCount()
                + (model.isKeyframe(model.selected()) ? " (key)" : "") + "  ");
        showMorphMode(model.morphMode()); // a table opened with its sidecar brings its own
        // Only when the name changes in the model (a table opened, saved under a new name), never while typing:
        // a field cleared to retype a name must stay empty.
        if (!model.name().equals(shownName)) {
            shownName = model.name();
            settingName = true;
            try {
                nameValue.setValue(model.name());
            } finally {
                settingName = false;
            }
        }
        showPrompt(session.prompt());
        statusLabel.dvk(session.status());
        wave.repaint();
        strip.repaint();
    }

    private void showPrompt(EditorSession.Prompt p) {
        if (p == shownPrompt) return;
        shownPrompt = p;
        promptRow.PBq(); // remove the old question's widgets
        if (p != null) {
            promptRow.IvP(dwy.LYs(p.text()));
            for (int i = 0; i < p.labels().size(); i++) {
                int index = i;
                promptRow.IvP(button(p.labels().get(i), () -> session.answer(index)));
            }
            promptRow.ocs();
        }
        promptBand.t_(p != null);
    }

    private void setStatusText(String s) {
        statusLabel.dvk(s);
    }

    private void chooseTool(WaveCanvas.Tool tool) {
        if (settingTools) return;
        settingTools = true;
        try {
            // A radio pair: the clicked one on, the other off (clicking the lit one keeps it lit).
            freehand.setBoolValue(tool == WaveCanvas.Tool.FREEHAND);
            line.setBoolValue(tool == WaveCanvas.Tool.LINE);
            wave.tool = tool;
        } finally {
            settingTools = false;
        }
    }

    private void chooseDisplay(WaveCanvas.Display d) {
        if (settingTools) return;
        settingTools = true;
        try {
            drawTab.setBoolValue(d == WaveCanvas.Display.WAVE);
            harmonicsTab.setBoolValue(d == WaveCanvas.Display.HARMONICS);
            drawOptions.t_(d == WaveCanvas.Display.WAVE);
            harmonicsOptions.t_(d == WaveCanvas.Display.HARMONICS);
            wave.display = d;
            wave.repaint();
        } finally {
            settingTools = false;
        }
    }

    private void chooseMorph(Morph.Mode mode) {
        if (settingTools) return;
        showMorphMode(mode);
        EditorSession.run("choosing the morph", () -> model.setMorphMode(mode));
    }

    private void showMorphMode(Morph.Mode mode) {
        if (settingTools) return;
        settingTools = true;
        try {
            if (spectral.getBoolValue() != (mode == Morph.Mode.SPECTRAL)) spectral.setBoolValue(mode == Morph.Mode.SPECTRAL);
            if (crossfade.getBoolValue() != (mode == Morph.Mode.CROSSFADE)) crossfade.setBoolValue(mode == Morph.Mode.CROSSFADE);
        } finally {
            settingTools = false;
        }
    }

    private void morph() {
        int keys = model.keyframes().size();
        if (!model.morph()) {
            session.setStatus("Mark a key frame or two first (Key Frame), then Morph fills the frames between them.");
            return;
        }
        session.setStatus("Filled the frames between " + keys + " key frame" + (keys == 1 ? "" : "s") + " ("
                + (model.morphMode() == Morph.Mode.SPECTRAL ? "spectral" : "crossfade") + ").");
    }

    private static final egG LINK_OK = egG.beI("wavetable_editor_link_ok", new SZB(0.12f, 0.27f, 0.20f));
    private static final egG LINK_GONE = egG.beI("wavetable_editor_link_gone", new SZB(0.42f, 0.12f, 0.10f));
    private static final egG LINK_NONE = egG.beI("wavetable_editor_link_none", new SZB(0.32f, 0.25f, 0.08f));
    private static final egG PROMPT_FILL = egG.beI("wavetable_editor_prompt", new SZB(0.62f, 0.40f, 0.06f));
    private static final egG STATUS_FILL = egG.beI("wavetable_editor_status", new SZB(0.17f, 0.18f, 0.22f));
    private dXL targetFrame;

    /** A full-width band with a background and padding around {@code content}. */
    private dXL bar(dXL content, egG colour) {
        dXL band = dXL.BBg(0);
        band.unz(0.5f);
        band.unz(colour); // background
        band.beI(doV.beI(content, 8, 8, 4, 4), 1.0f);
        if (content == targetBar) targetFrame = band;
        return band;
    }

    private static final egG FIELD_BORDER = egG.beI("wavetable_editor_field_border", new SZB(0.36f, 0.36f, 0.39f));
    private static final egG FIELD_FILL = egG.beI("wavetable_editor_field_fill", new SZB(0.11f, 0.11f, 0.12f));

    /**
     * Bitwig's text editor draws no frame of its own: a 1-unit border and a dark inset with padding, as Bitwig's
     * own fields look, so it reads as somewhere to type.
     */
    private static dXL fieldBox(edN field) {
        dXL fill = dXL.BBg(0);
        fill.unz(0.5f);
        fill.unz(FIELD_FILL); // background
        fill.IvP(doV.beI(field, 5, 5, 2, 2));
        dXL border = dXL.BBg(0);
        border.unz(FIELD_BORDER);
        border.IvP(doV.beI(fill, 1, 1, 1, 1));
        return border;
    }

    private static dBC toggle(String label, CNg prop) {
        dBC b = dBC.beI(prop);
        b.BBg(label);
        b.a_(new cjx(width(label)));
        return b;
    }

    /** A button's width from its label (layout units): buttons otherwise share out the whole row. */
    private static long width(String label) {
        return Math.max(48L, 7L * label.length() + 24L);
    }

    /** Bitwig's push button; the action is logged instead of thrown into Bitwig's event loop. */
    private static dBz button(String label, Runnable run) {
        dBz b = dBz.beI(label, () -> EditorSession.run(label, run));
        b.a_(new cjx(width(label)));
        return b;
    }
}
