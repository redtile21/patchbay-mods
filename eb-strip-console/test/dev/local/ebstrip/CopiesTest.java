package dev.local.ebstrip;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reading a map that another thread keeps changing: a plain loop fails, Copies never throws and gets all fixed entries. */
public class CopiesTest {
    public static void main(String[] args) throws Exception {
        Map<Integer, String> map = new HashMap<>(4096);
        for (int i = 0; i < 200; i++) map.put(i, "fixed");
        boolean[] stop = {false};
        Thread t = new Thread(() -> {
            for (int i = 0; !stop[0]; i++) {
                map.put(1000 + i % 50, "x"); map.remove(1000 + (i + 25) % 50);
                if (i % 20 == 0) java.util.concurrent.locks.LockSupport.parkNanos(20_000);
            }
        });
        t.setDaemon(true); t.start();
        int plainFailed = 0, gaveUp = 0;
        for (int i = 0; i < 20000; i++) {
            try { int n = 0; for (Map.Entry<Integer, String> e : map.entrySet()) n += e.getKey(); } catch (RuntimeException e) { plainFailed++; }
            List<Map.Entry<Integer, String>> copy = Copies.of(map.entrySet());
            if (copy == null) { gaveUp++; continue; }
            long fixed = copy.stream().filter(e -> e != null && e.getKey() < 200).count();
            if (fixed != 200) throw new AssertionError("only " + fixed + " of 200");
        }
        stop[0] = true;
        System.out.println("of 20000: a plain loop failed " + plainFailed + " times, Copies gave up " + gaveUp + " times");
        if (plainFailed == 0) throw new AssertionError("the test didn't provoke a change while reading");
        if (Copies.of(new java.util.AbstractList<String>() {
            public String get(int i) { throw new java.util.ConcurrentModificationException(); }
            public int size() { return 1; }
        }) != null) throw new AssertionError("a collection that never holds still must give null");
        System.out.println("COPIES_TESTS_OK");
    }
}
