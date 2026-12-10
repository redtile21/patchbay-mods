package dev.redtile21.wavetableeditor.bitwig;

import bitwig.obf.MNh; // a value's change event (source, before, now)
import bitwig.obf.NVD; // a value listener
import bitwig.obf.cjx; // a fixed size (layout units)
import bitwig.obf.dDu; // Bitwig's dropdown
import bitwig.obf.uB1; // an observable, settable value (what a dropdown shows and sets)
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Bitwig's own dropdown over a list of the mod's options, as Framework: Inspector's {@code Rows.choice} builds one
 * (no framework offers one inside a panel). The mod keeps the value: {@code get} gives the chosen option's position
 * (−1, or anything outside the list, shows the placeholder) and {@code set} is told about a choice. Options marked
 * as headings ({@code isHeading}) can't be chosen: choosing one shows the old value again.
 */
final class Dropdown implements uB1 {

    private final CopyOnWriteArrayList<NVD> listeners = new CopyOnWriteArrayList<>();
    private final String[] options;
    private final boolean[] heading;
    private final String placeholder;
    private final IntSupplier get;
    private final IntConsumer set;
    private final dDu widget;
    private Object shown;

    Dropdown(String[] options, boolean[] heading, String placeholder, long width, IntSupplier get, IntConsumer set) {
        this.options = options.clone();
        this.heading = heading.clone();
        this.placeholder = placeholder;
        this.get = get;
        this.set = set;
        this.shown = getValue();
        this.widget = dDu.beI(this, (Object[]) this.options); // a String option shows as it is
        widget.BBg(placeholder); // shown when the value isn't one of the options
        widget.a_(new cjx(width));
    }

    dDu widget() {
        return widget;
    }

    /** Tells the dropdown its value may have changed (the mod changed what {@code get} gives). */
    void changed() {
        Object now = getValue();
        Object before = shown;
        shown = now;
        if (Objects.equals(before, now)) return;
        MNh event = new MNh(this, before, now);
        for (NVD l : listeners) {
            try {
                l.eventOccurred(event);
            } catch (Throwable t) {
                WavetableEditorMod.log("dropdown listener failed", t);
            }
        }
    }

    @Override
    public Object getValue() {
        int i = get.getAsInt();
        return i >= 0 && i < options.length && !heading[i] ? options[i] : placeholder;
    }

    @Override
    public void setValue(Object next) {
        int i = -1;
        for (int k = 0; k < options.length; k++) if (options[k].equals(next)) i = k;
        if (i >= 0 && !heading[i]) {
            int index = i;
            EditorSession.run("choosing from a dropdown", () -> set.accept(index));
        }
        changed();
    }

    @Override
    public boolean isSettable() {
        return true;
    }

    @Override
    public boolean isObservable() {
        return true;
    }

    @Override
    public void addListener(NVD listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    @Override
    public void removeListener(NVD listener) {
        listeners.remove(listener);
    }
}
