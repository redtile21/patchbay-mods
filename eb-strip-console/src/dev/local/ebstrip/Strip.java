package dev.local.ebstrip;

import bitwig.obf.dqY;
import bitwig.obf.fwd;
import bitwig.obf.aCy;
import bitwig.obf.aDi;
import bitwig.obf.dws;
import bitwig.obf.dvT;
import bitwig.obf.rdG;
import bml.api.Bml;
import bml.notifications.Notifications;
import com.bitwig.flt.document.core.iface.esF;
import com.bitwig.flt.document.core.iface.LI;
import com.bitwig.flt.document.core.master.nB3;
import com.bitwig.flt.document.core.master.tTS;
import com.bitwig.flt.document.core.master.device.IXS;
import com.bitwig.flt.document.core.master.device.OnC;
import com.bitwig.flt.packaging.core.nkx;
import com.bitwig.flt.packaging.core.HCJ;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** EB BlackStrip companion: keeps each slot's unit in step with its dropdown, links the macro knobs, swaps slots, A/B, expanded view. */
final class Strip {
    static final Bml.Mod MOD = Bml.mod("eb-strip-console");
    /** The strip and the nested-chain test strip. */
    static final Set<String> STRIP_UUIDS = Set.of("4f1e9a37-0b6c-4d82-95e3-d7a2c8b1f406", "5d0c6a52-3c5e-4f0b-9a58-2f1d4b7e6c31");

    private Strip() {}

    private record Ctx(tTS root, fwd track) {}

    private record Hit(Object object, String path) {}

    private static String identifierOf(Object o) {
        return identifierOf(o, text -> text.matches("SLOT[1-6]_(TYPE|CHAIN|K[1-3])|INPUT_GAIN|MOVE_[1-5]|AB|LUFS_RESET|OVERSAMPLING"));
    }

    private static String identifierOf(Object o, java.util.function.Predicate<String> accept) {
        String name = Names.of(o);
        if (name.contains(".") && !name.startsWith("com.bitwig.")) return null;
        for (Field f : FIELDS.get(o.getClass()).texts) {
            try {
                if (f.get(o) instanceof String text && accept.test(text)) return text;
            } catch (Throwable ignored) {
                // unreadable
            }
        }
        return null;
    }

    /** A class's own and inherited fields that a search reads, looked up once per class. */
    private record Fields(Field[] texts, Field[] objects) {}

    private static final ClassValue<Fields> FIELDS = new ClassValue<>() {
        @Override
        protected Fields computeValue(Class<?> type) {
            List<Field> texts = new ArrayList<>(), objects = new ArrayList<>();
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    try {
                        f.setAccessible(true);
                    } catch (Throwable unreadable) {
                        continue;
                    }
                    (f.getType() == String.class ? texts : objects).add(f);
                }
            }
            return new Fields(texts.toArray(new Field[0]), objects.toArray(new Field[0]));
        }
    };

    /** The nested chain below a slot's own item (SLOTn_CHAIN): the chain list itself has no fixed order. */
    private static IXS chainOf(Object slot) {
        List<Hit> chains = walk(slot, IXS.class, 4, 500);
        return chains.isEmpty() ? null : (IXS) chains.get(0).object;
    }

    private static OnC findStrip(Ctx c) {
        for (Hit d : walk(c.track.LQO(), OnC.class, 6, 5000)) {
            if (STRIP_UUIDS.contains(String.valueOf(((OnC) d.object).sxw()))) return (OnC) d.object;
        }
        return null;
    }

    // ---- Watcher: keeps each slot's loaded unit in step with the strip's SLOTn_TYPE dropdown ----

    private static final class Watch {
        final Ctx c; final OnC strip;
        final rdG[] types = new rdG[7];
        final Object[] moves = new Object[6]; // MOVE_n buttons: swap slot n with slot n + 1
        Object ab;                             // the A/B switch
        Object os;                             // the strip's 2x (oversampling) switch, passed on to the units
        int side;                              // 0 = A, 1 = B (the side the strip currently shows)
        final Saved.Side[] snaps;              // both sides; they stay when the strip is watched anew
        bitwig.obf.Xhk saved;                  // the strip's hidden text that keeps A/B and slot memory with the project (null: older device)
        final IXS[] chains = new IXS[7];
        final bitwig.obf.Az[][] knobs = new bitwig.obf.Az[7][3];   // the strip's own knobs
        final bitwig.obf.Az[][] units = new bitwig.obf.Az[7][3];   // the loaded unit's parameters they drive
        final bitwig.obf.Az[] enhanceHigh = new bitwig.obf.Az[7];  // the EQ's high band, driven with its low band by Enhance
        final double[][] lo = new double[7][3], hi = new double[7][3];
        final boolean[] changed = new boolean[7]; // the slot's dropdown was set since the slot was last checked
        final Object[] linked = new Object[7];  // the unit the knobs were last linked to
        final int[] linkTurn = new int[7];      // counts the links, so that a pending second look knows it is out of date
        final Object[][] sources = new Object[7][3];   // the strip's modulation sources SLOTn_Mk (one per knob)
        final bitwig.obf.Az[][] anchors = new bitwig.obf.Az[7][3]; // SLOTn_Ak: the knob value its unit already has
        final boolean[][] modulated = new boolean[7][3]; // knob drives its unit through a modulation mapping
        final String[][] knobIds = new String[7][3];     // the unit parameter each knob drives (ENHANCE: the EQ's two bands)
        Watch(Ctx c, OnC strip) {
            this.c = c;
            this.strip = strip;
            this.snaps = SNAPSHOTS.computeIfAbsent(strip, k -> new Saved.Side[2]);
        }
    }

    /** strip -> its A and B side. Kept with the project by {@link #save}. */
    private static final Map<Object, Saved.Side[]> SNAPSHOTS = Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static final List<Watch> WATCHES = new ArrayList<>();
    private static final ThreadLocal<Boolean> BUSY = ThreadLocal.withInitial(() -> false);

    private static java.util.TimerTask watchdog;
    private static int watchChecks;

    /** While the expanded view is open, closes it as soon as its strip is gone from the track (a view of deleted chains crashes Bitwig). */
    private static void watchStrip(Watch w) {
        if (watchdog != null) watchdog.cancel();
        IXS found = null;
        try {
            found = (IXS) findUp(w.strip, o -> o instanceof IXS k && k.bDu().contains(w.strip), 4, 3000);
        } catch (Throwable t) { MOD.log("watchdog: could not find the strip's chain", t); }
        final IXS parent = found;
        // Deleting the track (or a group holding it) leaves the strip's own chain whole, so the chain check alone
        // misses it. A deleted object has no document any more (znd.PDZ gives null), and the view drawing a device
        // without one is what crashed Bitwig: check the strip, its slot chains and their units for that. Only if
        // they pass now: a check that fails on a live strip would close every view as it opens (0.9.3-dev.1).
        boolean docOk;
        try { docOk = attached(w); } catch (Throwable t) { docOk = false; MOD.log("watchdog: document check failed", t); }
        final boolean checkDoc = docOk;
        MOD.log(checkDoc ? "watchdog: watching the strip's chain and document"
                : "watchdog: the strip has no document now; checking its chain only");
        watchdog = dqY.qXe().sxw(() -> {
            try {
                if (!StripViews.hasOpen()) { watchdog.cancel(); return; }
                boolean alive;
                try {
                    alive = (parent == null || parent.bDu().contains(w.strip)) && (!checkDoc || attached(w));
                } catch (Throwable t) { alive = true; if (watchChecks++ < 3) MOD.log("watchdog check failed", t); }
                if (!alive) {
                    MOD.log("strip is gone; closing the expanded view");
                    StripViews.closeAll();
                    synchronized (WATCHES) { WATCHES.remove(w); }
                    indexKnobs();
                    watchdog.cancel();
                } else {
                    // A unit added or removed other than by the slot dropdowns (dragged in, the browser, undo)
                    // showed only after the next swap. refresh() rebuilds only when the loaded slots changed.
                    StripViews.refreshAll();
                }
            } catch (Throwable t) {
                MOD.log("watchdog failed", t);
            }
        }, 100L, 100L);
    }

    /** True while the strip, its slot chains and the units in them still belong to a document (not deleted). */
    private static boolean attached(Watch w) {
        if (com.bitwig.ramona.core.znd.PDZ((com.bitwig.ramona.core.BCN) w.strip) == null) return false;
        for (int n = 1; n <= 6; n++) {
            IXS chain = w.chains[n];
            if (chain == null) continue;
            if (com.bitwig.ramona.core.znd.PDZ((com.bitwig.ramona.core.BCN) chain) == null) return false;
            for (Object unit : new ArrayList<>(chain.bDu())) {
                if (unit instanceof com.bitwig.ramona.core.BCN u && com.bitwig.ramona.core.znd.PDZ(u) == null) return false;
            }
        }
        return true;
    }

    /** Opens the expanded view of the first strip on the selected track. */
    static void openView(Object widget, Object selection) {
        try {
            Ctx c = context(widget, selection);
            if (c == null) return;
            OnC strip = findStrip(c);
            if (strip == null) { Notifications.toast("EB Strip: no strip on the selected track"); return; }
            Watch watch = armStrip(strip, c);
            if (watch == null) {
                Notifications.toast("EB Strip: could not read this strip (see the log)");
                return;
            }
            onChangesEnded();
            openViewFor(watch);
        } catch (Throwable t) {
            MOD.log("open view failed", t);
            Notifications.toast("EB Strip: could not open the expanded view (see the log)");
        }
    }

    /** The watch that follows this strip, or null. */
    private static Watch watchOf(OnC strip) {
        synchronized (WATCHES) {
            for (Watch w : WATCHES) if (w.strip == strip) return w;
        }
        return null;
    }

    static void openViewFor(Watch w) {
        try {
            Ctx c = w.c;
            java.util.function.Supplier<List<StripView.Entry>> loaded = () -> {
                List<StripView.Entry> out = new ArrayList<>();
                for (int n = 1; n <= 6; n++) if (!w.chains[n].bDu().isEmpty()) out.add(new StripView.Entry(w.chains[n], "Slot " + n));
                return out;
            };
            StripView view = new StripView((com.bitwig.flt.document.core.iface.esF) c.root.cc_(), loaded);
            StripViews.closeAll();
            StripViews.add(view);
            watchStrip(w);
            dqY.qXe().runAtEndOfCurrentEvent(() -> {
                try {
                    // the scale is measured from the window's own width: not when docked
                    if (view.open()) dqY.qXe().runAtEndOfCurrentEvent(view::measure);
                } catch (Throwable t) {
                    MOD.log("open view failed", t);
                }
            });
        } catch (Throwable t) {
            MOD.log("open view failed", t);
            Notifications.toast("EB Strip: could not open the expanded view (see the log)");
        }
    }

    private static Object findByIdentifier(OnC device, String wanted) {
        return find(device, Set.of(wanted)).get(wanted);
    }

    /** The device's items with these identifiers, found in one breadth-first search (the first item for each). */
    static Map<String, Object> find(Object device, Set<String> wanted) {
        Map<String, Object> found = new java.util.HashMap<>();
        Map<Object, Boolean> seen = new IdentityHashMap<>();
        List<Hit> level = new ArrayList<>();
        level.add(new Hit(device, ""));
        seen.put(device, true);
        int nodes = 0;
        for (int depth = 0; depth <= 9 && !level.isEmpty() && nodes < 40000 && found.size() < wanted.size(); depth++) {
            List<Hit> next = new ArrayList<>();
            for (Hit hit : level) {
                if (++nodes > 40000) break;
                Object o = hit.object;
                if (o != device && o instanceof OnC) continue;
                identifierOf(o, text -> {
                    if (wanted.contains(text) && !found.containsKey(text)) {
                        Object item = text.endsWith("_CHAIN") ? chainOf(o) : o;     // a slot's own chain, not its slot item
                        if (item != null) found.put(text, item);
                    }
                    return false;       // look at all of the item's texts
                });
                for (Hit child : children(hit)) {
                    if (child.object == null || seen.put(child.object, true) != null) continue;
                    next.add(child);
                }
            }
            level = next;
        }
        return found;
    }

    /** Called after a dropdown atom's value is set: brings that strip's slots in line if the atom is one we watch. */
    static void valueSet(rdG atom) {
        boolean ours = isWatched(atom);
        if (!ours) {
            String id = identifierOf(atom);
            if (id == null || !id.matches("SLOT[1-6]_TYPE")) return;
            ours = autoArm(atom);
            if (!ours) { armLater(atom, FIRST_LOOK); return; }
        }
        synchronized (WATCHES) {
            for (Watch w : WATCHES) for (int n = 1; n <= 6; n++) if (w.types[n] == atom) {
                w.changed[n] = true;
                MOD.log("SLOT" + n + "_TYPE set to " + atom.EEN());
            }
        }
        onChangesEnded();
    }

    // ---- the three macro knobs under each slot ----

    private static final String[][] KNOB_PARAMS = {
        {"GAIN", "PAN", "WIDTH"},                       // Gain
        {"LP_HZ", "HP_HZ", "ENHANCE"},                  // EQ (1.0 names: knobs in ln(Hz))
        {"THRESHOLD", "RATIO", "MAKEUP"},               // Compressor
        {"DRIVE", "TONE", "MIX"},                       // Saturation
        {"INPUT_GAIN", "CEILING", "RELEASE"},           // Limiter
        {"THRESHOLD", "RANGE", "RELEASE"},              // Gate
        {"FREQ_HZ", "THRESHOLD", "RANGE"},              // De-esser (knob in ln(Hz))
        {"ATTACK", "SUSTAIN", "OUTPUT"},                // Transient
        {"INPUT_GAIN", "CEILING", "SOFTNESS"},          // Clipper
    };
    /** The 0.9 devices' names for knobs 1.0 renamed: Bitwig 6.1.7 to 6.1.9 still get the 0.9.2 devices from the Launcher. */
    private static final Map<String, String> KNOB_PARAMS_0_9 = Map.of("LP_HZ", "LPF", "HP_HZ", "HPF", "FREQ_HZ", "FREQ");
    private static final String[] KNOB_KINDS = {"Gain", "EQ", "Compressor", "Saturation", "Limiter", "Gate", "De-esser", "Transient", "Clipper"};
    private static final double ENHANCE_DB = 6.0;
    private static final ThreadLocal<Boolean> SYNCING = ThreadLocal.withInitial(() -> false);

    /** Finds the parameters of slot n's loaded unit that the strip's knobs drive; with {@code reset}, the knobs take the unit's values. */
    static void relink(Watch w, int n, boolean reset) { relink(w, n, reset, FIRST_LOOK); }

    /** With {@code retry} ms until another look if something couldn't be read or wasn't there yet (0: no more). */
    private static void relink(Watch w, int n, boolean reset, long retry) {
        boolean incomplete = false;
        missed = false;
        w.linkTurn[n]++;
        try {
            for (int k = 0; k < 3; k++) { w.units[n][k] = null; w.knobIds[n][k] = null; w.modulated[n][k] = false; }
            w.enhanceHigh[n] = null;
            String kind = w.types[n].EEN();
            int row = -1;
            for (int i = 0; i < KNOB_KINDS.length; i++) if (KNOB_KINDS[i].equals(kind)) row = i;
            List<OnC> devices = unitsIn(w, n);
            w.linked[n] = devices.isEmpty() ? null : devices.get(0);
            if (row < 0 || devices.isEmpty()) return;
            Set<String> ids = new java.util.HashSet<>(Set.of("LOW_GAIN", "HIGH_GAIN"));
            for (String id : KNOB_PARAMS[row]) { ids.add(id); if (KNOB_PARAMS_0_9.containsKey(id)) ids.add(KNOB_PARAMS_0_9.get(id)); }
            Map<String, Object> items = find(devices.get(0), ids);
            for (int k = 0; k < 3; k++) {
                String id = KNOB_PARAMS[row][k];
                if ("ENHANCE".equals(id)) {
                    Object low = items.get("LOW_GAIN"), high = items.get("HIGH_GAIN");
                    if (low instanceof bitwig.obf.Az l && high instanceof bitwig.obf.Az h) { w.units[n][k] = l; w.enhanceHigh[n] = h; }
                } else if (items.get(id) instanceof bitwig.obf.Az x) {
                    w.units[n][k] = x;
                } else if (KNOB_PARAMS_0_9.containsKey(id)
                        && items.get(KNOB_PARAMS_0_9.get(id)) instanceof bitwig.obf.Az old) {
                    w.units[n][k] = old;   // a 0.9 unit
                    id = KNOB_PARAMS_0_9.get(id);
                }
                bitwig.obf.Az u = w.units[n][k];
                if (u != null) {
                    w.knobIds[n][k] = id;
                    bitwig.obf.aC range = u.Qm2();
                    w.lo[n][k] = Math.min(range.Nr(), range.Dmn());
                    w.hi[n][k] = Math.max(range.Nr(), range.Dmn());
                } else {
                    incomplete = true;
                    MOD.log("slot " + n + " knob " + (k + 1) + ": no parameter " + id + " in " + kind);
                }
            }
            boolean any = false;
            for (int k = 0; k < 3; k++) {
                w.modulated[n][k] = w.units[n][k] != null && w.knobs[n][k] != null && w.sources[n][k] != null && w.anchors[n][k] != null;
                any |= w.modulated[n][k];
            }
            if (any) {
                // the units are the masters: the strip's knobs (and their anchors) take the units' values
                dqY.qXe().runAtEndOfCurrentEvent(() -> mapSlot(w, n));
                return;
            }
            if (reset) {
                for (int k = 0; k < 3; k++) if (w.units[n][k] != null) unitToKnob(w, n, k, w.units[n][k]);
            }
        } catch (Throwable t) {
            incomplete = true;
            MOD.log("could not link the knobs of slot " + n, t);
        } finally {
            indexKnobs();
            if ((incomplete || missed) && retry > 0) lookAgain(w, n, reset, retry);
        }
    }

    /** A project that is still loading changes under the search: link this slot again shortly, unless something else did. */
    private static void lookAgain(Watch w, int n, boolean reset, long delay) {
        int turn = w.linkTurn[n];
        dqY.qXe().sxw(() -> {
            synchronized (WATCHES) { if (!WATCHES.contains(w)) return; }
            if (w.linkTurn[n] != turn) return;
            MOD.log("slot " + n + ": linking its knobs again");
            relink(w, n, reset, delay < LAST_RELINK ? delay * 2 : 0);
        }, delay);
    }

    private static final long LAST_RELINK = 4000;

    /** Which slot and knob a parameter belongs to: Bitwig reports every knob it moves, so finding ours has to be quick. */
    private record Link(Watch w, int n, int k) {}

    private static volatile Map<Object, Link> links = Map.of();

    /** Call after any change to the watched strips or to what their knobs drive. */
    private static void indexKnobs() {
        synchronized (WATCHES) {
            Map<Object, Link> index = new IdentityHashMap<>();
            for (Watch w : WATCHES) for (int n = 1; n <= 6; n++) for (int k = 0; k < 3; k++) {
                if (w.units[n][k] == null) continue;
                Link link = new Link(w, n, k);
                index.putIfAbsent(w.units[n][k], link);
                if (w.knobs[n][k] != null) index.putIfAbsent(w.knobs[n][k], link);
                if (k == 2 && w.enhanceHigh[n] != null) index.putIfAbsent(w.enhanceHigh[n], link);
            }
            links = index;
        }
    }

    /** Called after any knob-type atom has its value set: keeps a strip knob and the unit parameter it drives in step. */
    static void knobSet(bitwig.obf.XKL atom, String via) {
        Link link = links.get(atom);
        if (link == null || SYNCING.get() || !(atom instanceof bitwig.obf.Az value)) return;
        Watch w = link.w;
        int n = link.n, k = link.k;
        if (w.units[n][k] == null) return;      // being linked anew
        boolean knob = w.knobs[n][k] == atom;
        if (w.modulated[n][k]) {
            if (knob) stripKnobSet(w, n, k); else unitSet(w, n, k, value);
        } else {
            if (knob) knobToUnit(w, n, k); else unitToKnob(w, n, k, value);
        }
    }

    /*
     * Strips with anchors (0.9.2): the units are the masters of their values and the strip's knobs mirror them, kept in
     * step through the document as before. Each knob also has a modulation source, mapped onto its unit parameter with
     * the parameter's full span, whose signal is (knob - anchor). The mod keeps each anchor equal to its knob, so the
     * signal is zero and the unit sits at its own value; when the knob is automated (the engine moves it while its
     * stored value and the anchor stay put), the difference moves the unit in the engine.
     * Only stored values (Anf) count: during playback Bitwig also sets a knob's GUI and modulated values, which the
     * hooks see too, and those must not be copied into the document.
     */

    /** The knob position (0-100) that gives the unit parameter its value v. */
    private static double knobFor(Watch w, int n, int k, double v) {
        if (isEnhance(w, n, k)) return Math.max(0, Math.min(1, v / ENHANCE_DB)) * 100.0;
        double span = w.hi[n][k] - w.lo[n][k];
        return span == 0 ? 0 : Math.max(0, Math.min(1, (v - w.lo[n][k]) / span)) * 100.0;
    }

    /** Sets the knob and its anchor to pct, if they differ. */
    private static void setKnob(Watch w, int n, int k, double pct) {
        if (Math.abs(w.knobs[n][k].t3() - pct) > 1e-6) w.knobs[n][k].d_(pct);
        if (Math.abs(w.anchors[n][k].t3() - pct) > 1e-6) w.anchors[n][k].d_(pct);
    }

    /** A strip knob was set: its stored value moved (a hand change), so the unit and the anchor follow. */
    private static void stripKnobSet(Watch w, int n, int k) {
        double pct = w.knobs[n][k].t3();
        if (Math.abs(w.anchors[n][k].t3() - pct) <= 1e-6) return;   // only the GUI or modulated value moved (playback)
        SYNCING.set(true);
        try {
            w.anchors[n][k].d_(pct);
            double f = Math.max(0, Math.min(1, pct / 100.0));
            if (isEnhance(w, n, k)) {
                w.units[n][k].d_(f * ENHANCE_DB);
                w.enhanceHigh[n].d_(f * ENHANCE_DB);
            } else {
                w.units[n][k].d_(w.lo[n][k] + f * (w.hi[n][k] - w.lo[n][k]));
            }
        } catch (Throwable t) {
            MOD.log("could not drive the unit from knob " + n + "." + (k + 1), t);
        } finally {
            SYNCING.set(false);
        }
    }

    /** A unit parameter a knob drives was set: if its stored value moved, the knob and anchor follow. */
    private static void unitSet(Watch w, int n, int k, bitwig.obf.Az unit) {
        double pct = knobFor(w, n, k, unit.t3());
        if (Math.abs(w.knobs[n][k].t3() - pct) <= 1e-4) return;
        SYNCING.set(true);
        try {
            setKnob(w, n, k, pct);
        } catch (Throwable t) {
            MOD.log("could not move knob " + n + "." + (k + 1), t);
        } finally {
            SYNCING.set(false);
        }
    }

    /**
     * Brings slot n's knobs and anchors to its unit's values and maps each knob's source onto its parameter. A strip that
     * was saved in step already has all of this: then nothing is written, so opening a project doesn't change it.
     */
    private static void mapSlot(Watch w, int n) {
        try {
            boolean needed = false;
            for (int k = 0; k < 3; k++) needed |= w.modulated[n][k] && !inStep(w, n, k);
            if (!needed) return;
        } catch (Throwable t) {
            MOD.log("could not read the knobs of slot " + n, t);
            return;
        }
        nB3 changes = w.c.root.cc_();
        changes.sxw("Link slot " + n + " knobs", false);
        SYNCING.set(true);
        try {
            for (int k = 0; k < 3; k++) {
                if (!w.modulated[n][k]) continue;
                bitwig.obf.Az u = w.units[n][k], high = isEnhance(w, n, k) ? w.enhanceHigh[n] : null;
                double span = amount(w, n, k);
                com.bitwig.flt.document.core.master.device.cV src = (com.bitwig.flt.document.core.master.device.cV) w.sources[n][k];
                // A knob turned while the strip wasn't linked (before 1.0.5, after reopening a project) moved the sound but
                // not the unit's own knob. Give the unit what is heard, or the sound would jump back.
                double heard = w.knobs[n][k].t3() - w.anchors[n][k].t3();
                if (Math.abs(heard) > 1e-4 && isMapped(src, u, span)) {
                    MOD.log("slot " + n + " knob " + (k + 1) + " was turned while not linked; its unit takes the value");
                    addTo(w, n, k, u, heard / 100.0 * span);
                    if (high != null) addTo(w, n, k, high, heard / 100.0 * span);
                }
                setKnob(w, n, k, knobFor(w, n, k, u.t3()));
                // mapping amounts are in the parameter's own units (1.0 = 1 dB on Gain)
                if (!isMapped(src, u, span)) src.PDZ((bitwig.obf.HXB) u, span);
                if (high != null && !isMapped(src, high, span)) src.PDZ((bitwig.obf.HXB) high, span);
            }
        } catch (Throwable t) {
            MOD.log("could not map the knobs of slot " + n, t);
        } finally {
            SYNCING.set(false);
            changes.sxw(false);
        }
    }

    /** How far the knob's whole travel moves its unit parameter. */
    private static double amount(Watch w, int n, int k) {
        return isEnhance(w, n, k) ? ENHANCE_DB : w.hi[n][k] - w.lo[n][k];
    }

    private static void addTo(Watch w, int n, int k, bitwig.obf.Az unit, double change) {
        unit.d_(Math.max(w.lo[n][k], Math.min(w.hi[n][k], unit.t3() + change)));
    }

    /** True when the knob, its anchor and its mapping already agree with the unit. */
    private static boolean inStep(Watch w, int n, int k) {
        double pct = knobFor(w, n, k, w.units[n][k].t3()), span = amount(w, n, k);
        com.bitwig.flt.document.core.master.device.cV src = (com.bitwig.flt.document.core.master.device.cV) w.sources[n][k];
        return Math.abs(w.knobs[n][k].t3() - pct) <= 1e-4 && Math.abs(w.anchors[n][k].t3() - w.knobs[n][k].t3()) <= 1e-6
                && isMapped(src, w.units[n][k], span) && (!isEnhance(w, n, k) || isMapped(src, w.enhanceHigh[n], span));
    }

    /** True when the source already drives this parameter by this amount. */
    private static boolean isMapped(com.bitwig.flt.document.core.master.device.cV source, bitwig.obf.Az unit, double amount) {
        for (Object o : source.HYB()) {
            if (o instanceof com.bitwig.flt.document.core.master.device.XlG m && m.tUk().oWP() == (Object) unit)
                return Math.abs(m.VWV() - amount) <= 1e-6 * Math.max(1, Math.abs(amount));
        }
        return false;
    }

    private static boolean isEnhance(Watch w, int n, int k) { return w.enhanceHigh[n] != null && k == 2; }

    private static void knobToUnit(Watch w, int n, int k) {
        double pct = w.knobs[n][k].nRx();
        SYNCING.set(true);
        try {
            if (isEnhance(w, n, k)) {
                double db = Math.max(0, Math.min(1, pct / 100.0)) * ENHANCE_DB;
                w.units[n][k].d_(db);
                w.enhanceHigh[n].d_(db);
            } else {
                w.units[n][k].d_(w.lo[n][k] + Math.max(0, Math.min(1, pct / 100.0)) * (w.hi[n][k] - w.lo[n][k]));
            }
        } catch (Throwable t) {
            MOD.log("could not drive the unit from knob " + n + "." + (k + 1), t);
        } finally {
            SYNCING.set(false);
        }
    }

    private static void unitToKnob(Watch w, int n, int k, bitwig.obf.Az source) {
        if (w.knobs[n][k] == null) return;
        double pct;
        if (isEnhance(w, n, k)) pct = Math.max(0, Math.min(1, source.nRx() / ENHANCE_DB)) * 100.0;
        else {
            double span = w.hi[n][k] - w.lo[n][k];
            pct = span == 0 ? 0 : Math.max(0, Math.min(1, (source.nRx() - w.lo[n][k]) / span)) * 100.0;
        }
        SYNCING.set(true);
        try {
            w.knobs[n][k].d_(pct);
        } catch (Throwable t) {
            MOD.log("could not move knob " + n + "." + (k + 1), t);
        } finally {
            SYNCING.set(false);
        }
    }

    private static final ThreadLocal<Boolean> RESETTING = ThreadLocal.withInitial(() -> false);
    /** When each button was last pressed: Bitwig sets a button several times per click. */
    private static final Map<Object, Long> PRESSED = Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static boolean pressedAgain(Object button) {
        long now = System.currentTimeMillis();
        Long last = PRESSED.get(button);
        if (last != null && now - last < 500) return true;
        PRESSED.put(button, now);
        return false;
    }

    /** Called after one of the strip's buttons is set: Reset, A/B or a slot-move arrow. */
    static void buttonSet(bitwig.obf.sxs atom, String via) {
        if (RESETTING.get()) return;
        if (oversamplingSet(atom)) return;
        String ident = identifierOf(atom);
        if ("LUFS_RESET".equals(ident)) {
            if (pressedAgain(atom)) return;
            springBack(atom);     // the meter restarts on each change; the icon just flashes
            return;
        }
        if ("AB".equals(ident)) {
            abSet(atom);
            return;
        }
        if (ident != null && ident.matches("MOVE_[1-5]")) {
            if (pressedAgain(atom)) return;
            MOD.log("button " + ident + " pressed (" + via + ")");
            moveSet(atom, Integer.parseInt(ident.substring(5)));
            return;
        }
    }

    // ---- strip-wide 2x: the strip's switch sets the OVERSAMPLING switch of every slot's unit that has one ----

    /** True when this is a strip's own 2x switch (then every slot's unit follows it). */
    private static boolean oversamplingSet(bitwig.obf.sxs atom) {
        if (!"OVERSAMPLING".equals(identifierOf(atom))) return false;
        boolean known;
        synchronized (WATCHES) { known = WATCHES.stream().anyMatch(w -> w.os == atom || w.strip == null); }
        if (!known && !AUTO_FAILED.contains(atom)) autoArm(atom);   // a strip not watched yet (or a unit's own switch)
        List<Watch> copy;
        synchronized (WATCHES) { copy = new ArrayList<>(WATCHES); }
        for (Watch w : copy) {
            if (w.os != atom) continue;
            // The switch holds its new value only once the click has finished (as with A/B), so read it then.
            final Watch watch = w;
            dqY.qXe().runAtEndOfCurrentEvent(() -> {
                MOD.log("strip 2x " + (atom.t3() ? "on" : "off"));
                for (int n = 1; n <= 6; n++) pushOversampling(watch, n);
            });
            return true;
        }
        if (stripOf(atom) != null) AUTO_FAILED.add(atom);   // a unit's own switch: don't search for its strip again
        return false;
    }

    /** Gives slot n's unit the strip's 2x setting, if the unit has an OVERSAMPLING switch. */
    private static void pushOversampling(Watch w, int n) {
        try {
            if (!(w.os instanceof bitwig.obf.sxs strip) || w.chains[n] == null) return;
            List<OnC> devices = unitsIn(w, n);
            if (devices.isEmpty()) return;
            OnC unit = devices.get(0);
            if (findByIdentifier(unit, "OVERSAMPLING") instanceof bitwig.obf.sxs b && b.t3() != strip.t3()) b.PDZ(strip.t3());
        } catch (Throwable t) {
            MOD.log("could not pass 2x to slot " + n, t);
        }
    }

    /** Called (by the hook) as a project closes, while its document still exists. */
    static void projectClosing(aCy project) {
        Object document = project.t3();
        if (StripViews.hasOpen()) {
            MOD.log("project closing; closing the expanded view");
            StripViews.closeFor(document);
        }
        synchronized (WATCHES) {
            WATCHES.removeIf(w -> {
                try { return w.c.root.cc_() == document; } catch (Throwable e) { return false; }
            });
        }
        indexKnobs();
        WINDOW_OWNERS.clear();      // found again when needed; it would keep the closed project's strips in memory
    }

    // ---- header window button: the strip declares a maximized panel, so Bitwig shows its window icon ----
    // A panel can't show device chains (Bitwig's nested_device_chain_slot_panel_item is only a slot button), so the
    // click opens the mod's expanded view and Bitwig's own window is closed straight away.

    private static final Map<Object, OnC> WINDOW_OWNERS = Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** Called (by the hook) after a device's window is opened or closed from its header button. */
    static void windowSet(Object device, boolean open) {
        if (!open || RESETTING.get()) return;
        OnC strip = windowOwner(device);
        if (strip == null) return;
        MOD.log("header window button pressed");
        dqY.qXe().runAtEndOfCurrentEvent(() -> {
            try {
                RESETTING.set(true);
                ((com.bitwig.flt.document.core.master.device.CbA) device).upb(false);
            } catch (Throwable t) {
                MOD.log("could not close Bitwig's window", t);
            } finally {
                RESETTING.set(false);
            }
        });
        if (StripViews.hasOpen()) { // pressing the button again closes the view
            StripViews.closeAll();
            return;
        }
        Watch watch = watchOf(strip);
        if (watch == null) watch = armStrip(strip);
        if (watch != null) openViewFor(watch);
    }

    /** The strip whose document model (Bitwig's GJP, which owns the window state) this is; null for other devices. */
    private static OnC windowOwner(Object device) {
        OnC known = WINDOW_OWNERS.get(device);
        if (known != null) return known;
        synchronized (WATCHES) {
            for (Watch w : WATCHES) if (modelOf(w.strip) == device) { WINDOW_OWNERS.put(device, w.strip); return w.strip; }
        }
        Object found = findUp(device, o -> o instanceof OnC u && STRIP_UUIDS.contains(String.valueOf(u.sxw())) && modelOf(u) == device, 8, 6000);
        if (found instanceof OnC u) { WINDOW_OWNERS.put(device, u); return u; }
        MOD.log("window button: not a strip (" + Names.of(device) + ")");
        return null;
    }

    private static Object modelOf(OnC strip) {
        try {
            return strip.fKj();
        } catch (Throwable t) {
            return null;
        }
    }

    // ---- reorder: the arrows between neighbouring slots swap their units, settings included ----

    private static void springBack(bitwig.obf.sxs atom) {
        dqY.qXe().runAtEndOfCurrentEvent(() -> {
            try {
                RESETTING.set(true);
                atom.upb(false);
            } catch (Throwable t) {
                MOD.log("could not reset a button", t);
            } finally {
                RESETTING.set(false);
            }
        });
    }

    private static void moveSet(bitwig.obf.sxs atom, int a) {
        Watch w = null;
        synchronized (WATCHES) { for (Watch o : WATCHES) if (o.moves[a] == atom) w = o; }
        if (w == null && !AUTO_FAILED.contains(atom)) {
            autoArm(atom);
            synchronized (WATCHES) { for (Watch o : WATCHES) if (o.moves[a] == atom) w = o; }
        }
        springBack(atom);
        if (w == null) { MOD.log("move: no watched strip owns this button"); return; }
        final Watch watch = w;
        dqY.qXe().runAtEndOfCurrentEvent(() -> swapSlots(watch, a));
    }

    /** The current settings of the unit loaded in slot n (empty for a bypassed slot). */
    private static Map<String, Object> capture(Watch w, int n) {
        Map<String, Object> values = new LinkedHashMap<>();
        List<OnC> devices = unitsIn(w, n);
        Set<String> ids = unitParams("eb " + w.types[n].EEN());
        if (devices.isEmpty() || ids == null) return values;
        for (Map.Entry<String, Object> e : params((OnC) devices.get(0), ids).entrySet()) {
            Object value = atomValue(e.getValue());
            if (value != null) values.put(e.getKey(), value);
        }
        return values;
    }

    private static void setChoice(rdG c, String text) {
        for (int i = 0; i < 16 && !text.equals(c.EEN()); i++) c.upb(i);
    }

    /** Swaps slot a and slot a + 1: units, their settings, and the macro knobs. One undo step per slot. */
    static void swapSlots(Watch w, int a) {
        int b = a + 1;
        try {
            String ta = w.types[a].EEN(), tb = w.types[b].EEN();
            Map<String, Object> va = capture(w, a), vb = capture(w, b);
            MOD.log("swap slots " + a + " (" + ta + ") and " + b + " (" + tb + ")");
            if (ta.equals(tb)) {
                // same unit in both: just trade the settings
                nB3 changes = w.c.root.cc_();
                changes.sxw("Swap slots " + a + " and " + b, false);
                try {
                    List<OnC> da = unitsIn(w, a), db = unitsIn(w, b);
                    if (!da.isEmpty() && !db.isEmpty()) {
                        apply((OnC) da.get(0), vb);
                        apply((OnC) db.get(0), va);
                    }
                } finally {
                    changes.sxw(false);
                }
                relink(w, a, true);
                relink(w, b, true);
                return;
            }
            // different units: the swap that follows the dropdowns restores these settings in their new slots
            Map<String, Map<String, Object>> mem = MEMORY.computeIfAbsent(w.strip, k -> new java.util.concurrent.ConcurrentHashMap<>());
            if (!"Bypass".equals(ta)) mem.put(b + "|eb " + ta.toLowerCase(java.util.Locale.ROOT), va);
            if (!"Bypass".equals(tb)) mem.put(a + "|eb " + tb.toLowerCase(java.util.Locale.ROOT), vb);
            BUSY.set(true);
            nB3 changes = w.c.root.cc_();
            changes.sxw("Swap slots " + a + " and " + b, false);
            try {
                setChoice(w.types[a], tb);
                setChoice(w.types[b], ta);
            } finally {
                changes.sxw(false);
                BUSY.set(false);
            }
            // the old units are remembered under their old slots by swap(); keep the moved settings for the new ones
            swapNow(w, a, mem, tb, vb);
            swapNow(w, b, mem, ta, va);
        } catch (Throwable t) {
            MOD.log("swap slots failed", t);
            Notifications.toast("EB Strip: could not swap the slots (see the log)");
        }
    }

    private static void swapNow(Watch w, int n, Map<String, Map<String, Object>> mem, String type, Map<String, Object> values) {
        if (!"Bypass".equals(type)) mem.put(n + "|eb " + type.toLowerCase(java.util.Locale.ROOT), values);
        onChangesEnded();
    }

    private static void apply(OnC device, Map<String, Object> values) {
        for (Map.Entry<String, Object> e : params(device, values.keySet()).entrySet()) {
            try {
                setAtom(e.getValue(), values.get(e.getKey()));
            } catch (Throwable t) {
                MOD.log("could not set " + e.getKey(), t);
            }
        }
    }

    // ---- A/B snapshots of the whole strip ----

    private static final String[] STRIP_PARAMS = {"OUTPUT_GAIN", "MATCH", "CHARACTER", "CHARACTER_AMOUNT", "CHARACTER_INPUT", "OVERSAMPLING"};   // MATCH: 0.9 strips

    /** The kinds of setting that A/B, slot memory and slot swaps keep. A new kind goes in these three methods only. */
    private static boolean isSetting(Object a) {
        return a instanceof bitwig.obf.Az || a instanceof rdG || a instanceof bitwig.obf.sxs || a instanceof bitwig.obf.yTK;
    }

    private static Object atomValue(Object a) {
        if (a instanceof bitwig.obf.Az x) return x.nRx();
        if (a instanceof rdG c) return c.EEN();
        if (a instanceof bitwig.obf.sxs b) return b.t3();
        if (a instanceof bitwig.obf.yTK s) return s.VzQ();     // a knob that clicks between choices: its position
        return null;
    }

    /** Sets a value atomValue() gave; false if it isn't one this setting can take. */
    private static boolean setAtom(Object a, Object value) {
        if (a instanceof bitwig.obf.Az x && value instanceof Double d) x.d_(d);
        else if (a instanceof rdG c && value instanceof String text) { setChoice(c, text); return text.equals(c.EEN()); }
        else if (a instanceof bitwig.obf.sxs b && value instanceof Boolean on) b.PDZ(on.booleanValue());
        else if (a instanceof bitwig.obf.yTK s && value instanceof Integer step) s.Nr(step.intValue());
        else return false;
        return true;
    }

    private static Saved.Side snapshot(Watch w) {
        String[] types = new String[7];
        List<Map<String, Object>> units = new ArrayList<>();
        units.add(null);
        for (int n = 1; n <= 6; n++) { types[n] = w.types[n].EEN(); units.add(capture(w, n)); }
        Map<String, Object> strip = new LinkedHashMap<>();
        for (String id : STRIP_PARAMS) {
            Object a = findByIdentifier(w.strip, id);
            Object val = a == null ? null : atomValue(a);
            if (val != null) strip.put(id, val);
        }
        return new Saved.Side(types, units, strip);
    }

    private static void restore(Watch w, Saved.Side snap) {
        Map<String, Map<String, Object>> mem = MEMORY.computeIfAbsent(w.strip, k -> new java.util.concurrent.ConcurrentHashMap<>());
        BUSY.set(true);
        nB3 changes = w.c.root.cc_();
        changes.sxw("Strip A/B", false);
        try {
            for (int n = 1; n <= 6; n++) {
                String want = snap.types()[n];
                if (want.equals(w.types[n].EEN())) {
                    List<OnC> devices = unitsIn(w, n);
                    if (!devices.isEmpty()) apply((OnC) devices.get(0), snap.units().get(n));
                } else {
                    // a different unit: the swap that follows the dropdown restores these settings
                    if (!"Bypass".equals(want)) mem.put(n + "|eb " + want.toLowerCase(java.util.Locale.ROOT), snap.units().get(n));
                    setChoice(w.types[n], want);
                }
            }
            for (Map.Entry<String, Object> e : snap.strip().entrySet()) {
                Object a = findByIdentifier(w.strip, e.getKey());
                if (a != null) setAtom(a, e.getValue());
            }
            save(w);
        } finally {
            changes.sxw(false);
            BUSY.set(false);
        }
        onChangesEnded();
        for (int n = 1; n <= 6; n++) relink(w, n, true);
    }

    // ---- A/B and slot memory are saved with the project, in a hidden text item of the strip (Saved, docs/contracts.md) ----

    static final String MEMORY_ID = "MOD_MEMORY";
    /** Strips whose text was read. From then on the memory here counts: Undo may set the text back, and it isn't read again. */
    private static final Set<Object> LOADED = Collections.synchronizedSet(Collections.newSetFromMap(new java.util.WeakHashMap<>()));
    /** Texts that a project or a preset has just set: to be read, in place of the memory here. */
    private static final Set<Object> ARRIVED = Collections.synchronizedSet(Collections.newSetFromMap(new java.util.WeakHashMap<>()));

    /** Called (by the hooks) when Bitwig puts a saved text back or empties it, for any device. */
    static void textRestored(bitwig.obf.Xhk text) {
        if (!MEMORY_ID.equals(text.ay_())) return;
        ARRIVED.add(text);
        boolean watched;
        synchronized (WATCHES) { watched = WATCHES.stream().anyMatch(w -> w.saved == text); }
        if (!watched) return;       // a strip that is loading: read when it is linked
        dqY.qXe().sxw(() -> {
            try {
                List<Watch> copy;
                synchronized (WATCHES) { copy = new ArrayList<>(WATCHES); }
                for (Watch w : copy) if (w.saved == text) load(w);
            } catch (Throwable t) {
                MOD.log("could not read the strip's saved memory", t);
            }
        }, 1L);
    }

    /** Reads the strip's saved memory if it is new here; true if it replaced what a watched strip had. */
    private static boolean load(Watch w) {
        if (w.saved == null) return false;
        boolean arrived = ARRIVED.remove(w.saved);
        if (!LOADED.add(w.strip) && !arrived) return false;
        String text = w.saved.TYk();
        Saved.Content c = Saved.read(text);
        w.snaps[0] = c.sides()[0];
        w.snaps[1] = c.sides()[1];
        MEMORY.put(w.strip, new java.util.concurrent.ConcurrentHashMap<>(c.memory()));
        if (w.ab instanceof bitwig.obf.sxs b) w.side = b.t3() ? 1 : 0;
        if (!text.isEmpty()) {
            MOD.log("read the strip's saved memory: A " + (w.snaps[0] != null) + ", B " + (w.snaps[1] != null) + ", " + c.memory().size() + " remembered units"
                    + (Saved.replaceable(text) ? "" : " (from a newer version of the mod: left as it is)"));
        }
        return true;
    }

    /** Writes the memory into the strip, as part of the caller's change (one undo step with it). */
    private static void save(Watch w) {
        try {
            if (w.saved == null) return;
            String now = w.saved.TYk();
            if (!Saved.replaceable(now)) return;
            Map<String, Map<String, Object>> mem = MEMORY.get(w.strip);
            String text = Saved.write(w.snaps, mem == null ? Map.of() : mem);
            if (!text.equals(now)) w.saved.t3(text);
        } catch (Throwable t) {
            MOD.log("could not save the strip's memory", t);
        }
    }

    /** The A/B switch flipped: keep the side being left, show the other (B starts as a copy of A). */
    private static void abSet(bitwig.obf.sxs atom) {
        Watch w = null;
        synchronized (WATCHES) { for (Watch o : WATCHES) if (o.ab == atom) w = o; }
        if (w == null && !AUTO_FAILED.contains(atom)) {
            autoArm(atom);
            synchronized (WATCHES) { for (Watch o : WATCHES) if (o.ab == atom) w = o; }
        }
        if (w == null) { MOD.log("A/B: no watched strip owns this switch"); return; }
        final Watch watch = w;
        dqY.qXe().runAtEndOfCurrentEvent(() -> {
            try {
                if (load(watch)) return;        // a preset set the switch: its two sides came with it
                int to = atom.t3() ? 1 : 0;
                if (to == watch.side) return;
                watch.snaps[watch.side] = snapshot(watch);
                watch.side = to;
                Saved.Side target = watch.snaps[to];
                if (target == null) {
                    watch.snaps[to] = watch.snaps[1 - to];
                    nB3 changes = watch.c.root.cc_();
                    changes.sxw("Strip A/B", false);
                    try { save(watch); } finally { changes.sxw(false); }
                    MOD.log("A/B: " + (to == 1 ? "B" : "A") + " starts as a copy");
                    Notifications.toast("EB Strip: " + (to == 1 ? "B" : "A") + " starts as a copy of " + (to == 1 ? "A" : "B"));
                    return;
                }
                MOD.log("A/B: showing " + (to == 1 ? "B" : "A"));
                restore(watch, target);
            } catch (Throwable t) {
                MOD.log("A/B failed", t);
                Notifications.toast("EB Strip: A/B failed (see the log)");
            }
        });
    }

    /** Switches known not to be a strip's own (a unit's 2x). */
    private static final Set<Object> AUTO_FAILED = Collections.synchronizedSet(Collections.newSetFromMap(new java.util.WeakHashMap<>()));

    /** Finds the strip that owns this dropdown by following Bitwig's own references upwards, and starts watching it. */
    private static boolean autoArm(Object atom) {
        try {
            String id = identifierOf(atom);
            if (id == null || !id.matches("SLOT[1-6]_TYPE|MOVE_[1-5]|AB|OVERSAMPLING")) return false;
            OnC strip = stripOf(atom);
            if (strip == null || armStrip(strip) == null) return false;     // still loading, perhaps: try again next time
            return true;
        } catch (Throwable t) {
            AUTO_FAILED.add(atom);
            MOD.log("auto-arm failed", t);
            return false;
        }
    }

    /** Starts watching this strip (found without a menu selection); null if its track, project or slots can't be found. */
    private static Watch armStrip(OnC strip) {
        fwd track = (fwd) findUp(strip, o -> o instanceof fwd, 8, 6000);
        tTS root = track == null ? null : (tTS) findUp(track, o -> o instanceof tTS, 8, 6000);
        if (track == null || root == null) {
            MOD.log("arm: track=" + (track != null) + " root=" + (root != null));
            return null;
        }
        return armStrip(strip, new Ctx(root, track));
    }

    private static Watch armStrip(OnC strip, Ctx c) {
        Set<String> ids = new java.util.HashSet<>(Set.of("AB", "OVERSAMPLING", MEMORY_ID));
        for (int n = 1; n <= 6; n++) {
            ids.add("SLOT" + n + "_TYPE");
            ids.add("SLOT" + n + "_CHAIN");
            if (n <= 5) ids.add("MOVE_" + n);
            for (int k = 1; k <= 3; k++) for (String part : new String[]{"_K", "_M", "_A"}) ids.add("SLOT" + n + part + k);
        }
        missed = false;
        Map<String, Object> items = find(strip, ids);
        if (missed && items.size() < ids.size()) { MOD.log("arm: the strip is still changing"); return null; }
        Watch w = new Watch(c, strip);
        for (int n = 1; n <= 6; n++) {
            if (!(items.get("SLOT" + n + "_TYPE") instanceof rdG type) || !(items.get("SLOT" + n + "_CHAIN") instanceof IXS chain)) { MOD.log("arm: slot " + n + " incomplete"); return null; }
            w.types[n] = type;
            w.chains[n] = chain;
            if (n <= 5) w.moves[n] = items.get("MOVE_" + n);
            for (int k = 1; k <= 3; k++) {
                if (items.get("SLOT" + n + "_K" + k) instanceof bitwig.obf.Az x) w.knobs[n][k - 1] = x;
                if (items.get("SLOT" + n + "_M" + k) instanceof com.bitwig.flt.document.core.master.device.yXs src) w.sources[n][k - 1] = src;
                if (items.get("SLOT" + n + "_A" + k) instanceof bitwig.obf.Az an) w.anchors[n][k - 1] = an;
            }
        }
        w.ab = items.get("AB");
        w.os = items.get("OVERSAMPLING");
        if (w.ab instanceof bitwig.obf.sxs b) w.side = b.t3() ? 1 : 0;
        if (items.get(MEMORY_ID) instanceof bitwig.obf.Xhk text) w.saved = text;
        load(w);
        synchronized (WATCHES) {
            WATCHES.removeIf(o -> o.strip == strip);
            WATCHES.add(w);
        }
        for (int n = 1; n <= 6; n++) relink(w, n, false);
        return w;
    }

    // ---- strips that come with a project, a preset or a copy: linked without waiting for a click ----

    /** When to look for a strip that is still loading, in ms after its dropdown got its saved value (then twice as long, ...). */
    private static final long FIRST_LOOK = 500, LAST_LOOK = 32000;
    private static final Set<Object> WAITING = Collections.synchronizedSet(Collections.newSetFromMap(new java.util.WeakHashMap<>()));

    /**
     * While a project loads, the dropdowns get their saved values before they belong to a strip or a track, so the strip
     * can't be found from them yet. Look again shortly after, until it is there.
     */
    private static void armLater(rdG type, long delay) {
        if (delay == FIRST_LOOK && !WAITING.add(type)) return;
        dqY.qXe().sxw(() -> {
            try {
                if (isWatched(type)) { WAITING.remove(type); return; }
                long start = System.nanoTime();
                OnC strip = stripOf(type);
                Watch w = strip == null ? null : armStrip(strip);
                if (w != null) {
                    WAITING.remove(type);
                    MOD.log("linked a loaded strip in " + (System.nanoTime() - start) / 1000000 + " ms");
                } else if (delay < LAST_LOOK) {
                    armLater(type, delay * 2);
                } else {
                    WAITING.remove(type);       // a device that never got a track (a browser preview)
                }
            } catch (Throwable t) {
                WAITING.remove(type);
                MOD.log("could not link a loaded strip", t);
            }
        }, delay);
    }

    private static boolean isWatched(rdG type) {
        synchronized (WATCHES) {
            for (Watch w : WATCHES) for (int n = 1; n <= 6; n++) if (w.types[n] == type) return true;
        }
        return false;
    }

    private static OnC stripOf(Object atom) {
        return (OnC) findUp(atom, o -> o instanceof OnC u && STRIP_UUIDS.contains(String.valueOf(u.sxw())), 8, 6000);
    }

    // ---- default chain: a newly inserted strip gets the units its dropdowns name ----

    /** Called (by the hook) when any device is about to be added to a chain. */
    static void deviceAdded(Object device) {
        if (!(device instanceof OnC strip) || !STRIP_UUIDS.contains(String.valueOf(strip.sxw()))) return;
        // wait until the insert (or a project load) has finished, then look
        dqY.qXe().sxw(() -> {
            try {
                fillNew(strip);
            } catch (Throwable t) {
                MOD.log("default chain failed", t);
            }
        }, 400L);
    }

    private static void fillNew(OnC strip) {
        Set<String> ids = new java.util.HashSet<>();
        for (int n = 1; n <= 6; n++) ids.add("SLOT" + n + "_CHAIN");
        Map<String, Object> chains = find(strip, ids);
        for (String id : ids) {
            if (!(chains.get(id) instanceof IXS chain)) return;     // not (or no longer) a whole strip
            if (!chain.bDu().isEmpty()) return;                     // loaded, duplicated or undone: has its units
        }
        Watch w = watchOf(strip);
        if (w == null) w = armStrip(strip);
        if (w == null) return;
        MOD.log("new strip: loading its default chain");
        java.util.Arrays.fill(w.changed, true);
        onChangesEnded();
    }

    /** Breadth-first search along Bitwig's references, in any direction, for the first object the test accepts. */
    private static Object findUp(Object start, java.util.function.Predicate<Object> test, int maxDepth, int maxNodes) {
        Map<Object, Boolean> seen = new IdentityHashMap<>();
        List<Hit> level = new ArrayList<>();
        level.add(new Hit(start, ""));
        seen.put(start, true);
        int nodes = 0;
        for (int depth = 0; depth <= maxDepth && !level.isEmpty() && nodes < maxNodes; depth++) {
            List<Hit> next = new ArrayList<>();
            for (Hit hit : level) {
                if (++nodes > maxNodes) break;
                if (hit.object != start && test.test(hit.object)) return hit.object;
                for (Hit child : children(hit, true)) {
                    if (child.object == null || seen.put(child.object, true) != null) continue;
                    next.add(child);
                }
            }
            level = next;
        }
        return null;
    }

    static void onChangesEnded() {
        if (WATCHES.isEmpty() || BUSY.get()) return;
        BUSY.set(true);
        try {
            List<Watch> copy;
            synchronized (WATCHES) { copy = new ArrayList<>(WATCHES); }
            for (Watch w : copy) {
                try {
                    // Only a strip whose dropdown was set gets units added or removed; the others just stay linked.
                    boolean asked = false;
                    for (boolean c : w.changed) asked |= c;
                    if (!asked) {
                        for (int n = 1; n <= 6; n++) {
                            List<OnC> units = unitsIn(w, n);
                            if ((units.isEmpty() ? null : units.get(0)) != w.linked[n]) { pushOversampling(w, n); relink(w, n, false); }
                        }
                        continue;
                    }
                    w.changed[0] = false;
                    for (int n = 1; n <= 6; n++) {
                        String want = w.types[n].EEN();
                        boolean changed = w.changed[n];
                        w.changed[n] = false;
                        // Only the strip's own units: a device the user put in the slot is never replaced or removed.
                        List<OnC> devices = unitsIn(w, n);
                        String wantDevice = "Bypass".equals(want) ? "Bypass" : "EB " + want;
                        if (devices.size() > 1) devices = tidy(w, n, devices, wantDevice);
                        String have = devices.isEmpty() ? "Bypass" : unitName(devices.get(0));
                        if (wantDevice.equalsIgnoreCase(have)) {
                            Object first = devices.isEmpty() ? null : devices.get(0);
                            if (first != w.linked[n]) { pushOversampling(w, n); relink(w, n, false); }
                            continue;
                        }
                        // The user's own device stands in this slot instead of a unit: add one only when asked to.
                        if (devices.isEmpty() && !changed && !w.chains[n].bDu().isEmpty()) {
                            if (w.linked[n] != null) relink(w, n, false);
                            continue;
                        }
                        swap(w, n, devices, have, wantDevice, changed);
                    }
                } catch (Throwable t) {
                    MOD.log("watch dropped (strip gone or changed)", t);
                    synchronized (WATCHES) { WATCHES.remove(w); }
                    indexKnobs();
                }
            }
        } finally {
            BUSY.set(false);
        }
    }

    /**
     * A slot holds one unit. Projects saved before the delete fix kept every unit a slot ever had; keep the newest one
     * that matches the dropdown (or none) and delete the rest, as one undo step. {@code devices} are the strip's own
     * units only (see {@link #unitsIn}).
     */
    private static List<OnC> tidy(Watch w, int n, List<OnC> devices, String wantDevice) {
        Object keep = null;
        for (OnC d : devices) if (wantDevice.equalsIgnoreCase(unitName(d))) keep = d;
        IXS chain = w.chains[n];
        nB3 changes = w.c.root.cc_();
        changes.sxw("Slot " + n + ": remove leftover units", false);
        int removed = 0;
        try {
            for (Object d : devices) if (d != keep && chain.bDu().contains(d)) { chain.sxw((OnC) d); removed++; }
        } finally {
            changes.sxw(false);
        }
        MOD.log("slot " + n + ": removed " + removed + " leftover units");
        relink(w, n, false);
        return unitsIn(w, n);
    }

    private static void swap(Watch w, int n, List<OnC> devices, String haveDevice, String wantDevice, boolean say) {
        HCJ unit = null;
        if (!"Bypass".equals(wantDevice)) {
            for (Object candidate : nkx.sxw()) {
                if (((HCJ) candidate).PDZ().equalsIgnoreCase(wantDevice)) { unit = (HCJ) candidate; break; }
            }
            if (unit == null) {
                MOD.log("swap: no registered device " + wantDevice);
                if (say) Notifications.toast("EB Strip: install " + wantDevice + " to use it in a slot");
                return;
            }
        }
        IXS chain = w.chains[n];
        nB3 changes = w.c.root.cc_();
        changes.sxw("Slot " + n + ": " + wantDevice, false);
        try {
            if (!devices.isEmpty()) remember(w, n, haveDevice, devices.get(0));
            // The new unit takes the old one's place, so devices the user added keep theirs.
            int at = devices.isEmpty() ? -1 : new ArrayList<Object>(chain.bDu()).indexOf(devices.get(0));
            for (Object d : devices) if (chain.bDu().contains(d)) chain.sxw((OnC) d);  // Bitwig's own delete (MgQ only hid it)
            if (unit != null) {
                int size = chain.bDu().size();
                chain.PDZ(OnC.VWV(unit.sxw()), at < 0 ? size : Math.min(at, size), false, null);
                List<OnC> now = unitsIn(w, n);
                if (!now.isEmpty()) recall(w, n, wantDevice, now.get(0));
            }
            save(w);
        } finally {
            changes.sxw(false);
        }
        MOD.log("slot " + n + " now " + wantDevice);
        pushOversampling(w, n);
        relink(w, n, true);
        StripViews.refreshAll();
    }

    // ---- remember each slot's settings per unit type, so swapping away and back keeps them ----

    // 1.0 names, then the 0.9 devices' names for what 1.0 renamed (a name the loaded unit doesn't have is skipped)
    private static final Map<String, Set<String>> UNIT_PARAMS = Map.of(
        "eb gain", Set.of("GAIN", "PAN", "WIDTH", "BASS_HZ", "INVERT_L", "INVERT_R", "MONO", "DC_FILTER"),
        "eb eq", Set.of("HP_HZ", "LOW_GAIN", "LOW_HZ", "LOW_Q", "LM_GAIN", "LM_HZ", "LM_Q", "HM_GAIN", "HM_HZ", "HM_Q",
                        "HIGH_GAIN", "HIGH_HZ", "HIGH_Q", "LP_HZ", "LOW_SHAPE", "HIGH_SHAPE", "HP_SLOPE", "LP_SLOPE", "MODE", "AIR", "OUTPUT",
                        "HPF", "LOW_FREQ", "LM_FREQ", "HM_FREQ", "HIGH_FREQ", "LPF"),
        "eb compressor", Set.of("INPUT_GAIN", "THRESHOLD", "RATIO", "ATTACK", "RELEASE", "MAKEUP", "KNEE", "MIX", "SC_HPF",
                                "STEREO_LINK", "DETECTOR", "MODE", "AUTO_MAKEUP"),
        "eb saturation", Set.of("DRIVE", "BIAS", "TONE", "MIX", "OUTPUT", "TYPE", "AUTO_GAIN", "OVERSAMPLING"),
        "eb limiter", Set.of("INPUT_GAIN", "CEILING", "RELEASE", "LOOKAHEAD", "STEREO_LINK", "MODE", "AUTO_RELEASE", "TRUE_PEAK"),
        "eb gate", Set.of("THRESHOLD", "RANGE", "HYSTERESIS", "ATTACK", "HOLD", "RELEASE", "SC_HZ", "RATIO", "MODE", "SC_HPF"),
        "eb de-esser", Set.of("FREQ_HZ", "THRESHOLD", "RANGE", "RELEASE", "MODE", "DETECT", "LISTEN", "FREQ"),
        "eb transient", Set.of("ATTACK", "SUSTAIN", "OUTPUT", "MIX", "CEILING", "SPEED"),
        "eb clipper", Set.of("INPUT_GAIN", "CEILING", "SOFTNESS", "TILT", "DELTA", "AUTO_GAIN", "OVERSAMPLING"),
        "eb visualizer", Set.of("SHOW_SPECTROGRAM", "SHOW_SPECTRUM", "SHOW_WAVEFORM", "SHOW_LEVEL", "SHOW_GONIOMETER", "SHOW_BANDS"));

    /** A unit's settings, with the names its stepped knobs have since devices 1.0.3 (MODE_STEP for MODE ...); null if unknown. */
    private static Set<String> unitParams(String unitName) {
        Set<String> names = UNIT_PARAMS.get(unitName.toLowerCase(java.util.Locale.ROOT));
        if (names == null) return null;
        Set<String> ids = new java.util.HashSet<>(names);
        for (String name : names) if (Restore.SWITCHES.contains(name)) ids.add(name + Restore.STEP);
        return ids;
    }

    /** strip -> "slot|unit" -> identifier -> value (see atomValue). Kept with the project by {@link #save}. */
    private static final Map<Object, Map<String, Map<String, Object>>> MEMORY =
        Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The unit's knob and choice atoms by identifier, found in one walk. */
    private static Map<String, Object> params(OnC device, Set<String> ids) {
        Map<String, Object> found = new LinkedHashMap<>();
        Map<Object, Boolean> seen = new IdentityHashMap<>();
        List<Hit> level = new ArrayList<>();
        level.add(new Hit(device, ""));
        seen.put(device, true);
        int nodes = 0;
        for (int depth = 0; depth <= 9 && !level.isEmpty() && nodes < 40000 && found.size() < ids.size(); depth++) {
            List<Hit> next = new ArrayList<>();
            for (Hit hit : level) {
                if (++nodes > 40000) break;
                Object o = hit.object;
                if (o != device && o instanceof OnC) continue;
                if (isSetting(o)) {
                    String id = identifierOf(o, ids::contains);
                    if (id != null && !found.containsKey(id)) found.put(id, o);
                }
                for (Hit child : children(hit)) {
                    if (child.object == null || seen.put(child.object, true) != null) continue;
                    next.add(child);
                }
            }
            level = next;
        }
        return found;
    }

    private static void remember(Watch w, int n, String unitName, OnC device) {
        try {
            Set<String> ids = unitParams(unitName);
            if (ids == null) return;
            Map<String, Object> values = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : params(device, ids).entrySet()) {
                Object value = atomValue(e.getValue());
                if (value != null) values.put(e.getKey(), value);
            }
            MEMORY.computeIfAbsent(w.strip, k -> new java.util.concurrent.ConcurrentHashMap<>()).put(n + "|" + unitName.toLowerCase(java.util.Locale.ROOT), values);
            MOD.log("slot " + n + ": remembered " + values.size() + " settings of " + unitName);
        } catch (Throwable t) {
            MOD.log("could not remember slot " + n + " settings", t);
        }
    }

    private static void recall(Watch w, int n, String unitName, OnC device) {
        try {
            Map<String, Map<String, Object>> byStrip = MEMORY.get(w.strip);
            Map<String, Object> values = byStrip == null ? null : byStrip.get(n + "|" + unitName.toLowerCase(java.util.Locale.ROOT));
            if (values == null) return;
            int set = 0;
            for (Map.Entry<String, Object> e : params(device, values.keySet()).entrySet()) {
                try {
                    if (setAtom(e.getValue(), values.get(e.getKey()))) set++;
                } catch (Throwable t) {
                    MOD.log("slot " + n + ": could not restore " + e.getKey(), t);
                }
            }
            MOD.log("slot " + n + ": restored " + set + " of " + values.size() + " settings of " + unitName);
        } catch (Throwable t) {
            MOD.log("could not restore slot " + n + " settings", t);
        }
    }

    /** The devices the slot dropdowns offer, lower case. Anything else in a slot is the user's own. */
    private static final Set<String> UNITS = Set.of("eb gain", "eb eq", "eb compressor", "eb saturation", "eb limiter",
            "eb gate", "eb de-esser", "eb transient", "eb clipper", "eb visualizer");
    /** Identities of the strip's units seen so far (they don't change while Bitwig runs). */
    private static final Map<UUID, String> UNIT_NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    /** The device's name when it's one of the strip's units, else null. */
    private static String unitName(OnC device) {
        UUID id = device.sxw();
        if (id == null) return null;
        String name = UNIT_NAMES.get(id);
        if (name != null) return name;
        name = registry().get(id);
        if (name == null || !UNITS.contains(name.toLowerCase(java.util.Locale.ROOT))) return null;
        UNIT_NAMES.put(id, name);
        return name;
    }

    /** The strip's own units in slot n, in order; devices the user put there are left out. */
    private static List<OnC> unitsIn(Watch w, int n) {
        List<OnC> units = new ArrayList<>();
        for (Object d : new ArrayList<Object>(w.chains[n].bDu())) if (d instanceof OnC u && unitName(u) != null) units.add(u);
        return units;
    }

    private static Map<UUID, String> registry() {
        Map<UUID, String> names = new LinkedHashMap<>();
        for (Object candidate : nkx.sxw()) {
            HCJ entry = (HCJ) candidate;
            names.put(entry.sxw(), entry.PDZ());
        }
        return names;
    }

    /**
     * Breadth-first walk through Bitwig's own objects, reporting every instance of {@code type} below the root. It does not
     * look inside a reported object, and keeps out of tracks, containers and the project so it cannot wander upwards.
     */
    private static List<Hit> walk(Object root, Class<?> type, int maxDepth, int maxNodes) {
        List<Hit> found = new ArrayList<>();
        Map<Object, Boolean> seen = new IdentityHashMap<>();
        List<Hit> level = new ArrayList<>();
        level.add(new Hit(root, ""));
        seen.put(root, true);
        int nodes = 0;
        for (int depth = 0; depth <= maxDepth && !level.isEmpty() && nodes < maxNodes; depth++) {
            List<Hit> next = new ArrayList<>();
            for (Hit hit : level) {
                if (++nodes > maxNodes) break;
                Object o = hit.object;
                if (o != root && type.isInstance(o)) { found.add(hit); continue; }
                for (Hit child : children(hit)) {
                    if (child.object == null || seen.put(child.object, true) != null) continue;
                    next.add(child);
                }
            }
            level = next;
        }
        return found;
    }

    /** Set when a search had to leave something out because Bitwig kept changing it: look again later. (Bitwig's main thread only.) */
    private static boolean missed;

    private static List<Hit> children(Hit hit) { return children(hit, false); }

    private static List<Hit> children(Hit hit, boolean unrestricted) {
        List<Hit> out = new ArrayList<>();
        Object o = hit.object;
        if (o instanceof Collection<?> items) {
            List<?> now = Copies.of(items);
            if (now == null) { missed = true; return out; }
            int i = 0;
            for (Object item : now) out.add(new Hit(item, hit.path + "[" + i++ + "]"));
            return out;
        }
        if (o instanceof Map<?, ?> map) {
            List<? extends Map.Entry<?, ?>> now = Copies.of(map.entrySet());
            if (now == null) { missed = true; return out; }
            for (Map.Entry<?, ?> e : now) if (e != null) out.add(new Hit(e.getValue(), hit.path + "{" + e.getKey() + "}"));
            return out;
        }
        if (o instanceof Object[] items) {
            for (int i = 0; i < items.length; i++) out.add(new Hit(items[i], hit.path + "[" + i + "]"));
            return out;
        }
        String name = Names.of(o);
        if (name.contains(".") && !name.startsWith("com.bitwig.")) return out;
        if (!unrestricted && (o instanceof fwd || o instanceof tTS || o instanceof LI || o instanceof aCy || o instanceof esF || o instanceof dvT)) {
            if (!hit.path.isEmpty()) return out;
        }
        for (Field f : FIELDS.get(o.getClass()).objects) {
            try {
                Object value = f.get(o);
                if (value != null) out.add(new Hit(value, hit.path + "." + Names.of(f)));
            } catch (Throwable ignored) {
                // unreadable: skip
            }
        }
        return out;
    }

    private static Ctx context(Object widget, Object menuSelection) {
        dvT window = findWindow(widget);
        aCy project = window instanceof aDi projectWindow ? projectWindow.MEj() : null;
        if (project == null) {
            MOD.log("no project");
            Notifications.toast("EB Strip: no project");
            return null;
        }
        LI root = project.t3().stE().nRx();
        if (!(root instanceof tTS rootTracks)) {
            MOD.log("unexpected track container " + Names.of(root));
            return null;
        }
        List<Object> sources = new ArrayList<>();
        sources.add(menuSelection);
        sources.add(windowSelection(window));
        for (Object source : sources) {
            List<Object> tracks = TrackSelection.tracksIn(source);
            for (Object t : tracks) {
                if (t instanceof fwd track) return new Ctx(rootTracks, track);
            }
        }
        Notifications.toast("EB Strip: select a track first");
        return null;
    }

    private static dvT findWindow(Object widget) {
        if (widget instanceof aDi window) return window;
        try {
            if (widget instanceof dws clicked && clicked.jg_() instanceof aDi owner) return owner;
        } catch (Throwable t) {
            MOD.log("no owning window: " + t);
        }
        try {
            for (Field f : dvT.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && dvT.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    if (f.get(null) instanceof aDi window) return window;
                }
            }
        } catch (Throwable t) {
            MOD.log("no active window: " + t);
        }
        return null;
    }

    private static Object windowSelection(dvT window) {
        if (window == null) return null;
        try {
            return window.Nr();
        } catch (Throwable e) {
            MOD.log("window selection failed: " + e);
            return null;
        }
    }
}
