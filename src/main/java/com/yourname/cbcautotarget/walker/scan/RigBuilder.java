package com.yourname.cbcautotarget.walker.scan;

import com.yourname.cbcautotarget.walker.core.V3;
import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.scan.ScanReport.LegReport;
import com.yourname.cbcautotarget.walker.scan.ScanReport.LegStatus;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class RigBuilder {
    private static final double SIDE_EPS = 0.05;

    public record JointRec(String id, String name, String owner, String companion, boolean rotary, V3 anchor, V3 axis, double angle) {}

    public record BodyRec(String id, V3 lowest) {}

    public record Input(String hull, V3 bodySize, List<JointRec> joints, List<BodyRec> bodies) {}

    public record Rename(String id, String name) {}

    public record Output(Rig rig, ScanReport report, List<Rename> renames) {}

    private record Chain(List<JointRec> joints, LegStatus status, String message) {}

    private RigBuilder() {}

    public static Output build(Input in) {
        Map<String, List<JointRec>> byOwner = new HashMap<>();
        for (JointRec j : in.joints()) byOwner.computeIfAbsent(j.owner(), k -> new ArrayList<>()).add(j);
        Map<String, V3> lowest = new HashMap<>();
        for (BodyRec b : in.bodies()) lowest.put(b.id(), b.lowest());
        List<String> warnings = new ArrayList<>();

        List<Chain> chains = new ArrayList<>();
        for (JointRec root : byOwner.getOrDefault(in.hull(), List.of()))
            if (root.rotary()) chains.add(walk(in.hull(), root, byOwner, warnings));

        List<LegSpec> legs = new ArrayList<>();
        List<LegReport> reports = new ArrayList<>();
        List<Rename> renames = new ArrayList<>();
        Map<Chain, LegSlot> slots = slotsFor(chains, warnings);

        for (Chain c : chains) {
            LegSlot slot = slots.get(c);
            if (slot == null) {
                reports.add(new LegReport(null, c.status(), c.message()));
                continue;
            }
            JointRec last = c.joints().get(c.joints().size() - 1);
            boolean foot = isFoot(last);
            List<JointRec> legJoints = foot ? c.joints().subList(0, c.joints().size() - 1) : c.joints();
            checkNames(c, slot, foot, warnings);
            V3 tip = tipOf(last.companion(), byOwner, lowest, in.hull());
            V3 hip = c.joints().get(0).anchor();
            if (tip == null) {
                reports.add(new LegReport(slot, LegStatus.NO_FOOT, "нет данных о теле ниже мотора «" + last.name() + "»"));
                continue;
            }
            if (tip.y() >= hip.y()) warnings.add("нога " + slot.side() + " " + slot.index() + ": кончик стопы не ниже бедра");
            List<JointSpec> specs = new ArrayList<>();
            List<Double> segments = new ArrayList<>();
            for (int i = 0; i < c.joints().size(); i++) {
                JointRec j = c.joints().get(i);
                int order = foot && i == c.joints().size() - 1 ? LegNames.FOOT : i + 1;
                specs.add(new JointSpec(order, unit(j.axis()), j.anchor(), j.angle(), -Math.PI, Math.PI, 0));
                segments.add(dist(j.anchor(), i + 1 < c.joints().size() ? c.joints().get(i + 1).anchor() : tip));
                String canonical = LegNames.format(slot.side(), slot.index(), order);
                if (!canonical.equals(j.name())) renames.add(new Rename(j.id(), canonical));
            }
            legs.add(new LegSpec(slot, hip, specs, tip, segments));
            reports.add(new LegReport(slot, LegStatus.OK, c.joints().get(0).name() + ": " + legJoints.size() + " сустава" + (foot ? " и стопа" : "") + ", звенья " + segments));
        }
        legs.sort(Comparator.comparing((LegSpec l) -> l.slot().side()).thenComparingInt(l -> l.slot().index()));
        return new Output(new Rig(legs, in.bodySize()), new ScanReport(reports, warnings), renames);
    }

    private static Chain walk(String hull, JointRec root, Map<String, List<JointRec>> byOwner, List<String> warnings) {
        if (root.companion() == null) return new Chain(List.of(root), LegStatus.NO_MOTOR, "мотор «" + root.name() + "» не подключён");
        List<JointRec> chain = new ArrayList<>(List.of(root));
        Set<String> seen = new HashSet<>(List.of(hull, root.companion()));
        JointRec cur = root;
        while (true) {
            List<JointRec> next = new ArrayList<>();
            for (JointRec j : byOwner.getOrDefault(cur.companion(), List.of())) {
                if (!j.rotary()) continue;
                if (j.companion() == null) warnings.add("мотор «" + j.name() + "» не подключён");
                else next.add(j);
            }
            if (next.isEmpty()) return new Chain(chain, LegStatus.OK, "");
            if (next.size() > 1) return new Chain(chain, LegStatus.AMBIGUOUS, "ветвление после «" + cur.name() + "»: " + next.stream().map(JointRec::name).toList());
            JointRec n = next.get(0);
            if (!seen.add(n.companion())) return new Chain(chain, LegStatus.AMBIGUOUS, "цепочка замыкается после «" + n.name() + "»");
            chain.add(n);
            cur = n;
        }
    }

    private static Map<Chain, LegSlot> slotsFor(List<Chain> chains, List<String> warnings) {
        Map<Chain, LegSlot> slots = new HashMap<>();
        Map<Side, List<Chain>> bySide = new HashMap<>();
        for (Chain c : chains) {
            if (c.status() != LegStatus.OK) continue;
            JointRec last = c.joints().get(c.joints().size() - 1);
            int dof = c.joints().size() - (isFoot(last) ? 1 : 0);
            double z = c.joints().get(0).anchor().z();
            if (dof < 2 || dof > 3) replace(chains, c, new Chain(c.joints(), LegStatus.UNSUPPORTED_DOF, "поддерживаются ноги с 2 или 3 суставами и мотором стопы, найдено суставов: " + dof));
            else if (Math.abs(z) < SIDE_EPS) replace(chains, c, new Chain(c.joints(), LegStatus.AMBIGUOUS, "бедро на оси симметрии, сторона не определена"));
            else bySide.computeIfAbsent(z < 0 ? Side.LEFT : Side.RIGHT, k -> new ArrayList<>()).add(c);
        }
        for (Map.Entry<Side, List<Chain>> e : bySide.entrySet()) {
            List<Chain> list = e.getValue();
            list.sort(Comparator.comparingDouble((Chain c) -> c.joints().get(0).anchor().x()).reversed());
            for (int i = 0; i < list.size(); i++) {
                slots.put(list.get(i), new LegSlot(e.getKey(), i + 1));
                if (i > 0 && Math.abs(list.get(i - 1).joints().get(0).anchor().x() - list.get(i).joints().get(0).anchor().x()) < SIDE_EPS)
                    warnings.add("две ноги стороны " + e.getKey() + " на одной высоте вдоль оси вперёд, порядок произвольный");
            }
        }
        return slots;
    }

    private static void replace(List<Chain> chains, Chain old, Chain now) {
        chains.set(chains.indexOf(old), now);
    }

    private static void checkNames(Chain c, LegSlot slot, boolean foot, List<String> warnings) {
        Set<Integer> legacyLegs = new TreeSet<>();
        for (int i = 0; i < c.joints().size(); i++) {
            JointRec j = c.joints().get(i);
            LegNames.Result r = LegNames.parse(j.name());
            if (!r.ok()) continue;
            int expected = foot && i == c.joints().size() - 1 ? LegNames.FOOT : i + 1;
            if (r.parsed().joint() != expected)
                warnings.add("«" + j.name() + "»: по имени сустав " + r.parsed().joint() + ", по цепочке " + expected + " (верим цепочке)");
            if (r.parsed().slot().side() == Side.UNKNOWN) legacyLegs.add(r.parsed().slot().index());
            else if (!r.parsed().slot().equals(slot))
                warnings.add("«" + j.name() + "»: по имени нога " + r.parsed().slot().side() + " " + r.parsed().slot().index() + ", по геометрии " + slot.side() + " " + slot.index() + " (верим геометрии)");
        }
        if (legacyLegs.size() > 1) warnings.add("нога " + slot.side() + " " + slot.index() + ": в именах смешаны номера ног " + legacyLegs);
    }

    private static boolean isFoot(JointRec j) {
        LegNames.Result r = LegNames.parse(j.name());
        return r.ok() && r.parsed().joint() == LegNames.FOOT;
    }

    private static V3 tipOf(String start, Map<String, List<JointRec>> byOwner, Map<String, V3> lowest, String hull) {
        Set<String> seen = new HashSet<>(List.of(hull));
        ArrayDeque<String> queue = new ArrayDeque<>(List.of(start));
        V3 best = null;
        while (!queue.isEmpty()) {
            String body = queue.poll();
            if (!seen.add(body)) continue;
            V3 low = lowest.get(body);
            if (low != null && (best == null || low.y() < best.y())) best = low;
            for (JointRec j : byOwner.getOrDefault(body, List.of())) if (j.companion() != null) queue.add(j.companion());
        }
        return best;
    }

    private static double dist(V3 a, V3 b) {
        return Math.sqrt((a.x() - b.x()) * (a.x() - b.x()) + (a.y() - b.y()) * (a.y() - b.y()) + (a.z() - b.z()) * (a.z() - b.z()));
    }

    private static V3 unit(V3 a) {
        double n = Math.sqrt(a.x() * a.x() + a.y() * a.y() + a.z() * a.z());
        return n < 1e-9 ? a : new V3(a.x() / n, a.y() / n, a.z() / n);
    }
}
