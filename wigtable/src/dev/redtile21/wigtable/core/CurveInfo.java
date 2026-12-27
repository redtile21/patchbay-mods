package dev.redtile21.wigtable.core;

/**
 * What a {@code .bwcurve} file says besides its points. A frame is one cycle with nothing to hold or loop, so the
 * envelope's markers don't change it; they are kept (with the rest, in the sidecar) as places across the frame, 0..1,
 * or −1 when the curve has none.
 */
public record CurveInfo(String name, String creator, String description, String category, String tags,
        BwCurve.Kind kind, int gridX, int gridY, boolean gridOn, double hold, double loopStart, double loopEnd) {

    public CurveInfo {
        name = clean(name);
        creator = clean(creator);
        description = clean(description);
        category = clean(category);
        tags = clean(tags);
        if (kind == null) kind = BwCurve.Kind.CYCLE;
    }

    private static String clean(String s) {
        return s == null ? "" : s.strip();
    }
}
