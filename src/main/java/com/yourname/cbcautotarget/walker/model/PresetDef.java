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
            Objects.requireNonNull(slot, "у слота пресета нет поля slot");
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
        if (version != VERSION) e.add("версия формата " + version + ", поддерживается " + VERSION);
        if (name == null || name.isBlank() || name.length() > 64) e.add("name: нужна непустая строка до 64 символов");
        if (legCount < 2 || legCount > 8 || legCount % 2 != 0) e.add("legCount: чётное число от 2 до 8, получено " + legCount);
        if (slots.size() != legCount) e.add("slots: " + slots.size() + " записей при legCount " + legCount);
        Set<LegSlot> seen = new HashSet<>();
        for (SlotPhase s : slots) {
            LegSlot l = s.slot();
            if (l.side() == Side.UNKNOWN) e.add("slots: у слота " + l.index() + " нет стороны LEFT или RIGHT");
            if (l.index() > legCount / 2) e.add("slots: номер ноги " + l.index() + " больше " + legCount / 2);
            if (!seen.add(l)) e.add("slots: повторяется слот " + l.side() + " " + l.index());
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
        if (!(v >= lo && v <= hi)) e.add(field + ": вне диапазона " + lo + ".." + hi + ", получено " + v);
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    public static Result parse(String json) {
        PresetDef p;
        try {
            p = GSON.fromJson(json, PresetDef.class);
        } catch (RuntimeException ex) {
            return new Result(null, List.of("некорректный JSON пресета: " + ex.getMessage() + (ex.getCause() == null ? "" : " (" + ex.getCause().getMessage() + ")")));
        }
        if (p == null) return new Result(null, List.of("пустой JSON пресета"));
        List<String> errors = p.validate();
        return new Result(errors.isEmpty() ? p : null, errors);
    }
}
