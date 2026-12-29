package dev.local.ebstrip;

import bitwig.obf.sxs;
import bitwig.obf.XKL;
import bitwig.obf.rdG;
import bml.api.Arg;
import bml.api.At;
import bml.api.Hook;
import bml.api.This;

/** Runs the strip watcher once a dropdown's value has been set. */
public final class StripHooks {
    private static final java.util.concurrent.atomic.AtomicInteger FAILURES = new java.util.concurrent.atomic.AtomicInteger();

    /** An error here must never reach Bitwig's code: log the first few. */
    private static void failed(Throwable t) {
        if (FAILURES.incrementAndGet() <= 10) Strip.MOD.log("hook failed", t);
    }

    @Hook(target = rdG.class, method = "upb(I)V", at = At.BEFORE_RETURN, id = "dropdown-set")
    public static void dropdownSet(@This rdG atom) {
        try {
            Strip.valueSet(atom);
        } catch (Throwable t) {
            failed(t);
        }
    }

    @Hook(target = sxs.class, method = "byo(Z)V", at = At.BEFORE_RETURN, id = "button-ymo")
    public static void buttonymo(@This sxs atom) {
        try {
            Strip.buttonSet(atom, "ymo");
        } catch (Throwable t) {
            failed(t);
        }
    }


    @Hook(target = XKL.class, method = "Dmn(D)V", at = At.BEFORE_RETURN, id = "knob-a")
    public static void knoba(@This XKL atom) {
        try {
            Strip.knobSet(atom, "ZRB");
        } catch (Throwable t) {
            failed(t);
        }
    }

    @Hook(target = XKL.class, method = "dKC(D)V", at = At.BEFORE_RETURN, id = "knob-b")
    public static void knobb(@This XKL atom) {
        try {
            Strip.knobSet(atom, "wLf");
        } catch (Throwable t) {
            failed(t);
        }
    }

    @Hook(target = XKL.class, method = "nRx(D)V", at = At.BEFORE_RETURN, id = "knob-c")
    public static void knobc(@This XKL atom) {
        try {
            Strip.knobSet(atom, "GwM");
        } catch (Throwable t) {
            failed(t);
        }
    }

    @Hook(target = XKL.class, method = "d_(D)V", at = At.BEFORE_RETURN, id = "knob-d")
    public static void knobd(@This XKL atom) {
        try {
            Strip.knobSet(atom, "d_");
        } catch (Throwable t) {
            failed(t);
        }
    }

    @Hook(target = XKL.class, method = "e_(D)V", at = At.BEFORE_RETURN, id = "knob-e")
    public static void knobe(@This XKL atom) {
        try {
            Strip.knobSet(atom, "e_");
        } catch (Throwable t) {
            failed(t);
        }
    }

    @Hook(target = XKL.class, method = "z31(D)V", at = At.BEFORE_RETURN, id = "knob-f")
    public static void knobf(@This XKL atom) {
        try {
            Strip.knobSet(atom, "mEL");
        } catch (Throwable t) {
            failed(t);
        }
    }


    // A project closing: its expanded views must go first (disposing one after the project is gone crashes Bitwig).
    @Hook(target = bitwig.obf.aCy.class, method = "iy_()V", at = At.ENTRY, id = "project-closing")
    public static void projectClosing(@This bitwig.obf.aCy project) {
        try {
            Strip.projectClosing(project);
        } catch (Throwable t) {
            failed(t);
        }
    }

    // The device header's window button calls this on the device's model to open or close its window.
    @Hook(target = com.bitwig.flt.document.core.master.device.CbA.class, method = "upb(Z)V", at = At.BEFORE_RETURN, id = "device-window")
    public static void deviceWindow(@This com.bitwig.flt.document.core.master.device.CbA device) {
        try {
            Strip.windowSet(device, device.HYB());
        } catch (Throwable t) {
            failed(t);
        }
    }

    // ---- F1 device help: the help widget looks up "<help id>.desc" and ".title"; answer the EB devices' keys ----

    // Bitwig's help view describes only controls inside a section: a group item with a help ID, found below the
    // panel's root. The EB devices keep every control in the root group (help ID "eb.<device>"), so offer that
    // root as the section once the view has collected its own.
    // The list argument is gone by the method's return, so it is kept on entry (UI thread only).
    static Object helpSourceList;

    @Hook(target = com.bitwig.flt.widget.core.device.w3O.class, method = "oUy(Ljava/util/List;)V", at = At.ENTRY, id = "help-sources")
    public static void helpSources(@Arg(0) Object list) {
        helpSourceList = list;
    }

    @Hook(target = com.bitwig.flt.widget.core.device.w3O.class, method = "oUy(Ljava/util/List;)V", at = At.BEFORE_RETURN, id = "help-sections")
    public static void helpSections(@This com.bitwig.flt.widget.core.device.w3O view) {
        Object list = helpSourceList;
        helpSourceList = null;
        if (!(list instanceof java.util.List)) return;
        try {
            java.util.List<Object> sections = null;
            for (Object o : (java.util.List<?>) list) {
                Object root = ((bitwig.obf.wAV) o).VWV();
                if (!(root instanceof bitwig.obf.W3k)) continue;
                String id = ((bitwig.obf.zD3) root).cyM();
                if (id == null || !id.startsWith("eb.")) continue;
                if (sections == null) {
                    @SuppressWarnings("unchecked") java.util.List<Object> l = (java.util.List<Object>) (Object) view.hHo;
                    sections = l;
                }
                if (sections != null && !sections.contains(root)) sections.add(root);
            }
        } catch (Throwable t) {
            if (helpFailures++ < 3) Strip.MOD.log("help: could not add the device section", t);
        }
    }

    static int helpFailures;

    @Hook(target = com.bitwig.flt.widget.core.device.w3O.class, method = "oUy(LaPC;)Ljava/lang/String;", at = At.REPLACE_CALL,
          callOwner = bitwig.obf.dqY.class, call = "dKC", occurrence = 1, id = "help-desc")
    public static String helpDesc(String key) {
        try {
            String text = HelpText.get(key);
            if (text != null) return text;
        } catch (Throwable t) {
            // fall through to Bitwig's own text
        }
        return bitwig.obf.dqY.dKC(key);
    }

    @Hook(target = com.bitwig.flt.widget.core.device.w3O.class, method = "upb(LaPC;)Ljava/lang/String;", at = At.REPLACE_CALL,
          callOwner = bitwig.obf.dqY.class, call = "upb(Ljava/lang/String;Z)Ljava/lang/String;", occurrence = 1, id = "help-title")
    public static String helpTitle(String key, boolean flag) {
        try {
            String text = HelpText.get(key);
            if (text != null) return text;
        } catch (Throwable t) {
            // fall through
        }
        return bitwig.obf.dqY.upb(key, flag);
    }

    @Hook(target = com.bitwig.flt.widget.core.device.w3O.class, method = "PDZ(Lcom/bitwig/graphics/mew;)V", at = At.REPLACE_CALL,
          callOwner = bitwig.obf.dqY.class, call = "upb(Ljava/lang/String;Z)Ljava/lang/String;", occurrence = 1, id = "help-label")
    public static String helpLabel(String key, boolean flag) {
        try {
            String text = HelpText.get(key + ".title");
            if (text != null) return text;
        } catch (Throwable t) {
            // fall through
        }
        return bitwig.obf.dqY.upb(key, flag);
    }

    @Hook(target = com.bitwig.flt.document.core.master.device.SEN.class,
          method = "PDZ(Lcom/bitwig/flt/document/core/master/device/TKh;I)V", at = At.ENTRY, id = "device-added")
    public static void deviceAdded(@Arg(0) Object device) {
        try {
            Strip.deviceAdded(device);
        } catch (Throwable t) {
            failed(t);
        }
    }

    // ---- default remote-control pages: the last place Bitwig looks for them (RemoteControls) ----

    @Hook(target = com.bitwig.flt.app.OMF.class, method = "PDZ(Lcom/bitwig/flt/device/PDq;)Ljava/io/File;", at = At.REPLACE_CALL,
          callOwner = com.bitwig.flt.app.OMF.class, call = "FUU(Lcom/bitwig/flt/device/PDq;)Ljava/io/File;", occurrence = 1, id = "remote-pages")
    public static java.io.File remotePages(com.bitwig.flt.app.OMF app, com.bitwig.flt.device.PDq device) {
        java.io.File bitwigs = app.FUU(device);
        try {
            return RemoteControls.folder(bitwigs, device.sxw());
        } catch (Throwable t) {
            failed(t);
            return bitwigs;
        }
    }

    // ---- opening projects and presets saved with an older version of a device (Restore) ----

    @Hook(target = com.bitwig.flt.document.core.master.device.AHT.class,
          method = "sxw(LQR;Ljava/util/Map;Ljava/util/Set;LXDY;)V", at = At.ENTRY, id = "restore-item")
    public static void restoreItem(@Arg(1) java.util.Map components, @Arg(2) java.util.Set done, @Arg(3) bitwig.obf.XDY saved) {
        try {
            Restore.item(components, done, saved);
        } catch (Throwable t) {
            Restore.failed(t);
        }
    }

    @Hook(target = bitwig.obf.Ryk.class, method = "sxw(LXDY;LQR;)V", at = At.REPLACE_CALL,
          callOwner = bitwig.obf.Ryk.class, call = "Cwy(Ljava/lang/String;)V", occurrence = 1, id = "restore-drawing")
    public static void restoreDrawing(bitwig.obf.Ryk drawing, String code) {
        setCode(drawing, code);
    }

    @Hook(target = bitwig.obf.Ryk.class, method = "cJ_()V", at = At.REPLACE_CALL,
          callOwner = bitwig.obf.Ryk.class, call = "Cwy(Ljava/lang/String;)V", occurrence = 1, id = "restore-new-drawing")
    public static void restoreNewDrawing(bitwig.obf.Ryk drawing, String code) {
        setCode(drawing, code);
    }

    private static void setCode(bitwig.obf.Ryk drawing, String code) {
        String chosen = code;
        try {
            chosen = Restore.code(drawing, code);
        } catch (Throwable t) {
            Restore.failed(t);
        }
        drawing.Cwy(chosen);
    }

    // ---- the strip's saved memory: a project or a preset puts it back, or empties it if it has none ----

    @Hook(target = bitwig.obf.Xhk.class, method = "sxw(LXDY;LQR;)V", at = At.BEFORE_RETURN, id = "memory-restored")
    public static void memoryRestored(@This bitwig.obf.Xhk text) {
        try {
            Strip.textRestored(text);
        } catch (Throwable t) {
            failed(t);
        }
    }

    @Hook(target = bitwig.obf.Xhk.class, method = "cJ_()V", at = At.BEFORE_RETURN, id = "memory-emptied")
    public static void memoryEmptied(@This bitwig.obf.Xhk text) {
        try {
            Strip.textRestored(text);
        } catch (Throwable t) {
            failed(t);
        }
    }
}
