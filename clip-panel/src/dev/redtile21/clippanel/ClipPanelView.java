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
import bitwig.obf.eqJ; // modifier keys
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
    private final dXW listCol;
    private final dwm statusLabel;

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
        dXW col = dXW.cyM(4);

        // Header row: "Project Clips" centered + Refresh button on right
        dXW headerRow = dXW.FUU(4);
        headerRow.cyM(0.5f);
        headerRow.dmb();
        headerRow.gs(dwm.gou("Project Clips"));
        headerRow.dmb();
        BcP refreshProp = new BcP(false);
        dBp refreshBtn = dBp.sxw(refreshProp);
        refreshBtn.FUU("Refresh");
        refreshBtn.cAX("Borderless");
        refreshProp.addListener(ev -> {
            if (refreshProp.getBoolValue()) {
                refreshProp.setBoolValue(false);
                lastSnapshotKey = "";
                refreshClips(true);
            }
        });
        headerRow.gs(refreshBtn);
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
            searchQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            rebuildListRows();
            return null;
        });
        col.gs(doR.sxw(searchField, 7, 7, 0, 2));

        // Status / summary line
        this.statusLabel = dwm.nRx("0 clips");
        col.gs(doR.sxw(statusLabel, 9, 7, 0, 2));

        // Dark native browser results list (matches Bitwig's results pane background egM.VNw())
        this.listCol = dXW.cyM(1);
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
        allEntries = List.of();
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
            rebuildListRows();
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
        ClipScanner.scan(project, () -> disposed || gen != scanGeneration, result -> {
            if (disposed || gen != scanGeneration) return;
            try {
                ClipPreviewCanvas.warmAudio(result.uniqueClips(), 3);
            } catch (Throwable t) {
                ClipPanelHooks.logError("Warming audio previews failed", t);
            }
            String snapKey = snapshotKey(result);
            if (!showScanning && snapKey.equals(lastSnapshotKey)) {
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
        updateDetailsPane(entry);
    }

    private void updateDetailsPane(ClipEntry entry) {
        // Show the pane before painting so the canvas is "showing" when it requests its repaint.
        try {
            detailsPane.t_(entry != null);
        } catch (Throwable ignored) {
        }
        previewCanvas.setEntry(entry);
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

    private void rebuildListRows() {
        if (disposed) return;
        try {
            listCol.vnG();
            selectedRow = null;
            int shown = 0;
            ClipEntry selectedEntry = null;
            egT selectBg = null;
            try {
                selectBg = browser.iEL().voz();
            } catch (Throwable ignored) {
            }
            final egT finalSelectBg = selectBg;

            for (ClipEntry entry : allEntries) {
                if (selectedKind != ClipKind.ALL && entry.kind() != selectedKind) continue;
                if (!searchQuery.isEmpty()) {
                    String n = entry.name().toLowerCase(Locale.ROOT);
                    String tr = entry.trackName().toLowerCase(Locale.ROOT);
                    if (!n.contains(searchQuery) && !tr.contains(searchQuery)) continue;
                }
                boolean isSelected = entry.fingerprint().equals(selectedFingerprint);
                if (isSelected) selectedEntry = entry;
                ClipRow[] holder = new ClipRow[1];
                ClipRow row = ClipRow.create(entry, isSelected, finalSelectBg,
                        () -> selectRow(holder[0], entry, finalSelectBg));
                holder[0] = row;
                if (isSelected) selectedRow = row;
                listCol.gs(row);
                shown++;
            }
            if (shown == 0) {
                String msg = allEntries.isEmpty()
                        ? "No clips in project"
                        : "No matching clips";
                listCol.gs(doR.sxw(dwm.nRx(msg), 6, 6, 8, 8));
            }
            updateDetailsPane(selectedEntry);

            int dupRemoved = Math.max(0, totalRawCount - allEntries.size());
            String summary = shown + (shown == 1 ? " clip" : " clips");
            if (dupRemoved > 0) {
                summary += " (" + dupRemoved + " duplicate" + (dupRemoved == 1 ? "" : "s") + " hidden)";
            }
            statusLabel.beK(summary);
        } catch (Throwable t) {
            ClipPanelHooks.logError("rebuildListRows failed", t);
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

    /** One native-looking, selectable, draggable clip row in the Clip Panel list. */
    private static final class ClipRow extends dXW {
        private final ClipEntry entry;
        private final Runnable onSelect;

        private ClipRow(ClipEntry entry, Runnable onSelect) {
            this.entry = entry;
            this.onSelect = onSelect;
        }

        static ClipRow create(ClipEntry entry, boolean selected, egT selectBg, Runnable onSelect) {
            ClipRow row = new ClipRow(entry, onSelect);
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

                    /** A fresh copy of a hidden-arrangement clip, put on its track only for this drag. */
                    private ArrangementsBridge.Staged staged;

                    @Override
                    public void sxw(epY drag) {
                        Object clip = entry.clip();
                        if (clip == null) return;
                        ArrangementsBridge.ParkedClip parked = ArrangementsBridge.parkedOf(clip);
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
