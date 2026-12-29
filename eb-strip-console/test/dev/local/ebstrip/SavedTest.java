package dev.local.ebstrip;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** What Saved writes comes back the same; damaged, foreign or newer text never throws and never costs data. */
public class SavedTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    static Saved.Side side(int seed) {
        String[] types = {null, "Gain", "EQ", "De-esser", "Bypass", "Odd|name\\with\nbreaks", "Limiter"};
        List<Map<String, Object>> units = new ArrayList<>();
        units.add(new LinkedHashMap<>());
        for (int n = 1; n <= 6; n++) {
            Map<String, Object> m = new LinkedHashMap<>();
            if (n != 4) { m.put("GAIN", -0.1 * n / 3 * seed); m.put("MODE_STEP", n); m.put("LISTEN", n % 2 == 0); m.put("TYPE", "A=b|c\\n\n[A]"); m.put("TINY", 1e-17 * n); }
            units.add(m);
        }
        return new Saved.Side(types, units, new LinkedHashMap<>(Map.of("OUTPUT_GAIN", 1.0 / 3, "CHARACTER", "Tube", "OVERSAMPLING", true)));
    }

    static void same(Saved.Side a, Saved.Side b, String what) {
        check((a == null) == (b == null), what);
        if (a == null) return;
        check(Arrays.equals(a.types(), b.types()) && a.units().equals(b.units()) && a.strip().equals(b.strip()), what);
    }

    public static void main(String[] args) {
        Map<String, Map<String, Object>> memory = new LinkedHashMap<>();
        for (int n = 1; n <= 6; n++) memory.put(n + "|eb de-esser", side(3).units().get(1));
        Saved.Side[][] cases = {{null, null}, {side(1), null}, {null, side(2)}, {side(1), side(2)}};
        for (Saved.Side[] sides : cases) {
            String text = Saved.write(sides, memory);
            Saved.Content back = Saved.read(text);
            for (int i = 0; i < 2; i++) same(sides[i], back.sides()[i], "side " + i);
            check(back.memory().equals(memory), "slot memory");
            check(Saved.write(back.sides(), back.memory()).equals(text), "written again, the same text");
        }
        check(Saved.write(new Saved.Side[2], Map.of()).isEmpty(), "nothing stored gives no text");
        check(Saved.replaceable("") && Saved.replaceable(null) && Saved.replaceable(Saved.write(cases[3], memory)), "own text may be replaced");
        String newer = "EB strip memory 2\n[A]\ntypes=x\n";
        check(!Saved.replaceable(newer) && !Saved.replaceable("EB strip memory 10\n") && Saved.read(newer).memory().isEmpty(), "a newer version's text is left alone");
        String good = Saved.write(cases[3], memory);
        Random r = new Random(1);
        for (int i = 0; i < 20000; i++) {           // damage: cut, change or drop characters; reading must not throw
            StringBuilder s = new StringBuilder(good);
            for (int k = r.nextInt(6); k >= 0; k--) {
                int at = r.nextInt(s.length());
                switch (r.nextInt(3)) {
                    case 0 -> s.setLength(at + 1);
                    case 1 -> s.setCharAt(at, "[]|=\\:\nAx9".charAt(r.nextInt(10)));
                    default -> s.deleteCharAt(at);
                }
                if (s.length() == 0) break;
            }
            Saved.Content c = Saved.read(s.toString());
            for (Saved.Side x : c.sides()) if (x != null) for (int n = 1; n <= 6; n++) check(x.types()[n] != null && x.units().get(n) != null, "a side is whole or left out");
            Saved.write(c.sides(), c.memory());
        }
        System.out.println(good.length() + " characters for two sides and six remembered units");
        System.out.println("SAVED_TESTS_OK");
    }
}
