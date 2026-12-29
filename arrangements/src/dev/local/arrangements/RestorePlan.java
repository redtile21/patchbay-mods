package dev.local.arrangements;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What Restore does to the list of arrangements, worked out before anything changes. Restoring never touches the
 * timelines, so the arrangement showing now stays the active one, and the one that was showing at the backup gets
 * its content from the backup's "live" sections instead. Arrangements the backup doesn't know are kept. Plain Java,
 * no Bitwig classes: see test/.
 */
final class RestorePlan {
    /** The arrangements after restoring. */
    final Index index;
    /** The slot the backup's timeline content goes into, or -1 when that arrangement is the one showing. */
    final int liveSlot;
    /** Slot after restoring -> slot in the project now, for what is taken from the project instead of the backup. */
    final Map<Integer, Integer> kept = new LinkedHashMap<>();
    /** The slot in the project now of the arrangement that was showing at the backup, or -1. */
    final int liveSlotNow;
    /** How many arrangements the backup didn't have. */
    final int added;

    private RestorePlan(Index index, int liveSlot, int liveSlotNow, int added) {
        this.index = index;
        this.liveSlot = liveSlot;
        this.liveSlotNow = liveSlotNow;
        this.added = added;
    }

    /**
     * {@code current}: the project's list, or null when it has none (it was saved without the mod: then the timelines
     * hold what the backup says was showing). Null when there are more arrangements than slots.
     */
    static RestorePlan of(Index backup, Index current) {
        Index index = backup.copy();
        if (current == null) return new RestorePlan(index, -1, -1, 0);
        Map<Integer, Integer> kept = new LinkedHashMap<>();
        int added = 0;
        for (Index.Arrangement now : current.arrangements) {
            Index.Arrangement then = backup.find(now.id());
            if (then == null) {
                int slot = index.freeSlot();
                if (slot < 0) return null;
                index.arrangements.add(new Index.Arrangement(now.id(), slot, now.name()));
                kept.put(slot, now.slot());
                added++;
            } else if (now.id().equals(current.active)) {
                kept.put(then.slot(), now.slot()); // its content is on the timelines; the slot holds its Unplaced
            }
        }
        index.active = current.active;
        boolean same = backup.active.equals(current.active);
        Index.Arrangement shownThen = current.find(backup.active);
        RestorePlan plan = new RestorePlan(index, same ? -1 : backup.active().slot(),
                same || shownThen == null ? -1 : shownThen.slot(), added);
        plan.kept.putAll(kept);
        return plan;
    }

    /**
     * Whether two lists belong to the same project history: they share an arrangement. A project that lost its list
     * starts a new one with new IDs, so its backup and its new list share none.
     */
    static boolean related(Index a, Index b) {
        for (Index.Arrangement x : a.arrangements) if (b.find(x.id()) != null) return true;
        return false;
    }
}
