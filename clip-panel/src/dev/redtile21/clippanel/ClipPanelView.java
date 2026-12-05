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

import bitwig.obf.BVS; // clip interface (Note, Audio, Automation)
import bitwig.obf.CNg; // standalone observable boolean (lIU)
import bitwig.obf.PFV; // unified clip drag/clipboard payload (Note, Audio, Automation)
import bitwig.obf.VfZ; // clip / timeline owner (for PFV drag payload)
import bitwig.obf.cDe; // Quick Sources toolbar
import bitwig.obf.cHs; // Side Browser
import bitwig.obf.cjx; // fixed layout size (HLP)
import bitwig.obf.dAx; // button content style adapter
import bitwig.obf.dBC; // toggle button
import bitwig.obf.dKo; // drag-source gesture controller
import bitwig.obf.epE; // drag session (dKo.beI(epD) = drag finished)
import bitwig.obf.dLf; // mouse-press event (delivered to the controller only on a real press)
import bitwig.obf.dUr; // scroll pane
import bitwig.obf.dXL; // horizontal/vertical box container
import bitwig.obf.dYZ; // horizontal separator
import bitwig.obf.doV; // padded widget
import bitwig.obf.drf; // Bitwig UI event loop
import bitwig.obf.dsq; // full-color native SVG icon widget
import bitwig.obf.dtt; // mouse/gesture controller
import bitwig.obf.dwF; // base widget
import bitwig.obf.dwy; // label
import bitwig.obf.eeb; // native search field
import bitwig.obf.eeg; // search field filter factory
import bitwig.obf.egG; // color role (egG.Gef = transparent/no tint)
import bitwig.obf.ehb; // font style (for dAx adapter)
import bitwig.obf.epL; // drag payload
import bitwig.obf.eqw; // modifier keys
import bitwig.obf.eqx; // mouse button enum
import com.bitwig.base.geom.mLC; // orientation enum
import com.bitwig.ramona.core.ytz; // Ramona model object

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

    private static final dAx NO_OP_BUTTON_STYLE = new dAx() {
        @Override public void sCA(dwF w, egG c) {}
        @Override public void Gef(dwF w, egG c) {}
        @Override public void Gef(dwF w, String s) {}
        @Override public void beI(dwF w, double d) {}
        @Override public void beI(dwF w, egG c) {}
        @Override public void beI(dwF w, ehb f) {}
        @Override public void beI(dwF w, String s) {}
    };

    private final cHs browser;
    private final cDe toolbar;
    private final List<dwF> bitwigBodyRows;
    private final List<Boolean> savedVisibility = new ArrayList<>();

    private final CNg activeProp = new CNg(false);
    private final dwF quickSourceButton;
    private final dwF panelRoot;

    private final Map<ClipKind, CNg> filterProps = new EnumMap<>(ClipKind.class);
    private final dXL listCol;
    private final dwy statusLabel;

    // Details pane preview + labels
    private final ClipPreviewCanvas previewCanvas;
    private final dwy detailTitle;
    private final dwy detailType;
    private final dwy detailTrack;
    private final dwy detailLength;
    private final dwy detailCopies;
    private final dwy detailArrangements;
    private ArrangementsBridge.Index arrangementIndex = ArrangementsBridge.NONE;
    private final dwF detailsPane;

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

    ClipPanelView(cHs browser, cDe toolbar, dXL rootCol, List<dwF> bitwigBodyRows) {
        this.browser = browser;
        this.toolbar = toolbar;
        this.bitwigBodyRows = new ArrayList<>(bitwigBodyRows);

        // 1. Quick Source toolbar icon button (full-color native Bitwig clip tile icon)
        this.quickSourceButton = buildQuickSourceButton();

        // 2. Clip Panel body
        dXL col = dXL.unz(4);

        // Header row: "Project Clips" centered + Refresh button on right
        dXL headerRow = dXL.BBg(4);
        headerRow.unz(0.5f);
        headerRow.ocs();
        headerRow.IvP(dwy.LYs("Project Clips"));
        headerRow.ocs();
        CNg refreshProp = new CNg(false);
        dBC refreshBtn = dBC.beI(refreshProp);
        refreshBtn.BBg("Refresh");
        refreshBtn.PJ3("Borderless");
        refreshProp.addListener(ev -> {
            if (refreshProp.getBoolValue()) {
                refreshProp.setBoolValue(false);
                lastSnapshotKey = "";
                refreshClips(true);
            }
        });
        headerRow.IvP(refreshBtn);
        col.IvP(doV.beI(headerRow, 7, 7, 6, 0));

        // Filter icon buttons row: All / Note / Audio / Automation (native full-color icons!)
        dXL filterRow = dXL.BBg(6);
        filterRow.unz(0.5f);
        filterRow.ocs();
        filterRow.IvP(buildAllFilterButton());
        filterRow.IvP(buildIconFilterButton(ClipKind.NOTE));
        filterRow.IvP(buildIconFilterButton(ClipKind.AUDIO));
        filterRow.IvP(buildIconFilterButton(ClipKind.AUTOMATION));
        filterRow.ocs();
        col.IvP(doV.beI(filterRow, 7, 7, 2, 2));

        // Native search field
        eeb searchField = eeb.IKw();
        searchField.beI((eeg) query -> {
            searchQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            rebuildListRows();
            return null;
        });
        col.IvP(doV.beI(searchField, 7, 7, 0, 2));

        // Status / summary line
        this.statusLabel = dwy.GwM("0 clips");
        col.IvP(doV.beI(statusLabel, 9, 7, 0, 2));

        // Dark native browser results list (matches Bitwig's results pane background egM.VNw())
        this.listCol = dXL.unz(1);
        dUr scrollPane = dUr.Gef(doV.beI(listCol, 4, 4, 4, 6));
        try {
            scrollPane.unz(browser.mum().VNw());
        } catch (Throwable ignored) {
        }
        col.beI(scrollPane, 1.0f);

        // Separator + Details / Metadata pane below the list
        dYZ sep = dYZ.IKw();
        try {
            sep.unz(browser.mum().MvA());
        } catch (Throwable ignored) {
        }
        col.IvP(sep);

        dXL detailsCol = dXL.unz(2);
        this.previewCanvas = ClipPreviewCanvas.create();
        this.detailTitle = dwy.LYs("Select a clip");
        this.detailType = dwy.GwM("");
        this.detailTrack = dwy.GwM("");
        this.detailLength = dwy.GwM("");
        this.detailCopies = dwy.GwM("");
        this.detailArrangements = dwy.GwM("");
        detailsCol.IvP(doV.beI(previewCanvas, 0, 0, 0, 4));
        detailsCol.IvP(detailTitle);
        detailsCol.IvP(detailType);
        detailsCol.IvP(detailTrack);
        detailsCol.IvP(detailLength);
        detailsCol.IvP(detailCopies);
        detailsCol.IvP(detailArrangements);
        this.detailsPane = doV.beI(detailsCol, 8, 8, 5, 7);
        this.detailsPane.t_(false); // only shown once a clip is clicked
        col.IvP(this.detailsPane);

        this.panelRoot = col;
        this.panelRoot.t_(false);

        // Attach to Side Browser root column (child 5, initially hidden)
        rootCol.beI(this.panelRoot, 1.0f);

        // Listen to toolbar "All Sources" toggle so opening All Sources exits Clip Panel
        try {
            if (toolbar != null && toolbar.ie() != null) {
                toolbar.ie().addListener(ev -> {
                    if (activeProp.getBoolValue() && toolbar.ie().getBoolValue()) {
                        deactivate();
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }

    dwF quickSourceButton() {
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

    private dwF buildQuickSourceButton() {
        dsq icon = dsq.beI("browser/kind_clip.svg", egG.Gef);
        cjx iconSize = new cjx(20);
        icon.a_(iconSize);
        icon.Gef(iconSize);

        dBC btn = dBC.Gef(icon, NO_OP_BUTTON_STYLE);
        btn.Gef(btn.vce(), activeProp);
        btn.PJ3("Borderless");
        cjx size = new cjx(QUICK_BUTTON_SIZE);
        btn.a_(size);
        btn.Gef(size);

        activeProp.addListener(ev -> {
            if (disposed || updatingToggle) return;
            applyActiveState(activeProp.getBoolValue());
        });
        return btn;
    }

    /** "All" filter button using Bitwig's monochrome browser/all.svg icon. */
    private dBC buildAllFilterButton() {
        CNg prop = new CNg(true);
        filterProps.put(ClipKind.ALL, prop);

        dBC btn = dBC.beI(prop);
        btn.byf("browser/all.svg");
        cjx size = new cjx(FILTER_BUTTON_SIZE);
        btn.a_(size);
        btn.Gef(size);
        btn.beI(18.0 / 34.0);
        attachFilterListener(ClipKind.ALL, prop);
        return btn;
    }

    /** Note / Audio / Automation filter button using Bitwig's full-color clip SVG icon. */
    private dBC buildIconFilterButton(ClipKind kind) {
        CNg prop = new CNg(false);
        filterProps.put(kind, prop);

        dsq icon = dsq.beI(kind.iconPath(), egG.Gef);
        cjx iconSize = new cjx(FILTER_ICON_SIZE);
        icon.a_(iconSize);
        icon.Gef(iconSize);

        dBC btn = dBC.Gef(icon, NO_OP_BUTTON_STYLE);
        btn.Gef(btn.vce(), prop);
        cjx size = new cjx(FILTER_BUTTON_SIZE);
        btn.a_(size);
        btn.Gef(size);
        attachFilterListener(kind, prop);
        return btn;
    }

    private void attachFilterListener(ClipKind kind, CNg prop) {
        prop.addListener(ev -> {
            if (disposed || updatingFilters) return;
            updatingFilters = true;
            try {
                selectedKind = kind;
                for (Map.Entry<ClipKind, CNg> e : filterProps.entrySet()) {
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
                if (toolbar != null && toolbar.ie() != null && toolbar.ie().getBoolValue()) {
                    toolbar.ie().setBoolValue(false);
                }
                savedVisibility.clear();
                for (dwF row : bitwigBodyRows) {
                    savedVisibility.add(row.KrW());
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
                drf.EO().asyncExec(() -> {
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
            return browser.dNa();
        } catch (Throwable t) {
            ClipPanelHooks.logError("Reading browser project failed", t);
            return null;
        }
    }

    void refreshClips(boolean showScanning) {
        if (disposed) return;
        final int gen = ++scanGeneration;
        if (showScanning) {
            statusLabel.dvk("Scanning project clips...");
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

    private void selectRow(ClipRow row, ClipEntry entry, egG selectBg) {
        if (entry == null) return;
        selectedFingerprint = entry.fingerprint();
        if (selectedRow != null && selectedRow != row) {
            try {
                selectedRow.unz(egG.Gef);
            } catch (Throwable ignored) {
            }
        }
        selectedRow = row;
        if (row != null && selectBg != null) {
            try {
                row.unz(selectBg);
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
            detailTitle.dvk("Select a clip");
            detailType.dvk("");
            detailTrack.dvk("");
            detailLength.dvk("");
            detailCopies.dvk("");
            detailArrangements.dvk("");
            return;
        }
        String typeStr = switch (entry.kind()) {
            case NOTE -> "Type: Note Clip";
            case AUDIO -> "Type: Audio Clip";
            case AUTOMATION -> "Type: Automation Clip";
            case ALL -> "Type: Clip";
        };
        detailTitle.dvk(entry.name());
        detailType.dvk(typeStr);
        detailTrack.dvk(entry.trackName().isEmpty() ? "Track: —" : "Track: " + entry.trackName());
        detailLength.dvk("Length: " + entry.formattedLength());
        detailCopies.dvk(entry.count() > 1
                ? "Copies: " + entry.count() + " identical in project"
                : "Copies: 1 (unique)");
        detailArrangements.dvk(arrangementsLine(entry));
    }

    private void rebuildListRows() {
        if (disposed) return;
        try {
            listCol.PBq();
            selectedRow = null;
            int shown = 0;
            ClipEntry selectedEntry = null;
            egG selectBg = null;
            try {
                selectBg = browser.mum().MvA();
            } catch (Throwable ignored) {
            }
            final egG finalSelectBg = selectBg;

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
                listCol.IvP(row);
                shown++;
            }
            if (shown == 0) {
                String msg = allEntries.isEmpty()
                        ? "No clips in project"
                        : "No matching clips";
                listCol.IvP(doV.beI(dwy.GwM(msg), 6, 6, 8, 8));
            }
            updateDetailsPane(selectedEntry);

            int dupRemoved = Math.max(0, totalRawCount - allEntries.size());
            String summary = shown + (shown == 1 ? " clip" : " clips");
            if (dupRemoved > 0) {
                summary += " (" + dupRemoved + " duplicate" + (dupRemoved == 1 ? "" : "s") + " hidden)";
            }
            statusLabel.dvk(summary);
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
            if (!(clipObj instanceof BVS clip) || !(clipObj instanceof ytz modelObj)) {
                return clipObj;
            }
            VfZ owner = findAncestor(modelObj, VfZ.class);
            if (owner == null && modelObj instanceof VfZ self) {
                owner = self;
            }
            if (owner != null) {
                PFV payload = new PFV(List.of(clip), owner, owner.ie(), null);
                payload.beI(true); // COPY instead of MOVE
                return payload;
            }
        } catch (Throwable t) {
            ClipPanelHooks.logError("buildDragPayload failed", t);
        }
        return clipObj;
    }

    private static <T> T findAncestor(ytz start, Class<T> type) {
        for (ytz cur = start.K_(); cur != null; cur = cur.K_()) {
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
    private static final class ClipRow extends dXL {
        private final ClipEntry entry;
        private final Runnable onSelect;

        private ClipRow(ClipEntry entry, Runnable onSelect) {
            this.entry = entry;
            this.onSelect = onSelect;
        }

        static ClipRow create(ClipEntry entry, boolean selected, egG selectBg, Runnable onSelect) {
            ClipRow row = new ClipRow(entry, onSelect);
            row.MgQ(mLC.beI); // horizontal
            row.H_();         // Bitwig 2-phase widget init
            row.byf(6);       // horizontal gap
            row.unz(0.5f);    // vertical center
            if (selected && selectBg != null) {
                row.unz(selectBg);
            }

            // Full-color native Bitwig clip icon (cyan Note, orange Audio, Automation)
            dsq icon = dsq.beI(entry.kind().iconPath(), egG.Gef);
            cjx iconSize = new cjx(ROW_ICON_SIZE);
            icon.a_(iconSize);
            icon.Gef(iconSize);
            icon.IKw(true);
            doV iconPad = doV.beI(icon, 4, 0, 3, 3);
            iconPad.IKw(true);
            row.IvP(iconPad);

            // Clip name
            dwy nameLabel = dwy.LYs(entry.name());
            nameLabel.IKw(true);
            row.beI(nameLabel, 1.0f);

            // Replicate count badge (when > 1)
            String badge = entry.countBadge();
            if (!badge.isEmpty()) {
                dwy badgeLabel = dwy.LYs(badge);
                badgeLabel.IKw(true);
                row.IvP(badgeLabel);
            }

            // Subtle track name on right
            if (!entry.trackName().isEmpty()) {
                dwy trackLabel = dwy.GwM(entry.trackName());
                trackLabel.IKw(true);
                doV trackPad = doV.beI(trackLabel, 2, 6, 0, 0);
                trackPad.IKw(true);
                row.IvP(trackPad);
            }
            return row;
        }

        @Override
        public boolean h_(double x, double y) {
            return true; // make the entire row bounds hit-testable for click & drag-and-drop
        }

        @Override
        public dtt beI(eqx button, double x, double y, eqw modifiers, int clickCount) {
            if (button == eqx.beI) { // SELECTION (left mouse button)
                // Do NOT select here: Bitwig also calls this handler while hovering, as a
                // "would a click be handled here?" probe (dwF.beI(x, y, mods, rect) -> boolean),
                // and to build status-bar hints. Only a real press delivers a dLf event to the controller.
                return new dKo() {
                    @Override
                    public void beI(dLf press) {
                        super.beI(press);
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
                    public void beI(epL drag) {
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
                        drag.beI(payload);
                    }

                    /** Drag finished (dropped or cancelled): take the staged copy off again, after the drop is done. */
                    @Override
                    public void beI(epE finished) {
                        super.beI(finished);
                        ArrangementsBridge.Staged done = staged;
                        staged = null;
                        if (done == null) return;
                        try {
                            drf.EO().asyncExec(() -> {
                                if (pendingStaged == done) pendingStaged = null;
                                ArrangementsBridge.unstage(done);
                            });
                        } catch (Throwable t) {
                            ClipPanelHooks.logError("drag: scheduling cleanup failed", t);
                        }
                    }
                };
            }
            return super.beI(button, x, y, modifiers, clickCount);
        }
    }
}
