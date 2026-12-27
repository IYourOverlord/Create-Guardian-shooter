package com.yourname.cbcautotarget.walker.model;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record PresetDef(int version, String name, int legCount, List<SlotPhase> slots,
                        double duty, double stance, double stepLength, double lift, double cycleSeconds,
                        double rampUpSeconds, double rampDownSeconds, double alignSeconds,
                        boolean adaptTerrain, boolean stickFoot, double speed) {
    public static final int VERSION = 1;
    private static final Gson GSON = new Gson();

    public record SlotPhase(LegSlot slot, int group, double phase) {
        public SlotPhase {
            Objects.requireNonNull(slot, "preset slot has no slot field");
        }
    }

    public record Result(PresetDef preset, List<String> errors) {
        public boolean ok() { return preset != null; }
    }

    public PresetDef {
        slots = slots == null ? List.of() : List.copyOf(slots);
        if (speed == 0) speed = 1;
    }

    public List<String> validate() {
        List<String> e = new ArrayList<>();
        if (version != VERSION) e.add("format version " + version + ", supported " + VERSION);
        if (name == null || name.isBlank() || name.length() > 64) e.add("name: non-empty string up to 64 chars required");
        if (legCount < 2 || legCount > 8 || legCount % 2 != 0) e.add("legCount: even number from 2 to 8, got " + legCount);
        if (slots.size() != legCount) e.add("slots: " + slots.size() + " entries for legCount " + legCount);
        Set<LegSlot> seen = new HashSet<>();
        for (SlotPhase s : slots) {
            LegSlot l = s.slot();
            if (l.side() == Side.UNKNOWN) e.add("slots: slot " + l.index() + " has no LEFT or RIGHT side");
            if (l.index() > legCount / 2) e.add("slots: leg number " + l.index() + " exceeds " + legCount / 2);
            if (!seen.add(l)) e.add("slots: duplicate slot " + l.side() + " " + l.index());
            range(e, "group", s.group(), 0, 7);
            range(e, "phase", s.phase(), 0, 1);
        }
        range(e, "speed", speed, 0.2, 2);
        range(e, "duty", duty, 0.4, 0.95);
        range(e, "stance", stance, 0.05, 0.95);
        range(e, "stepLength", stepLength, 0.05, 1);
        range(e, "lift", lift, 0.02, 0.8);
        range(e, "cycleSeconds", cycleSeconds, 0.2, 10);
        range(e, "rampUpSeconds", rampUpSeconds, 0, 10);
        range(e, "rampDownSeconds", rampDownSeconds, 0, 10);
        range(e, "alignSeconds", alignSeconds, 0, 10);
        return e;
    }

    private static void range(List<String> e, String field, double v, double lo, double hi) {
        if (!(v >= lo && v <= hi)) e.add(field + ": out of range " + lo + ".." + hi + ", got " + v);
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    public static Result parse(String json) {
        PresetDef p;
        try {
            p = GSON.fromJson(json, PresetDef.class);
        } catch (RuntimeException ex) {
            return new Result(null, List.of("bad preset JSON: " + ex.getMessage() + (ex.getCause() == null ? "" : " (" + ex.getCause().getMessage() + ")")));
        }
        if (p == null) return new Result(null, List.of("empty preset JSON"));
        List<String> errors = p.validate();
        return new Result(errors.isEmpty() ? p : null, errors);
    }
}
