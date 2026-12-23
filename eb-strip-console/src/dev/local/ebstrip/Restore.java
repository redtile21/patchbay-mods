package dev.local.ebstrip;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import bitwig.obf.Bbn;
import bitwig.obf.Ryk;
import bitwig.obf.XDY;
import bitwig.obf.ewj;
import bitwig.obf.yTK;
import bml.api.Bml;

/**
 * Opens projects and presets saved with an older version of an EB device.
 *
 * <p>Bitwig saves every drawing's shader code with the project and puts it back over the installed device's, or empties a
 * drawing the project doesn't know. The device's own code is still there at that moment, so it is kept. The same step
 * matches saved settings by name; the switches that were dropdowns got new names in 1.0.3 (their type had changed, which
 * crashed Bitwig), so their old values are handed over here. Only devices with a drawing marked as EB are touched.
 */
final class Restore {
    private static final Bml.Mod MOD = Bml.mod("eb-strip-console");
    private static final String STEP = "_STEP";
    /** The dropdowns of 0.9 (and the stepped knobs of 1.0.0 to 1.0.2) that are now called NAME_STEP. */
    private static final Set<String> SWITCHES = Set.of("MODE", "DETECTOR", "DETECT", "SPEED", "AIR", "LOW_SHAPE", "HIGH_SHAPE",
                                                       "HP_SLOPE", "LP_SLOPE");
    /** The drawings of EB devices whose saved state is being put back. */
    private static final Set<Ryk> OURS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final AtomicInteger ERRORS = new AtomicInteger();

    private Restore() {}

    /** Before Bitwig puts one saved item back: components = the device's own by name, done = those that got a saved item. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void item(Map components, Set done, XDY saved) {
        if (saved == null || !mark(components)) return;
        String name = saved.cGX();
        if (name == null || !SWITCHES.contains(name) || components.containsKey(name)) return;
        if (!(components.get(name + STEP) instanceof yTK knob)) return;
        int value;
        if (saved instanceof Bbn dropdown) value = dropdown.byo();
        else if (saved instanceof ewj stepped) value = stepped.byo();
        else return;
        if (value < 0 || value > 3) return;
        knob.Nr(value);
        done.add(knob);     // or Bitwig sets it to its default afterwards
    }

    /** Marks the drawings of an EB device; false for any other device. */
    private static boolean mark(Map<?, ?> components) {
        boolean ours = false;
        for (Object o : components.values()) {
            if (!(o instanceof Ryk d)) continue;
            if (OURS.contains(d)) return true;
            String code = d.kl();
            if (code != null && (code.contains("// Shared EB unit frame") || code.startsWith("// EB "))) { ours = true; break; }
        }
        if (ours) for (Object o : components.values()) if (o instanceof Ryk d) OURS.add(d);
        return ours;
    }

    /** The code a drawing gets when a project or preset is loaded: its own for an EB device, else what Bitwig wants to set. */
    static String code(Ryk drawing, String wanted) {
        if (!OURS.contains(drawing)) return wanted;
        String own = drawing.kl();
        return own == null || own.isEmpty() ? wanted : own;
    }

    static void failed(Throwable t) {
        if (ERRORS.incrementAndGet() <= 10) MOD.log("restoring a saved device: " + t);
    }
}
