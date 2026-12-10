package dev.local.ebstrip;

import bitwig.obf.aEh;
import bitwig.obf.aEd;
import bitwig.obf.dUp;
import bitwig.obf.dXW;
import bitwig.obf.doD;
import bitwig.obf.doR;
import bitwig.obf.dwp;
import bitwig.obf.dpQ;
import bitwig.obf.dqI;
import bitwig.obf.dxq;
import bitwig.obf.dxr;
import bitwig.obf.dxs;
import bitwig.obf.dqJ;
import com.bitwig.base.geom.Gvk;
import bitwig.obf.dqY;
import bitwig.obf.dvk;
import bitwig.obf.dws;
import com.bitwig.base.geom.hGj;
import com.bitwig.flt.app.ZCd;
import com.bitwig.flt.app.OMF;
import com.bitwig.flt.document.core.iface.esF;
import com.bitwig.flt.document.core.master.device.IXS;
import com.bitwig.flt.widget.core.device.HcT;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The strip's expanded view: a Bitwig dialog (dockable like The Grid's expanded view) showing Bitwig's own device
 * chain widget for each slot that has a unit loaded. Modelled on All Lanes View (shaboogen), written in 6.1.7 names.
 */
final class StripView extends dvk implements aEd {
    private final esF track;
    private final Supplier<List<Entry>> loaded;
    private final dXW column;
    private final dws filler;
    private final dUp scroll;
    private final List<Entry> shown = new ArrayList<>();
    private final List<dws> rows = new ArrayList<>();
    private boolean disposed;

    StripView(esF track, Supplier<List<Entry>> loaded) {
        super();
        this.track = track;
        this.loaded = loaded;
        buN(); // set the dialog up (zqN)
        column = new dXW();
        column.upb(hGj.PDZ); // vertical
        column.H_();
        column.VWV(0); // no gap
        filler = column.dmb(); // stretchable space after the last row
        scroll = dUp.PDZ(column);
        FUU(scroll); // the content (IwV)
        TYk(false); // vpw
        beK(true); // disposed when closed (Grk)
        H_();
        refresh();
    }

    /** Rebuilds the rows when the set of loaded chains changed. */
    void refresh() {
        if (disposed) return;
        try {
            List<Entry> now = loaded.get();
            if (now.equals(shown)) return;
            for (dws row : rows) {
                column.oWP(row); // remove
                row.iy_(); // dispose
            }
            rows.clear();
            column.oWP(filler);
            for (Entry entry : now) {
                dws row = row(entry);
                rows.add(row);
                column.gs(row);
            }
            column.gs(filler);
            shown.clear();
            shown.addAll(now);
        } catch (Throwable t) {
            Strip.MOD.log("could not update the expanded view", t);
        }
    }

    /** A slot's chain and the name shown in its header. */
    record Entry(IXS chain, String label) {
    }

    /** One slot: a vertical name header at the left, Bitwig's own chain widget beside it. */
    private static dws row(Entry entry) {
        dwp name = dwp.MdY(); // a vertical label, reading bottom to top
        try {
            // the string is an expression, so a literal is quoted
            com.bitwig.ramona.core.XVw prop = (com.bitwig.ramona.core.XVw) (Object) name.Szc();
            try {
                doD.sxw(prop, "\"" + entry.label() + "\"");
            } catch (Throwable first) {
                doD.sxw(prop, "'" + entry.label() + "'");
            }
        } catch (Throwable t) {
            Strip.MOD.log("could not label a row", t);
        }
        doR header = doR.sxw(name, 1, 1, 5, 5);
        HcT widget = HcT.upb((bitwig.obf.VL1) entry.chain()); // the chain, as the device panel shows it
        dXW row = new dXW();
        row.upb(hGj.sxw); // horizontal
        row.sxw(header, 0.0f);
        row.sxw(widget, 1.0f);
        return row;
    }

    void queueRefresh() {
        dqY.qXe().runAtEndOfCurrentEvent(this::refresh);
    }

    // --- Bitwig's dockable-dialog interface ---

    @Override
    public esF t3() {
        return track;
    }

    @Override
    public void iy_() {
        if (!disposed) {
            disposed = true;
            StripViews.disposed(this);
        }
        super.iy_();
    }

    private static long cachedW, cachedH;

    /**
     * Layout units per window point: 2 on a Retina Mac, 1 on Windows at 100 %, 1.5 at 150 %. Measured, not assumed
     * (0.9.2 always used 2, so the window opened half as wide as needed on Windows and non-Retina screens): every open
     * asks for a width in points ({@link #askedW}), and {@link #measure} compares the content's width in layout units.
     */
    private static double scale;
    private static long askedW;

    private static double scaleOrGuess() {
        if (scale > 0) return scale;
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("mac") ? 2.0 : 1.0;
    }

    /** Measures the rows (only possible once they are on screen) and remembers the widest. */
    void measure() {
        try {
            long viewW = scroll.iH_().PDZ; // the content fills the window's width
            if (viewW > 0 && askedW > 0) {
                double r = Math.round(viewW * 4.0 / askedW) / 4.0; // to the nearest quarter (1.25, 1.5 …)
                if (r >= 0.75 && r <= 4.5) scale = r;
            }
        } catch (Throwable t) {
            Strip.MOD.log("could not measure the display scale: " + t);
        }
        try {
            long w = 0, h = 0;
            for (dws row : rows) {
                Gvk size = row.iH_();
                w = Math.max(w, size.PDZ);
                h += size.oUy;
            }
            if (w > 0) {
                cachedW = Math.max(cachedW, w);
                cachedH = h;
            }
        } catch (Throwable t) {
            Strip.MOD.log("measure failed: " + t);
        }
    }

    /** The window opens as wide as the widest unit panel seen so far. */
    @Override
    public dxr ly_() {
        try {
            var st = Strip.MOD.settings();
            if (st.get("window.width", null) != null) {
                askedW = st.getInt("window.width", 800);
                return new dqI((int) askedW, st.getInt("window.height", 600));
            }
        } catch (Throwable t) {
            Strip.MOD.log("could not read the window size", t);
        }
        // layout units are device pixels; window sizes are points
        double s = scaleOrGuess();
        if (cachedW > 0) {
            askedW = (long) (cachedW / s) + 60;
            return new dqI((int) askedW, (int) Math.min(cachedH / s + 60, 900));
        }
        askedW = 800; // a known first size, so the first measure can work out the scale
        return new dqI(800, 600);
    }

    /** Where the window opens: where it was last left. */
    @Override
    public dxq lx_() {
        try {
            var st = Strip.MOD.settings();
            if (st.get("window.x", null) != null) return new dqJ(st.getInt("window.x", 0), st.getInt("window.y", 0));
        } catch (Throwable t) {
            Strip.MOD.log("could not read the window place", t);
        }
        return super.lx_();
    }

    @Override
    public void sxw(dxs move) { // moved
        super.sxw(move);
        try {
            Strip.MOD.settings().putInt("window.x", (int) move.lAq());
            Strip.MOD.settings().putInt("window.y", (int) move.k3h());
        } catch (Throwable t) {
            Strip.MOD.log("could not store the window place", t);
        }
    }

    @Override
    public void PDZ(dxs resize) { // resized
        super.PDZ(resize);
        try {
            Strip.MOD.settings().putInt("window.width", (int) resize.zPX());
            Strip.MOD.settings().putInt("window.height", (int) resize.SCX());
        } catch (Throwable t) {
            Strip.MOD.log("could not store the window size", t);
        }
    }

    boolean isShown() {
        return YAY();
    }

    void close() {
        oUy();
    }

    /** The project document this view shows. */
    esF document() {
        return track;
    }

    /** Opens the view in its own window (anchor null) or docked from the anchor widget. */
    void open(dws anchor) {
        OMF app = (OMF) ZCd.z31();
        dpQ where = anchor == null ? aEh.sxw : app.sxw(anchor, this);
        dws owner = anchor != null ? anchor : app.RvK();
        sxw(owner, where);
    }
}
