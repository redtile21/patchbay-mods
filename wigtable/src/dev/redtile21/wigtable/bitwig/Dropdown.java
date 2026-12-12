package dev.redtile21.wigtable.bitwig;

import bitwig.obf.xji; // a value's change event (source, before, now)
import bitwig.obf.BVh; // a value listener
import bitwig.obf.SAo; // a fixed size (layout units)
import bitwig.obf.dDf; // Bitwig's dropdown
import bitwig.obf.lUw; // an observable, settable value (what a dropdown shows and sets)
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
final class Dropdown implements lUw {

    private final CopyOnWriteArrayList<BVh> listeners = new CopyOnWriteArrayList<>();
    private final String[] options;
    private final boolean[] heading;
    private final String placeholder;
    private final IntSupplier get;
    private final IntConsumer set;
    private final dDf widget;
    private Object shown;

    Dropdown(String[] options, boolean[] heading, String placeholder, long width, IntSupplier get, IntConsumer set) {
        this.options = options.clone();
        this.heading = heading.clone();
        this.placeholder = placeholder;
        this.get = get;
        this.set = set;
        this.shown = getValue();
        this.widget = dDf.sxw(this, (Object[]) this.options); // a String option shows as it is
        widget.FUU(placeholder); // shown when the value isn't one of the options
        widget.a_(new SAo(width));
    }

    dDf widget() {
        return widget;
    }

    /** Tells the dropdown its value may have changed (the mod changed what {@code get} gives). */
    void changed() {
        Object now = getValue();
        Object before = shown;
        shown = now;
        if (Objects.equals(before, now)) return;
        xji event = new xji(this, before, now);
        for (BVh l : listeners) {
            try {
                l.eventOccurred(event);
            } catch (Throwable t) {
                WigTableMod.log("dropdown listener failed", t);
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
    public void addListener(BVh listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    @Override
    public void removeListener(BVh listener) {
        listeners.remove(listener);
    }
}
