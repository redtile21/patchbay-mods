package dev.redtile21.clippanel;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import bitwig.obf.fuq; // clip interface (Note, Audio, Automation)
import bitwig.obf.BcP; // standalone observable boolean (lIU)
import bitwig.obf.Q3L; // unified clip drag/clipboard payload (Note, Audio, Automation)
import bitwig.obf.LKG; // clip / timeline owner (for PFV drag payload)
import bitwig.obf.cCR; // Quick Sources toolbar
import bitwig.obf.cHg; // Side Browser
import bitwig.obf.SAo; // fixed layout size (HLP)
import bitwig.obf.dAm; // button content style adapter
import bitwig.obf.dBp; // toggle button
import bitwig.obf.dKe; // drag-source gesture controller
import bitwig.obf.epR; // drag session (dKo.beI(epD) = drag finished)
import bitwig.obf.dKW; // mouse-press event (delivered to the controller only on a real press)
import bitwig.obf.dUp; // scroll pane
import bitwig.obf.dXW; // horizontal/vertical box container
import bitwig.obf.dZm; // horizontal separator
import bitwig.obf.doR; // padded widget
import bitwig.obf.dqY; // Bitwig UI event loop
import bitwig.obf.dse; // full-color native SVG icon widget
import bitwig.obf.dtg; // mouse/gesture controller
import bitwig.obf.dws; // base widget
import bitwig.obf.dwm; // label
import bitwig.obf.eet; // native search field
import bitwig.obf.eey; // search field filter factory
import bitwig.obf.egT; // color role (egG.Gef = transparent/no tint)
import bitwig.obf.eho; // font style (for dAx adapter)
import bitwig.obf.epY; // drag payload
import bitwig.obf.dKX; // mouse release
import bitwig.obf.dUD; // scroll position (PL() = position, Rik() = shown length, PDZ(long) = set)
import bitwig.obf.dVk; // scroll viewport (sxw(widget, orientation) = the one around a widget)
import bitwig.obf.epF; // coordinates between widgets
import bitwig.obf.eqD; // a key (oUy = its name)
import bitwig.obf.eqG; // a key press
import bitwig.obf.eqJ; // modifier keys
import bitwig.obf.ylM; // receives the search field's filter
import bitwig.obf.eqK; // mouse button enum
import com.bitwig.base.geom.hGj; // orientation enum
import com.bitwig.ramona.core.hjh; // Ramona model object

/**
 * Native Side Browser view for Clip Panel.
 */
final class ClipPanelView {
    private static final int QUICK_BUTTON_SIZE = 24;
    private static final int FILTER_BUTTON_SIZE = 28;
    private static final int FILTER_ICON_SIZE = 20;
    private static final int ROW_ICON_SIZE = 18;
    /** How often the panel checks whether the project changed (cheap: it reads a flag, see ProjectWatcher). */
    private static final long AUTO_REFRESH_MS = 500L;

    /** Searching starts this long after the last key. */
    private static final long SEARCH_DELAY_MS = 150L;
    // Bitwig's modifier bits (as in WigTable's EditorKeys and Platform).
    private static final int ANY_MODIFIER = 1 | 2 | 4 | 8;

    private static final ScheduledExecutorService REFRESH_EXEC = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "clip-panel-refresh");
        t.setDaemon(true);
        return t;
    });

    private static final dAm NO_OP_BUTTON_STYLE = new dAm() {
        @Override public void oUy(dws w, egT c) {}
        @Override public void PDZ(dws w, egT c) {}
        @Override public void PDZ(dws w, String s) {}
        @Override public void sxw(dws w, double d) {}
        @Override public void sxw(dws w, egT c) {}
        @Override public void sxw(dws w, eho f) {}
        @Override public void sxw(dws w, String s) {}
    };

    private final cHg browser;
    private final cCR toolbar;
    private final List<dws> bitwigBodyRows;
    private final List<Boolean> savedVisibility = new ArrayList<>();

    private final BcP activeProp = new BcP(false);
    private final dws quickSourceButton;
    private final dws panelRoot;

    private final Map<ClipKind, BcP> filterProps = new EnumMap<>(ClipKind.class);
    private final KeyColumn listCol;
    private final dwm statusLabel;
    /** Shown instead of rows: no clips, or none that match. New with every new list, like the rows. */
    private dwm emptyLabel;
    private dws emptyRow;
    /** Shown when the project couldn't be read, with a Rescan button. */
    private final dws failedRow;

    // Details pane preview + labels
    private final ClipPreviewCanvas previewCanvas;
    private final dwm detailTitle;
    private final dwm detailType;
    private final dwm detailTrack;
    private final dwm detailLength;
    private final dwm detailCopies;
    private final dwm detailArrangements;
    private ArrangementsBridge.Index arrangementIndex = ArrangementsBridge.NONE;
    private final dws detailsPane;

    private volatile boolean disposed;
    private boolean updatingToggle;
    private boolean updatingFilters;
    private ClipKind selectedKind = ClipKind.ALL;
    private String searchQuery = "";
    private String selectedFingerprint = "";
    private ClipRow selectedRow;
    /** One row per entry of {@link #allEntries}, in its order; searching only shows and hides them. */
    private final List<ClipRow> rows = new ArrayList<>();
    private boolean[] visible = new boolean[0];
    private int searchToken;
    private boolean searchPending;
    /** The search field was typed in since the list last took the keyboard. */
    private boolean typing;
    private boolean keyLogged;
    private boolean searchLogged;
    private final ArrangementsBridge.Cache arrangementClips = new ArrangementsBridge.Cache();
    private int scanGeneration;
    private List<ClipEntry> allEntries = List.of();
    private int totalRawCount;
    private String lastSnapshotKey = "";
    private ScheduledFuture<?> refreshTask;
    /** Rescans on the timer only after the project changed (see ProjectWatcher). */
    private final ProjectWatcher watcher = new ProjectWatcher();
    private int changeScansLogged;

    ClipPanelView(cHg browser, cCR toolbar, dXW rootCol, List<dws> bitwigBodyRows) {
        this.browser = browser;
        this.toolbar = toolbar;
        this.bitwigBodyRows = new ArrayList<>(bitwigBodyRows);

        // 1. Quick Source toolbar icon button (full-color native Bitwig clip tile icon)
        this.quickSourceButton = buildQuickSourceButton();

        // 2. Clip Panel body
        dXW col = KeyColumn.create(4, this::keyDown);

        // Header row: "Project Clips" centered + Refresh button on right
        dXW headerRow = dXW.FUU(4);
        headerRow.cyM(0.5f);
        headerRow.dmb();
        headerRow.gs(dwm.gou("Project Clips"));
        headerRow.dmb();
        headerRow.gs(rescanButton("Refresh"));
        col.gs(doR.sxw(headerRow, 7, 7, 6, 0));

        // Filter icon buttons row: All / Note / Audio / Automation (native full-color icons!)
        dXW filterRow = dXW.FUU(6);
        filterRow.cyM(0.5f);
        filterRow.dmb();
        filterRow.gs(buildAllFilterButton());
        filterRow.gs(buildIconFilterButton(ClipKind.NOTE));
        filterRow.gs(buildIconFilterButton(ClipKind.AUDIO));
        filterRow.gs(buildIconFilterButton(ClipKind.AUTOMATION));
        filterRow.dmb();
        col.gs(doR.sxw(filterRow, 7, 7, 2, 2));

        // Native search field
        eet searchField = eet.MdY();
        searchField.sxw((eey) query -> {
            search(query == null ? "" : query.trim().toLowerCase(Locale.ROOT));
            return null;
        });
        // The field asks for a filter only when something receives it; without this, typing does nothing.
        searchField.pHP((ylM) filter -> { });
        col.gs(doR.sxw(searchField, 7, 7, 0, 2));

        // Status / summary line
        this.statusLabel = dwm.nRx("0 clips");
        col.gs(doR.sxw(statusLabel, 9, 7, 0, 2));

        // Dark native browser results list (matches Bitwig's results pane background egM.VNw())
        this.failedRow = doR.sxw(failedMessage(), 9, 7, 0, 2);
        this.failedRow.t_(false);
        col.gs(failedRow);
        this.listCol = KeyColumn.create(1, null); // its keys are the column's (Bitwig asks the parents too)
        addEmptyRow();
        dUp scrollPane = dUp.PDZ(doR.sxw(listCol, 4, 4, 4, 6));
        try {
            scrollPane.cyM(browser.iEL().PL());
        } catch (Throwable ignored) {
        }
        col.sxw(scrollPane, 1.0f);

        // Separator + Details / Metadata pane below the list
        dZm sep = dZm.MdY();
        try {
            sep.cyM(browser.iEL().voz());
        } catch (Throwable ignored) {
        }
        col.gs(sep);

        dXW detailsCol = dXW.cyM(2);
        this.previewCanvas = ClipPreviewCanvas.create();
        this.detailTitle = dwm.gou("Select a clip");
        this.detailType = dwm.nRx("");
        this.detailTrack = dwm.nRx("");
        this.detailLength = dwm.nRx("");
        this.detailCopies = dwm.nRx("");
        this.detailArrangements = dwm.nRx("");
        detailsCol.gs(doR.sxw(previewCanvas, 0, 0, 0, 4));
        detailsCol.gs(detailTitle);
        detailsCol.gs(detailType);
        detailsCol.gs(detailTrack);
        detailsCol.gs(detailLength);
        detailsCol.gs(detailCopies);
        detailsCol.gs(detailArrangements);
        this.detailsPane = doR.sxw(detailsCol, 8, 8, 5, 7);
        this.detailsPane.t_(false); // only shown once a clip is clicked
        col.gs(this.detailsPane);

        this.panelRoot = col;
        this.panelRoot.t_(false);

        // Attach to Side Browser root column (child 5, initially hidden)
        rootCol.sxw(this.panelRoot, 1.0f);

        // Listen to toolbar "All Sources" toggle so opening All Sources exits Clip Panel
        try {
            if (toolbar != null && toolbar.rTt() != null) {
                toolbar.rTt().addListener(ev -> {
                    if (activeProp.getBoolValue() && toolbar.rTt().getBoolValue()) {
                        deactivate();
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }

    dws quickSourceButton() {
        return quickSourceButton;
    }

    boolean isActive() {
        return !disposed && activeProp.getBoolValue();
    }

    void deactivate() {
        if (disposed || !activeProp.getBoolValue()) return;
        updatingToggle = true;
        try {
            activeProp.setBoolValue(false);
        } finally {
            updatingToggle = false;
        }
        applyActiveState(false);
    }

    void dispose() {
        disposed = true;
        stopAutoRefresh();
        watcher.stop();
        scanGeneration++;
        searchToken++;
        int kept = arrangementClips.size();
        if (kept > 0) ClipPanelHooks.log("Clip Panel closed with its browser; let go of " + kept + " decoded clip(s)");
        arrangementClips.clear();
        allEntries = List.of();
        rows.clear();
        selectedRow = null;
    }

    private dBp rescanButton(String label) {
        BcP pressed = new BcP(false);
        dBp button = dBp.sxw(pressed);
        button.FUU(label);
        button.cAX("Borderless");
        pressed.addListener(ev -> {
            if (pressed.getBoolValue()) {
                pressed.setBoolValue(false);
                lastSnapshotKey = "";
                refreshClips(true);
            }
        });
        return button;
    }

    private dws failedMessage() {
        dXW row = dXW.FUU(4);
        row.cyM(0.5f);
        row.gs(dwm.nRx("Couldn't read the project's clips."));
        row.dmb();
        row.gs(rescanButton("Rescan"));
        return row;
    }

    // ---------- Search ----------

    /** Applies the search once typing pauses. */
    private void search(String query) {
        if (query.equals(searchQuery)) return;
        searchQuery = query;
        typing = true;
        searchPending = true;
        if (!searchLogged) {
            searchLogged = true;
            ClipPanelHooks.log("first search: " + query.length() + " character(s)");
        }
        int token = ++searchToken;
        REFRESH_EXEC.schedule(() -> {
            try {
                dqY.qXe().asyncExec(() -> {
                    if (token == searchToken) searchNow();
                });
            } catch (Throwable ignored) {
            }
        }, SEARCH_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    private void searchNow() {
        if (!searchPending || disposed) return;
        searchPending = false;
        applyFilter();
    }

    // ---------- Keys ----------

    /**
     * Up and Down move the selection, from the search field too; Enter in the search field selects the first match.
     * All other keys are left to Bitwig. True when the key was used.
     */
    private boolean keyDown(eqG press) {
        try {
            if (!isActive()) return false;
            eqD key = press.Nr() != null ? press.Nr() : press.FUU(); // the key as typed, else the physical key
            String name = key == null || key.oUy == null ? "" : key.oUy.toLowerCase(Locale.ROOT);
            boolean up = name.equals("up"), down = name.equals("down"), enter = name.equals("enter");
            if (!up && !down && !enter) return false;
            eqJ modifiers = press.VWV();
            int bits = modifiers == null ? 0 : modifiers.byo();
            if (!keyLogged) {
                keyLogged = true;
                ClipPanelHooks.log("first key in the list: '" + name + "', modifiers " + bits);
            }
            if ((bits & ANY_MODIFIER) != 0 || (enter && !typing)) return false;
            searchNow(); // keys don't wait for the typing pause
            int to = enter ? ClipList.step(visible, -1, 1) : ClipList.step(visible, selectedIndex(), up ? -1 : 1);
            if (to < 0) return true;
            ClipRow row = rows.get(to);
            if (row != selectedRow || !detailsPane.uKt()) selectRow(row, row.entry, selectionColor());
            focusList();
            dqY.qXe().asyncExec(() -> reveal(row)); // after the layout: a search may just have moved the rows
            return true;
        } catch (Throwable t) {
            ClipPanelHooks.logError("handling a key failed", t);
            return false;
        }
    }

    private int selectedIndex() {
        return selectedRow == null ? -1 : rows.indexOf(selectedRow);
    }

    private void focusList() {
        typing = false;
        try {
            listCol.ju_();
        } catch (Throwable ignored) {
            // not in a window
        }
    }

    /** Scrolls the list just far enough to show the row. */
    private void reveal(ClipRow row) {
        if (disposed || !rows.contains(row)) return;
        try {
            dVk viewport = dVk.sxw(row, hGj.PDZ);
            if (viewport == null) return; // everything fits
            dUD scroll = viewport.upb(hGj.PDZ);
            double top = epF.PDZ(row, 0.0, viewport, hGj.PDZ);
            double bottom = epF.PDZ(row, (double) row.COd(), viewport, hGj.PDZ);
            double by = top < 0 ? top : Math.max(0, bottom - scroll.Rik());
            if (by != 0) scroll.PDZ(scroll.PL() + (long) (by < 0 ? Math.floor(by) : Math.ceil(by)));
        } catch (Throwable t) {
            ClipPanelHooks.logError("scrolling to a clip failed", t);
        }
    }

    private egT selectionColor() {
        try {
            return browser.iEL().voz();
        } catch (Throwable t) {
            return null;
        }
    }

    private dws buildQuickSourceButton() {
        dse icon = dse.sxw("browser/kind_clip.svg", egT.PDZ);
        SAo iconSize = new SAo(20);
        icon.a_(iconSize);
        icon.PDZ(iconSize);

        dBp btn = dBp.PDZ(icon, NO_OP_BUTTON_STYLE);
        btn.PDZ(btn.BAQ(), activeProp);
        btn.cAX("Borderless");
        SAo size = new SAo(QUICK_BUTTON_SIZE);
        btn.a_(size);
        btn.PDZ(size);

        activeProp.addListener(ev -> {
            if (disposed || updatingToggle) return;
            applyActiveState(activeProp.getBoolValue());
        });
        return btn;
    }

    /** "All" filter button using Bitwig's monochrome browser/all.svg icon. */
    private dBp buildAllFilterButton() {
        BcP prop = new BcP(true);
        filterProps.put(ClipKind.ALL, prop);

        dBp btn = dBp.sxw(prop);
        btn.VWV("browser/all.svg");
        SAo size = new SAo(FILTER_BUTTON_SIZE);
        btn.a_(size);
        btn.PDZ(size);
        btn.sxw(18.0 / 34.0);
        attachFilterListener(ClipKind.ALL, prop);
        return btn;
    }

    /** Note / Audio / Automation filter button using Bitwig's full-color clip SVG icon. */
    private dBp buildIconFilterButton(ClipKind kind) {
        BcP prop = new BcP(false);
        filterProps.put(kind, prop);

        dse icon = dse.sxw(kind.iconPath(), egT.PDZ);
        SAo iconSize = new SAo(FILTER_ICON_SIZE);
        icon.a_(iconSize);
        icon.PDZ(iconSize);

        dBp btn = dBp.PDZ(icon, NO_OP_BUTTON_STYLE);
        btn.PDZ(btn.BAQ(), prop);
        SAo size = new SAo(FILTER_BUTTON_SIZE);
        btn.a_(size);
        btn.PDZ(size);
        attachFilterListener(kind, prop);
        return btn;
    }

    private void attachFilterListener(ClipKind kind, BcP prop) {
        prop.addListener(ev -> {
            if (disposed || updatingFilters) return;
            updatingFilters = true;
            try {
                selectedKind = kind;
                for (Map.Entry<ClipKind, BcP> e : filterProps.entrySet()) {
                    e.getValue().setBoolValue(e.getKey() == kind);
                }
            } finally {
                updatingFilters = false;
            }
            applyFilter();
        });
    }

    private void applyActiveState(boolean active) {
        if (disposed) return;
        try {
            if (active) {
                if (toolbar != null && toolbar.rTt() != null && toolbar.rTt().getBoolValue()) {
                    toolbar.rTt().setBoolValue(false);
                }
                savedVisibility.clear();
                for (dws row : bitwigBodyRows) {
                    savedVisibility.add(row.uKt());
                    row.t_(false);
                }
                panelRoot.t_(true);
                lastSnapshotKey = "";
                refreshClips(true);
                startAutoRefresh();
            } else {
                stopAutoRefresh();
                watcher.stop();
                panelRoot.t_(false);
                for (int i = 0; i < bitwigBodyRows.size(); i++) {
                    boolean wasVisible = i < savedVisibility.size() ? savedVisibility.get(i) : true;
                    bitwigBodyRows.get(i).t_(wasVisible);
                }
            }
        } catch (Throwable t) {
            ClipPanelHooks.logError("applyActiveState(" + active + ") failed", t);
        }
    }

    private void startAutoRefresh() {
        stopAutoRefresh();
        refreshTask = REFRESH_EXEC.scheduleWithFixedDelay(() -> {
            if (disposed || !activeProp.getBoolValue()) return;
            try {
                dqY.qXe().asyncExec(() -> {
                    if (!disposed && activeProp.getBoolValue() && watcher.needsScan(currentProject())) {
                        if (changeScansLogged < 20) {
                            changeScansLogged++;
                            ClipPanelHooks.log("Rescan: the project changed (" + watcher.lastSource() + ")"
                                    + (changeScansLogged == 20 ? "; not logging further rescans" : ""));
                        }
                        refreshClips(false);
                    }
                });
            } catch (Throwable ignored) {
            }
        }, AUTO_REFRESH_MS, AUTO_REFRESH_MS, TimeUnit.MILLISECONDS);
    }

    private void stopAutoRefresh() {
        ScheduledFuture<?> task = refreshTask;
        refreshTask = null;
        if (task != null) {
            task.cancel(false);
        }
    }

    private Object currentProject() {
        try {
            return browser.Njf();
        } catch (Throwable t) {
            ClipPanelHooks.logError("Reading browser project failed", t);
            return null;
        }
    }

    void refreshClips(boolean showScanning) {
        if (disposed) return;
        final int gen = ++scanGeneration;
        if (showScanning) {
            statusLabel.beK("Scanning project clips...");
        }
        Object project = currentProject();
        if (showScanning) watcher.watch(project);
        ClipScanner.scan(project, arrangementClips, () -> disposed || gen != scanGeneration, result -> {
            if (disposed || gen != scanGeneration) return;
            failedRow.t_(result.failed());
            if (result.failed()) { // the last list that worked stays
                lastSnapshotKey = "";
                applyFilter();
                return;
            }
            try {
                ClipPreviewCanvas.warmAudio(result.uniqueClips(), 3);
            } catch (Throwable t) {
                ClipPanelHooks.logError("Warming audio previews failed", t);
            }
            String snapKey = snapshotKey(result);
            if (snapKey.equals(lastSnapshotKey)) {
                if (showScanning) applyFilter(); // puts the count back in the status line
                return;
            }
            this.lastSnapshotKey = snapKey;
            this.allEntries = result.uniqueClips();
            this.arrangementIndex = result.index();
            this.totalRawCount = result.totalClips();
            rebuildListRows();
        });
    }

    private static String snapshotKey(ClipScanner.ScanResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append(result.totalClips()).append(':').append(result.index().activeId()).append(':');
        for (ClipEntry e : result.uniqueClips()) {
            sb.append(e.fingerprint()).append('#').append(e.count()).append(e.arrangements()).append(';');
        }
        return sb.toString();
    }

    /** "Arrangements: Verse ●, Chorus" in the index's order (● = on screen); empty without the Arrangements mod. */
    private String arrangementsLine(ClipEntry entry) {
        ArrangementsBridge.Index index = arrangementIndex;
        if (!index.present() || entry.arrangements().isEmpty()) return "";
        List<String> names = new ArrayList<>();
        String active = index.activeName();
        for (ArrangementsBridge.Arrangement a : index.arrangements()) {
            if (entry.arrangements().contains(a.name()) && !names.contains(a.name())) names.add(a.name());
        }
        for (String n : entry.arrangements()) if (!names.contains(n)) names.add(n);
        StringBuilder sb = new StringBuilder(names.size() == 1 ? "Arrangement: " : "Arrangements: ");
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(names.get(i));
            if (names.get(i).equals(active)) sb.append(" ●");
        }
        return sb.toString();
    }

    private void selectRow(ClipRow row, ClipEntry entry, egT selectBg) {
        if (entry == null) return;
        selectedFingerprint = entry.fingerprint();
        if (selectedRow != null && selectedRow != row) {
            try {
                selectedRow.cyM(egT.PDZ);
            } catch (Throwable ignored) {
            }
        }
        selectedRow = row;
        if (row != null && selectBg != null) {
            try {
                row.cyM(selectBg);
            } catch (Throwable ignored) {
            }
        }
        updateDetailsPane(entry, false);
    }

    /** {@code keepPreview}: a preview that already shows this clip isn't read again. */
    private void updateDetailsPane(ClipEntry entry, boolean keepPreview) {
        // Show the pane before painting so the canvas is "showing" when it requests its repaint.
        try {
            detailsPane.t_(entry != null);
        } catch (Throwable ignored) {
        }
        if (!keepPreview || !previewCanvas.shows(entry)) previewCanvas.setEntry(entry);
        if (entry == null) {
            detailTitle.beK("Select a clip");
            detailType.beK("");
            detailTrack.beK("");
            detailLength.beK("");
            detailCopies.beK("");
            detailArrangements.beK("");
            return;
        }
        String typeStr = switch (entry.kind()) {
            case NOTE -> "Type: Note Clip";
            case AUDIO -> "Type: Audio Clip";
            case AUTOMATION -> "Type: Automation Clip";
            case ALL -> "Type: Clip";
        };
        detailTitle.beK(entry.name());
        detailType.beK(typeStr);
        detailTrack.beK(entry.trackName().isEmpty() ? "Track: —" : "Track: " + entry.trackName());
        detailLength.beK("Length: " + entry.formattedLength());
        detailCopies.beK(entry.count() > 1
                ? "Copies: " + entry.count() + " identical in project"
                : "Copies: 1 (unique)");
        detailArrangements.beK(arrangementsLine(entry));
    }

    private void addEmptyRow() {
        emptyLabel = dwm.nRx("");
        emptyRow = doR.sxw(emptyLabel, 6, 6, 8, 8);
        emptyRow.t_(false);
        listCol.gs(emptyRow);
    }

    /** New rows for {@link #allEntries}, after a scan found something new. */
    private void rebuildListRows() {
        if (disposed) return;
        try {
            listCol.vnG();
            rows.clear();
            selectedRow = null;
            egT selectBg = selectionColor();
            for (ClipEntry entry : allEntries) {
                boolean isSelected = entry.fingerprint().equals(selectedFingerprint);
                ClipRow[] holder = new ClipRow[1];
                ClipRow row = ClipRow.create(entry, isSelected, selectBg, () -> {
                    selectRow(holder[0], entry, selectBg);
                    focusList();
                }, this::focusList);
                holder[0] = row;
                if (isSelected) selectedRow = row;
                listCol.gs(row);
                rows.add(row);
            }
            addEmptyRow();
            applyFilter();
        } catch (Throwable t) {
            ClipPanelHooks.logError("rebuildListRows failed", t);
        }
    }

    /** Shows the rows that match the kind and the search, and updates the status line and the details. */
    private void applyFilter() {
        if (disposed) return;
        try {
            searchPending = false;
            visible = new boolean[rows.size()];
            int shown = 0;
            ClipEntry selectedEntry = null;
            for (int i = 0; i < visible.length; i++) {
                ClipRow row = rows.get(i);
                visible[i] = ClipList.matches(row.entry, selectedKind, searchQuery);
                if (row.uKt() != visible[i]) row.t_(visible[i]);
                if (!visible[i]) continue;
                shown++;
                if (row == selectedRow) selectedEntry = row.entry;
            }
            boolean failed = failedRow.uKt();
            emptyRow.t_(shown == 0 && !(failed && rows.isEmpty()));
            emptyLabel.beK(rows.isEmpty() ? "No clips in project" : "No matching clips");
            updateDetailsPane(selectedEntry, true);

            int dupRemoved = Math.max(0, totalRawCount - allEntries.size());
            String summary = shown + (shown == 1 ? " clip" : " clips");
            if (dupRemoved > 0) {
                summary += " (" + dupRemoved + " duplicate" + (dupRemoved == 1 ? "" : "s") + " hidden)";
            }
            if (failed) summary = rows.isEmpty() ? "" : summary + ", from the last scan that worked";
            statusLabel.beK(summary);
        } catch (Throwable t) {
            ClipPanelHooks.logError("filtering the list failed", t);
        }
    }

    /**
     * Builds Bitwig's unified clip clipboard/drag payload ({@link PFV}) set to COPY mode
     * ({@code payload.beI(true)}), with {@code originTime = owner.ie()} so the dragged clip
     * aligns directly with the cursor. Works for Note, Audio, and Bitwig 6 Automation clips.
     */
    private static Object buildDragPayload(Object clipObj) {
        try {
            if (!(clipObj instanceof fuq clip) || !(clipObj instanceof hjh modelObj)) {
                return clipObj;
            }
            LKG owner = findAncestor(modelObj, LKG.class);
            if (owner == null && modelObj instanceof LKG self) {
                owner = self;
            }
            if (owner != null) {
                Q3L payload = new Q3L(List.of(clip), owner, owner.rTt(), null);
                payload.sxw(true); // COPY instead of MOVE
                return payload;
            }
        } catch (Throwable t) {
            ClipPanelHooks.logError("buildDragPayload failed", t);
        }
        return clipObj;
    }

    private static <T> T findAncestor(hjh start, Class<T> type) {
        for (hjh cur = start.K_(); cur != null; cur = cur.K_()) {
            if (type.isInstance(cur)) {
                return type.cast(cur);
            }
        }
        return null;
    }

    /** A staged clip whose drag-finished callback hasn't run yet; removed before the next staging as a safety net. */
    private static ArrangementsBridge.Staged pendingStaged;

    private static void unstagePending() {
        ArrangementsBridge.Staged leftover = pendingStaged;
        pendingStaged = null;
        if (leftover != null) {
            ClipPanelHooks.log("drag: removing a staged clip left over from an earlier drag");
            ArrangementsBridge.unstage(leftover);
        }
    }

    /** A column that takes keys: a click or an arrow key gives the list the keyboard, and Bitwig asks the parents too. */
    private static final class KeyColumn extends dXW {
        private java.util.function.Predicate<eqG> keys;

        static KeyColumn create(int gap, java.util.function.Predicate<eqG> keys) {
            KeyColumn column = new KeyColumn();
            column.upb(hGj.PDZ); // vertical
            column.H_();
            column.VWV(gap);
            column.keys = keys;
            return column;
        }

        @Override
        public boolean PDZ(eqG key) {
            return keys != null && keys.test(key) || super.PDZ(key);
        }
    }

    /** One native-looking, selectable, draggable clip row in the Clip Panel list. */
    private static final class ClipRow extends dXW {
        private final ClipEntry entry;
        private final Runnable onSelect;
        private final Runnable onRelease;

        private ClipRow(ClipEntry entry, Runnable onSelect, Runnable onRelease) {
            this.entry = entry;
            this.onSelect = onSelect;
            this.onRelease = onRelease;
        }

        static ClipRow create(ClipEntry entry, boolean selected, egT selectBg, Runnable onSelect,
                              Runnable onRelease) {
            ClipRow row = new ClipRow(entry, onSelect, onRelease);
            row.upb(hGj.sxw); // horizontal
            row.H_();         // Bitwig 2-phase widget init
            row.VWV(6);       // horizontal gap
            row.cyM(0.5f);    // vertical center
            if (selected && selectBg != null) {
                row.cyM(selectBg);
            }

            // Full-color native Bitwig clip icon (cyan Note, orange Audio, Automation)
            dse icon = dse.sxw(entry.kind().iconPath(), egT.PDZ);
            SAo iconSize = new SAo(ROW_ICON_SIZE);
            icon.a_(iconSize);
            icon.PDZ(iconSize);
            icon.MdY(true);
            doR iconPad = doR.sxw(icon, 4, 0, 3, 3);
            iconPad.MdY(true);
            row.gs(iconPad);

            // Clip name
            dwm nameLabel = dwm.gou(entry.name());
            nameLabel.MdY(true);
            row.sxw(nameLabel, 1.0f);

            // Replicate count badge (when > 1)
            String badge = entry.countBadge();
            if (!badge.isEmpty()) {
                dwm badgeLabel = dwm.gou(badge);
                badgeLabel.MdY(true);
                row.gs(badgeLabel);
            }

            // Subtle track name on right
            if (!entry.trackName().isEmpty()) {
                dwm trackLabel = dwm.nRx(entry.trackName());
                trackLabel.MdY(true);
                doR trackPad = doR.sxw(trackLabel, 2, 6, 0, 0);
                trackPad.MdY(true);
                row.gs(trackPad);
            }
            return row;
        }

        @Override
        public boolean h_(double x, double y) {
            return true; // make the entire row bounds hit-testable for click & drag-and-drop
        }

        @Override
        public dtg sxw(eqK button, double x, double y, eqJ modifiers, int clickCount) {
            if (button == eqK.sxw) { // SELECTION (left mouse button)
                // Do NOT select here: Bitwig also calls this handler while hovering, as a
                // "would a click be handled here?" probe (dwF.beI(x, y, mods, rect) -> boolean),
                // and to build status-bar hints. Only a real press delivers a dLf event to the controller.
                return new dKe() {
                    @Override
                    public void sxw(dKW press) {
                        super.sxw(press);
                        if (onSelect != null) {
                            try {
                                onSelect.run();
                            } catch (Throwable t) {
                                ClipPanelHooks.logError("Clip row select failed", t);
                            }
                        }
                    }

                    @Override
                    public void sxw(dKX release) {
                        super.sxw(release);
                        onRelease.run(); // Bitwig's own click handling can take the keyboard back after the press
                    }

                    /** A fresh copy of a hidden-arrangement clip, put on its track only for this drag. */
                    private ArrangementsBridge.Staged staged;

                    @Override
                    public void sxw(epY drag) {
                        Object clip = entry.clip();
                        if (clip == null) return;
                        ArrangementsBridge.ParkedClip parked = entry.origin();
                        if (parked != null) {
                            // Bitwig's clip drag (PFV) needs a clip that sits on a track: stage a copy first.
                            unstagePending();
                            staged = ArrangementsBridge.stage(parked);
                            if (staged == null) return;
                            pendingStaged = staged;
                            clip = staged.clip();
                        }
                        Object payload = buildDragPayload(clip);
                        if (payload == null) return;
                        drag.sxw(payload);
                    }

                    /** Drag finished (dropped or cancelled): take the staged copy off again, after the drop is done. */
                    @Override
                    public void sxw(epR finished) {
                        super.sxw(finished);
                        ArrangementsBridge.Staged done = staged;
                        staged = null;
                        if (done == null) return;
                        try {
                            dqY.qXe().asyncExec(() -> {
                                if (pendingStaged == done) pendingStaged = null;
                                ArrangementsBridge.unstage(done);
                            });
                        } catch (Throwable t) {
                            ClipPanelHooks.logError("drag: scheduling cleanup failed", t);
                        }
                    }
                };
            }
            return super.sxw(button, x, y, modifiers, clickCount);
        }
    }
}
