package dev.local.arrangementsspike;

import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;
import bml.notifications.Notifications;

import java.util.List;
import java.util.function.Consumer;

/** Entries in the track header's right-click menu. The global-track ones act on the selected track's project. */
public final class SpikeActions implements ActionProvider {
    @Override
    public void declare(Actions actions) {
        actions.category("arrangements_spike", "Arrangements Spike");
        add(actions, "arrangements_spike_park", "Spike: Park Clips", Parking::parkTracks);
        add(actions, "arrangements_spike_unpark", "Spike: Unpark Clips", Parking::unparkTracks);
        add(actions, "arrangements_spike_report", "Spike: Show Parked Clips", Parking::reportTracks);
        add(actions, "arrangements_spike_dump", "Spike: Log Track Timelines", Parking::dumpTracks);
        add(actions, "arrangements_spike_dump_global", "Spike: Log Global Track Timelines", Parking::dumpGlobal);
        add(actions, "arrangements_spike_park_all", "Spike: Park Whole Project", Parking::parkAll);
        add(actions, "arrangements_spike_unpark_all", "Spike: Unpark Whole Project", Parking::unparkAll);
        add(actions, "arrangements_spike_report_all", "Spike: Show Parked Whole Project", Parking::reportAll);
        add(actions, "arrangements_spike_park_global", "Spike: Park Global Track", Parking::parkGlobal);
        add(actions, "arrangements_spike_unpark_global", "Spike: Unpark Global Track", Parking::unparkGlobal);
        add(actions, "arrangements_spike_report_global", "Spike: Show Parked Global Track", Parking::reportGlobal);
    }

    private static void add(Actions actions, String id, String label, Consumer<List<Object>> run) {
        actions.action(id, label)
               .category("arrangements_spike")
               .in(Menu.selection("track"))
               .onRun(context -> {
                   List<Object> tracks = TrackSelection.forAction(context.selection(), context.widget());
                   if (tracks.isEmpty()) {
                       Notifications.toast("Arrangements Spike: select a track first");
                       return;
                   }
                   run.accept(tracks);
               });
    }
}
