package dev.redtile21.clippanel;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import bitwig.obf.fuq; // clip interface (IvP() = display color, ZRB() = content timeline)
import bitwig.obf.yHS; // automation curve (extends IET extends tvm)
import bitwig.obf.umn; // double-valued observable (sample duration in seconds)
import bitwig.obf.Nw2; // automation clip content (ENH extends Noi; np2() = BrN, bcT() = List<fxG>)
import bitwig.obf.iK; // RGB/RGBA color (3-arg constructor = opaque RGB)
import bitwig.obf.PdG; // note key lane (Anf() = MIDI key 0..127)
import bitwig.obf.anm;
import bitwig.obf.cH;  // Bitwig curve math: beI(t, t0, t1, v0, v1, tension) -> interpolated value // audio sample + peak pyramid (beI(Mlq, bins, eGp, ch, start, end, pQW) -> float[])
import bitwig.obf.anJ; // sample peak loader (Gef(File) -> Mlq)
import bitwig.obf.d2F; // note event (mEL() = ZkN lane, ie() = start beats, oiY() = duration beats)
import bitwig.obf.dqY; // Bitwig UI event loop (EO().asyncExec)
import bitwig.obf.dXX; // structural container supporting custom painting (iP_() -> true, beI(ijY))
import bitwig.obf.eGR; // IntToDoubleFunction mapping bin index -> relative seconds
import bitwig.obf.aUc; // automation clip curve segment (MgQ() = tvm, scr() = time offset)
import bitwig.obf.YgO;  // audio clip content (Epk extends kU; Anf() = List<vQo>, p1J() = List<rDc>)
import bitwig.obf.vg; // note lane collection (byf() = List<c1N> flattened notes)
import bitwig.obf.QKv; // automation point (ie() = time in beats, SQL() = value)
import bitwig.obf.KAY; // float[] buffer allocator (pQW.Gef = default instance)
import bitwig.obf.vNa; // audio sample event (ie() = start beats, oiY() = dur beats, aKN()/GKF() = sample)
import bitwig.obf.mhh; // audio lane collection (extends vio extends lgA; byf() = List<poA>)
import bitwig.obf.Iq; // automation point container (byf() = List<oq1>)
import bitwig.obf.NFU; // audio track block (BZt() = rDc)
import bitwig.obf.ddJ; // note clip content (beI() = mJq)
// com.bitwig.base.geom.ijY: 2D widget size (width, height); used by full name (com.bitwig.graphics.ijY is imported)
import com.bitwig.flt.document.core.master.ZTR; // audio file ref (JTf() = anN)
import com.bitwig.graphics.mew; // Bitwig 2D graphics canvas (sCA color -> Gef rect -> scr fill)
import com.bitwig.samplefile.FaI; // peak/sample file descriptor
import com.bitwig.ramona.core.XVw;  // Ramona property
import com.bitwig.ramona.core.hYU; // Ramona list element
import com.bitwig.ramona.core.u3l; // Ramona reference
import com.bitwig.ramona.core.WJi; // Ramona list
import com.bitwig.ramona.core.hjh; // Ramona model object
import bitwig.obf.DKd; // generic audio event base (dvk() = start, mEL() = duration)

/**
 * Compact 48 px native canvas rendered inside the Details pane showing a live visual preview
 * of the currently selected clip (piano-roll note bars, automation curve, or audio waveform).
 */
final class ClipPreviewCanvas extends dXX {
    private static final long PREVIEW_HEIGHT = 48L;
    private static final iK BG_COLOR = new iK(0.09f, 0.09f, 0.10f);
    private static final iK GRID_COLOR = new iK(0.20f, 0.20f, 0.23f);
    private static final iK BORDER_COLOR = new iK(0.30f, 0.30f, 0.34f);
    private static final iK DEFAULT_NOTE_COLOR = new iK(0.25f, 0.72f, 0.95f);
    private static final iK DEFAULT_AUDIO_COLOR = new iK(0.95f, 0.45f, 0.18f);
    private static final iK DEFAULT_AUTO_COLOR = new iK(0.86f, 0.42f, 0.96f);

    private static final AtomicInteger PREVIEW_LOG_COUNT = new AtomicInteger();
    private String lastLogSig = "";
    private static final AtomicBoolean PAINT_LOGGED = new AtomicBoolean();

    private record NoteBar(double time, double duration, int pitch) {
    }

    /** tension = oq1.af() (g13.dT_()): curve shape of the segment from this point to the next. */
    private record AutoPoint(double time, double value, double tension) {
    }

    private record AudioSpan(double time, double duration, float[] peaks) {
    }

    private static final class LinearTimeMap implements eGR {
        private final double stepSec;

        LinearTimeMap(double spanSec, int bins) {
            this.stepSec = bins > 0 ? spanSec / bins : 0.0;
        }

        @Override
        public double get(int index) {
            return index * stepSec;
        }
    }

    private static final int PEAK_RETRY_MAX = 12;
    private static final long PEAK_RETRY_MS = 400L;
    private static final ScheduledExecutorService PEAK_RETRY_EXEC = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "clip-panel-preview");
        t.setDaemon(true);
        return t;
    });

    private int selectionToken;
    private ClipEntry currentEntry;

    private ClipKind kind = ClipKind.ALL;
    private double lengthBeats = 4.0;
    private iK accentColor = DEFAULT_NOTE_COLOR;
    private List<NoteBar> notes = List.of();
    private List<AutoPoint> points = List.of();
    private List<AudioSpan> spans = List.of();
    private boolean hasSelection;

    private ClipPreviewCanvas() {
    }

    static ClipPreviewCanvas create() {
        ClipPreviewCanvas canvas = new ClipPreviewCanvas();
        canvas.Caa(); // dXM init
        canvas.H_();  // dwF 2-phase init
        return canvas;
    }

    @Override
    public com.bitwig.base.geom.Gvk iH_() {
        return new com.bitwig.base.geom.Gvk(160L, PREVIEW_HEIGHT); // preferred size
    }

    @Override
    public com.bitwig.base.geom.Gvk mL_() {
        return new com.bitwig.base.geom.Gvk(60L, PREVIEW_HEIGHT);  // minimum size
    }

    @Override
    public com.bitwig.base.geom.Gvk nj_() {
        return new com.bitwig.base.geom.Gvk(4096L, PREVIEW_HEIGHT); // maximum size
    }

    /** Whether this clip is already previewed: the same content, from the same clip. */
    boolean shows(ClipEntry entry) {
        return hasSelection && entry != null && currentEntry != null && entry.clip() != null
                && currentEntry.clip() == entry.clip() && currentEntry.fingerprint().equals(entry.fingerprint());
    }

    void setEntry(ClipEntry entry) {
        selectionToken++;
        currentEntry = entry;
        if (entry == null || entry.clip() == null) {
            this.hasSelection = false;
            this.notes = List.of();
            this.points = List.of();
            this.spans = List.of();
            repaintSafe();
            return;
        }
        extractAndApply(entry, 0);
    }

    private void extractAndApply(ClipEntry entry, int attempt) {
        this.hasSelection = true;
        this.kind = entry.kind();
        this.lengthBeats = entry.lengthBeats() > 0.0 ? entry.lengthBeats() : 4.0;
        this.accentColor = extractColor(entry.clip(), entry.kind());

        List<NoteBar> foundNotes = new ArrayList<>();
        List<AutoPoint> foundPoints = new ArrayList<>();
        List<AudioSpan> foundSpans = new ArrayList<>();

        StringBuilder diag = new StringBuilder();
        try {
            Object clipObj = entry.clip();
            if (clipObj instanceof fuq bvs) {
                Object content = bvs.Dmn();
                diag.append(" content=").append(Names.simple(content == null ? null : content.getClass()));
                // 1. Fast typed paths
                try {
                    if (content instanceof ddJ noteContent) {
                        extractNotes(noteContent, foundNotes);
                    } else if (content instanceof Nw2 autoContent) {
                        extractAutomation(autoContent, foundPoints);
                    } else if (content instanceof YgO audioContent) {
                        extractAudio(audioContent, this.lengthBeats, foundSpans);
                    }
                } catch (Throwable t) {
                    diag.append(" typedErr=").append(t);
                }
                diag.append(" typed=").append(foundNotes.size() + foundPoints.size() + foundSpans.size());
                // 2. Robust fallback: walk the owned Ramona tree under the content for event objects
                if (content instanceof hjh root) {
                    if (entry.kind() == ClipKind.NOTE && foundNotes.isEmpty()) {
                        for (d2F note : collect(root, d2F.class)) addNote(note, foundNotes);
                        diag.append(" walkNotes=").append(foundNotes.size());
                    } else if (entry.kind() == ClipKind.AUTOMATION && foundPoints.isEmpty()) {
                        for (QKv pt : collect(root, QKv.class)) {
                            double t = pt.rTt();
                            double v = pointValue(pt);
                            if (Double.isFinite(t) && Double.isFinite(v)) foundPoints.add(new AutoPoint(t, v, tensionOf(pt)));
                        }
                        diag.append(" walkPoints=").append(foundPoints.size());
                    } else if (entry.kind() == ClipKind.AUDIO && foundSpans.isEmpty()) {
                        double safeLen = Math.max(0.25, this.lengthBeats);
                        List<vNa> evs = collect(root, vNa.class);
                        for (vNa ev : evs) addAudioEvent(ev, safeLen, foundSpans);
                        diag.append(" walkPoA=").append(evs.size());
                        if (foundSpans.isEmpty()) {
                            List<DKd> generic = collect(root, DKd.class);
                            diag.append(" walkOwj=").append(generic.size());
                            for (DKd ev : generic) {
                                double t = ev.beK();
                                double d = ev.z31();
                                if (Double.isFinite(t) && Double.isFinite(d) && d > 0.0) {
                                    foundSpans.add(new AudioSpan(t, d, null));
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            diag.append(" err=").append(t);
        }

        if (entry.kind() == ClipKind.AUDIO) {
            // Hidden-arrangement audio can't be read while detached: use (or record) the preview by content.
            String key = ArrangementsBridge.referenceKey(entry.clip());
            if (foundSpans.isEmpty()) {
                List<PreviewCache.Span> cached = PreviewCache.audio(key);
                diag.append(" cached=").append(cached == null ? 0 : cached.size());
                if (cached != null) for (PreviewCache.Span c : cached) foundSpans.add(new AudioSpan(c.time(), c.duration(), c.peaks()));
            } else if (!entry.parked()) {
                rememberAudio(key, foundSpans);
            }
        }
        normalizeRaw(foundPoints);
        foundPoints.sort(Comparator.comparingDouble(AutoPoint::time));
        this.notes = foundNotes;
        this.points = foundPoints;
        this.spans = foundSpans;

        int peakBins = 0;
        float peakMax = 0f;
        int missingPeaks = 0;
        for (AudioSpan s : foundSpans) {
            if (s.peaks != null) {
                peakBins += s.peaks.length / 2;
                for (float p : s.peaks) peakMax = Math.max(peakMax, Math.abs(p));
            } else {
                missingPeaks++;
            }
        }
        if (!foundNotes.isEmpty()) {
            diag.append(" noteSample=");
            for (int i = 0; i < Math.min(16, foundNotes.size()); i++) {
                NoteBar n = foundNotes.get(i);
                diag.append(String.format(java.util.Locale.ROOT, "[t%.3f d%.3f p%d]", n.time, n.duration, n.pitch));
            }
        }
        if (!foundPoints.isEmpty()) {
            diag.append(" tensions=");
            for (AutoPoint p : foundPoints) diag.append(String.format(java.util.Locale.ROOT, "%.2f,", p.tension));
        }
        if (missingPeaks > 0) {
            diag.append(" missingPeaks=").append(missingPeaks).append(" attempt=").append(attempt);
            schedulePeakRetry(entry, attempt);
        }
        String sig = entry.kind() + " len=" + lengthBeats
                + " notes=" + foundNotes.size()
                + " points=" + foundPoints.size()
                + " spans=" + foundSpans.size()
                + " peakBins=" + peakBins
                + " peakMax=" + peakMax
                + diag;
        if (!sig.equals(lastLogSig) && PREVIEW_LOG_COUNT.incrementAndGet() <= 40) {
            lastLogSig = sig;
            ClipPanelHooks.log("Preview setEntry: " + sig);
        }
        repaintSafe();
    }

    private static void extractNotes(ddJ noteContent, List<NoteBar> out) {
        vg lanes = noteContent.sxw();
        if (lanes == null) return;
        // lgA.byf() flattens all key lanes and returns List<pVr> (each note is c1N)
        List<?> noteList = lanes.VWV();
        if (noteList == null) return;
        for (Object noteObj : noteList) {
            if (noteObj instanceof d2F note) addNote(note, out);
        }
    }

    private static void addNote(d2F note, List<NoteBar> out) {
        int pitch = -1;
        try {
            // c1N.beI() = mEL().byf() = MIDI key (Hoc byte field). NOT ZkN.Anf()/c1N.BZt(): that is the
            // MIDI channel (Qn byte field) — reads 0 for every note.
            pitch = note.sxw();
        } catch (Throwable t) {
            ClipPanelHooks.logError("Preview: note pitch read failed", t);
        }
        // ie() = start (POT), ckt() = duration (tMw). NOTE: oiY() (VfZ) is the END time (start + duration),
        // not the duration — using it stretched every note to the clip end and merged them into one bar.
        double time = note.rTt();
        double dur = note.xnp();
        if (!Double.isFinite(time)) return;
        if (!Double.isFinite(dur) || dur <= 0.0) dur = 0.25;
        out.add(new NoteBar(time, dur, pitch < 0 ? 60 : pitch));
    }

    /** Stores an on-screen clip's audio preview once its waveform is complete (no span still waiting for peaks). */
    private static void rememberAudio(String key, List<AudioSpan> spans) {
        if (key == null || spans.isEmpty()) return;
        List<PreviewCache.Span> out = new ArrayList<>(spans.size());
        for (AudioSpan s : spans) {
            if (s.peaks == null) return;
            out.add(new PreviewCache.Span(s.time, s.duration, s.peaks));
        }
        PreviewCache.putAudio(key, out);
    }

    /**
     * Records the audio previews of on-screen clips that aren't cached yet, at most {@code max} per call, so a clip
     * that later moves to a hidden arrangement still has a preview. Runs on Bitwig's UI thread (scan callback).
     * Clips whose waveform isn't loaded yet are skipped and tried again on a later scan.
     */
    static void warmAudio(List<ClipEntry> entries, int max) {
        int done = 0;
        for (ClipEntry e : entries) {
            if (done >= max) return;
            if (e.kind() != ClipKind.AUDIO || e.parked()) continue;
            String key = ArrangementsBridge.referenceKey(e.clip());
            if (key == null || PreviewCache.hasAudio(key)) continue;
            done++;
            try {
                if (!(e.clip() instanceof fuq bvs)) continue;
                Object content = bvs.Dmn();
                double len = e.lengthBeats() > 0.0 ? e.lengthBeats() : 4.0;
                List<AudioSpan> spans = new ArrayList<>();
                if (content instanceof YgO audio) extractAudio(audio, len, spans);
                if (spans.isEmpty() && content instanceof hjh root) {
                    for (vNa ev : collect(root, vNa.class)) addAudioEvent(ev, Math.max(0.25, len), spans);
                }
                rememberAudio(key, spans);
            } catch (Throwable t) {
                // try again on a later scan
            }
        }
    }

    /** Collects every owned descendant of {@code root} that is an instance of {@code type}. */
    private static <T> List<T> collect(hjh root, Class<T> type) {
        List<T> out = new ArrayList<>();
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        int[] budget = {20000};
        walk(root, type, out, visited, budget, 0);
        return out;
    }

    private static <T> void walk(hjh obj, Class<T> type, List<T> out, Set<Object> visited, int[] budget, int depth) {
        if (obj == null || depth > 24 || budget[0] <= 0 || !visited.add(obj)) return;
        budget[0]--;
        if (type.isInstance(obj)) {
            out.add(type.cast(obj));
            return; // events don't nest further events
        }
        try {
            List<?> props = obj.VvC();
            if (props != null) {
                for (Object p : props) {
                    if (!(p instanceof XVw prop)) continue;
                    Object v = prop.getValue();
                    if (v instanceof hjh child && child.K_() == obj) {
                        walk(child, type, out, visited, budget, depth + 1);
                    } else if (v instanceof java.util.Collection<?> col) {
                        for (Object item : col) {
                            if (item instanceof hjh child && child.K_() == obj) {
                                walk(child, type, out, visited, budget, depth + 1);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            List<?> refs = obj.UMN();
            if (refs != null) {
                for (Object r : refs) {
                    if (!(r instanceof u3l ref) || r instanceof XVw) continue;
                    Object v = ref.getValue();
                    if (v instanceof hjh child && child.K_() == obj) {
                        walk(child, type, out, visited, budget, depth + 1);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            List<?> lists = obj.ZiQ();
            if (lists != null) {
                for (Object l : lists) {
                    if (!(l instanceof WJi list)) continue;
                    int size = list.PDZ();
                    for (int i = 0; i < size && budget[0] > 0; i++) {
                        hYU elem = list.oUy(i);
                        if (elem instanceof hjh child && child.K_() == obj) {
                            walk(child, type, out, visited, budget, depth + 1);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void extractAutomation(Nw2 autoContent, List<AutoPoint> out) {
        yHS mainCurve = autoContent.mDb();
        if (mainCurve != null) {
            addCurvePoints(mainCurve, 0.0, out);
        }
        if (out.isEmpty()) {
            List<?> segments = autoContent.rnQ();
            if (segments != null) {
                for (Object segObj : segments) {
                    if (!(segObj instanceof aUc seg)) continue;
                    Iq curve = seg.upb();
                    if (curve != null) {
                        double offset = seg.Nr();
                        if (!Double.isFinite(offset)) offset = 0.0;
                        addCurvePoints(curve, offset, out);
                    }
                }
            }
        }
    }

    private static void addCurvePoints(Iq curve, double timeOffset, List<AutoPoint> out) {
        List<?> pts = curve.VWV();
        if (pts == null) return;
        for (Object ptObj : pts) {
            if (!(ptObj instanceof QKv pt)) continue;
            double t = pt.rTt();
            double v = pointValue(pt);
            if (Double.isFinite(t) && Double.isFinite(v)) {
                out.add(new AutoPoint(t + timeOffset, v, tensionOf(pt)));
            }
        }
    }

    /** Offset that marks a raw (not normalized) value: RAW_MARK + raw. Rescaled in {@link #normalizeRaw}. */
    private static final double RAW_MARK = 1.0e9;

    /**
     * A point's value, 0..1. {@code SQL()} normalizes through the target parameter (dP_()), which a parked clip
     * doesn't have (NPE in aG.scr()); then the raw stored value ({@code aus.beI()}) is returned, marked with
     * {@link #RAW_MARK}, and rescaled over the clip's points afterwards.
     */
    private static double pointValue(QKv pt) {
        try {
            return pt.Skw();
        } catch (Throwable t) {
            if (pt instanceof bitwig.obf.MtF raw) {
                double v = raw.sxw();
                if (Double.isFinite(v)) return RAW_MARK + v;
            }
            throw t;
        }
    }

    /** Rescales raw-marked values (see {@link #pointValue}): kept if already 0..1, else min..max -> 0.1..0.9. */
    private static void normalizeRaw(List<AutoPoint> pts) {
        boolean any = false;
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (AutoPoint p : pts) {
            if (p.value < RAW_MARK / 2) continue;
            any = true;
            double v = p.value - RAW_MARK;
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        if (!any) return;
        boolean unit = min >= 0.0 && max <= 1.0;
        for (int i = 0; i < pts.size(); i++) {
            AutoPoint p = pts.get(i);
            if (p.value < RAW_MARK / 2) continue;
            double v = p.value - RAW_MARK;
            double n = unit ? v : (max > min ? 0.1 + 0.8 * (v - min) / (max - min) : 0.5);
            pts.set(i, new AutoPoint(p.time, n, p.tension));
        }
    }

    private static double tensionOf(QKv pt) {
        try {
            double k = pt.TYk();
            return Double.isFinite(k) ? k : 0.0;
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    /** Value of segment a->b at time t using Bitwig's own curve shape; linear if that fails. */
    private static double curveValue(AutoPoint a, AutoPoint b, double t) {
        try {
            double v = cH.sxw(t, a.time, b.time, a.value, b.value, a.tension);
            if (Double.isFinite(v)) return v;
        } catch (Throwable ignored) {
        }
        double span = b.time - a.time;
        double f = span > 0.0 ? (t - a.time) / span : 1.0;
        return a.value + (b.value - a.value) * clamp01(f);
    }

    private static void extractAudio(YgO audioContent, double clipLenBeats, List<AudioSpan> out) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<mhh> laneCollections = new ArrayList<>();

        NFU primary = audioContent.ugg();
        if (primary != null && primary.DDn() != null && seen.add(primary.DDn())) {
            laneCollections.add(primary.DDn());
        }
        List<?> blocks = audioContent.t3();
        if (blocks != null) {
            for (Object b : blocks) {
                if (b instanceof NFU vqo && vqo.DDn() != null && seen.add(vqo.DDn())) {
                    laneCollections.add(vqo.DDn());
                }
            }
        }
        List<?> direct = audioContent.ZsA();
        if (direct != null) {
            for (Object d : direct) {
                if (d instanceof mhh rdc && seen.add(rdc)) {
                    laneCollections.add(rdc);
                }
            }
        }

        double safeLen = Math.max(0.25, clipLenBeats);
        for (mhh rdc : laneCollections) {
            List<?> events = rdc.VWV(); // lgA.byf() returns List<poA>
            if (events == null) continue;
            for (Object evObj : events) {
                if (!(evObj instanceof vNa ev) || !seen.add(ev)) continue;
                addAudioEvent(ev, safeLen, out);
            }
        }
    }

    private static void addAudioEvent(vNa ev, double safeLen, List<AudioSpan> out) {
        double time = ev.rTt();
        double dur = ev.xnp(); // duration in beats (oiY() would be the end time)
        if (!Double.isFinite(time)) return;
        if (!Double.isFinite(dur) || dur <= 0.0) dur = safeLen;
        int bins = Math.max(20, Math.min(180, (int) Math.round(Math.min(1.0, dur / safeLen) * 180.0)));
        float[] peaks = extractPeaks(ev, bins);
        if (peaks != null) {
            float max = 0f;
            for (float p : peaks) if (Float.isFinite(p)) max = Math.max(max, Math.abs(p));
            if (max < 1e-4f) peaks = null; // peaks not loaded yet -> draw solid block instead of a flat line
        }
        out.add(new AudioSpan(time, dur, peaks));
    }

    private static float[] extractPeaks(vNa ev, int numBins) {
        try {
            anm sample = ev.Fa();
            if (sample == null) {
                ZTR ref = ev.oFb();
                if (ref != null) sample = ref.KoX();
            }
            if (sample == null || !sample.dKC()) return null;

            double sampleDur = 0.0;
            umn durObs = sample.Nr();
            if (durObs != null) {
                sampleDur = durObs.getDoubleValue();
            }
            if (!Double.isFinite(sampleDur) || sampleDur <= 0.0) {
                sampleDur = sample.PDZ();
            }
            if (!Double.isFinite(sampleDur) || sampleDur <= 0.0) return null;

            // The region of the sample this event plays, in sample seconds. poA.odI()/oHY() return the
            // raw sample offsets, or warp-mapped (MZX) ones when the event is stretched. end < start = reversed.
            double from = 0.0;
            double to = sampleDur;
            try {
                double s = ev.gCT();
                double e = ev.Qlb();
                if (Double.isFinite(s) && Double.isFinite(e) && Math.abs(e - s) > 1e-6) {
                    from = Math.max(0.0, Math.min(sampleDur, s));
                    to = Math.max(0.0, Math.min(sampleDur, e));
                }
            } catch (Throwable ignored) {
            }
            if (Math.abs(to - from) < 1e-6) return null;

            // anN.beI only reads raw samples (via Mlq) when a bin covers < 64 frames; otherwise it uses the
            // in-memory peak pyramid. Opening an Mlq costs file I/O, so only do it when it can be used.
            FaI mlq = null;
            if (Math.abs(to - from) / numBins < 64.0 / 8000.0) {
                try {
                    File f = sample.Jib();
                    anJ loader = sample.beK();
                    if (f != null && f.isFile() && loader != null) {
                        mlq = loader.PDZ(f);
                    }
                } catch (Throwable ignored) {
                }
            }

            eGR timeMap = new LinearTimeMap(to - from, numBins); // bin -> seconds relative to 'from'
            return sample.sxw(mlq, numBins, timeMap, -1, from, to, KAY.PDZ);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * eAJ() only notifies the parent that layout may have changed; it does NOT repaint (which is why the
     * preview previously only updated when hover state changed). OCx() is dwF's repaint(): it marks
     * (0, 0, width, height) dirty when the widget is showing.
     */
    private void repaintSafe() {
        try {
            bd();
        } catch (Throwable ignored) {
        }
        try {
            Gcw();
        } catch (Throwable ignored) {
        }
    }

    /** Peaks for a freshly-opened sample can still be loading; re-extract a few times until they arrive. */
    private void schedulePeakRetry(ClipEntry entry, int attempt) {
        if (attempt >= PEAK_RETRY_MAX) return;
        final int token = selectionToken;
        PEAK_RETRY_EXEC.schedule(() -> {
            try {
                dqY.qXe().asyncExec(() -> {
                    if (token != selectionToken || currentEntry != entry) return; // selection changed
                    extractAndApply(entry, attempt + 1);
                });
            } catch (Throwable ignored) {
            }
        }, PEAK_RETRY_MS, TimeUnit.MILLISECONDS);
    }

    private static iK extractColor(Object clipObj, ClipKind kind) {
        try {
            if (clipObj instanceof fuq bvs) {
                iK c = bvs.gs();
                if (c != null && !c.pHP()) return c; // iMb() = isTransparent
            }
        } catch (Throwable ignored) {
        }
        return switch (kind) {
            case NOTE -> DEFAULT_NOTE_COLOR;
            case AUDIO -> DEFAULT_AUDIO_COLOR;
            case AUTOMATION -> DEFAULT_AUTO_COLOR;
            case ALL -> DEFAULT_NOTE_COLOR;
        };
    }

    @Override
    public boolean iO_() {
        return true; // enable custom painting on this structural dXM container
    }

    @Override
    public void sxw(mew g) {
        try {
            double w = vN();
            double h = COd();
            if (w <= 2 || h <= 2) return;

            if (hasSelection && PAINT_LOGGED.compareAndSet(false, true)) {
                ClipPanelHooks.log("Preview paint: " + kind + " " + (int) w + "x" + (int) h
                        + " notes=" + notes.size() + " points=" + points.size() + " spans=" + spans.size());
            }

            // Background + border using Bitwig's verified ijY path API (sCA -> Gef -> scr)
            fillRect(g, 0, 0, w, h, BG_COLOR);
            fillRect(g, 0, 0, w, 1, BORDER_COLOR);
            fillRect(g, 0, h - 1, w, 1, BORDER_COLOR);
            fillRect(g, 0, 0, 1, h, BORDER_COLOR);
            fillRect(g, w - 1, 0, 1, h, BORDER_COLOR);

            if (!hasSelection) return;

            double padX = 4.0;
            double padY = 5.0;
            double innerW = Math.max(1.0, w - padX * 2.0);
            double innerH = Math.max(1.0, h - padY * 2.0);
            double len = Math.max(0.25, lengthBeats);

            // Beat grid lines
            int beats = Math.min(32, (int) Math.ceil(len));
            for (int b = 1; b < beats; b++) {
                double gx = Math.floor(padX + (b / len) * innerW);
                fillRect(g, gx, 1, 1, h - 2, GRID_COLOR);
            }

            if (kind == ClipKind.NOTE && !notes.isEmpty()) {
                int minP = Integer.MAX_VALUE;
                int maxP = Integer.MIN_VALUE;
                for (NoteBar n : notes) {
                    if (n.pitch < minP) minP = n.pitch;
                    if (n.pitch > maxP) maxP = n.pitch;
                }
                double pLow = minP - 2.0;
                double pHigh = maxP + 2.0;
                double pSpan = Math.max(12.0, pHigh - pLow);
                double noteH = Math.max(3.0, Math.min(7.0, innerH / Math.max(4.0, (maxP - minP + 4.0))));

                for (NoteBar n : notes) {
                    if (n.time >= len || n.time + n.duration <= 0.0) continue;
                    double start = Math.max(0.0, n.time);
                    double end = Math.min(len, n.time + n.duration);
                    double x = padX + (start / len) * innerW;
                    double nw = Math.max(2.0, ((end - start) / len) * innerW - 1.0); // 1px gap between touching notes
                    double normY = (n.pitch - pLow) / pSpan;
                    double y = padY + (1.0 - normY) * (innerH - noteH);
                    fillRect(g, x, y, nw, noteH, accentColor);
                }
            } else if (kind == ClipKind.AUTOMATION && !points.isEmpty()) {
                double minV = 0.0;
                double maxV = 1.0;
                for (AutoPoint p : points) {
                    if (p.value < minV) minV = p.value;
                    if (p.value > maxV) maxV = p.value;
                }
                double vSpan = Math.max(1e-6, maxV - minV);
                for (int i = 0; i < points.size(); i++) {
                    AutoPoint a = points.get(i);
                    double ax = padX + clamp01(a.time / len) * innerW;
                    double ay = padY + (1.0 - clamp01((a.value - minV) / vSpan)) * innerH;
                    if (i + 1 < points.size()) {
                        AutoPoint b = points.get(i + 1);
                        double bx = padX + clamp01(b.time / len) * innerW;
                        int steps = Math.max(1, Math.min(256, (int) Math.ceil((bx - ax) / 2.0)));
                        double px = ax;
                        double py = ay;
                        for (int s = 1; s <= steps; s++) {
                            double t = a.time + (b.time - a.time) * s / steps;
                            double v = curveValue(a, b, t);
                            double qx = padX + clamp01(t / len) * innerW;
                            double qy = padY + (1.0 - clamp01((v - minV) / vSpan)) * innerH;
                            drawSegment(g, px, py, qx, qy, accentColor);
                            px = qx;
                            py = qy;
                        }
                    }
                    fillRect(g, ax - 2.0, ay - 2.0, 4.0, 4.0, accentColor);
                }
            } else if (kind == ClipKind.AUDIO) {
                double midY = padY + innerH * 0.5;
                double halfH = innerH * 0.5;
                fillRect(g, padX, Math.floor(midY), innerW, 1, GRID_COLOR);
                if (!spans.isEmpty()) {
                    for (AudioSpan s : spans) {
                        if (s.time >= len || s.time + s.duration <= 0.0) continue;
                        double start = Math.max(0.0, s.time);
                        double end = Math.min(len, s.time + s.duration);
                        double sx = padX + (start / len) * innerW;
                        double sw = Math.max(2.0, ((end - start) / len) * innerW);
                        if (s.peaks != null && s.peaks.length >= 2) {
                            int bins = s.peaks.length / 2;
                            double binW = sw / bins;
                            double drawW = Math.max(1.0, binW);
                            g.oUy(accentColor);
                            for (int i = 0; i < bins; i++) {
                                float minV = clampSigned(s.peaks[i * 2]);
                                float maxV = clampSigned(s.peaks[i * 2 + 1]);
                                double topY = midY - maxV * halfH;
                                double botY = midY - minV * halfH;
                                double bh = Math.max(1.0, botY - topY);
                                double bx = sx + i * binW;
                                g.PDZ(bx, topY, drawW, bh);
                                g.Nr();
                            }
                        } else {
                            fillRect(g, sx, padY + 8.0, sw, Math.max(4.0, innerH - 16.0), accentColor);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void fillRect(mew g, double x, double y, double w, double h, iK color) {
        if (w <= 0.0 || h <= 0.0) return;
        g.oUy(color);
        g.PDZ(x, y, w, h); // verified addRect(x, y, w, h) — target of ijY.beI(long,long,long,long)
        g.Nr();           // fill current path
    }

    private static void drawSegment(mew g, double x1, double y1, double x2, double y2, iK color) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        int steps = Math.max(1, Math.min(200, (int) Math.ceil(Math.hypot(dx, dy))));
        g.oUy(color);
        for (int s = 0; s <= steps; s++) {
            double t = (double) s / steps;
            g.PDZ(x1 + dx * t - 1.0, y1 + dy * t - 1.0, 2.0, 2.0);
            g.Nr();
        }
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    private static float clampSigned(float v) {
        if (!Float.isFinite(v)) return 0.0f;
        return Math.max(-1.0f, Math.min(1.0f, v));
    }
}
