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

public final class RigBuilder {
    private static final double SIDE_EPS = 0.05;
    private static final int MAX_JOINTS = 7;

    public record JointRec(String id, String name, String owner, String companion, boolean rotary, V3 anchor, V3 axis, double angle) {}

    public record BodyRec(String id, List<V3> feet, List<V3> soles) {}

    public record Input(String hull, V3 bodySize, List<JointRec> joints, List<BodyRec> bodies) {}

    public record Rename(String id, String name) {}

    public record Bind(String id, LegSlot slot, int joint) {}

    public record Output(Rig rig, ScanReport report, List<Rename> renames, List<Bind> binds) {}

    private record Chain(List<JointRec> joints, LegStatus status, String message, V3 tip) {}

    private RigBuilder() {}

    public static Output build(Input in) {
        Map<String, List<JointRec>> byOwner = new HashMap<>();
        for (JointRec j : in.joints()) byOwner.computeIfAbsent(j.owner(), k -> new ArrayList<>()).add(j);
        Map<String, List<V3>> feet = new HashMap<>(), soles = new HashMap<>();
        for (BodyRec b : in.bodies()) {
            feet.put(b.id(), b.feet());
            soles.put(b.id(), b.soles());
        }
        List<String> warnings = new ArrayList<>();

        List<Chain> chains = new ArrayList<>();
        for (JointRec root : byOwner.getOrDefault(in.hull(), List.of())) {
            if (!root.rotary()) continue;
            // ponytail: a leg that lost its foot block is skipped like a turret; upgrade path is comparing the leg count with the saved pose
            if (root.companion() != null && tipOf(root.companion(), byOwner, feet, in.hull()) == null) warnings.add("мотор «" + root.name() + "» без стопы, не считается ногой");
            else chains.add(walk(in.hull(), root, byOwner, warnings));
        }
        for (int i = 0; i < chains.size(); i++) {
            Chain c = chains.get(i);
            if (c.status() != LegStatus.OK) continue;
            int n = c.joints().size();
            JointRec last = c.joints().get(n - 1);
            V3 tip = tipOf(last.companion(), byOwner, feet, in.hull());
            if (n < 2 || n > MAX_JOINTS) chains.set(i, new Chain(c.joints(), LegStatus.UNSUPPORTED_DOF, "поддерживаются ноги с 2–" + MAX_JOINTS + " моторами, найдено: " + n, null));
            else if (tip == null) chains.set(i, new Chain(c.joints(), LegStatus.NO_FOOT, "нет блока-стопы за мотором «" + last.name() + "»", null));
            else chains.set(i, new Chain(c.joints(), LegStatus.OK, "", tip));
        }

        List<LegSpec> legs = new ArrayList<>();
        List<LegReport> reports = new ArrayList<>();
        List<Rename> renames = new ArrayList<>();
        List<Bind> binds = new ArrayList<>();
        Map<Chain, LegSlot> slots = slotsFor(chains, warnings);

        for (Chain c : chains) {
            LegSlot slot = slots.get(c);
            if (slot == null) {
                reports.add(new LegReport(null, c.status(), c.message()));
                continue;
            }
            int n = c.joints().size();
            V3 hip = c.joints().get(0).anchor();
            if (c.tip().y() >= hip.y()) warnings.add("нога " + slot.side() + " " + slot.index() + ": кончик стопы не ниже бедра");
            List<JointSpec> specs = new ArrayList<>();
            List<Double> segments = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                JointRec j = c.joints().get(i);
                specs.add(new JointSpec(i + 1, unit(j.axis()), j.anchor(), j.angle(), -Math.PI, Math.PI, 0));
                segments.add(dist(j.anchor(), i + 1 < n ? c.joints().get(i + 1).anchor() : c.tip()));
                binds.add(new Bind(j.id(), slot, i + 1));
                String canonical = LegNames.format(slot.side(), slot.index(), i + 1);
                if (!canonical.equals(j.name())) renames.add(new Rename(j.id(), canonical));
            }
            V3 up = gather(c.joints().get(n - 1).companion(), byOwner, soles, in.hull()).stream().reduce(new V3(0, 0, 0), V3::add);
            legs.add(new LegSpec(slot, hip, specs, c.tip(), segments, up.len() < 1e-9 ? null : up.unit()));
            reports.add(new LegReport(slot, LegStatus.OK, c.joints().get(0).name() + ": моторов " + n + ", звенья " + segments));
        }
        legs.sort(Comparator.comparing((LegSpec l) -> l.slot().side()).thenComparingInt(l -> l.slot().index()));
        return new Output(new Rig(legs, in.bodySize()), new ScanReport(reports, warnings), renames, binds);
    }

    private static Chain walk(String hull, JointRec root, Map<String, List<JointRec>> byOwner, List<String> warnings) {
        if (root.companion() == null) return new Chain(List.of(root), LegStatus.NO_MOTOR, "мотор «" + root.name() + "» не подключён", null);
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
            if (next.isEmpty()) return new Chain(chain, LegStatus.OK, "", null);
            if (next.size() > 1) return new Chain(chain, LegStatus.AMBIGUOUS, "ветвление после «" + cur.name() + "»: " + next.stream().map(JointRec::name).toList(), null);
            JointRec n = next.get(0);
            if (!seen.add(n.companion())) return new Chain(chain, LegStatus.AMBIGUOUS, "цепочка замыкается после «" + n.name() + "»", null);
            chain.add(n);
            cur = n;
        }
    }

    private static Map<Chain, LegSlot> slotsFor(List<Chain> chains, List<String> warnings) {
        Map<Chain, LegSlot> slots = new HashMap<>();
        Map<Side, List<Chain>> bySide = new HashMap<>();
        for (Chain c : chains) {
            if (c.status() != LegStatus.OK) continue;
            double z = c.joints().get(0).anchor().z();
            if (Math.abs(z) < SIDE_EPS) replace(chains, c, new Chain(c.joints(), LegStatus.AMBIGUOUS, "бедро на оси симметрии, сторона не определена", null));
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

    private static List<V3> gather(String start, Map<String, List<JointRec>> byOwner, Map<String, List<V3>> by, String hull) {
        Set<String> seen = new HashSet<>(List.of(hull));
        ArrayDeque<String> queue = new ArrayDeque<>(List.of(start));
        List<V3> all = new ArrayList<>();
        while (!queue.isEmpty()) {
            String body = queue.poll();
            if (!seen.add(body)) continue;
            all.addAll(by.getOrDefault(body, List.of()));
            for (JointRec j : byOwner.getOrDefault(body, List.of())) if (j.companion() != null) queue.add(j.companion());
        }
        return all;
    }

    private static V3 tipOf(String start, Map<String, List<JointRec>> byOwner, Map<String, List<V3>> feet, String hull) {
        List<V3> all = gather(start, byOwner, feet, hull);
        if (all.isEmpty()) return null;
        return new V3(all.stream().mapToDouble(V3::x).average().orElse(0), all.stream().mapToDouble(V3::y).min().orElse(0), all.stream().mapToDouble(V3::z).average().orElse(0));
    }

    private static double dist(V3 a, V3 b) {
        return Math.sqrt((a.x() - b.x()) * (a.x() - b.x()) + (a.y() - b.y()) * (a.y() - b.y()) + (a.z() - b.z()) * (a.z() - b.z()));
    }

    private static V3 unit(V3 a) {
        double n = Math.sqrt(a.x() * a.x() + a.y() * a.y() + a.z() * a.z());
        return n < 1e-9 ? a : new V3(a.x() / n, a.y() / n, a.z() / n);
    }
}
