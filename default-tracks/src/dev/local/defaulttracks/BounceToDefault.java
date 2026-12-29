package dev.local.defaulttracks;

import bitwig.obf.fwd;
import bitwig.obf.aCy;
import bitwig.obf.aDi;
import bitwig.obf.dnY;
import bitwig.obf.dof;
import bitwig.obf.dqY;
import bitwig.obf.dws;
import bitwig.obf.dvT;
import bml.notifications.Notifications;
import com.bitwig.flt.document.core.iface.LI;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.TimerTask;

/**
 * Runs Bitwig's own Bounce command, then gives the track it creates (right after the source track, same group
 * and color) the default audio chain.
 */
final class BounceToDefault {
    private static final long POLL_MS = 400;
    private static final int MAX_POLLS = 150; // about a minute

    private BounceToDefault() {}

    static void run(Object widget) {
        try {
            // the saved Default Audio Track's devices, or else the Chain preset
            File saved = TrackPresetFiles.file(Kind.AUDIO);
            File preset = saved.isFile() ? saved : PresetFinder.find(Kind.AUDIO.presetName);
            if (preset == null) {
                DefaultTracks.MOD.log("no " + saved + " and preset '" + Kind.AUDIO.presetName + "' not found under " + PresetFinder.searchRoot());
                Notifications.toast("Default Tracks: no Default Audio Track yet. Right-click an audio track > Save as Default Track");
                return;
            }
            dvT window = DefaultTracks.findWindowFor(widget);
            if (!(window instanceof aDi projectWindow)) { 
                DefaultTracks.MOD.log("bounce: no project window");
                Notifications.toast("Default Tracks: could not find the project window (see the log)");
                return;
            }
            aCy project = projectWindow.MEj();
            LI root = project.t3().stE().nRx();
            dof action = dqY.qXe().z31("bounce");
            dnY binding = action == null || !(widget instanceof dws clicked) ? null : clicked.upb(action);
            if (binding == null) {
                DefaultTracks.MOD.log("bounce: no Bounce binding here (action " + action + ", widget "
                        + (Names.of(widget)) + ")");
                Notifications.toast("Default Tracks: use this from a clip's right-click menu (not a shortcut)");
                return;
            }
            Set<Object> before = Collections.newSetFromMap(new IdentityHashMap<>());
            collect(root, before, null);
            binding.run();
            DefaultTracks.MOD.log("bounce: started");
            watch(root, before, preset);
        } catch (Throwable t) {
            DefaultTracks.MOD.log("bounce to default track failed", t);
            Notifications.toast("Default Tracks: could not bounce (see the log)");
        }
    }

    /** Polls on Bitwig's event queue until the bounce has made its track, then gives it the chain. */
    private static void watch(LI root, Set<Object> before, File preset) {
        TimerTask[] self = new TimerTask[1];
        int[] polls = {0};
        boolean[] loggedIgnored = {false};
        self[0] = dqY.qXe().sxw(() -> {
            try {
                List<fwd> fresh = new ArrayList<>();
                collect(root, null, fresh);
                fresh.removeIf(before::contains);
                List<fwd> all = new ArrayList<>(fresh);
                fresh.removeIf(track -> !placedLikeBounce(root, track, before));
                if (fresh.size() < all.size() && !loggedIgnored[0]) {
                    loggedIgnored[0] = true;
                    DefaultTracks.MOD.log("bounce: ignored " + (all.size() - fresh.size()) + " new track(s) not placed like a bounce");
                }
                if (!fresh.isEmpty()) {
                    self[0].cancel();
                    if (preset.getName().endsWith(TrackPresetFiles.EXT)) DefaultTracks.giveSavedDevices(root, fresh, preset);
                    else DefaultTracks.giveDefaultChain(root, fresh, preset);
                } else if (++polls[0] >= MAX_POLLS) {
                    self[0].cancel();
                    DefaultTracks.MOD.log("bounce: no new track appeared");
                    Notifications.toast("Default Tracks: no bounced track after a minute, so no default devices were added");
                }
            } catch (Throwable t) {
                self[0].cancel();
                DefaultTracks.MOD.log("bounce watch failed", t);
                Notifications.toast("Default Tracks: could not update the bounced track (see the log)");
            }
        }, POLL_MS, POLL_MS);
    }

    /**
     * Bitwig puts a bounced track right after its source track, in the same group, with its color. Only such tracks
     * count, so a track the user adds while waiting doesn't get the default devices. Unknown colors don't rule out.
     */
    private static boolean placedLikeBounce(LI container, fwd track, Set<Object> before) {
        List<?> children = container.aLZ();
        int at = children.indexOf(track);
        if (at >= 0) {
            if (at == 0) return false;
            Object source = children.get(at - 1);
            return before.contains(source) && sameColor(source, track);
        }
        for (Object child : children) {
            if (child instanceof LI sub && placedLikeBounce(sub, track, before)) return true;
        }
        return false;
    }

    private static boolean sameColor(Object a, Object b) {
        try {
            if (!(a instanceof com.bitwig.flt.document.core.master.UPl x) || !(b instanceof com.bitwig.flt.document.core.master.UPl y)) return true;
            Object cx = x.E1x() != null ? x.E1x() : x.Rik();
            Object cy = y.E1x() != null ? y.E1x() : y.Rik();
            return cx == null || cy == null || cx.equals(cy);
        } catch (Throwable t) {
            return true;
        }
    }

    private static void collect(LI container, Set<Object> all, List<fwd> tracks) {
        for (Object child : container.aLZ()) {
            if (all != null) all.add(child);
            if (tracks != null && child instanceof fwd track) tracks.add(track);
            if (child instanceof LI sub) collect(sub, all, tracks);
        }
    }
}
