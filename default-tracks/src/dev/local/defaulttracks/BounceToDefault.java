package dev.local.defaulttracks;

import bitwig.obf.PiT;
import bitwig.obf.aCG;
import bitwig.obf.aDs;
import bitwig.obf.dog;
import bitwig.obf.dom;
import bitwig.obf.drf;
import bitwig.obf.dwF;
import bitwig.obf.dwe;
import bml.notifications.Notifications;
import com.bitwig.flt.document.core.iface.uVN;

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
            dwe window = DefaultTracks.findWindowFor(widget);
            if (!(window instanceof aDs projectWindow)) { DefaultTracks.MOD.log("bounce: no project window"); return; }
            aCG project = projectWindow.DYQ();
            uVN root = project.Anf().vNR().GwM();
            dom action = drf.EO().mEL("bounce");
            dog binding = action == null || !(widget instanceof dwF clicked) ? null : clicked.MgQ(action);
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
    private static void watch(uVN root, Set<Object> before, File preset) {
        TimerTask[] self = new TimerTask[1];
        int[] polls = {0};
        self[0] = drf.EO().beI(() -> {
            try {
                List<PiT> fresh = new ArrayList<>();
                collect(root, null, fresh);
                fresh.removeIf(before::contains);
                if (!fresh.isEmpty()) {
                    self[0].cancel();
                    if (preset.getName().endsWith(TrackPresetFiles.EXT)) DefaultTracks.giveSavedDevices(root, fresh, preset);
                    else DefaultTracks.giveDefaultChain(root, fresh, preset);
                } else if (++polls[0] >= MAX_POLLS) {
                    self[0].cancel();
                    DefaultTracks.MOD.log("bounce: no new track appeared");
                }
            } catch (Throwable t) {
                self[0].cancel();
                DefaultTracks.MOD.log("bounce watch failed", t);
            }
        }, POLL_MS, POLL_MS);
    }

    private static void collect(uVN container, Set<Object> all, List<PiT> tracks) {
        for (Object child : container.xDy()) {
            if (all != null) all.add(child);
            if (tracks != null && child instanceof PiT track) tracks.add(track);
            if (child instanceof uVN sub) collect(sub, all, tracks);
        }
    }
}
