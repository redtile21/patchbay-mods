package dev.redtile21.wigtable.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.CNg; // an observable boolean (a toggle's or checkbox's state)
import bitwig.obf.dAW; // a checkbox
import bitwig.obf.dBC; // a toggle button
import bitwig.obf.dBz; // a push button: label + action
import bitwig.obf.cjx; // a fixed size, in layout units
import bitwig.obf.dXL; // a row or column of widgets
import bitwig.obf.doV; // padding around a widget
import bitwig.obf.dwF; // a widget
import bitwig.obf.dwy; // a label
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.edN; // a text field
import bitwig.obf.egG; // a named colour (a widget background)
import bitwig.obf.eem; // binds a text field to a text value
import bitwig.obf.xEo; // a text value of our own
import bml.panels.ViewContext;
import dev.redtile21.wigtable.core.Curve;
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.Grid;
import dev.redtile21.wigtable.core.Modifier;
import dev.redtile21.wigtable.core.Morph;
import dev.redtile21.wigtable.core.Steps;
import dev.redtile21.wigtable.core.Transform;
import dev.redtile21.wigtable.core.Waveform;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The WigTable panel: what it edits and applies to, a question row when one is pending, the tool tabs (Draw,
 * Steps, Curve, Harmonics) with the grid and Snap beside them and the current tab's options under them, frame shapes and modifiers
 * (two dropdowns, and while one is open its amounts, scope, Done and Revert), the waveform (or its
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
    private final Table3D table3d;
    private final Caption toolsCaption;
    private final Dropdown sizeChoice;
    private final ApplyButton applyButton;
    private final CNg show3d = new CNg(EditorSettings.show3d());
    private final dwy frameLabel;
    private final dXL promptRow;
    private dXL promptBand;
    private EditorSession.Prompt shownPrompt;
    private final dwy statusLabel;
    private final xEo nameValue = new xEo("");
    private final CNg freehand = new CNg(true);
    private final CNg line = new CNg(false);
    private final CNg shapeTool = new CNg(false);
    private Waveform paintShape = Waveform.SINE;
    private final CNg snap = new CNg(EditorSettings.snap());
    private final CNg drawTab = new CNg(true);
    private final CNg stepsTab = new CNg(false);
    private final CNg curveTab = new CNg(false);
    private final CNg curveLoop = new CNg(true);
    private final CNg curveEditMode = new CNg(true);
    private final CNg curvePaintMode = new CNg(false);
    private Curve.Preset paintPreset = Curve.Preset.TRIANGLE;
    private boolean settingLoop;
    private final CNg harmonicsTab = new CNg(false);
    private final CNg audioTable = new CNg(true);
    private final CNg lfoTable = new CNg(false);
    private final dwy harmonicsHint;
    private final dXL drawOptions;
    private final dXL harmonicsOptions;
    private final dXL stepsOptions;
    private final dXL curveOptions;
    private final Dropdown curvePreset;
    private final Amount stepCount;
    private final Amount stepGlide;
    private final Amount stepCurve;
    private final Amount stepEdge;
    /** While the Steps amount is dragged: the steps it started from (so fewer, then more, steps lose nothing). */
    private Steps countBase;
    private Steps countShown;
    private long randomSeed = 1;

    // Frame shapes and modifiers: a dropdown of each, their groups as headings (null entries).
    private final List<Transform> shapeMenu = menu(true);
    private final List<Transform> modifierMenu = menu(false);
    private final Dropdown shapeChoice;
    private final Dropdown modifierChoice;
    private final dXL modifierRow;
    private final dwy modifierTitle;
    private final dXL startAmounts;
    private final dXL endAmounts;
    private final CNg scopeFrame = new CNg(true);
    private final CNg scopeAll = new CNg(false);
    private final CNg scopeSweep = new CNg(false);
    private final CNg fromThisFrame = new CNg(false);
    private Amount frameCount;
    private final CNg stretchFrames = new CNg(false);
    /** The Frames control is being dragged: refresh leaves it alone until it is let go. */
    private boolean countPending;
    private Transform open;
    private Amount[] starts = new Amount[0];
    private Amount[] ends = new Amount[0];
    private EditorModel.Scope scope = EditorModel.Scope.FRAME;
    /** A preview of {@link #open} is showing (so its ending elsewhere closes the row). */
    private boolean previewShown;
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
            WigTableMod.log("building the editor panel failed", t);
            return dwy.GwM("WigTable failed to start; see the Patchbay log.");
        }
    }

    private EditorView(ViewContext context) {
        this.context = context;
        root = dXL.unz(0); // column
        root.unz(PANEL_FILL); // background

        // ----- header: the table, Audio/LFO, where Apply goes, Undo/Redo and the frame size -----
        dXL header = dXL.BBg(10); // row
        header.unz(0.5f);
        dXL names = dXL.unz(0);
        names.IvP(dwy.LYs("WigTable"));
        title = dwy.GwM("");
        names.IvP(title);
        header.IvP(names);
        header.ocs();
        header.IvP(segment(toggle("Audio", audioTable), toggle("LFO", lfoTable)));
        targetBar = dXL.BBg(8);
        targetBar.unz(0.5f);
        targetLabel = dwy.LYs("");
        targetBar.IvP(targetLabel);
        nextTarget = button("Next Wavetable", session::nextTarget);
        targetBar.IvP(nextTarget);
        header.IvP(bar(targetBar, LINK_NONE));
        header.ocs();
        header.IvP(button("Undo", model::undo));
        header.IvP(button("Redo", model::redo));
        header.IvP(dwy.GwM("Size:"));
        String[] sizeLabels = new String[EditorModel.FRAME_SIZES.length];
        for (int i = 0; i < sizeLabels.length; i++) sizeLabels[i] = String.valueOf(EditorModel.FRAME_SIZES[i]);
        sizeChoice = new Dropdown(sizeLabels, new boolean[sizeLabels.length], "Size", 80L, this::sizeIndex,
                i -> model.setFrameSize(EditorModel.FRAME_SIZES[i]));
        header.IvP(sizeChoice.widget());
        root.IvP(bar(header, HEADER_FILL));

        // A pending question (discard unsaved changes? overwrite?), on a bright band under the header; hidden otherwise.
        promptRow = dXL.BBg(6);
        promptRow.unz(0.5f);
        promptBand = bar(promptRow, PROMPT_FILL);
        promptBand.t_(false); // until a question comes
        root.IvP(doV.beI(promptBand, 8, 8, 6, 0));

        // ----- toolbar: edit mode, the tab's tools, grid and snap, shapes and modifiers -----
        dXL toolbar = dXL.BBg(6); // row
        toolbar.IvP(card(Caption.create("EDIT MODE"), segment(toggle("Draw", drawTab), toggle("Steps", stepsTab),
                toggle("Curve", curveTab), toggle("Harmonics", harmonicsTab))));

        drawOptions = dXL.BBg(4);
        drawOptions.unz(0.5f);
        drawOptions.IvP(segment(toggle("Freehand", freehand), toggle("Line", line), toggle("Shape Paint", shapeTool)));
        String[] paintLabels = new String[Waveform.values().length];
        for (int i = 0; i < paintLabels.length; i++) paintLabels[i] = Waveform.values()[i].label;
        Dropdown paintChoice = new Dropdown(paintLabels, new boolean[paintLabels.length], "Shape to paint", 130L,
                this::paintShapeIndex, this::choosePaintShape);
        drawOptions.IvP(paintChoice.widget());
        drawOptions.IvP(dwy.GwM("  Mode:"));
        String[] modeLabels = new String[EditorModel.DrawMode.values().length];
        for (int i = 0; i < modeLabels.length; i++) modeLabels[i] = EditorModel.DrawMode.values()[i].label;
        drawOptions.IvP(new Dropdown(modeLabels, new boolean[modeLabels.length], "Replace", 110L,
                () -> model.drawMode().ordinal(), this::chooseDrawMode).widget());
        drawOptions.IvP(Amount.range("Brush", 0, 0.125, 0).width(110L)
                .format(v -> v <= 0 ? "1 smp" : Math.round(v * 1000) / 10.0 + " %")
                .onChange(model::setBrush));
        harmonicsOptions = dXL.BBg(4);
        harmonicsOptions.unz(0.5f);
        harmonicsHint = dwy.GwM("");
        harmonicsOptions.IvP(harmonicsHint);
        harmonicsOptions.t_(false);
        stepCount = Amount.range("Steps", Steps.MIN, Steps.MAX, 8).whole().width(96L)
                .onChange(v -> stepsAmount("count", st -> {
                    if (countBase == null || st != countShown) countBase = st;
                    return countBase.withCount((int) v);
                }))
                .onRelease(() -> countBase = null);
        stepGlide = Amount.range("Glide", 0, 1, 0).width(104L)
                .format(v -> Math.round(v * 100) + " %")
                .onChange(v -> stepsAmount("glide", st -> st.withGlide(v)));
        stepCurve = Amount.range("Curve", -1, 1, 0).width(104L)
                .format(v -> String.format(java.util.Locale.ROOT, "%+.2f", v))
                .onChange(v -> stepsAmount("curve", st -> st.withCurve(v)));
        stepEdge = Amount.range("Edge", 0, Steps.MAX_EDGE, 0).whole().width(96L)
                .format(v -> (int) Math.round(v) + " smp")
                .onChange(v -> stepsAmount("edge", st -> st.withEdge((int) Math.round(v))));
        stepsOptions = dXL.unz(4); // column: amounts, then commands
        stepsOptions.IvP(row(stepCount, stepGlide, stepCurve, stepEdge));
        stepsOptions.IvP(row(button("From Frame", this::stepsFromFrame),
                button("Shift Left", () -> stepsCommand("Shifted the steps left", st -> st.shifted(-1))),
                button("Shift Right", () -> stepsCommand("Shifted the steps right", st -> st.shifted(1))),
                button("Reverse", () -> stepsCommand("Reversed the steps", Steps::reversed)),
                button("Invert", () -> stepsCommand("Turned the steps upside down", Steps::inverted)),
                button("Randomize", this::randomizeSteps)));
        stepsOptions.t_(false);
        String[] presetLabels = new String[Curve.Preset.values().length];
        for (int i = 0; i < presetLabels.length; i++) presetLabels[i] = Curve.Preset.values()[i].label;
        curvePreset = new Dropdown(presetLabels, new boolean[presetLabels.length], "Preset curve", 130L,
                this::paintPresetIndex, i -> choosePreset(Curve.Preset.values()[i]));
        curveOptions = dXL.unz(4); // column: modes and presets, then commands
        curveOptions.IvP(row(segment(toggle("Edit Points", curveEditMode), toggle("Paint", curvePaintMode)),
                curvePreset.widget(), button("Fill Frame", this::fillFrame)));
        curveOptions.IvP(row(dAW.beI("Loop (ends level)", curveLoop), button("From Frame", this::curveFromFrame),
                button("Delete Points", this::deletePoints), button("Straighten", this::straighten)));
        curveOptions.t_(false);
        curveEditMode.addListener(e -> chooseCurveMode(false));
        curvePaintMode.addListener(e -> chooseCurveMode(true));
        curveLoop.addListener(e -> {
            if (!settingLoop) EditorSession.run("curve loop", this::setLoop);
        });
        dXL options = dXL.unz(0); // column: one of the four shows
        options.IvP(drawOptions);
        options.IvP(stepsOptions);
        options.IvP(curveOptions);
        options.IvP(harmonicsOptions);
        toolsCaption = Caption.create("DRAW TOOLS");
        toolbar.beI(card(toolsCaption, options), 1.0f);

        Amount gridX = Amount.choice("Grid X", Grid.X_DIVISIONS, Grid.DEFAULT_X).width(92L);
        Amount gridY = Amount.choice("Grid Y", Grid.Y_DIVISIONS, Grid.DEFAULT_Y).width(92L);
        shapeChoice = dropdown(shapeMenu, "Choose a shape");
        modifierChoice = dropdown(modifierMenu, "Choose a modifier");
        toolbar.IvP(card(Caption.create("WAVEFORM GENERATOR"), row(dwy.GwM("Shape:"), shapeChoice.widget(),
                dwy.GwM("  Modify:"), modifierChoice.widget())));

        toolbar.IvP(card(Caption.create("GRID & SNAP"), row(dAW.beI("Snap", snap), gridX, gridY,
                dAW.beI("3D", show3d))));
        root.IvP(doV.beI(toolbar, 8, 8, 6, 0));

        // The open shape's or modifier's amounts, scope, Done and Revert, on a blue band; hidden otherwise.
        modifierRow = dXL.BBg(6);
        modifierRow.unz(0.5f);
        modifierTitle = dwy.LYs("");
        modifierRow.IvP(modifierTitle);
        startAmounts = dXL.BBg(4);
        startAmounts.unz(0.5f);
        modifierRow.IvP(startAmounts);
        modifierRow.IvP(dwy.GwM("  "));
        modifierRow.IvP(segment(toggle("Frame", scopeFrame), toggle("All Frames", scopeAll), toggle("Sweep", scopeSweep)));
        endAmounts = dXL.BBg(4);
        endAmounts.unz(0.5f);
        modifierRow.IvP(endAmounts);
        endAmounts.t_(false);
        modifierRow.IvP(dAW.beI("From This Frame", fromThisFrame));
        modifierRow.ocs();
        modifierRow.IvP(button("Done", this::applyModifier));
        modifierRow.IvP(button("Revert", this::cancelModifier));
        dXL modifierBand = bar(modifierRow, MODIFY_FILL);
        modifierBand.t_(false);
        root.IvP(doV.beI(modifierBand, 8, 8, 6, 0));
        this.modifierBand = modifierBand;
        scopeFrame.addListener(e -> chooseScope(EditorModel.Scope.FRAME));
        scopeAll.addListener(e -> chooseScope(EditorModel.Scope.ALL));
        scopeSweep.addListener(e -> chooseScope(EditorModel.Scope.SWEEP));
        fromThisFrame.addListener(e -> EditorSession.run("from this frame", this::previewModifier));

        // ----- workspace: the frame, with the whole table in 3D to its right -----
        wave = WaveCanvas.create(model);
        table3d = Table3D.create(model);
        table3d.t_(show3d.getBoolValue());
        dXL views = dXL.BBg(6); // row: the frame takes the width, the 3D view keeps its own on the right
        views.beI(wave, 1.0f);
        views.IvP(table3d);
        root.beI(doV.beI(views, 8, 8, 6, 0), 1.0f);

        // ----- timeline: the frames, and frame commands -----
        frameLabel = dwy.GwM("");
        frameCount = Amount.range("Frames", 1, EditorModel.MAX_FRAMES, 16).whole().width(110L)
                .onChange(v -> countPending = true)
                .onRelease(this::setFrameCount);
        dXL timelineHead = row(Caption.create("FRAME TIMELINE"), button("◀", () -> stepFrame(-1)), frameLabel,
                button("▶", () -> stepFrame(1)));
        timelineHead.ocs();
        timelineHead.IvP(button("Duplicate", () -> frameCommand(EditorKeys.Command.DUPLICATE)));
        timelineHead.IvP(button("Delete", () -> frameCommand(EditorKeys.Command.DELETE)));
        timelineHead.IvP(segment(button("Move Left", () -> frameCommand(EditorKeys.Command.MOVE_LEFT)),
                button("Move Right", () -> frameCommand(EditorKeys.Command.MOVE_RIGHT))));
        timelineHead.IvP(button("Insert Blank", () -> frameCommand(EditorKeys.Command.INSERT_BLANK)));
        timelineHead.IvP(button("Insert Between", () -> frameCommand(EditorKeys.Command.INSERT_BETWEEN)));
        timelineHead.IvP(button("Copy", () -> frameCommand(EditorKeys.Command.COPY)));
        timelineHead.IvP(button("Paste", () -> frameCommand(EditorKeys.Command.PASTE)));
        timelineHead.IvP(frameCount);
        timelineHead.IvP(dAW.beI("Stretch", stretchFrames));
        strip = FrameStrip.create(model);
        dXL timeline = dXL.unz(6); // column
        timeline.IvP(timelineHead);
        timeline.IvP(strip);
        root.IvP(doV.beI(card(null, timeline), 8, 8, 6, 0));

        // ----- dock: key frames and morphing, processing, saving and applying -----
        dXL dock = dXL.BBg(6); // row
        dock.IvP(card(Caption.create("KEYFRAMES & MORPHING"), row(button("Key Frame", this::toggleKeyframe),
                dwy.GwM("Mode:"), segment(toggle("Spectral", spectral), toggle("Crossfade", crossfade)),
                button("Morph Between Keys", this::morph))));
        Amount smoothWidth = Amount.range("Width", EditorSettings.SMOOTH_MIN, EditorSettings.SMOOTH_MAX,
                EditorModel.SMOOTH_WIDTH).whole().width(92L)
                .onChange(EditorSettings::setSmoothWidth);
        smoothWidth.set(EditorSettings.smoothWidth());
        dock.beI(card(Caption.create("PROCESSING"), row(
                button("Reverse", () -> model.process(EditorModel.Process.REVERSE, allFrames.getBoolValue())),
                button("Invert", () -> model.process(EditorModel.Process.INVERT, allFrames.getBoolValue())),
                button("Normalize", model::normalizeTable),
                button("Remove DC", model::removeDc),
                button("Smooth", () -> model.process(EditorModel.Process.SMOOTH, allFrames.getBoolValue(),
                        smoothWidth.value())),
                smoothWidth,
                dAW.beI("All Frames", allFrames))), 1.0f);
        edN nameField = edN.beI(new eem(nameValue));
        nameField.a_(new cjx(200L)); // width
        nameField.Gef(new cjx(18L)); // height: one line (the editor is multi-line and would take any height)
        applyButton = ApplyButton.create(session::apply, session::applySubtitle,
                () -> session.link() == EditorSession.Link.LINKED);
        dock.IvP(card(Caption.create("SAVE & DEVICE ACTION"), row(dwy.GwM("Name:"), fieldBox(nameField),
                button("Save", session::save), button("Save as New", session::saveAsNewName), applyButton)));
        root.IvP(doV.beI(dock, 8, 8, 6, 0));

        // ----- footer: what just happened, and the main keys -----
        statusLabel = dwy.LYs("");
        dXL status = dXL.BBg(8);
        status.unz(0.5f);
        status.IvP(statusLabel);
        status.ocs(); // a flexible gap: the bar spans the panel, the keys sit at its right end
        String cmd = Platform.cmd();
        status.IvP(dwy.GwM(cmd + "+Z: Undo  ·  " + cmd + "+D: Duplicate  ·  1-4: Tabs"));
        root.IvP(dwy.GwM(" ")); // a little space above the footer
        root.IvP(bar(status, STATUS_FILL));

        freehand.addListener(e -> chooseTool(WaveCanvas.Tool.FREEHAND));
        line.addListener(e -> chooseTool(WaveCanvas.Tool.LINE));
        shapeTool.addListener(e -> chooseTool(WaveCanvas.Tool.SHAPE));
        wave.paintWith = paintShape;
        wave.snap = snap.getBoolValue();
        wave.gridX = EditorSettings.gridX();
        wave.gridY = EditorSettings.gridY();
        gridX.set(wave.gridX);
        gridY.set(wave.gridY);
        stepCount.set(Math.max(Steps.MIN, Math.min(Steps.MAX, wave.gridX))); // new steps follow the grid
        wave.stepCount = (int) stepCount.value();
        wave.stepNews = session::setStatus;
        show3d.addListener(e -> {
            table3d.t_(show3d.getBoolValue());
            EditorSettings.setShow3d(show3d.getBoolValue());
        });
        snap.addListener(e -> {
            wave.snap = snap.getBoolValue();
            EditorSettings.setSnap(wave.snap);
        });
        gridX.onChange(v -> {
            wave.gridX = (int) v;
            EditorSettings.setGridX(wave.gridX);
            if (model.selectedSteps() == null) { // the next steps take the grid's columns
                stepCount.set(Math.max(Steps.MIN, Math.min(Steps.MAX, wave.gridX)));
                wave.stepCount = (int) stepCount.value();
            }
            wave.repaint();
        });
        gridY.onChange(v -> {
            wave.gridY = (int) v;
            EditorSettings.setGridY(wave.gridY);
            wave.repaint();
        });
        drawTab.addListener(e -> chooseDisplay(WaveCanvas.Display.WAVE));
        stepsTab.addListener(e -> chooseDisplay(WaveCanvas.Display.STEPS));
        curveTab.addListener(e -> chooseDisplay(WaveCanvas.Display.CURVE));
        harmonicsTab.addListener(e -> chooseDisplay(WaveCanvas.Display.HARMONICS));
        audioTable.addListener(e -> chooseTableMode(EditorModel.TableMode.AUDIO));
        lfoTable.addListener(e -> chooseTableMode(EditorModel.TableMode.LFO));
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
        showTableMode(model.tableMode());
        wave.lfo = model.lfo();
        harmonicsHint.dvk(model.lfo()
                ? "LFO table: the bars are the shape's harmonics. Steps and sharp corners need hundreds of them, so "
                        + "draw those in Steps or Draw; use this for smooth shapes."
                : "Drag across the bars to set each harmonic's level; their phases are kept. With Snap, levels land "
                        + "on the grid's rows.");
        String from = model.sourceReadOnly() ? "   (Bitwig's own table: saving makes a copy)" : "";
        double peak = model.peak();
        String loud = peak > 1.0005 ? String.format(java.util.Locale.ROOT, "   ·   peak %.2f, over full scale", peak) : "";
        title.dvk(model.name() + (model.dirty() ? " *" : "") + "  ·  " + model.table().frameCount() + " frames × "
                + model.table().frameSize() + " samples" + (model.lfo() ? "   ·   LFO table (0..1)" : "") + from + loud);
        targetLabel.dvk(session.pillText());
        sizeChoice.changed();
        applyButton.repaint();
        EditorSession.Link link = session.link();
        if (link != shownLink) {
            shownLink = link;
            targetFrame.unz(link == EditorSession.Link.LINKED ? LINK_OK : link == EditorSession.Link.REMOVED
                    ? LINK_GONE : LINK_NONE);
        }
        nextTarget.t_(session.hasSeveralTargets());
        if (!countPending) frameCount.set(model.table().frameCount());
        frameLabel.dvk((model.hasRange() ? "Frames " + (model.rangeStart() + 1) + "-" + (model.rangeEnd() + 1)
                : "Frame " + (model.selected() + 1)) + " of " + model.table().frameCount()
                + (!model.hasRange() && model.isKeyframe(model.selected()) ? " (key)" : "") + "  ");
        showMorphMode(model.morphMode()); // a table opened with its sidecar brings its own
        showSteps();
        showCurve();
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
        if (previewShown && !model.previewing()) { // another edit applied it, or Undo dropped it
            previewShown = false;
            closeModifier();
        }
        showPrompt(session.prompt());
        statusLabel.dvk(session.status());
        wave.repaint();
        strip.repaint();
        table3d.repaint();
    }

    // ----- frame modifiers -----

    private dXL modifierBand;

    /** Shapes (or modifiers) in their groups' order, each group after a heading (a null entry). */
    private static List<Transform> menu(boolean shapes) {
        List<Transform> list = new ArrayList<>();
        if (shapes) {
            for (Waveform.Category c : Waveform.Category.values()) {
                list.add(null);
                for (Waveform w : Waveform.values()) if (w.category == c) list.add(w);
            }
        } else {
            for (Modifier.Category c : Modifier.Category.values()) {
                list.add(null);
                for (Modifier m : Modifier.values()) if (m.category == c) list.add(m);
            }
        }
        return list;
    }

    /** A dropdown of {@code items}; it shows the open one when it is in the list, else {@code placeholder}. */
    private Dropdown dropdown(List<Transform> items, String placeholder) {
        String[] labels = new String[items.size()];
        boolean[] heading = new boolean[items.size()];
        Iterator<Waveform.Category> shapeGroups = List.of(Waveform.Category.values()).iterator();
        Iterator<Modifier.Category> modifierGroups = List.of(Modifier.Category.values()).iterator();
        for (int i = 0; i < labels.length; i++) {
            Transform t = items.get(i);
            heading[i] = t == null;
            if (t != null) {
                labels[i] = "    " + t.label();
            } else {
                boolean shapes = i + 1 < items.size() && items.get(i + 1) instanceof Waveform;
                labels[i] = "— " + (shapes ? shapeGroups.next().label : modifierGroups.next().label) + " —";
            }
        }
        return new Dropdown(labels, heading, placeholder, 170L, () -> items.indexOf(open),
                i -> openModifier(items.get(i)));
    }

    /**
     * Opens {@code m}'s row at its default amounts; one still previewing is applied first. A shape (or a modifier with
     * no amount) shows at once.
     */
    private void openModifier(Transform m) {
        previewShown = false;
        model.applyPreview(); // the last one is kept
        open = m;
        modifierTitle.dvk(m.label() + ":");
        shapeChoice.changed();
        modifierChoice.changed();
        startAmounts.PBq();
        endAmounts.PBq();
        Transform.Param[] ps = m.params();
        starts = new Amount[ps.length];
        ends = new Amount[ps.length];
        if (ps.length > 0) endAmounts.IvP(dwy.GwM("to"));
        for (int i = 0; i < ps.length; i++) {
            starts[i] = amountFor(ps[i], ps[i].name());
            ends[i] = amountFor(ps[i], ps[i].name());
            startAmounts.IvP(starts[i]);
            endAmounts.IvP(ends[i]);
        }
        if (ps.length == 0) startAmounts.IvP(dwy.GwM("(no amount)"));
        modifierBand.t_(true);
        if (m.showsAtOnce()) previewModifier();
        session.setStatus(m.label() + (m instanceof Waveform ? " is on the frame; Mix blends from the frame to the shape."
                : ": set the amount and watch the frame.") + " Changes are kept as you go (Revert puts the table back"
                + " as it was); Sweep moves the amounts from the first frame to the last.");
    }

    private Amount amountFor(Transform.Param p, String name) {
        Amount a = Amount.range(name, p.min(), p.max(), p.reset()).width(140L);
        if (p.whole()) a.whole();
        a.format(p.format());
        a.onChange(v -> previewModifier());
        return a;
    }

    private static double[] values(Amount[] amounts) {
        double[] v = new double[amounts.length];
        for (int i = 0; i < v.length; i++) v[i] = amounts[i].value();
        return v;
    }

    /** Shows the open modifier at its amounts, over the table as it was when the row opened. */
    private void previewModifier() {
        if (open == null) return;
        model.preview(open, values(starts), values(ends), scope, fromThisFrame.getBoolValue());
        previewShown = true;
    }

    private void chooseScope(EditorModel.Scope s) {
        if (settingTools) return;
        settingTools = true;
        try {
            scopeFrame.setBoolValue(s == EditorModel.Scope.FRAME);
            scopeAll.setBoolValue(s == EditorModel.Scope.ALL);
            scopeSweep.setBoolValue(s == EditorModel.Scope.SWEEP);
            endAmounts.t_(s == EditorModel.Scope.SWEEP);
        } finally {
            settingTools = false;
        }
        scope = s;
        EditorSession.run("choosing the scope", () -> {
            if (model.previewing() || open != null && open.showsAtOnce()) previewModifier();
        });
    }

    private void applyModifier() {
        if (open == null) return;
        Transform m = open;
        int count = model.table().frameCount();
        previewShown = false;
        boolean applied = model.applyPreview();
        closeModifier();
        session.setStatus(!applied ? m.label() + ": nothing changed (the amounts were at their defaults)."
                : "Kept " + m.label() + (scope == EditorModel.Scope.FRAME ? " to frame " + (model.selected() + 1)
                : scope == EditorModel.Scope.ALL ? " to every frame" : " as a sweep across " + count + " frames") + ".");
    }

    private void cancelModifier() {
        if (open == null) return;
        Transform m = open;
        previewShown = false;
        boolean reverted = model.previewing();
        model.cancelPreview();
        closeModifier();
        session.setStatus(reverted ? "Reverted: the table is as it was before " + m.label() + "." : "");
    }

    private void closeModifier() {
        open = null;
        modifierBand.t_(false);
        shapeChoice.changed();
        modifierChoice.changed();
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

    private void frameCommand(EditorKeys.Command c) {
        EditorKeys.frameCommand(c, model);
    }

    /** The previous or next frame (the timeline's arrows). */
    private void stepFrame(int by) {
        model.select(model.selected() + by);
    }

    private int sizeIndex() {
        int size = model.table().frameSize();
        for (int i = 0; i < EditorModel.FRAME_SIZES.length; i++) if (EditorModel.FRAME_SIZES[i] == size) return i;
        return -1;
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
            shapeTool.setBoolValue(tool == WaveCanvas.Tool.SHAPE);
            wave.tool = tool;
        } finally {
            settingTools = false;
        }
    }

    private void chooseDrawMode(int i) {
        EditorModel.DrawMode m = EditorModel.DrawMode.values()[i];
        model.setDrawMode(m);
        session.setStatus("Draw mode: " + m.label + switch (m) {
            case REPLACE -> " (the stroke sets the samples).";
            case ADD -> " (the stroke's height is added to the frame: above the middle raises it, below lowers it).";
            case MULTIPLY -> " (the frame is scaled by the stroke's height: the top keeps it, the middle silences it, "
                    + "the bottom flips it).";
            case LIFT -> " (the stroke only raises the frame where it is above it).";
            case LOWER -> " (the stroke only lowers the frame where it is below it).";
        } + " Freehand and Line use it; Brush softens the stroke's edges.");
    }

    /** Number keys 1-4: the tool tabs in order. */
    void pickTab(int i) {
        WaveCanvas.Display[] tabs = {WaveCanvas.Display.WAVE, WaveCanvas.Display.STEPS, WaveCanvas.Display.CURVE,
                WaveCanvas.Display.HARMONICS};
        if (i >= 0 && i < tabs.length) chooseDisplay(tabs[i]);
    }

    private int paintShapeIndex() {
        return paintShape.ordinal();
    }

    private void choosePaintShape(int i) {
        paintShape = Waveform.values()[i];
        wave.paintWith = paintShape;
        chooseTool(WaveCanvas.Tool.SHAPE);
        session.setStatus("Shape tool: " + paintShape.label + ". Drag across grid cells to paint one cycle in each (Grid X "
                + "sets the cells); drag up or down from where you press to set its height, or sideways for full height.");
    }

    private void chooseDisplay(WaveCanvas.Display d) {
        if (settingTools) return;
        settingTools = true;
        try {
            drawTab.setBoolValue(d == WaveCanvas.Display.WAVE);
            stepsTab.setBoolValue(d == WaveCanvas.Display.STEPS);
            curveTab.setBoolValue(d == WaveCanvas.Display.CURVE);
            harmonicsTab.setBoolValue(d == WaveCanvas.Display.HARMONICS);
            drawOptions.t_(d == WaveCanvas.Display.WAVE);
            stepsOptions.t_(d == WaveCanvas.Display.STEPS);
            curveOptions.t_(d == WaveCanvas.Display.CURVE);
            harmonicsOptions.t_(d == WaveCanvas.Display.HARMONICS);
            toolsCaption.set(d == WaveCanvas.Display.WAVE ? "DRAW TOOLS" : d == WaveCanvas.Display.STEPS
                    ? "STEP TOOLS" : d == WaveCanvas.Display.CURVE ? "CURVE TOOLS" : "HARMONICS");
            wave.display = d;
            wave.repaint();
        } finally {
            settingTools = false;
        }
        if (d == WaveCanvas.Display.CURVE) {
            session.setStatus(model.selectedCurve() != null ? CURVE_HELP
                    : "Press on the frame to make it a curve that follows what is drawn, or choose a preset to paint. "
                    + CURVE_HELP);
        }
        if (d == WaveCanvas.Display.STEPS) {
            Steps st = model.selectedSteps();
            session.setStatus(st != null ? "Frame " + (model.selected() + 1) + " is " + st.count() + " steps: drag "
                    + "across them to set levels (Snap puts them on the grid's rows; Grid Y 12 or 24 for semitones), "
                    + "" + Platform.alt() + "-click a step to turn its glide off or on."
                    : "Press on the frame to make it " + (int) stepCount.value() + " steps (quantized from what is "
                    + "drawn), or click From Frame; then drag to set levels. Drawing on it in Draw makes it plain "
                    + "samples again.");
        }
    }

    // ----- curves -----

    private static final String CURVE_HELP = "Double-click adds a point (or removes one); drag points to move them "
            + "(Shift: fine; Snap: on the grid); " + Platform.cmd() + "-click or drag a box to select several; drag a diamond up or down "
            + "to bend its segment, " + Platform.alt() + "-click it to hold; Delete removes the selected points.";

    /** Shows whether the selected curve loops. */
    private void showCurve() {
        Curve c = model.selectedCurve();
        if (c == null || c.loop() == curveLoop.getBoolValue()) return;
        settingLoop = true;
        try {
            curveLoop.setBoolValue(c.loop());
        } finally {
            settingLoop = false;
        }
    }

    private void setLoop() {
        Curve c = model.selectedCurve();
        boolean on = curveLoop.getBoolValue();
        if (c == null) {
            session.setStatus("Frame " + (model.selected() + 1) + " isn't a curve yet: press on it in Curve, choose a "
                    + "preset, or click From Frame.");
            return;
        }
        model.changeDrawn(null, c.withLoop(on));
        session.setStatus(on ? "Loop: the last point stays level with the first, so the cycle has no jump."
                : "Loop off: the first and last points move on their own (a jump where the cycle wraps).");
    }

    private int paintPresetIndex() {
        return paintPreset.ordinal();
    }

    /** Picks the preset to paint, and switches to Paint. */
    private void choosePreset(Curve.Preset preset) {
        paintPreset = preset;
        wave.paintPreset = preset;
        chooseCurveMode(true);
    }

    private void chooseCurveMode(boolean paint) {
        if (settingTools) return;
        settingTools = true;
        try {
            curveEditMode.setBoolValue(!paint);
            curvePaintMode.setBoolValue(paint);
        } finally {
            settingTools = false;
        }
        wave.curvePaint = paint;
        wave.picked.clear();
        session.setStatus(paint ? "Paint: drag across grid cells to paint " + paintPreset.label + " into them, one per "
                + "cell (Grid X sets the cells); drag up or down from where you press to set its height, or sideways "
                + "for the full height. The rest of the curve stays. Fill Frame puts it across the whole frame."
                : CURVE_HELP);
    }

    /** The preset across the whole frame. */
    private void fillFrame() {
        model.changeDrawn(null, paintPreset.curve());
        wave.picked.clear();
        session.setStatus("Frame " + (model.selected() + 1) + " is the " + paintPreset.label + " curve.");
    }

    private void curveFromFrame() {
        Steps st = model.selectedSteps();
        if (st != null) {
            Curve c = Curve.fromSteps(st);
            model.changeDrawn(null, c);
            wave.picked.clear();
            session.setStatus("Frame " + (model.selected() + 1) + " is now a curve with the same shape as its steps ("
                    + c.count() + " points).");
            return;
        }
        Curve fitted = Curve.fit(model.selectedFrame(), Curve.FIT_TOLERANCE, WaveCanvas.FIT_POINTS);
        model.changeDrawn(null, fitted);
        wave.picked.clear();
        session.setStatus("Frame " + (model.selected() + 1) + " is now a curve of " + fitted.count() + " points "
                + "following what was drawn.");
    }

    private void deletePoints() {
        int n = wave.picked.size();
        if (!wave.deletePicked()) {
            session.setStatus("Select points first (click one, " + Platform.cmd() + "-click more, or drag a box); the end points stay.");
            return;
        }
        session.setStatus("Removed " + n + " point" + (n == 1 ? "" : "s") + ".");
    }

    /** Every segment straight and curved (no bends, no holds). */
    private void straighten() {
        Curve c = model.selectedCurve();
        if (c == null) {
            session.setStatus("Frame " + (model.selected() + 1) + " isn't a curve yet.");
            return;
        }
        for (int j = 0; j < c.count() - 1; j++) c = c.withBend(j, 0).withHold(j, false);
        model.changeDrawn(null, c);
        session.setStatus("Every segment is a straight line now.");
    }

    // ----- steps -----

    /** Shows the selected frame's step settings, or keeps the panel's for the next frame made into steps. */
    private void showSteps() {
        Steps st = model.selectedSteps();
        if (st != null) {
            if (countBase == null) stepCount.set(st.count());
            stepGlide.set(st.glide());
            stepCurve.set(st.curve());
            stepEdge.set(st.edge());
        }
        wave.stepCount = (int) stepCount.value();
        wave.stepGlide = stepGlide.value();
        wave.stepCurve = stepCurve.value();
        wave.stepEdge = (int) Math.round(stepEdge.value());
    }

    /** A step amount moved: the frame's steps change with it (one Undo step per drag), or the next steps will. */
    private void stepsAmount(String kind, java.util.function.UnaryOperator<Steps> change) {
        EditorSession.run("changing the steps", () -> {
            Steps st = model.selectedSteps();
            if (st == null) {
                showSteps();
                session.setStatus("Frame " + (model.selected() + 1) + " isn't steps yet; the next frame you make into "
                        + "steps takes these settings.");
                return;
            }
            model.changeDrawn(kind, change.apply(st));
            if (kind.equals("count")) countShown = model.selectedSteps();
        });
    }

    private void stepsCommand(String done, java.util.function.UnaryOperator<Steps> change) {
        Steps st = model.selectedSteps();
        if (st == null) {
            session.setStatus("Frame " + (model.selected() + 1) + " isn't steps yet: press on it in Steps, or click "
                    + "From Frame.");
            return;
        }
        model.changeDrawn(null, change.apply(st));
        session.setStatus(done + ".");
    }

    /** Random levels from the next seed; with Snap, on the grid's rows. */
    private void randomizeSteps() {
        long seed = randomSeed;
        int rows = wave.snap ? wave.gridY : 0;
        stepsCommand("Random levels (seed " + seed + ")" + (rows > 0 ? ", on the grid's rows" : ""),
                st -> st.randomized(seed, rows));
        if (model.selectedSteps() != null) randomSeed++;
    }

    /** Quantizes what is drawn on the frame into steps (the Steps amount's count). */
    private void stepsFromFrame() {
        int count = (int) stepCount.value();
        model.changeDrawn(null, Steps.fromFrame(model.selectedFrame(), count, stepGlide.value(), stepCurve.value(),
                (int) Math.round(stepEdge.value())));
        session.setStatus("Frame " + (model.selected() + 1) + " is now " + count + " steps, each at the average of what "
                + "was drawn there.");
    }

    private void chooseTableMode(EditorModel.TableMode mode) {
        if (settingTools) return;
        showTableMode(mode);
        EditorSession.run("choosing the table mode", () -> {
            boolean was = model.lfo();
            model.setTableMode(mode);
            if (was == model.lfo()) return;
            session.setStatus(model.lfo()
                    ? "LFO table: the view runs 0..1 (bottom to top of the LFO's range), shapes are exact (sharp steps "
                            + "and corners), Size resamples in time, Normalize fills 0..1, Morph crossfades, and it saves "
                            + "as 32-bit float. The samples themselves are unchanged."
                    : "Audio table: the view runs -1..+1, shapes are band-limited (no aliasing), Size resamples by "
                            + "harmonics, Normalize peaks at 0.98. The samples themselves are unchanged.");
        });
    }

    private void showTableMode(EditorModel.TableMode mode) {
        if (settingTools) return;
        settingTools = true;
        try {
            boolean lfo = mode == EditorModel.TableMode.LFO;
            if (lfoTable.getBoolValue() != lfo) lfoTable.setBoolValue(lfo);
            if (audioTable.getBoolValue() == lfo) audioTable.setBoolValue(!lfo);
        } finally {
            settingTools = false;
        }
    }

    private void chooseMorph(Morph.Mode mode) {
        if (settingTools) return;
        showMorphMode(mode);
        EditorSession.run("choosing the morph", () -> {
            model.setMorphMode(mode);
            session.setStatus("Morph mode: " + (mode == Morph.Mode.SPECTRAL
                    ? "Spectral (each harmonic's level moves from one key frame to the next)"
                    : "Crossfade (the samples blend directly from one key frame to the next)")
                    + ". Nothing changes until you click Morph Between Keys.");
        });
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

    /** Sets the frame count from the Frames control, when it is let go. */
    private void setFrameCount() {
        countPending = false;
        int before = model.table().frameCount();
        int count = (int) frameCount.value();
        boolean stretch = stretchFrames.getBoolValue();
        if (!model.setFrameCount(count, stretch)) {
            frameCount.set(before);
            return;
        }
        String keys = model.keyframes().isEmpty() ? "" : " Key frames: " + keyList() + ".";
        session.setStatus(stretch
                ? "Stretched " + before + " frames to " + count + ": the table's evolution is spread over them." + keys
                : count > before ? "Added " + (count - before) + " frame" + (count - before == 1 ? "" : "s")
                        + " at the end, copies of the last one (tick Stretch to spread the table instead)." + keys
                : "Cut the table to its first " + count + " frame" + (count == 1 ? "" : "s") + "." + keys);
    }

    private void toggleKeyframe() {
        model.toggleKeyframe();
        int f = model.selected() + 1;
        int n = model.keyframes().size();
        session.setStatus((model.isKeyframe(model.selected()) ? "Frame " + f + " is a key frame. " : "Frame " + f
                + " is no longer a key frame. ") + (n == 0 ? "No key frames left."
                : "Key frames: " + keyList() + ". " + (n == 1
                        ? "Morph copies it to every frame; mark another to morph between them."
                        : "Morph blends each pair of neighbouring key frames into the frames between them, and leaves "
                                + "the key frames as they are.")));
    }

    /** The key frames, counted from 1: "1, 8, 16". */
    private String keyList() {
        StringBuilder b = new StringBuilder();
        for (int k : model.keyframes()) b.append(b.length() == 0 ? "" : ", ").append(k + 1);
        return b.toString();
    }

    private void morph() {
        List<Integer> keys = new ArrayList<>(model.keyframes());
        int count = model.table().frameCount();
        if (!model.morph()) {
            session.setStatus("Mark key frames first (select a frame, Key Frame), then Morph Between Keys blends each pair of "
                    + "neighbouring key frames into the frames between them.");
            return;
        }
        StringBuilder b = new StringBuilder("Morphed (" + (model.morphMode() == Morph.Mode.SPECTRAL ? "spectral"
                : "crossfade") + "):");
        List<String> parts = new ArrayList<>();
        int first = keys.get(0) + 1;
        int last = keys.get(keys.size() - 1) + 1;
        if (first > 1) parts.add(" frames " + range(1, first - 1) + " copy key " + first);
        for (int i = 0; i + 1 < keys.size(); i++) {
            int a = keys.get(i) + 1;
            int c = keys.get(i + 1) + 1;
            if (c - a > 1) parts.add(" frames " + range(a + 1, c - 1) + " blend key " + a + " into key " + c);
        }
        if (last < count) parts.add(" frames " + range(last + 1, count) + " copy key " + last);
        b.append(parts.isEmpty() ? " nothing between the key frames to fill." : String.join(";", parts) + ".");
        session.setStatus(b.toString());
    }

    private static String range(int a, int b) {
        return a == b ? String.valueOf(a) : a + "-" + b;
    }

    private static final egG LINK_OK = egG.beI("wigtable_link_ok", new SZB(0.12f, 0.27f, 0.20f));
    private static final egG LINK_GONE = egG.beI("wigtable_link_gone", new SZB(0.42f, 0.12f, 0.10f));
    private static final egG LINK_NONE = egG.beI("wigtable_link_none", new SZB(0.32f, 0.25f, 0.08f));
    private static final egG PROMPT_FILL = egG.beI("wigtable_prompt", new SZB(0.62f, 0.40f, 0.06f));
    private static final egG MODIFY_FILL = egG.beI("wigtable_modify", new SZB(0.16f, 0.22f, 0.30f));
    private static final egG STATUS_FILL = egG.beI("wigtable_status", new SZB(0.17f, 0.18f, 0.22f));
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

    private static final egG PANEL_FILL = egG.beI("wigtable_panel", new SZB(0.10f, 0.10f, 0.11f));
    private static final egG HEADER_FILL = egG.beI("wigtable_header", new SZB(0.13f, 0.13f, 0.14f));
    private static final egG CARD_FILL = egG.beI("wigtable_card", new SZB(0.15f, 0.15f, 0.16f));
    private static final egG CARD_BORDER = egG.beI("wigtable_card_border", new SZB(0.22f, 0.22f, 0.24f));

    /** A card: a heading (or none) over its content, on a raised fill with a 1-unit border. */
    private static dXL card(Caption caption, dwF content) {
        dXL column = dXL.unz(6);
        if (caption != null) column.IvP(caption);
        column.IvP(content);
        dXL fill = dXL.BBg(0);
        fill.unz(CARD_FILL); // background
        fill.beI(doV.beI(column, 10, 10, 6, 8), 1.0f);
        dXL border = dXL.BBg(0);
        border.unz(CARD_BORDER);
        border.beI(doV.beI(fill, 1, 1, 1, 1), 1.0f);
        return border;
    }

    /** A row of widgets, centred vertically; strings become labels. */
    private static dXL row(Object... items) {
        dXL r = dXL.BBg(4);
        r.unz(0.5f);
        for (Object o : items) r.IvP(o instanceof String text ? dwy.GwM(text) : (dwF) o);
        return r;
    }

    /** Widgets side by side with no gap: a segmented control. */
    private static dXL segment(dwF... items) {
        dXL r = dXL.BBg(0);
        r.unz(0.5f);
        for (dwF o : items) r.IvP(o);
        return r;
    }

    private static final egG FIELD_BORDER = egG.beI("wigtable_field_border", new SZB(0.36f, 0.36f, 0.39f));
    private static final egG FIELD_FILL = egG.beI("wigtable_field_fill", new SZB(0.11f, 0.11f, 0.12f));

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
