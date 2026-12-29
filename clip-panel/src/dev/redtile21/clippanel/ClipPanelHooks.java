package dev.redtile21.clippanel;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import bitwig.obf.Ws;  // Quick Source descriptor
import bitwig.obf.cCR; // Quick Sources toolbar
import bitwig.obf.cHe; // Side Browser's Quick Sources toolbar subclass
import bitwig.obf.cHg; // Side Browser
import bitwig.obf.dXW; // row/column box container
import bitwig.obf.dws; // base widget
import bitwig.obf.dxh; // container base
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;
import bml.api.This;

/**
 * Patchbay hook host for Browser: Clip Panel.
 *
 * <p>Uses only {@code BEFORE_RETURN} and {@code ENTRY} hooks so it never collides with
 * {@code browser-framework}'s {@code REPLACE_CALL} hooks on the Side Browser.
 */
public final class ClipPanelHooks {
    private static final Bml.Mod MOD = Bml.mod("clip-panel");
    private static final int MAX_LOG_ERRORS = 40;
    private static final AtomicInteger ERROR_COUNT = new AtomicInteger();
    private static final AtomicBoolean PROBE_LOGGED = new AtomicBoolean();

    private static final ThreadLocal<cHg> BUILDING = new ThreadLocal<>();

    /** Weak views: a view refers to its browser, so a strong one would keep its own key. Its button keeps it alive. */
    private static final Map<cHg, WeakReference<ClipPanelView>> VIEWS_BY_BROWSER =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<cCR, WeakReference<ClipPanelView>> VIEWS_BY_TOOLBAR =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ClipPanelHooks() {
    }

    private static ClipPanelView view(WeakReference<ClipPanelView> known) {
        return known == null ? null : known.get();
    }

    static void log(String message) {
        try {
            MOD.log(message);
        } catch (Throwable ignored) {
        }
    }

    static void logError(String message, Throwable t) {
        if (ERROR_COUNT.incrementAndGet() <= MAX_LOG_ERRORS) {
            try {
                MOD.log(message, t);
            } catch (Throwable ignored) {
            }
        }
    }

    /** Captures the Side Browser at ENTRY because {@code this} is dead in the stackmap at Gef's return. */
    @Hook(
            target = cHg.class,
            method = "PDZ(Lcom/bitwig/flt/document/core/iface/esF;LJv;Lcom/bitwig/flt/document_view_settings/A1A;)V",
            at = At.ENTRY,
            id = "side-browser-starts"
    )
    public static void sideBrowserStarts(@This cHg browser) {
        BUILDING.set(browser);
    }

    /**
     * Runs right after Bitwig finishes laying out a Side Browser ({@code cHs.Gef}).
     * Takes zero parameters so deep-verify never fails on dead {@code local 0} at return.
     */
    @Hook(
            target = cHg.class,
            method = "PDZ(Lcom/bitwig/flt/document/core/iface/esF;LJv;Lcom/bitwig/flt/document_view_settings/A1A;)V",
            at = At.BEFORE_RETURN,
            id = "attach-clip-panel"
    )
    public static void sideBrowserBuilt() {
        cHg browser = BUILDING.get();
        BUILDING.remove();
        try {
            if (browser == null || VIEWS_BY_BROWSER.containsKey(browser)) return;

            cCR toolbar = browser.VWV;
            if (!(toolbar instanceof cHe)) return; // Side Browser toolbar only

            // Locate the Side Browser's root vertical dXL column via its source-header child (GwM)
            dws header = browser.nRx;
            if (header == null) return;
            dws parent = header.alq();
            if (!(parent instanceof dXW rootCol)) return;

            // Children 0 = padded toolbar, 1 = separator; children 2..N-1 = Bitwig body rows
            List<dws> children = rootCol.jm_();
            if (children == null || children.size() < 3) return;
            List<dws> bodyRows = new ArrayList<>();
            for (int i = 2; i < children.size(); i++) {
                bodyRows.add(children.get(i));
            }

            ClipPanelView view = new ClipPanelView(browser, toolbar, rootCol, bodyRows);

            // Insert our Quick Source toggle button into toolbar's horizontal dXL row
            if (insertIntoToolbar(toolbar, view.quickSourceButton())) {
                VIEWS_BY_BROWSER.put(browser, new WeakReference<>(view));
                VIEWS_BY_TOOLBAR.put(toolbar, new WeakReference<>(view));
                if (PROBE_LOGGED.compareAndSet(false, true)) {
                    log("Clip Panel attached to Side Browser (" + bodyRows.size() + " body rows)");
                }
            } else {
                view.dispose();
            }
        } catch (Throwable t) {
            logError("sideBrowserBuilt hook failed", t);
        }
    }

    /** Disposes our per-browser view cleanly before the Side Browser is torn down. */
    @Hook(target = cHg.class, method = "iy_()V", at = At.ENTRY, id = "dispose-clip-panel")
    public static void sideBrowserDisposed(@This cHg browser) {
        try {
            if (browser == null) return;
            ClipPanelView view = view(VIEWS_BY_BROWSER.remove(browser));
            if (view != null) {
                view.dispose();
            }
            cCR toolbar = browser.VWV;
            if (toolbar != null) {
                VIEWS_BY_TOOLBAR.remove(toolbar);
            }
        } catch (Throwable t) {
            logError("sideBrowserDisposed hook failed", t);
        }
    }

    /** Exits Clip Panel mode whenever the user clicks one of Bitwig's native Quick Sources. */
    @Hook(target = cCR.class, method = "sxw(LWs;)V", at = At.ENTRY, id = "native-quick-source-selected")
    public static void nativeQuickSourceSelected(@This cCR toolbar) {
        try {
            if (toolbar == null) return;
            ClipPanelView view = view(VIEWS_BY_TOOLBAR.get(toolbar));
            if (view != null && view.isActive()) {
                view.deactivate();
            }
        } catch (Throwable t) {
            logError("nativeQuickSourceSelected hook failed", t);
        }
    }

    private static boolean insertIntoToolbar(cCR toolbar, dws button) {
        dXW row = findToolbarRow(toolbar, 0);
        if (row == null) return false;
        List<dws> children = row.jm_();
        // Toolbar row is [allSourcesBtn, 6px spacer, cHd quickSourceRow, trailing flexible spacer]
        int insertAt = children != null && children.size() >= 1 ? children.size() - 1 : 0;
        row.FUU(button, insertAt);
        return true;
    }

    private static dXW findToolbarRow(dws node, int depth) {
        if (node == null || depth > 4) return null;
        if (node instanceof dXW box) return box;
        if (node instanceof dxh container) {
            List<dws> children = container.jm_();
            if (children != null) {
                for (dws child : children) {
                    dXW found = findToolbarRow(child, depth + 1);
                    if (found != null) return found;
                }
            }
        }
        return null;
    }
}
