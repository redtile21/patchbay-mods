package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.BcP; // an observable boolean (a toggle's or checkbox's state)
import bitwig.obf.dAK; // a checkbox
import bitwig.obf.dBp; // a toggle button
import bitwig.obf.dBm; // a push button: label + action
import bitwig.obf.SAo; // a fixed size, in layout units
import bitwig.obf.dXW; // a row or column of widgets
import bitwig.obf.doR; // padding around a widget
import bitwig.obf.dws; // a widget
import bitwig.obf.dwm; // a label
import bitwig.obf.iK; // an RGB colour
import bitwig.obf.eef; // a text field
import bitwig.obf.egT; // a named colour (a widget background)
import bitwig.obf.eeF; // binds a text field to a text value
import bitwig.obf.cGB; // a text value of our own
import bml.panels.ViewContext;
import dev.redtile21.wigtable.core.Curve;
import dev.redtile21.wigtable.core.CurveInfo;
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.Grid;
import dev.redtile21.wigtable.core.Modifier;
import dev.redtile21.wigtable.core.Morph;
import dev.redtile21.wigtable.core.Steps;
import dev.redtile21.wigtable.core.Transform;
import dev.redtile21.wigtable.core.Waveform;
import dev.redtile21.wigtable.core.FilterGuides;
import dev.redtile21.wigtable.core.FilterShape;
import dev.redtile21.wigtable.core.Harmonics;
import dev.redtile21.wigtable.core.ShaperShape;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The WigTable panel: what it edits and applies to, a question row when one is pending, the tool tabs (Draw,
 * Steps, Curve, Harmonics) with the grid and Snap beside them and the current tab's options under them, frame shapes and modifiers
 * (two dropdowns, and while one is open its amounts, scope, Done and Revert), the waveform (or its
 * harmonics), the frames, frame commands, key frames with morphing and processing, and the name with Save / Save As /
 * Apply. One of these per place the panel is shown; they all show the one {@link EditorSession}.
 */
final class EditorView {

    private final ViewContext context;
    private final EditorSession session = EditorSession.INSTANCE;
    private final EditorModel model = session.model();

    private final dXW root;
    private final dwm title;
    private final dwm targetLabel;
    private final dXW targetBar;
    private EditorSession.Link shownLink;
    private final dBm nextTarget;
    private final WaveCanvas wave;
    private final FrameStrip strip;
    private final Table3D table3d;
    private final Caption toolsCaption;
    private final Dropdown sizeChoice;
    private final ApplyButton applyButton;
    private final BcP show3d = new BcP(EditorSettings.show3d());
    private final dwm frameLabel;
    private final dXW promptRow;
    private dXW promptBand;
    private EditorSession.Prompt shownPrompt;
    private final dwm statusLabel;
    private final cGB nameValue = new cGB("");
    private final BcP freehand = new BcP(true);
    private final BcP line = new BcP(false);
    private final BcP shapeTool = new BcP(false);
    private Waveform paintShape = Waveform.SINE;
    private final BcP snap = new BcP(EditorSettings.snap());
    private final BcP drawTab = new BcP(true);
    private final BcP stepsTab = new BcP(false);
    private final BcP curveTab = new BcP(false);
    private final BcP curveLoop = new BcP(true);
    private final BcP curveEditMode = new BcP(true);
    private final BcP curvePaintMode = new BcP(false);
    private Curve.Preset paintPreset = Curve.Preset.TRIANGLE;
    private boolean settingLoop;
    private final BcP harmonicsTab = new BcP(false);
    /** Audio, LFO, Filter, Shaper: one toggle per {@link EditorModel.TableMode}, in its order. */
    private final BcP[] modeToggles = {new BcP(true), new BcP(false), new BcP(false), new BcP(false)};
    private final dwm harmonicsHint;
    private final dwm harmonicsNote;
    private final dXW drawOptions;
    private final dXW harmonicsOptions;
    private final dXW stepsOptions;
    private final dXW curveOptions;
    private final Dropdown curvePreset;
    private final Amount gridX;
    private final Amount gridY;
    private final Amount stepCount;
    private final Amount stepGlide;
    private final Amount stepCurve;
    private final Amount stepEdge;
    /** While the Steps amount is dragged: the steps it started from (so fewer, then more, steps lose nothing). */
    private Steps countBase;
    private Steps countShown;
    private long randomSeed = 1;

    // Frame shapes and modifiers: a dropdown of each, their groups as headings (null entries). Shapes depend on the
    // table's mode: waves for Audio and LFO tables, filter responses for Filter tables, curves for Shaper tables.
    private final Menu waveMenu = Menu.of("Waves", waves(Waveform.Category.WAVES), "More", waves(Waveform.Category.MORE));
    private final Menu filterMenu = Menu.of("Filter responses", List.of(FilterShape.values()));
    private final Menu shaperMenu = Menu.of("Shaper curves", List.of(ShaperShape.values()));
    private final Menu modifierMenu = modifiers();
    private final Dropdown waveChoice;
    private final Dropdown filterChoice;
    private final Dropdown shaperChoice;
    private final Dropdown modifierChoice;
    private final dXW modifierRow;
    private final dwm modifierTitle;
    private final dXW startAmounts;
    private final dXW endAmounts;
    private final BcP scopeFrame = new BcP(true);
    private final BcP scopeAll = new BcP(false);
    private final BcP scopeSweep = new BcP(false);
    private final BcP fromThisFrame = new BcP(false);
    private Amount frameCount;
    private final BcP stretchFrames = new BcP(false);
    /** The Frames control is being dragged: refresh leaves it alone until it is let go. */
    private boolean countPending;
    private Transform open;
    /** An amount of the open shape was moved by hand (so choosing Sweep doesn't move the start amounts). */
    private boolean amountsTouched;
    /** The table mode the panel last showed. */
    private EditorModel.TableMode shownMode = EditorModel.TableMode.AUDIO;
    private Amount[] starts = new Amount[0];
    private Amount[] ends = new Amount[0];
    private EditorModel.Scope scope = EditorModel.Scope.FRAME;
    /** A preview of {@link #open} is showing (so its ending elsewhere closes the row). */
    private boolean previewShown;
    private final BcP spectral = new BcP(true);
    private final BcP crossfade = new BcP(false);
    private final BcP allFrames = new BcP(false);
    private boolean settingTools;
    private boolean settingName;
    private String shownName;

    static Object create(ViewContext context) {
        try {
            EditorView v = new EditorView(context);
            EditorSession.INSTANCE.addView(v);
            v.refresh();
            return FileDrop.wrap(v.root);
        } catch (Throwable t) {
            WigTableMod.log("building the editor panel failed", t);
            return dwm.nRx("WigTable failed to start; see the Patchbay log.");
        }
    }

    private EditorView(ViewContext context) {
        this.context = context;
        root = dXW.cyM(0); // column
        root.cyM(PANEL_FILL); // background

        // ----- header: the table, Audio/LFO, where Apply goes, Undo/Redo and the frame size -----
        dXW header = dXW.FUU(10); // row
        header.cyM(0.5f);
        dXW names = dXW.cyM(0);
        names.gs(dwm.gou("WigTable"));
        title = dwm.nRx("");
        names.gs(title);
        header.gs(names);
        header.dmb();
        EditorModel.TableMode[] modes = EditorModel.TableMode.values();
        dBp[] modeButtons = new dBp[modes.length];
        for (int i = 0; i < modes.length; i++) modeButtons[i] = toggle(modes[i].label, modeToggles[i]);
        header.gs(segment(modeButtons));
        targetBar = dXW.FUU(8);
        targetBar.cyM(0.5f);
        targetLabel = dwm.gou("");
        targetBar.gs(targetLabel);
        nextTarget = button("Next", session::nextTarget);
        targetBar.gs(nextTarget);
        header.gs(bar(targetBar, LINK_NONE));
        header.dmb();
        header.gs(button("Undo", model::undo));
        header.gs(button("Redo", model::redo));
        String[] sizeLabels = new String[EditorModel.FRAME_SIZES.length];
        for (int i = 0; i < sizeLabels.length; i++) sizeLabels[i] = String.valueOf(EditorModel.FRAME_SIZES[i]);
        sizeChoice = new Dropdown(sizeLabels, new boolean[sizeLabels.length], "Size", 80L, this::sizeIndex,
                i -> model.setFrameSize(EditorModel.FRAME_SIZES[i]));
        header.gs(sizeChoice.widget());
        root.gs(bar(header, HEADER_FILL));

        // A pending question (discard unsaved changes? overwrite?), on a bright band under the header; hidden otherwise.
        promptRow = dXW.FUU(6);
        promptRow.cyM(0.5f);
        promptBand = bar(promptRow, PROMPT_FILL);
        promptBand.t_(false); // until a question comes
        root.gs(doR.sxw(promptBand, 8, 8, 6, 0));

        // ----- toolbar: edit mode, the tab's tools, grid and snap, shapes and modifiers -----
        dXW toolbar = dXW.FUU(6); // row: edit mode and the tab's tools
        toolbar.gs(card(Caption.create("EDIT MODE"), segment(toggle("Draw", drawTab), toggle("Steps", stepsTab),
                toggle("Curve", curveTab), toggle("Harmonics", harmonicsTab))));

        drawOptions = dXW.FUU(4);
        drawOptions.cyM(0.5f);
        drawOptions.gs(segment(toggle("Freehand", freehand), toggle("Line", line), toggle("Shape Paint", shapeTool)));
        String[] paintLabels = new String[Waveform.values().length];
        for (int i = 0; i < paintLabels.length; i++) paintLabels[i] = Waveform.values()[i].label;
        Dropdown paintChoice = new Dropdown(paintLabels, new boolean[paintLabels.length], "Shape to paint", 112L,
                this::paintShapeIndex, this::choosePaintShape);
        drawOptions.gs(paintChoice.widget());
        String[] modeLabels = new String[EditorModel.DrawMode.values().length];
        for (int i = 0; i < modeLabels.length; i++) modeLabels[i] = EditorModel.DrawMode.values()[i].label;
        drawOptions.gs(new Dropdown(modeLabels, new boolean[modeLabels.length], "Replace", 100L,
                () -> model.drawMode().ordinal(), this::chooseDrawMode).widget());
        drawOptions.gs(Amount.range("Brush", 0, 0.125, 0).width(96L)
                .format(v -> v <= 0 ? "1 smp" : Math.round(v * 1000) / 10.0 + " %")
                .onChange(model::setBrush));
        harmonicsOptions = dXW.cyM(4); // column: the hint (a Filter table: what the frame passes), then a note
        harmonicsHint = dwm.nRx("");
        harmonicsOptions.gs(harmonicsHint);
        harmonicsNote = dwm.nRx("");
        harmonicsOptions.gs(harmonicsNote);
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
        stepsOptions = dXW.cyM(4); // column: amounts, then commands
        stepsOptions.gs(row(stepCount, stepGlide, stepCurve, stepEdge));
        stepsOptions.gs(row(button("From Frame", this::stepsFromFrame),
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
        curveOptions = dXW.cyM(4); // column: modes and presets, then commands
        curveOptions.gs(row(segment(toggle("Edit Points", curveEditMode), toggle("Paint", curvePaintMode)),
                curvePreset.widget(), button("Fill Frame", this::fillFrame)));
        curveOptions.gs(row(dAK.sxw("Loop (ends level)", curveLoop), button("From Frame", this::curveFromFrame),
                button("Delete Points", this::deletePoints), button("Straighten", this::straighten),
                button("Import Curve…", () -> session.importCurve(root))));
        curveOptions.t_(false);
        curveEditMode.addListener(e -> chooseCurveMode(false));
        curvePaintMode.addListener(e -> chooseCurveMode(true));
        curveLoop.addListener(e -> {
            if (!settingLoop) EditorSession.run("curve loop", this::setLoop);
        });
        dXW options = dXW.cyM(0); // column: one of the four shows
        options.gs(drawOptions);
        options.gs(stepsOptions);
        options.gs(curveOptions);
        options.gs(harmonicsOptions);
        toolsCaption = Caption.create("DRAW TOOLS");
        toolbar.sxw(card(toolsCaption, options), 1.0f);

        gridX = Amount.choice("Grid X", Grid.X_DIVISIONS, Grid.DEFAULT_X).width(76L);
        gridY = Amount.choice("Grid Y", Grid.Y_DIVISIONS, Grid.DEFAULT_Y).width(76L);
        waveChoice = dropdown(waveMenu, "Choose a shape");
        filterChoice = dropdown(filterMenu, "Choose a filter");
        shaperChoice = dropdown(shaperMenu, "Choose a curve");
        modifierChoice = dropdown(modifierMenu, "Choose a modifier");
        dXW shapes = dXW.FUU(0); // one of the three shows, by the table's mode
        shapes.gs(waveChoice.widget());
        shapes.gs(filterChoice.widget());
        shapes.gs(shaperChoice.widget());
        filterChoice.widget().t_(false);
        shaperChoice.widget().t_(false);
        root.gs(doR.sxw(toolbar, 8, 8, 6, 0));

        // ----- second toolbar row: shapes and modifiers, grid and snap, processing -----
        // No headings: the controls name themselves, and the row must fit a laptop with the browser open
        // (about 1,000 layout units; with headings it took about 1,250).
        dXW toolbar2 = dXW.FUU(6); // row
        toolbar2.gs(inlineCard(null, row(shapes, modifierChoice.widget())));
        toolbar2.gs(inlineCard(null, row(dAK.sxw("Snap", snap), gridX, gridY,
                dAK.sxw("3D", show3d))));
        Amount smoothWidth = Amount.range("Width", EditorSettings.SMOOTH_MIN, EditorSettings.SMOOTH_MAX,
                EditorModel.SMOOTH_WIDTH).whole().width(80L)
                .onChange(EditorSettings::setSmoothWidth);
        smoothWidth.set(EditorSettings.smoothWidth());
        String[] processLabels = {"Reverse", "Invert", "Normalize", "Remove DC", "Smooth (Width)"};
        Runnable[] processes = {
                () -> model.process(EditorModel.Process.REVERSE, allFrames.getBoolValue()),
                () -> model.process(EditorModel.Process.INVERT, allFrames.getBoolValue()),
                model::normalizeTable,
                model::removeDc,
                () -> model.process(EditorModel.Process.SMOOTH, allFrames.getBoolValue(), smoothWidth.value())};
        Dropdown processChoice = new Dropdown(processLabels, new boolean[processLabels.length], "Process…", 120L,
                () -> -1, i -> processes[i].run());
        toolbar2.sxw(inlineCard(null, row(processChoice.widget(), smoothWidth,
                dAK.sxw("All Frames", allFrames))), 1.0f);
        root.gs(doR.sxw(toolbar2, 8, 8, 6, 0));

        // The open shape's or modifier's amounts, scope, Done and Revert, on a blue band; hidden otherwise.
        // Three lines, so it fits a laptop: the title, scope and buttons; the amounts; a Sweep's end amounts.
        modifierRow = dXW.cyM(4); // column
        modifierTitle = dwm.gou("");
        dXW modifierHead = dXW.FUU(6);
        modifierHead.cyM(0.5f);
        modifierHead.gs(modifierTitle);
        modifierHead.gs(segment(toggle("Frame", scopeFrame), toggle("All Frames", scopeAll), toggle("Sweep", scopeSweep)));
        modifierHead.gs(dAK.sxw("From This Frame", fromThisFrame));
        modifierHead.dmb();
        modifierHead.gs(button("Done", this::applyModifier));
        modifierHead.gs(button("Revert", this::cancelModifier));
        modifierRow.gs(modifierHead);
        startAmounts = dXW.FUU(4);
        startAmounts.cyM(0.5f);
        modifierRow.gs(startAmounts);
        endAmounts = dXW.FUU(4);
        endAmounts.cyM(0.5f);
        modifierRow.gs(endAmounts);
        endAmounts.t_(false);
        dXW modifierBand = bar(modifierRow, MODIFY_FILL);
        modifierBand.t_(false);
        root.gs(doR.sxw(modifierBand, 8, 8, 6, 0));
        this.modifierBand = modifierBand;
        scopeFrame.addListener(e -> chooseScope(EditorModel.Scope.FRAME));
        scopeAll.addListener(e -> chooseScope(EditorModel.Scope.ALL));
        scopeSweep.addListener(e -> chooseScope(EditorModel.Scope.SWEEP));
        fromThisFrame.addListener(e -> EditorSession.run("from this frame", this::previewModifier));

        // ----- workspace: the frame, with the whole table in 3D to its right -----
        wave = WaveCanvas.create(model);
        table3d = Table3D.create(model);
        table3d.t_(show3d.getBoolValue());
        dXW views = dXW.FUU(6); // row: the frame takes the width, the 3D view keeps its own on the right
        views.sxw(wave, 1.0f);
        views.gs(table3d);
        root.sxw(doR.sxw(views, 8, 8, 6, 0), 1.0f);

        // ----- timeline: the frames, and frame commands -----
        frameLabel = dwm.nRx("");
        frameCount = Amount.range("Frames", 1, EditorModel.MAX_FRAMES, 16).whole().width(110L)
                .onChange(v -> countPending = true)
                .onRelease(this::setFrameCount);
        dXW timelineHead = row(Caption.create("FRAME TIMELINE"), button("◀", () -> stepFrame(-1)), frameLabel,
                button("▶", () -> stepFrame(1)));
        timelineHead.dmb();
        String cmdKey = Platform.cmd();
        String[] frameLabels = {"Duplicate  (" + cmdKey + "+D)", "Delete", "Move Left", "Move Right",
                "Insert Blank", "Insert Between", "Copy  (" + cmdKey + "+C)", "Paste  (" + cmdKey + "+V)"};
        EditorKeys.Command[] frameCommands = {EditorKeys.Command.DUPLICATE, EditorKeys.Command.DELETE,
                EditorKeys.Command.MOVE_LEFT, EditorKeys.Command.MOVE_RIGHT, EditorKeys.Command.INSERT_BLANK,
                EditorKeys.Command.INSERT_BETWEEN, EditorKeys.Command.COPY, EditorKeys.Command.PASTE};
        timelineHead.gs(new Dropdown(frameLabels, new boolean[frameLabels.length], "Frame…", 120L, () -> -1,
                i -> frameCommand(frameCommands[i])).widget());
        timelineHead.gs(frameCount);
        timelineHead.gs(dAK.sxw("Stretch", stretchFrames));
        strip = FrameStrip.create(model);
        dXW timeline = dXW.cyM(6); // column
        timeline.gs(timelineHead);
        timeline.gs(strip);
        root.gs(doR.sxw(card(null, timeline), 8, 8, 6, 0));

        // ----- dock: key frames and morphing, processing, saving and applying -----
        // No headings, a narrower Apply and name field: with them the row took about 1,216 layout units, the widest
        // row, and every row stretches to it (a laptop with the browser open shows about 1,170).
        dXW dock = dXW.FUU(6); // row
        dock.sxw(inlineCard(null, row(button("Key Frame", this::toggleKeyframe),
                segment(toggle("Spectral", spectral), toggle("Crossfade", crossfade)),
                button("Morph Between Keys", this::morph))), 1.0f);
        eef nameField = eef.sxw(new eeF(nameValue));
        nameField.a_(new SAo(140L)); // width
        nameField.PDZ(new SAo(18L)); // height: one line (the editor is multi-line and would take any height)
        applyButton = ApplyButton.create(session::apply, session::applySubtitle,
                () -> session.link() == EditorSession.Link.LINKED);
        dock.gs(inlineCard(null, row(dwm.nRx("Name:"), fieldBox(nameField),
                button("Save", session::save), button("Save As…", session::saveAs), applyButton)));
        root.gs(doR.sxw(dock, 8, 8, 6, 0));

        // ----- footer: what just happened, and the main keys -----
        statusLabel = dwm.gou("");
        dXW status = dXW.FUU(8);
        status.cyM(0.5f);
        status.gs(statusLabel);
        status.dmb(); // a flexible gap: the bar spans the panel, the keys sit at its right end
        String cmd = Platform.cmd();
        status.gs(dwm.nRx(cmd + "+Z: Undo  ·  " + cmd + "+D: Duplicate  ·  1-4: Tabs"));
        root.gs(dwm.nRx(" ")); // a little space above the footer
        root.gs(bar(status, STATUS_FILL));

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
        for (EditorModel.TableMode m : EditorModel.TableMode.values()) {
            modeToggles[m.ordinal()].addListener(e -> {
                if (modeToggles[m.ordinal()].getBoolValue()) chooseTableMode(m);
                else showTableMode(model.tableMode()); // a toggle pressed again stays on
            });
        }
        spectral.addListener(e -> chooseMorph(Morph.Mode.SPECTRAL));
        crossfade.addListener(e -> chooseMorph(Morph.Mode.CROSSFADE));
        nameValue.addListener(e -> {
            if (settingName) return;
            EditorSession.run("renaming", () -> {
                String typed = nameValue.f_() == null ? "" : nameValue.f_().trim();
                if (!typed.isEmpty()) shownName = typed; // before setName refreshes: the field is already right
                session.rename(typed);
            });
        });
    }

    /** Whether {@link EditorSession} last saw this view shown (it grows the panel when it opens). */
    boolean wasShown;

    /** The window's project view this view is in. */
    Object window() {
        return context.window();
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
        if (model.tableMode() != shownMode) { // a Filter table is edited as harmonics; leaving one, back to drawing
            EditorModel.TableMode was = shownMode;
            shownMode = model.tableMode();
            if (shownMode == EditorModel.TableMode.FILTER) chooseDisplay(WaveCanvas.Display.HARMONICS);
            else if (was == EditorModel.TableMode.FILTER) chooseDisplay(WaveCanvas.Display.WAVE);
        }
        wave.lfo = model.lfo();
        wave.mode = model.tableMode();
        if (model.tableMode() == EditorModel.TableMode.FILTER) { // the readout lives here, not over the bars
            java.util.List<String> lines = FilterGuides.readout(Harmonics.analyze(model.selectedFrame()).amp(),
                    model.table().frameSize());
            harmonicsHint.beK(cut("Frame " + (model.selected() + 1) + ":  " + lines.get(0), 96));
            harmonicsNote.beK(cut(lines.size() > 1 ? lines.get(1)
                    : "As WaveFilter hears it: a saw is flat; the blue line is h20, at Cutoff; grey: the frame before.", 96));
        } else {
            harmonicsHint.beK(model.tableMode() == EditorModel.TableMode.LFO
                    ? "For smooth LFO shapes; draw steps and corners in Steps or Draw."
                    : "Drag across the bars to set harmonic levels; phases are kept.");
            harmonicsNote.beK(model.tableMode() == EditorModel.TableMode.LFO ? "" : "With Snap, levels land on the grid's rows.");
        }
        String from = model.sourceReadOnly() ? "  ·  Bitwig's table: Save copies" : "";
        double peak = model.peak();
        String loud = peak > 1.0005 ? String.format(java.util.Locale.ROOT, "  ·  peak %.2f!", peak) : "";
        title.beK(cut(model.name(), 28) + (model.dirty() ? " *" : "") + "  ·  " + model.table().frameCount() + " × "
                + model.table().frameSize() + from + loud);
        targetLabel.beK(cut(session.pillText(), 40));
        sizeChoice.changed();
        applyButton.repaint();
        EditorSession.Link link = session.link();
        if (link != shownLink) {
            shownLink = link;
            targetFrame.cyM(link == EditorSession.Link.LINKED ? LINK_OK : link == EditorSession.Link.REMOVED
                    ? LINK_GONE : LINK_NONE);
        }
        nextTarget.t_(session.hasSeveralTargets());
        if (!countPending) frameCount.set(model.table().frameCount());
        frameLabel.beK((model.hasRange() ? "Frames " + (model.rangeStart() + 1) + "-" + (model.rangeEnd() + 1)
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
        statusLabel.beK(session.status());
        wave.repaint();
        strip.repaint();
        table3d.repaint();
    }

    // ----- frame modifiers -----

    private dXW modifierBand;

    /** A dropdown's entries: the shapes or modifiers, each group after its heading (a null item, its label in labels). */
    private record Menu(List<Transform> items, String[] labels, boolean[] heading) {
        /** Groups as heading, list, heading, list... */
        static Menu of(Object... groups) {
            List<Transform> items = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            for (int g = 0; g + 1 < groups.length; g += 2) {
                items.add(null);
                labels.add("— " + groups[g] + " —");
                for (Object t : (List<?>) groups[g + 1]) {
                    items.add((Transform) t);
                    labels.add("    " + ((Transform) t).label());
                }
            }
            boolean[] heading = new boolean[items.size()];
            for (int i = 0; i < heading.length; i++) heading[i] = items.get(i) == null;
            return new Menu(items, labels.toArray(new String[0]), heading);
        }
    }

    private static List<Waveform> waves(Waveform.Category c) {
        List<Waveform> list = new ArrayList<>();
        for (Waveform w : Waveform.values()) if (w.category == c) list.add(w);
        return list;
    }

    private static Menu modifiers() {
        List<Object> groups = new ArrayList<>();
        for (Modifier.Category c : Modifier.Category.values()) {
            List<Modifier> list = new ArrayList<>();
            for (Modifier m : Modifier.values()) if (m.category == c) list.add(m);
            groups.add(c.label);
            groups.add(list);
        }
        return Menu.of(groups.toArray());
    }

    /** A dropdown of the menu; it shows the open shape or modifier when it is in the list, else {@code placeholder}. */
    private Dropdown dropdown(Menu menu, String placeholder) {
        return new Dropdown(menu.labels(), menu.heading(), placeholder, 132L, () -> menu.items().indexOf(open),
                i -> openModifier(menu.items().get(i)));
    }

    /** Every dropdown shows what is open now. */
    private void menusChanged() {
        waveChoice.changed();
        filterChoice.changed();
        shaperChoice.changed();
        modifierChoice.changed();
    }

    /**
     * Opens {@code m}'s row at its default amounts; one still previewing is applied first. A shape (or a modifier with
     * no amount) shows at once.
     */
    private void openModifier(Transform m) {
        previewShown = false;
        model.applyPreview(); // the last one is kept
        open = m;
        modifierTitle.beK(m.label() + ":");
        menusChanged();
        startAmounts.vnG();
        endAmounts.vnG();
        Transform.Param[] ps = m.params();
        starts = new Amount[ps.length];
        ends = new Amount[ps.length];
        if (ps.length > 0) endAmounts.gs(dwm.nRx("to"));
        double[] sweepTo = m.sweepEnd();
        for (int i = 0; i < ps.length; i++) {
            starts[i] = amountFor(ps[i], ps[i].name());
            ends[i] = amountFor(ps[i], ps[i].name());
            ends[i].set(sweepTo[i]); // a sweep that does something from the start
            startAmounts.gs(starts[i]);
            endAmounts.gs(ends[i]);
        }
        amountsTouched = false;
        if (scope == EditorModel.Scope.SWEEP) startSweep();
        if (ps.length == 0) startAmounts.gs(dwm.nRx("(no amount)"));
        modifierBand.t_(true);
        if (m.showsAtOnce()) previewModifier();
        session.setStatus(m.label() + (m instanceof Waveform || m instanceof ShaperShape
                ? " is on the frame; Mix blends from the frame to the shape."
                : m instanceof FilterShape ? " is on the frame: a saw through the response, as WaveFilter reads it "
                + "(and an oscillator plays it)." : ": set the amount and watch the frame.") + " Changes are kept as you go (Revert puts the table back"
                + " as it was); Sweep moves the amounts from the first frame to the last.");
    }

    private Amount amountFor(Transform.Param p, String name) {
        Amount a = Amount.range(name, p.min(), p.max(), p.reset()).width(124L);
        if (p.whole()) a.whole();
        a.format(p.format());
        a.onChange(v -> {
            amountsTouched = true;
            previewModifier();
        });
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
        if (s == EditorModel.Scope.SWEEP && open != null && !amountsTouched) startSweep();
        EditorSession.run("choosing the scope", () -> {
            if (model.previewing() || open != null && open.showsAtOnce()) previewModifier();
        });
    }

    /** The open shape's start amounts where its sweep starts (a shaper starts from the clean line). */
    private void startSweep() {
        double[] from = open.sweepStart();
        for (int i = 0; i < starts.length && i < from.length; i++) starts[i].set(from[i]);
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
        menusChanged();
    }

    private void showPrompt(EditorSession.Prompt p) {
        if (p == shownPrompt) return;
        shownPrompt = p;
        promptRow.vnG(); // remove the old question's widgets
        if (p != null) {
            promptRow.gs(dwm.gou(p.text()));
            if (p.name() != null) addNameField(p);
            for (int i = 0; i < p.labels().size(); i++) {
                int index = i;
                promptRow.gs(button(p.labels().get(i), () -> session.answer(index)));
            }
            promptRow.dmb();
        }
        promptBand.t_(p != null);
    }

    /** Save As: the name to type, with what it means for the file beside it. Return saves. */
    private void addNameField(EditorSession.Prompt p) {
        cGB value = new cGB(p.name().text());
        eef field = eef.sxw(new eeF(value));
        field.a_(new SAo(200L)); // width
        field.PDZ(new SAo(18L)); // height: one line
        dwm hint = dwm.nRx(p.name().hint());
        value.addListener(e -> EditorSession.run("naming the table", () -> {
            String typed = value.f_() == null ? "" : value.f_();
            p.name().set(typed.replaceAll("[\\r\\n]", ""));
            hint.beK(p.name().hint());
            // Return in the (multi-line) field: save, once this event is over (the answer removes the field).
            if (typed.indexOf('\n') >= 0 || typed.indexOf('\r') >= 0) {
                bitwig.obf.dqY.qXe().asyncExec(() -> {
                    if (session.prompt() == p) session.answer(0);
                });
            }
        }));
        promptRow.gs(fieldBox(field));
        promptRow.gs(hint);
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
        statusLabel.beK(s);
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
            session.setStatus(model.selectedCurve() != null ? origin(model.selectedCurve()) + CURVE_HELP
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

    /** Curves were added (or one replaced the frame): shows them in the Curve tab, on the grid of {@code info} when there is one it can show. */
    void showCurves(CurveInfo info) {
        wave.picked.clear();
        chooseDisplay(WaveCanvas.Display.CURVE);
        if (curvePaintMode.getBoolValue()) chooseCurveMode(false);
        if (info == null || !info.gridOn()) return;
        wave.gridX = Grid.valid(info.gridX(), Grid.X_DIVISIONS, wave.gridX);
        wave.gridY = Grid.valid(info.gridY(), Grid.Y_DIVISIONS, wave.gridY);
        gridX.set(wave.gridX);
        gridY.set(wave.gridY);
        EditorSettings.setGridX(wave.gridX);
        EditorSettings.setGridY(wave.gridY);
        wave.repaint();
    }

    /** Where the selected curve came from ("'Kick Sine' by Bill Robin (envelope).  "), or nothing. */
    private String origin(Curve c) {
        CurveInfo i = c.info();
        if (i == null) return "";
        return "From Bitwig's curve '" + cut(i.name(), 32) + "'" + (i.creator().isEmpty() ? "" : " by "
                + cut(i.creator(), 24)) + " (" + i.kind().label() + "). ";
    }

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
        session.setStatus(on ? "Loop on: the last point stays level with the first, so the cycle has no jump."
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
            EditorModel.TableMode was = model.tableMode();
            model.setTableMode(mode);
            if (was == model.tableMode()) return;
            if (open != null) cancelModifier(); // its shapes may not be this mode's
            session.setStatus(switch (mode) {
                case LFO -> "LFO table: the view runs 0..1 (bottom to top of the LFO's range), shapes are exact (sharp "
                        + "steps and corners), Size resamples in time, Normalize fills 0..1, Morph crossfades, and it "
                        + "saves as 32-bit float. The samples themselves are unchanged.";
                case FILTER -> "Filter table: each frame is a saw through a filter, as EB WaveFilter reads it (a saw is "
                        + "flat). Choose a filter, then Sweep moves it across the table. Morph is spectral.";
                case SHAPER -> "Shaper table: each frame is a transfer curve, input -1 on the left to +1 on the right, "
                        + "output up and down; the dashed diagonal leaves the sound clean. Shapes offers clips, folds and "
                        + "more; Sweep grows one from clean. Exact, crossfade morph, 32-bit float.";
                default -> "Audio table: the view runs -1..+1, shapes are band-limited (no aliasing), Size resamples by "
                        + "harmonics, Normalize peaks at 0.98. The samples themselves are unchanged.";
            });
        });
    }

    private void showTableMode(EditorModel.TableMode mode) {
        if (settingTools) return;
        settingTools = true;
        try {
            for (EditorModel.TableMode m : EditorModel.TableMode.values()) {
                if (modeToggles[m.ordinal()].getBoolValue() != (m == mode)) modeToggles[m.ordinal()].setBoolValue(m == mode);
            }
            waveChoice.widget().t_(mode == EditorModel.TableMode.AUDIO || mode == EditorModel.TableMode.LFO);
            filterChoice.widget().t_(mode == EditorModel.TableMode.FILTER);
            shaperChoice.widget().t_(mode == EditorModel.TableMode.SHAPER);
        } finally {
            settingTools = false;
        }
    }

    /** {@code s}, cut to {@code max} characters with "…" (labels don't shorten themselves, and the panel must fit a laptop). */
    static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1).stripTrailing() + "…";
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

    private static final egT LINK_OK = egT.sxw("wigtable_link_ok", new iK(0.12f, 0.27f, 0.20f));
    private static final egT LINK_GONE = egT.sxw("wigtable_link_gone", new iK(0.42f, 0.12f, 0.10f));
    private static final egT LINK_NONE = egT.sxw("wigtable_link_none", new iK(0.32f, 0.25f, 0.08f));
    private static final egT PROMPT_FILL = egT.sxw("wigtable_prompt", new iK(0.62f, 0.40f, 0.06f));
    private static final egT MODIFY_FILL = egT.sxw("wigtable_modify", new iK(0.16f, 0.22f, 0.30f));
    private static final egT STATUS_FILL = egT.sxw("wigtable_status", new iK(0.17f, 0.18f, 0.22f));
    private dXW targetFrame;

    /** A full-width band with a background and padding around {@code content}. */
    private dXW bar(dXW content, egT colour) {
        dXW band = dXW.FUU(0);
        band.cyM(0.5f);
        band.cyM(colour); // background
        band.sxw(doR.sxw(content, 8, 8, 4, 4), 1.0f);
        if (content == targetBar) targetFrame = band;
        return band;
    }

    private static final egT PANEL_FILL = egT.sxw("wigtable_panel", new iK(0.10f, 0.10f, 0.11f));
    private static final egT HEADER_FILL = egT.sxw("wigtable_header", new iK(0.13f, 0.13f, 0.14f));
    private static final egT CARD_FILL = egT.sxw("wigtable_card", new iK(0.15f, 0.15f, 0.16f));
    private static final egT CARD_BORDER = egT.sxw("wigtable_card_border", new iK(0.22f, 0.22f, 0.24f));

    /** A card: a heading (or none) over its content, on a raised fill with a 1-unit border. */
    private static dXW card(Caption caption, dws content) {
        dXW column = dXW.cyM(6);
        if (caption != null) column.gs(caption);
        column.gs(content);
        dXW fill = dXW.FUU(0);
        fill.cyM(CARD_FILL); // background
        fill.sxw(doR.sxw(column, 10, 10, 6, 8), 1.0f);
        dXW border = dXW.FUU(0);
        border.cyM(CARD_BORDER);
        border.sxw(doR.sxw(fill, 1, 1, 1, 1), 1.0f);
        return border;
    }

    /** A card one line high: the heading (or none) beside its content rather than above it (saves height on a laptop). */
    private static dXW inlineCard(Caption caption, dws content) {
        dXW line = dXW.FUU(10);
        line.cyM(0.5f);
        if (caption != null) line.gs(caption);
        line.gs(content);
        dXW fill = dXW.FUU(0);
        fill.cyM(CARD_FILL); // background
        fill.sxw(doR.sxw(line, 10, 10, 5, 5), 1.0f);
        dXW border = dXW.FUU(0);
        border.cyM(CARD_BORDER);
        border.sxw(doR.sxw(fill, 1, 1, 1, 1), 1.0f);
        return border;
    }

    /** A row of widgets, centred vertically; strings become labels. */
    private static dXW row(Object... items) {
        dXW r = dXW.FUU(4);
        r.cyM(0.5f);
        for (Object o : items) r.gs(o instanceof String text ? dwm.nRx(text) : (dws) o);
        return r;
    }

    /** Widgets side by side with no gap: a segmented control. */
    private static dXW segment(dws... items) {
        dXW r = dXW.FUU(0);
        r.cyM(0.5f);
        for (dws o : items) r.gs(o);
        return r;
    }

    private static final egT FIELD_BORDER = egT.sxw("wigtable_field_border", new iK(0.36f, 0.36f, 0.39f));
    private static final egT FIELD_FILL = egT.sxw("wigtable_field_fill", new iK(0.11f, 0.11f, 0.12f));

    /**
     * Bitwig's text editor draws no frame of its own: a 1-unit border and a dark inset with padding, as Bitwig's
     * own fields look, so it reads as somewhere to type.
     */
    private static dXW fieldBox(eef field) {
        dXW fill = dXW.FUU(0);
        fill.cyM(0.5f);
        fill.cyM(FIELD_FILL); // background
        fill.gs(doR.sxw(field, 5, 5, 2, 2));
        dXW border = dXW.FUU(0);
        border.cyM(FIELD_BORDER);
        border.gs(doR.sxw(fill, 1, 1, 1, 1));
        return border;
    }

    private static dBp toggle(String label, BcP prop) {
        dBp b = dBp.sxw(prop);
        b.FUU(label);
        b.a_(new SAo(width(label)));
        return b;
    }

    /** A button's width from its label (layout units): buttons otherwise share out the whole row. */
    private static long width(String label) {
        return Math.max(48L, 7L * label.length() + 24L);
    }

    /** Bitwig's push button; the action is logged instead of thrown into Bitwig's event loop. */
    private static dBm button(String label, Runnable run) {
        dBm b = dBm.sxw(label, () -> EditorSession.run(label, run));
        b.a_(new SAo(width(label)));
        return b;
    }
}
