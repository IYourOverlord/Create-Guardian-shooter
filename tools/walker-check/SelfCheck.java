import com.google.gson.Gson;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.scan.LegNames;
import com.yourname.cbcautotarget.walker.scan.RigBuilder;
import com.yourname.cbcautotarget.walker.scan.ScanReport.LegStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

public final class SelfCheck {
    static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    static LegNames.Parsed accepted(String name) {
        LegNames.Result r = LegNames.parse(name);
        check(r.ok(), name + ": " + r.error());
        return r.parsed();
    }

    static void rejected(String name) {
        LegNames.Result r = LegNames.parse(name);
        check(!r.ok() && r.error() != null, "принято: " + name);
    }

    static void rejectedPreset(String json, String mentions) {
        PresetDef.Result r = PresetDef.parse(json);
        check(!r.ok() && !r.errors().isEmpty(), "пресет принят: " + json);
        check(mentions == null || r.errors().stream().anyMatch(m -> m.contains(mentions)), mentions + " не упомянуто: " + r.errors());
    }

    static PresetDef trot4() {
        return new PresetDef(PresetDef.VERSION, "trot4", 4, List.of(
                new PresetDef.SlotPhase(new LegSlot(Side.LEFT, 1), 0, 0.0),
                new PresetDef.SlotPhase(new LegSlot(Side.RIGHT, 1), 1, 0.5),
                new PresetDef.SlotPhase(new LegSlot(Side.LEFT, 2), 1, 0.5),
                new PresetDef.SlotPhase(new LegSlot(Side.RIGHT, 2), 0, 0.0)),
                0.55, 0.25, 0.5, 0.375, 1.0, 0.5, 0.5, 0.5, true, true);
    }

    public static void main(String[] args) {
        for (Side s : new Side[]{Side.LEFT, Side.RIGHT})
            for (int leg = 1; leg <= 8; leg++)
                for (int j = LegNames.FOOT; j <= 8; j++) {
                    LegNames.Parsed p = accepted(LegNames.format(s, leg, j));
                    check(p.slot().equals(new LegSlot(s, leg)) && p.joint() == j, "круг " + s + leg + j);
                }

        String[] legacy = {"roll_leg_", "up_leg_", "down_leg_", "foot_"};
        int[] joints = {1, 2, 3, LegNames.FOOT};
        for (int i = 0; i < legacy.length; i++)
            for (int n = 1; n <= 4; n++) {
                LegNames.Parsed p = accepted(legacy[i] + n);
                check(p.slot().equals(new LegSlot(Side.UNKNOWN, n)) && p.joint() == joints[i], "старое имя " + legacy[i] + n);
            }

        LegNames.Parsed l12 = accepted("Left_1_2");
        for (String s : new String[]{"left 1 2", "L-1-2", "LEFT_LEG_1_2", " left__1_2 "}) check(accepted(s).equals(l12), s);
        LegNames.Parsed r2f = accepted("Right_2_Foot");
        for (String s : new String[]{"r_2_foot", "Right Leg 2 Foot", "R-LEG-2-FOOT"}) check(accepted(s).equals(r2f), s);

        for (String s : new String[]{null, "", "  ", "Left_0_1", "Left_1_0", "Left_1", "Sideways_1", "Left_1_2_3", "Left_x_1",
                "Middle_1_1", "roll_leg_0", "roll_leg_x", "foot_", "Left_1_Foot_2", "Left_100_1", "Left_1_foo",
                "Dynamic Joint Motor", "Hydraulic Linear Actuator", "Input Port", "Anchor", "Luacuit"})
            rejected(s);

        PresetDef p = trot4();
        check(p.validate().isEmpty(), "trot4: " + p.validate());
        PresetDef.Result back = PresetDef.parse(p.toJson());
        check(back.ok() && back.preset().equals(p), "туда-обратно: " + back.errors());

        String json = p.toJson();
        rejectedPreset(json.replace("\"duty\":0.55", "\"duty\":2.0"), "duty");
        rejectedPreset(json.replace("\"duty\":0.55", "\"duty\":\"abc\""), "JSON");
        rejectedPreset(json.replace("\"version\":1", "\"version\":2"), "версия");
        rejectedPreset(json.replace("\"legCount\":4", "\"legCount\":6"), "legCount");
        rejectedPreset(json.replace("{\"side\":\"RIGHT\",\"index\":2}", "{\"side\":\"LEFT\",\"index\":2}"), "повторяется");
        rejectedPreset(json.replace("{\"side\":\"RIGHT\",\"index\":2}", "{\"side\":\"UNKNOWN\",\"index\":2}"), "стороны");
        rejectedPreset(json.replace("\"phase\":0.5", "\"phase\":1.5"), "phase");
        rejectedPreset("{\"version\":1,\"name\":\"x\",\"legCount\":2,\"slots\":[{\"group\":0}]}", "slot");
        rejectedPreset("{}", "версия");
        rejectedPreset("[]", "JSON");
        rejectedPreset("{", "JSON");
        rejectedPreset("", "пустой");
        rejectedPreset(null, "пустой");

        scanChecks(args.length > 0 ? args[0] : "tools/walker-check");

        System.out.println("walker-check ok");
    }

    static RigBuilder.Input load(String dir) {
        try {
            return new Gson().fromJson(Files.readString(Path.of(dir, "cnv13_fixture.json")), RigBuilder.Input.class);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    static RigBuilder.Input mapJoints(RigBuilder.Input in, UnaryOperator<RigBuilder.JointRec> f) {
        return new RigBuilder.Input(in.hull(), in.bodySize(), in.joints().stream().map(f).toList(), in.bodies());
    }

    static RigBuilder.JointRec named(RigBuilder.JointRec j, String name) {
        return new RigBuilder.JointRec(j.id(), name, j.owner(), j.companion(), j.rotary(), j.anchor(), j.axis(), j.angle());
    }

    static boolean warned(RigBuilder.Output o, String part) {
        return o.report().warnings().stream().anyMatch(w -> w.contains(part));
    }

    static LegSpec leg(RigBuilder.Output o, Side side, int index) {
        return o.rig().legs().stream().filter(l -> l.slot().equals(new LegSlot(side, index))).findFirst().orElse(null);
    }

    static void scanChecks(String dir) {
        RigBuilder.Input in = load(dir);
        RigBuilder.Output o = RigBuilder.build(in);
        check(o.rig().legs().size() == 4, "ног: " + o.report().text());
        check(o.report().count(LegStatus.OK) == 4 && o.report().count(LegStatus.UNSUPPORTED_DOF) == 1 && o.report().count(LegStatus.NO_MOTOR) == 1 && o.report().legs().size() == 6, o.report().text());
        check(o.report().warnings().isEmpty(), "лишние предупреждения: " + o.report().warnings());

        Map<String, String> renames = new HashMap<>();
        o.renames().forEach(r -> renames.put(r.id(), r.name()));
        check(renames.size() == 16, "переименований: " + renames.size());
        check("Left_1_1".equals(renames.get("13:1,1,2")) && "Left_2_1".equals(renames.get("13:1,1,6"))
                && "Right_1_1".equals(renames.get("13:5,1,2")) && "Right_2_1".equals(renames.get("13:5,1,6")), "порядок ног: " + renames);
        check("Left_1_Foot".equals(renames.get("6:0,1,1")) && "Left_1_3".equals(renames.get("18:0,0,1")), "суставы: " + renames);

        for (LegSpec l : o.rig().legs()) {
            check(l.joints().size() == 4 && l.joints().get(0).order() == 1 && l.joints().get(3).order() == LegNames.FOOT, "порядок суставов " + l.slot());
            check(Math.abs(l.segments().get(0) - 2.0) < 0.05 && Math.abs(l.segments().get(1) - 3.0) < 0.05 && Math.abs(l.segments().get(2) - 3.0) < 0.05, "звенья " + l.slot() + l.segments());
            check(l.tip().y() < l.hip().y(), "кончик выше бедра " + l.slot());
            check((l.slot().side() == Side.LEFT) == (l.hip().z() < 0), "сторона " + l.slot());
            check(Math.abs(l.joints().get(0).axis().y()) > 0.99, "ось бедра вертикальна " + l.slot());
        }
        check(leg(o, Side.LEFT, 1).hip().x() > leg(o, Side.LEFT, 2).hip().x() && leg(o, Side.RIGHT, 1).hip().x() > leg(o, Side.RIGHT, 2).hip().x(), "перед и зад");

        RigBuilder.Output swapped = RigBuilder.build(mapJoints(in, j -> j.name().equals("up_leg_1") ? named(j, "up_leg_2") : j.name().equals("up_leg_2") ? named(j, "up_leg_1") : j));
        check(warned(swapped, "смешаны номера"), "перепутанные номера не замечены: " + swapped.report().warnings());
        check(swapped.rig().legs().size() == 4 && leg(swapped, Side.LEFT, 1) != null, "граф не победил");

        RigBuilder.Output wrongSide = RigBuilder.build(mapJoints(in, j -> j.name().equals("roll_leg_1") ? named(j, "Right_1_1") : j));
        check(warned(wrongSide, "по геометрии LEFT 1") && leg(wrongSide, Side.LEFT, 1) != null, "имя победило геометрию: " + wrongSide.report().warnings());

        RigBuilder.Output wrongJoint = RigBuilder.build(mapJoints(in, j -> j.name().equals("down_leg_1") ? named(j, "up_leg_1") : j));
        check(warned(wrongJoint, "по цепочке 3"), "перепутанный сустав не замечен: " + wrongJoint.report().warnings());

        List<RigBuilder.JointRec> branch = new java.util.ArrayList<>(in.joints());
        branch.add(new RigBuilder.JointRec("16:9,9,9", "extra", "16", "0", true, in.joints().get(0).anchor(), in.joints().get(0).axis(), 0));
        RigBuilder.Output branched = RigBuilder.build(new RigBuilder.Input(in.hull(), in.bodySize(), branch, in.bodies()));
        check(branched.report().count(LegStatus.AMBIGUOUS) == 1 && branched.rig().legs().size() == 3, "ветвление: " + branched.report().text());

        RigBuilder.Output noFoot = RigBuilder.build(new RigBuilder.Input(in.hull(), in.bodySize(), in.joints(),
                in.bodies().stream().filter(b -> !List.of("6", "12", "15").contains(b.id())).toList()));
        check(noFoot.report().count(LegStatus.NO_FOOT) == 1 && noFoot.rig().legs().size() == 3, "нет стопы: " + noFoot.report().text());

        RigBuilder.Output empty = RigBuilder.build(new RigBuilder.Input(in.hull(), in.bodySize(), List.of(), in.bodies()));
        check(empty.rig().legs().isEmpty() && empty.report().legs().isEmpty(), "пустой чертёж");
    }
}
