package com.yourname.cbcautotarget.walker.scan;

import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.Side;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class LegNames {
    public static final int FOOT = 0;
    private static final Pattern SPLIT = Pattern.compile("[_\\-\\s]+");
    private static final Pattern NUM = Pattern.compile("\\d{1,2}");
    private static final Map<String, Integer> LEGACY = Map.of("roll", 1, "up", 2, "down", 3, "foot", FOOT);

    public record Parsed(LegSlot slot, int joint) {}

    public record Result(Parsed parsed, String error) {
        public boolean ok() { return parsed != null; }
    }

    private LegNames() {}

    public static String format(Side side, int leg, int joint) {
        if (side == null || side == Side.UNKNOWN || leg < 1 || joint < FOOT) throw new IllegalArgumentException("имя ноги: сторона, номер ноги от 1, сустав от 0");
        return (side == Side.LEFT ? "Left" : "Right") + "_" + leg + "_" + (joint == FOOT ? "Foot" : String.valueOf(joint));
    }

    public static Result parse(String name) {
        if (name == null || name.isBlank()) return fail("пустое имя");
        List<String> t = new ArrayList<>(List.of(SPLIT.split(name.strip().toLowerCase(Locale.ROOT))));
        t.removeIf("leg"::equals);
        if (t.size() == 2) return legacy(t.get(0), num(t.get(1)), name);
        if (t.size() == 3) return canonical(t.get(0), num(t.get(1)), t.get(2), name);
        return fail("не похоже на имя ноги: " + name);
    }

    private static Result legacy(String kind, int leg, String name) {
        Integer joint = LEGACY.get(kind);
        if (joint == null || leg < 1) return fail("не похоже на имя ноги: " + name);
        return ok(Side.UNKNOWN, leg, joint);
    }

    private static Result canonical(String side, int leg, String joint, String name) {
        Side s = switch (side) {
            case "left", "l" -> Side.LEFT;
            case "right", "r" -> Side.RIGHT;
            default -> null;
        };
        int j = joint.equals("foot") ? FOOT : num(joint);
        if (s == null || leg < 1 || j < 0 || (j == 0 && !joint.equals("foot"))) return fail("не похоже на имя ноги: " + name);
        return ok(s, leg, j);
    }

    private static int num(String s) {
        return NUM.matcher(s).matches() ? Integer.parseInt(s) : -1;
    }

    private static Result ok(Side side, int leg, int joint) {
        return new Result(new Parsed(new LegSlot(side, leg), joint), null);
    }

    private static Result fail(String error) {
        return new Result(null, error);
    }
}
