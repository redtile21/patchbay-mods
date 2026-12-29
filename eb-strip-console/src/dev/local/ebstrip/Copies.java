package dev.local.ebstrip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

/** Copies of Bitwig's own collections: while a project loads, they can change during the copy. */
final class Copies {
    private Copies() {}

    private static final int TRIES = 10;

    /** The items as they are now; null if the collection kept changing (or can't be read). */
    static <T> List<T> of(Collection<T> items) {
        for (int i = 0; i < TRIES; i++) {
            try {
                return new ArrayList<>(items);
            } catch (RuntimeException changing) {
                LockSupport.parkNanos(100_000);
            }
        }
        return null;
    }
}
