package com.yourname.cbcautotarget.walker.scan;

import com.yourname.cbcautotarget.walker.model.LegSlot;
import java.util.List;

public record ScanReport(List<LegReport> legs, List<String> warnings) {
    public enum LegStatus { OK, NO_MOTOR, AMBIGUOUS, UNSUPPORTED_DOF, NO_FOOT }

    public record LegReport(LegSlot slot, LegStatus status, String message) {}

    public ScanReport {
        legs = List.copyOf(legs);
        warnings = List.copyOf(warnings);
    }

    public long count(LegStatus status) {
        return legs.stream().filter(l -> l.status() == status).count();
    }

    public String text() {
        StringBuilder sb = new StringBuilder("legs OK: " + count(LegStatus.OK) + " of " + legs.size());
        for (LegReport l : legs) sb.append("\n  ").append(l.slot() == null ? "?" : l.slot().side() + " " + l.slot().index()).append(' ').append(l.status()).append(": ").append(l.message());
        for (String w : warnings) sb.append("\n  ! ").append(w);
        return sb.toString();
    }
}
