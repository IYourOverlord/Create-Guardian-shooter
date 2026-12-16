import com.google.gson.Gson;
import com.yourname.cbcautotarget.walker.core.FootPlan;
import com.yourname.cbcautotarget.walker.core.GaitEngine;
import com.yourname.cbcautotarget.walker.core.JointLimiter;
import com.yourname.cbcautotarget.walker.core.WalkerFsm;
import com.yourname.cbcautotarget.walker.model.WalkerStatus.State;
import com.yourname.cbcautotarget.walker.core.LegKinematics;
import com.yourname.cbcautotarget.walker.core.V3;
import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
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
                0.55, 0.25, 0.5, 0.375, 1.0, 0.5, 0.5, 0.5, true, true, 1);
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

        kinematicsChecks(args.length > 0 ? args[0] : "tools/walker-check");

        gaitChecks(args.length > 0 ? args[0] : "tools/walker-check");

        presetChecks(args.length > 0 ? args[0] : "tools/walker-check");

        fsmChecks(args.length > 0 ? args[0] : "tools/walker-check");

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
        check("Left_1_4".equals(renames.get("6:0,1,1")) && "Left_1_3".equals(renames.get("18:0,0,1")), "суставы: " + renames);

        for (LegSpec l : o.rig().legs()) {
            check(l.joints().size() == 4 && l.joints().get(0).order() == 1 && l.joints().get(3).order() == 4, "порядок суставов " + l.slot());
            check(Math.abs(l.segments().get(0) - 2.0) < 0.05 && Math.abs(l.segments().get(1) - 3.0) < 0.05 && Math.abs(l.segments().get(2) - 3.0) < 0.05, "звенья " + l.slot() + l.segments());
            check(l.tip().y() < l.hip().y(), "кончик выше бедра " + l.slot());
            check((l.slot().side() == Side.LEFT) == (l.hip().z() < 0), "сторона " + l.slot());
            check(Math.abs(l.joints().get(0).axis().y()) > 0.99, "ось бедра вертикальна " + l.slot());
        }
        check(leg(o, Side.LEFT, 1).hip().x() > leg(o, Side.LEFT, 2).hip().x() && leg(o, Side.RIGHT, 1).hip().x() > leg(o, Side.RIGHT, 2).hip().x(), "перед и зад");

        RigBuilder.Output anon = RigBuilder.build(mapJoints(in, j -> named(j, "m" + j.id())));
        check(anon.rig().legs().size() == 4 && anon.report().warnings().isEmpty(), "имена влияют: " + anon.report().text());
        for (LegSpec l : o.rig().legs()) check(leg(anon, l.slot().side(), l.slot().index()).hip().equals(l.hip()), "без имён другая нога " + l.slot());

        List<RigBuilder.JointRec> branch = new java.util.ArrayList<>(in.joints());
        branch.add(new RigBuilder.JointRec("16:9,9,9", "extra", "16", "0", true, in.joints().get(0).anchor(), in.joints().get(0).axis(), 0));
        RigBuilder.Output branched = RigBuilder.build(new RigBuilder.Input(in.hull(), in.bodySize(), branch, in.bodies()));
        check(branched.report().count(LegStatus.AMBIGUOUS) == 1 && branched.rig().legs().size() == 3, "ветвление: " + branched.report().text());

        RigBuilder.Output noFoot = RigBuilder.build(new RigBuilder.Input(in.hull(), in.bodySize(), in.joints(),
                in.bodies().stream().map(b -> b.id().equals("15") ? new RigBuilder.BodyRec("15", List.of()) : b).toList()));
        check(noFoot.report().count(LegStatus.NO_FOOT) == 1 && noFoot.rig().legs().size() == 3, "нет стопы: " + noFoot.report().text());
        check(leg(noFoot, Side.LEFT, 1).hip().equals(leg(o, Side.LEFT, 2).hip()), "нога без стопы заняла номер");

        RigBuilder.Output empty = RigBuilder.build(new RigBuilder.Input(in.hull(), in.bodySize(), List.of(), in.bodies()));
        check(empty.rig().legs().isEmpty() && empty.report().legs().isEmpty(), "пустой чертёж");
    }

    record IkCase(boolean right, double[] target, double[] angles) {}

    record Golden(List<IkCase> ik, double dt, double[] target, double[] series) {}

    static JointSpec joint(int order, V3 axis, V3 point, double zero) {
        return new JointSpec(order, axis, point, zero, -Math.PI, Math.PI, 0);
    }

    static LegSpec luaLeg(boolean right) {
        double r = right ? -Math.PI / 2 : Math.PI / 2, up = -0.8, down = -1.0;
        V3 u = new V3(Math.cos(r), 0, Math.sin(r)), a = new V3(-Math.sin(r), 0, Math.cos(r)), o = new V3(0, 0, 0);
        V3 knee = u.mul(4 * Math.sin(up)).add(new V3(0, -4 * Math.cos(up), 0));
        V3 ankle = knee.add(u.mul(4 * Math.sin(up + down))).add(new V3(0, -4 * Math.cos(up + down), 0));
        return new LegSpec(new LegSlot(right ? Side.RIGHT : Side.LEFT, 1), o, List.of(
                joint(1, new V3(0, -1, 0), o, r), joint(2, a, o, up), joint(3, a, knee, down),
                joint(4, a, ankle, -up - down - Math.PI / 2 - 0.3)), ankle, List.of());
    }

    static double[] zeros(LegSpec l) {
        return l.joints().stream().mapToDouble(JointSpec::zeroAngle).toArray();
    }

    static void near(LegKinematics k, LegKinematics.Solution s, V3 target, String what) {
        double err = k.fk(s.angles()).tip().sub(target).len();
        check(s.reached() && err < 1e-6, what + ": ошибка " + err);
    }

    static void kinematicsChecks(String dir) {
        Golden g;
        try {
            g = new Gson().fromJson(Files.readString(Path.of(dir, "../../walker/reference/golden_ik.json")), Golden.class);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        V3 y = new V3(0, 1, 0);
        for (IkCase c : g.ik()) {
            LegSpec l = luaLeg(c.right());
            LegKinematics k = new LegKinematics(l);
            check(k.scheme() == LegKinematics.Scheme.YAW_PITCH_PITCH, "схема " + k.scheme());
            V3 t = new V3(c.target()[0], c.target()[1], c.target()[2]);
            LegKinematics.Solution s = k.solve(t, y, zeros(l));
            near(k, s, t, "lua " + t);
            for (int i = 0; i < 4; i++)
                check(Math.abs(LegKinematics.wrap(s.angles()[i] - c.angles()[i])) < 1e-3, "эталон " + t + " сустав " + i);
        }

        java.util.Random rnd = new java.util.Random(1);
        for (LegSpec l : RigBuilder.build(load(dir)).rig().legs()) {
            LegKinematics k = new LegKinematics(l);
            check(k.scheme() == LegKinematics.Scheme.YAW_PITCH_PITCH, "схема cnv13 " + k.scheme());
            for (int n = 0; n < 50; n++) {
                double[] q = zeros(l);
                double a = rnd.nextDouble() * 0.6 - 0.3, b = rnd.nextDouble() * 0.6 - 0.3;
                q[0] += rnd.nextDouble() * 0.8 - 0.4;
                q[1] += a;
                q[2] += b;
                q[3] -= a + b;
                V3 t = k.fk(q).tip();
                LegKinematics.Solution s = k.solve(t, y, zeros(l));
                near(k, s, t, "cnv13 " + l.slot());
                check(k.fk(s.angles()).sole().sub(y).len() < 0.03, "подошва не горизонтальна " + l.slot());
            }
            V3 tilted = y.rotate(l.joints().get(1).axis(), 0.2);
            LegKinematics.Solution s = k.solve(l.tip(), tilted, zeros(l));
            near(k, s, l.tip(), "наклон " + l.slot());
            check(k.fk(s.angles()).sole().sub(tilted).len() < 0.03, "подошва не следует земле " + l.slot());
            check(!k.solve(l.tip().mul(10), y, zeros(l)).reached(), "недостижимая цель принята");
        }

        LegSpec base = luaLeg(true);
        List<JointSpec> limited = new java.util.ArrayList<>(base.joints());
        JointSpec knee = limited.get(2);
        limited.set(2, new JointSpec(3, knee.axis(), knee.point(), knee.zeroAngle(), -1.2, -0.8, 0));
        LegKinematics lk = new LegKinematics(new LegSpec(base.slot(), base.hip(), limited, base.tip(), List.of()));
        double[] q = lk.solve(new V3(0, -1, 2), y, zeros(base)).angles();
        check(q[2] >= -1.2 && q[2] <= -0.8, "предел колена " + q[2]);

        V3 z = new V3(0, 0, 1);
        LegSpec planar = new LegSpec(base.slot(), base.hip(), List.of(joint(1, z, new V3(0, 0, 0), 0), joint(2, z, new V3(2, -2, 0), 0), joint(3, z, new V3(0, -4, 0), 0)), new V3(0, -5, 0), List.of());
        LegKinematics pk = new LegKinematics(planar);
        check(pk.scheme() == LegKinematics.Scheme.PITCH_PITCH, "схема " + pk.scheme());
        V3 pt = pk.fk(new double[]{0.2, 0.3, -0.5}).tip();
        near(pk, pk.solve(pt, y, zeros(planar)), pt, "2 степени");

        LegSpec spider = new LegSpec(base.slot(), base.hip(), List.of(joint(1, y, new V3(0, 0, 0), 0), joint(2, z, new V3(1, 0, 0), 0),
                joint(3, z, new V3(3, 1, 0), 0), joint(4, z, new V3(5, 0, 0), 0), joint(5, z, new V3(6, -2, 0), 0)), new V3(6, -3, 0), List.of());
        LegKinematics sk = new LegKinematics(spider);
        check(sk.scheme() == LegKinematics.Scheme.GENERAL, "схема " + sk.scheme());
        V3 st = sk.fk(new double[]{0.4, 0.3, -0.2, 0.25, -0.35}).tip();
        LegKinematics.Solution ss = sk.solve(st, y, zeros(spider));
        near(sk, ss, st, "избыточная нога");
        check(sk.fk(ss.angles()).sole().sub(y).len() < 0.03, "подошва избыточной ноги");

        JointLimiter lim = new JointLimiter(0, -Math.PI, Math.PI, JointLimiter.Limits.DEFAULT);
        for (int i = 0; i < g.series().length; i++) {
            double before = lim.speed();
            double x = lim.step(g.target()[i < g.series().length / 2 ? 0 : 1], g.dt());
            check(Math.abs(x - g.series()[i]) < 2e-5, "лимитер расходится с Lua на шаге " + i + ": " + x + " / " + g.series()[i]);
            check(Math.abs(lim.speed()) <= 14 + 1e-9 && Math.abs(lim.speed() - before) <= 140 * g.dt() + 1e-9, "лимит скорости или ускорения");
        }
    }

    record GaitTick(double[] cmd, double[] out) {}

    record GaitGolden(List<GaitTick> ticks) {}

    static String read(String dir, String file) {
        try {
            return Files.readString(Path.of(dir, file));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    static void gaitChecks(String dir) {
        GaitGolden g = new Gson().fromJson(read(dir, "../../walker/reference/golden_gait.json"), GaitGolden.class);
        double[][] lua = {{-3, -4}, {3, -4}, {-3, 4}, {3, 4}};
        double[] shift = {0, 0.5, 0.5, 0};
        List<GaitEngine.Leg> luaLegs = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++)
            luaLegs.add(new GaitEngine.Leg(new V3(-lua[i][1], 2, lua[i][0]), new V3(0, 0, 0), 7.2, shift[i]));
        GaitEngine e = new GaitEngine(new GaitEngine.Config(31, 0.45, 3, 2, 10, new GaitEngine.Axis(10, 0.1, 0.2),
                new GaitEngine.Axis(10, 0.2, 0.2), new GaitEngine.Axis(6, 0.2, 0.2)), luaLegs);
        double worst = 0;
        for (int n = 0; n < g.ticks().size(); n++) {
            GaitTick t = g.ticks().get(n);
            GaitEngine.Out[] out = e.step(new WalkCommand(t.cmd()[0], 0, t.cmd()[1]), 1);
            for (int i = 0; i < 4; i++) {
                double[] o = t.out();
                V3 want = new V3(-o[3 * i + 2], o[3 * i + 1], o[3 * i]);
                worst = Math.max(worst, out[i].tip().sub(want).len());
            }
        }
        check(worst < 1e-3, "походка расходится с lua1: " + worst);
        for (GaitEngine.Out o : e.step(WalkCommand.ZERO, 1)) check(!o.swing() && o.tip().y() == 2, "нет мгновенной стойки при остановке");
        check(!e.running(), "ход не остановлен");

        Rig rig = RigBuilder.build(load(dir)).rig();
        PresetDef pd = PresetDef.parse(read(dir, "../../walker/reference/preset_cnv13.json")).preset();
        check(pd != null, "пресет cnv13 не разобран");
        long t0 = System.nanoTime();
        GaitEngine full = GaitEngine.of(rig, pd), slow = GaitEngine.of(rig, pd);
        slow.pace(0.5);
        com.yourname.cbcautotarget.walker.model.WalkCommand go = new com.yourname.cbcautotarget.walker.model.WalkCommand(1, 0, 0);
        GaitEngine.Out[] a = null, b = null;
        a = full.step(go, 0.01);
        b = slow.step(go, 0.01);
        double fullFrom = a[0].phase(), slowFrom = b[0].phase();
        for (int i = 0; i < 5; i++) {
            a = full.step(go, 0.01);
            b = slow.step(go, 0.01);
        }
        double fullRun = (a[0].phase() - fullFrom + 1) % 1, slowRun = (b[0].phase() - slowFrom + 1) % 1;
        check(fullRun > 0 && Math.abs(slowRun - fullRun * 0.5) < fullRun * 0.15, "темп не замедляет фазу: " + slowRun + " / " + fullRun);
        GaitEngine fz = GaitEngine.of(rig, pd);
        for (int i = 0; i < 40; i++) fz.step(go, 0.01);
        fz.freeze(true);
        double held = fz.step(go, 0.01)[0].phase();
        for (int i = 0; i < 20; i++) check(fz.step(go, 0.01)[0].phase() == held, "заморозка не держит фазу");
        fz.freeze(false);
        for (int i = 0; i < 5; i++) fz.step(go, 0.01);
        check(fz.step(go, 0.01)[0].phase() != held, "фаза не идёт после заморозки");
        GaitEngine w = GaitEngine.of(rig, pd);
        System.out.println("gait build ms " + (System.nanoTime() - t0) / 1e6 + " " + w.info());
        double dt = 0.025;
        WalkCommand[] plan = {new WalkCommand(1, 0, 0), new WalkCommand(-1, 0, 0), new WalkCommand(0, 0, 1), new WalkCommand(0, 0, -1),
                new WalkCommand(0.5, 0, 0.5), new WalkCommand(0, 1, 0), new WalkCommand(0.3, -0.3, 0), WalkCommand.ZERO, new WalkCommand(1, 0, 0)};
        double[][] q = new double[4][];
        for (int i = 0; i < 4; i++) q[i] = zeros(rig.legs().get(i));
        V3[] last = null;
        double maxJump = 0, maxStep = 0;
        for (WalkCommand c : plan)
            for (int n = 0; n < 320; n++) {
                GaitEngine.Out[] out = w.step(c, dt);
                for (int i = 0; i < 4; i++) {
                    LegSpec l = rig.legs().get(i);
                    LegKinematics.Solution s = new LegKinematics(l).solve(out[i].tip(), new V3(0, 1, 0), q[i]);
                    check(s.reached(), "цель вне досягаемости: " + l.slot() + " " + c + " шаг " + n + " " + out[i].tip());
                    q[i] = s.angles();
                    if (last != null && n > 0) maxStep = Math.max(maxStep, out[i].tip().sub(last[i]).len());
                    else if (last != null && c != WalkCommand.ZERO) maxJump = Math.max(maxJump, out[i].tip().sub(last[i]).len());
                    else if (last != null) check(out[i].tip().sub(w.stand(i)).len() < 1e-12, "стойка при остановке");
                }
                last = new V3[]{out[0].tip(), out[1].tip(), out[2].tip(), out[3].tip()};
            }
        check(maxJump < maxStep + 0.25, "скачок цели при смене команды " + maxJump + " при обычном шаге " + maxStep);
        System.out.println("gait: lua " + worst + ", шаг " + maxStep + ", скачок при смене " + maxJump);
    }

    static LegSpec synth(Side side, int index, double x, double len) {
        double s = side == Side.RIGHT ? 1 : -1, up = -0.8, down = -1.0;
        V3 u = new V3(0, 0, -s), a = new V3(s, 0, 0), o = new V3(x, 0, 2 * s);
        V3 knee = o.add(u.mul(len * Math.sin(up))).add(new V3(0, -len * Math.cos(up), 0));
        V3 ankle = knee.add(u.mul(len * Math.sin(up + down))).add(new V3(0, -len * Math.cos(up + down), 0));
        return new LegSpec(new LegSlot(side, index), o, List.of(joint(1, new V3(0, -1, 0), o, 0), joint(2, a, o, up),
                joint(3, a, knee, down), joint(4, a, ankle, -up - down - Math.PI / 2 - 0.3)), ankle, List.of());
    }

    static void presetChecks(String dir) {
        String[] names = {"biped_walk", "quad_trot", "quad_crawl", "hex_tripod", "octo_tetrapod"};
        int[] counts = {2, 4, 4, 6, 8}, grounded = {1, 2, 3, 3, 4};
        for (int k = 0; k < names.length; k++)
            for (double len : new double[]{2, 3, 5}) {
                PresetDef.Result r = PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/" + names[k] + ".json"));
                check(r.ok() && r.preset().legCount() == counts[k], names[k] + " " + r.errors());
                int n = counts[k];
                List<LegSpec> legs = new java.util.ArrayList<>();
                for (int i = 0; i < n / 2; i++)
                    for (Side side : new Side[]{Side.LEFT, Side.RIGHT}) legs.add(synth(side, i + 1, (n / 4.0 - 0.5 - i) * 2.5 * len, len));
                GaitEngine g = GaitEngine.of(new Rig(legs, new V3(1, 1, 1)), r.preset(), 1);
                if (k >= 2) check(g.margin() > -1e-6, names[k] + " неустойчив: " + g.margin());
                double[][] q = new double[n][];
                for (int i = 0; i < n; i++) q[i] = zeros(legs.get(i));
                V3[] last = new V3[n];
                WalkCommand[] plan = {new WalkCommand(1, 0, 0), new WalkCommand(0, 0, 1), new WalkCommand(-1, 0, 0)};
                for (WalkCommand c : plan)
                    for (int t = 0; t < 240; t++) {
                        GaitEngine.Out[] out = g.step(c, 0.025);
                        int down = 0;
                        for (int i = 0; i < n; i++) {
                            if (!out[i].swing()) down++;
                            LegKinematics.Solution s = new LegKinematics(legs.get(i)).solve(out[i].tip(), new V3(0, 1, 0), q[i]);
                            check(s.reached(), names[k] + " досягаемость " + len);
                            q[i] = s.angles();
                            check(last[i] == null || out[i].tip().sub(last[i]).len() < len * 0.5, names[k] + " скачок " + len);
                            last[i] = out[i].tip();
                        }
                        check(down >= grounded[k], names[k] + " опорных " + down);
                    }
            }
        PresetDef t = trot4();
        List<LegSpec> uneven = List.of(synth(Side.LEFT, 1, 3, 3), synth(Side.RIGHT, 1, 3, 3.15), synth(Side.LEFT, 2, -3, 3), synth(Side.RIGHT, 2, -3, 3));
        GaitEngine u = GaitEngine.of(new Rig(uneven, new V3(1, 1, 1)), PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/quad_trot.json")).preset(), 1);
        for (int i = 1; i < 4; i++) check(Math.abs(u.stand(i).y() - u.stand(0).y()) < 1e-9, "высота стойки не общая " + i);
        for (int i = 0; i < 4; i += 2)
            check(Math.abs(Math.abs(u.stand(i).z()) - Math.abs(u.stand(i + 1).z())) < 0.2 && Math.abs(u.stand(i).x() - u.stand(i + 1).x()) < 0.2, "пара ног несимметрична " + i);
        check(PresetDef.parse(t.toJson().replace(",\"speed\":1.0", "")).preset().speed() == 1, "speed по умолчанию");
        check(Math.abs(com.yourname.cbcautotarget.walker.core.PresetFitter.cycle(t, 6, 2) - 0.5) < 1e-9, "множитель скорости");
    }

    static void fsmChecks(String dir) {
        WalkerFsm f = new WalkerFsm();
        check(f.state() == State.OFF, "старт не OFF");
        f.ready();
        f.moving(true);
        f.fail("x");
        check(f.state() == State.OFF, "OFF не должен менять состояние без включения");
        f.enable(true);
        check(f.state() == State.SCANNING, "включение не ведёт к сканированию");
        f.moving(true);
        check(f.state() == State.SCANNING, "ход без готовности");
        f.ready();
        check(f.state() == State.READY, "READY после скана");
        f.moving(true);
        check(f.state() == State.WALKING, "WALKING по команде");
        f.moving(false);
        check(f.state() == State.READY, "возврат в READY");
        f.moving(true);
        f.fail("мотор отключён");
        check(f.state() == State.FAILED && f.status().reason().equals("мотор отключён"), "отказ без причины");
        f.fail("другая");
        f.ready();
        f.moving(true);
        f.enable(true);
        check(f.state() == State.FAILED && f.status().reason().equals("мотор отключён"), "автовосстановление после отказа");
        f.enable(false);
        check(f.state() == State.OFF, "выключение из FAILED");
        f.enable(true);
        check(f.state() == State.SCANNING, "повторное включение не сканирует");
        f.ready();
        f.rescan();
        check(f.state() == State.SCANNING, "повторный скан из READY");

        Rig rig = RigBuilder.build(load(dir)).rig();
        check(rig.similar(rig, 0.02, 0.05), "риг не похож на себя");
        Rig other = RigBuilder.build(mapJoints(load(dir), j -> new RigBuilder.JointRec(j.id(), j.name(), j.owner(), j.companion(), j.rotary(), j.anchor(), j.axis(), j.angle() + 0.1))).rig();
        check(!rig.similar(other, 0.02, 0.05), "риг с другими углами признан похожим");
        RigBuilder.Output o = RigBuilder.build(load(dir));
        check(o.binds().size() == o.rig().legs().stream().mapToInt(l -> l.joints().size()).sum(), "не для каждого сустава есть привязка");
        terrain();
        belly();
        slope();
        balance(dir);
        free(dir);
        poseRoundTrip(dir);
        twist();
        footing(dir);
        contact(dir);
        loose(dir);
        footSpot(dir);
        assist();
        fit(dir);
        stance(dir);
        stride(dir);
    }

    static void stride(String dir) {
        Rig rig = new Gson().fromJson(read(dir, "cnv16_rig.json"), Rig.class);
        PresetDef trot = PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/quad_trot.json")).preset();
        GaitEngine g = GaitEngine.of(rig, trot, 1, 2);
        double[][] q = new double[4][];
        for (int i = 0; i < 4; i++) q[i] = zeros(rig.legs().get(i));
        double lo = 9, hi = -9;
        WalkCommand[] plan = {new WalkCommand(1, 0, 0), new WalkCommand(-1, 0, 0), new WalkCommand(0, 1, 0), new WalkCommand(0, 0, 1), new WalkCommand(0.7, 0.7, 0), new WalkCommand(-1, 0, -1)};
        for (int c = 0; c < plan.length; c++)
            for (int t = 0; t < 400; t++) {
                GaitEngine.Out[] out = g.step(plan[c], 0.025);
                for (int i = 0; i < 4; i++) {
                    LegKinematics.Solution sol = new LegKinematics(rig.legs().get(i)).solve(out[i].tip(), new V3(0, 1, 0), q[i]);
                    check(sol.reached(), "шаг: цель вне досягаемости, команда " + c + " нога " + i);
                    q[i] = sol.angles();
                    if (c == 0 && t > 200) {
                        lo = Math.min(lo, out[0].tip().x() - g.stand(0).x());
                        hi = Math.max(hi, out[0].tip().x() - g.stand(0).x());
                    }
                }
            }
        check(hi - lo > 3 && hi - lo < 4.5, "шаг вперёд вне 3..4.5: " + (hi - lo));
    }

    static double sweep(LegSpec l, V3 stand, double lift) {
        LegKinematics k = new LegKinematics(l);
        double[] q = zeros(l);
        V3 up = new V3(0, 1, 0);
        if (!k.solve(stand.add(new V3(0, lift, 0)), up, q).reached()) return 0;
        double best = 4;
        for (int d = 0; d < 8; d++) {
            double r = 0;
            while (r < best && k.solve(stand.add(new V3((r + 0.1) * Math.cos(Math.PI * d / 4), lift, (r + 0.1) * Math.sin(Math.PI * d / 4))), up, q).reached()) r += 0.1;
            best = Math.min(best, r);
        }
        return best;
    }

    static Rig posed(Rig rig, double dy, double scale) {
        List<LegSpec> out = new java.util.ArrayList<>();
        for (LegSpec l : rig.legs()) {
            LegKinematics k = new LegKinematics(l);
            V3 d = l.tip().sub(l.hip());
            LegKinematics.Solution s = k.solve(new V3(l.hip().x() + d.x() * scale, l.tip().y() + dy, l.hip().z() + d.z() * scale), new V3(0, 1, 0), zeros(l));
            check(s.reached(), "поза для проверки недостижима: " + dy + " " + scale);
            LegKinematics.Pose p = k.fk(s.angles());
            List<JointSpec> joints = new java.util.ArrayList<>();
            for (int j = 0; j < l.joints().size(); j++) {
                JointSpec o = l.joints().get(j);
                joints.add(new JointSpec(o.order(), p.axes()[j], p.points()[j], s.angles()[j], o.minAngle(), o.maxAngle(), o.maxSpeed()));
            }
            out.add(new LegSpec(l.slot(), l.hip(), joints, p.tip(), l.segments()));
        }
        return new Rig(out, rig.bodySize());
    }

    static void stance(String dir) {
        PresetDef trot = PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/quad_trot.json")).preset();
        Rig real = new Gson().fromJson(read(dir, "cnv16_rig.json"), Rig.class);
        double was = 9;
        for (LegSpec l : real.legs()) was = Math.min(was, sweep(l, l.tip(), 0));
        check(was < 1, "cnv16: поза скана уже удобна, проверка ничего не доказывает: " + was);
        Rig[] rigs = {real, posed(real, 2.5, 1), posed(real, -1, 0.8), posed(real, 1.5, 0.7), RigBuilder.build(load(dir)).rig()};
        for (int r = 0; r < rigs.length; r++) {
            Rig rig = rigs[r];
            List<V3> st = com.yourname.cbcautotarget.walker.core.StanceFinder.find(rig, 2, 2);
            for (int i = 0; i < st.size(); i++) {
                LegSpec l = rig.legs().get(i);
                check(Math.abs(st.get(i).y() - st.get(0).y()) < 1e-9, "стойка: высоты разные, риг " + r);
                check(sweep(l, st.get(i), 0) >= 2.0, "стойка: мал радиус шага " + sweep(l, st.get(i), 0) + ", риг " + r + ", нога " + i);
                check(sweep(l, st.get(i), 1.5) >= 1.5, "стойка: мал радиус в подъёме " + sweep(l, st.get(i), 1.5) + ", риг " + r + ", нога " + i);
                for (double dy : new double[]{-2, 2})
                    check(new LegKinematics(l).solve(st.get(i).add(new V3(0, dy, 0)), new V3(0, 1, 0), zeros(l)).reached(), "стойка: нет хода по вертикали " + dy + ", риг " + r + ", нога " + i);
            }
            for (int i = 0; i < st.size(); i++)
                for (int j = i + 1; j < st.size(); j++)
                    if (rig.legs().get(i).slot().index() == rig.legs().get(j).slot().index() && rig.legs().get(i).slot().side() != rig.legs().get(j).slot().side())
                        check(Math.abs(Math.abs(st.get(i).z()) - Math.abs(st.get(j).z())) < 0.3 && Math.abs(st.get(i).x() - st.get(j).x()) < 0.3, "стойка: пара ног несимметрична, риг " + r);
        }
        GaitEngine g = GaitEngine.of(real, trot, 1, 2);
        List<V3> st = com.yourname.cbcautotarget.walker.core.StanceFinder.find(real, 1.75, 2);
        for (int i = 0; i < 4; i++) check(g.stand(i).sub(st.get(i)).len() < 1e-9, "движок не берёт стойку из подбора");
    }

    static void footSpot(String dir) {
        FootPlan.Pick p;
        java.util.function.IntToDoubleFunction any = c -> 0;
        double[] h = new double[FootPlan.CELLS];
        p = FootPlan.choose(h, 1, 0, 2, 0, 0, any);
        check(p.index() == FootPlan.MID && p.height() == 0, "ровное место сдвинуто: " + p);
        p = FootPlan.choose(h, 1, 0, 2, 1, 0, any);
        check(p.index() % FootPlan.N == FootPlan.N - 1 && p.height() == 0, "шаг вперёд по ровному не дальний: " + p.index());
        for (int k = 0; k < h.length; k++) h[k] = FootPlan.dx(k, 1) > 0.1 ? 1 : 0;
        p = FootPlan.choose(h, 1, 0, 2, 1, 0, any);
        check(p.height() == 1 && FootPlan.dx(p.index(), 1) > 0.1, "доступный верхний уступ не выбран: " + p);
        p = FootPlan.choose(h, 1, 0, 0.5, 1, 0, any);
        check(p.height() == 0 && FootPlan.dx(p.index(), 1) < -0.1, "недоступный уступ выбран: " + p);
        h = new double[FootPlan.CELLS];
        h[FootPlan.MID] = Double.NaN;
        p = FootPlan.choose(h, 1, 0, 2, 0, 0, any);
        check(p.index() != FootPlan.MID && p.height() == 0, "яма в центре не обойдена");
        h = new double[FootPlan.CELLS];
        check(FootPlan.choose(h, 1, 0, 2, 0, 0, c -> c == 3 ? 0 : Double.NaN).index() == 3, "запрещённая точка выбрана");
        check(FootPlan.choose(h, 1, 0, 2, 0, 0, c -> Double.NaN).index() == FootPlan.MID, "без допустимых точек не центр");
        check(FootPlan.choose(h, 1, 0, 2, 0, 0, c -> c == 3 ? 5 : 0).index() == 3, "запас досягаемости не учтён");
        java.util.Arrays.fill(h, Double.NaN);
        p = FootPlan.choose(h, 1, 0, 2, 0, 0, any);
        check(p.index() == FootPlan.MID && Double.isNaN(p.height()), "земли нет нигде");
        for (double slope : new double[]{0.3, -0.3}) {
            h = new double[FootPlan.CELLS];
            for (int k = 0; k < h.length; k++) h[k] = slope * FootPlan.dx(k, 1) + 0.1 * FootPlan.dz(k, 1);
            p = FootPlan.choose(h, 1, Double.NaN, 2, 0, 0, any);
            check(p.rough() < 1e-9 && Math.abs(p.sx() - slope) < 1e-9 && Math.abs(p.sz() - 0.1) < 1e-9, "склон: " + p);
        }
        h = new double[FootPlan.CELLS];
        for (int k = 0; k < h.length; k++) h[k] = 4 * FootPlan.dx(k, 1);
        p = FootPlan.choose(h, 1, Double.NaN, 9, 0, 0, any);
        check(Math.hypot(p.sx(), p.sz()) <= 0.6 + 1e-9, "наклон подошвы не ограничен: " + p);

        com.yourname.cbcautotarget.walker.core.StancePlanner sp = new com.yourname.cbcautotarget.walker.core.StancePlanner(2, 3);
        boolean[] none = new boolean[2], first = {true, false};
        double[] flat = {64, 64}, nan = {Double.NaN, Double.NaN};
        double[] off = null;
        for (int i = 0; i < 80; i++) off = sp.step(true, none, flat, 0.05);
        for (int i = 0; i < 40; i++) off = sp.step(true, first, flat, new double[]{66, Double.NaN}, 0.05);
        check(off[0] > 1.9 && off[1] < 0.01, "подъём над препятствием на пути: " + off[0]);
        for (int i = 0; i < 40; i++) off = sp.step(true, first, flat, nan, 0.05);
        check(Math.abs(off[0]) < 1e-9, "нога не вернулась после препятствия: " + off[0]);

        PresetDef pr = PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/quad_trot.json")).preset();
        List<LegSpec> legs = List.of(synth(Side.LEFT, 1, 3, 3), synth(Side.RIGHT, 1, 3, 3), synth(Side.LEFT, 2, -3, 3), synth(Side.RIGHT, 2, -3, 3));
        GaitEngine base = GaitEngine.of(new Rig(legs, new V3(1, 1, 1)), pr, 1), moved = GaitEngine.of(new Rig(legs, new V3(1, 1, 1)), pr, 1);
        V3 prev = null;
        double apart = 0, jump = 0, dt = 0.025;
        for (int t = 0; t < 400; t++) {
            moved.aim(0, -0.4, 0.3);
            GaitEngine.Out[] a = base.step(new WalkCommand(1, 0, 0), dt), b = moved.step(new WalkCommand(1, 0, 0), dt);
            for (int i = 1; i < 4; i++) check(a[i].tip().sub(b[i].tip()).len() < 1e-12, "чужая нога сдвинута");
            V3 e = a[0].tip().sub(b[0].tip()).across(new V3(0, 1, 0));
            apart = Math.max(apart, e.len());
            check(e.len() < 0.5 + 1e-9, "сдвиг больше заданного: " + e.len());
            if (prev != null) jump = Math.max(jump, e.sub(prev).len());
            prev = e;
        }
        check(apart > 0.3, "сдвиг не применился: " + apart);
        check(jump < 0.2, "рывок цели при сдвиге: " + jump);
    }

    static void fit(String dir) {
        Rig rig = new Gson().fromJson(read(dir, "cnv16_rig.json"), Rig.class);
        GaitEngine g = GaitEngine.of(rig, PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/quad_trot.json")).preset());
        for (int i = 0; i < rig.legs().size(); i++) {
            LegKinematics k = new LegKinematics(rig.legs().get(i));
            double[] q = zeros(rig.legs().get(i));
            for (int deg = -20; deg <= 20; deg += 5)
                for (double off : new double[]{-2, 0, 2}) {
                    V3 up = new V3(Math.sin(Math.toRadians(deg)), Math.cos(Math.toRadians(deg)), 0), t = g.stand(i).add(up.mul(off));
                    LegKinematics.Fit f = k.fit(g.stand(i), 0, off, up, up, q);
                    check(f != null && f.step() == 0 && k.fk(f.solution().angles()).tip().sub(t).len() < 1e-3, "cnv16: цель потеряна, нога " + i + " наклон " + deg + " поправка " + off);
                    LegKinematics.Solution strict = k.solve(t, up, q);
                    if (strict.reached()) check(java.util.Arrays.equals(strict.angles(), f.solution().angles()), "cnv16: достижимая поза изменена");
                }
        }
    }

    static void assist() {
        V3 up = new V3(0, 1, 0), still = new V3(0, 0, 0);
        for (V3 axis : new V3[]{new V3(1, 0, 0), new V3(0, 0, -1)}) {
            V3 tilted = up.rotate(axis, Math.toRadians(20));
            V3 d = com.yourname.cbcautotarget.walker.core.HullAssist.spin(tilted, still, 100, 0.05);
            check(tilted.rotate(d.unit(), 0.05).y() > tilted.y(), "помощь наклоняет корпус не туда");
            check(Math.abs(d.y()) < 1e-9, "помощь крутит по курсу");
            check(Math.abs(com.yourname.cbcautotarget.walker.core.HullAssist.spin(tilted, still, 1, 0.05).len() - 0.05) < 1e-9, "нет ограничения помощи");
        }
        check(com.yourname.cbcautotarget.walker.core.HullAssist.spin(up.rotate(new V3(1, 0, 0), Math.toRadians(4)), still, 4, 0.05).len() == 0, "помощь в мёртвой зоне");
        check(com.yourname.cbcautotarget.walker.core.HullAssist.spin(up.rotate(new V3(1, 0, 0), Math.toRadians(90)), still, 4, 0.05).len() == 0, "помощь перевёрнутому корпусу");
    }

    static void slope() {
        double[] x = {5, -5, 5, -5}, z = {-5, -5, 5, 5};
        double g = Math.tan(Math.toRadians(20));
        double[][] cases = {{3, g, 0, 0}, {1, g, g - 0.15, 0}, {1, 0, 0, 0}, {3, g, 0, 0.08}, {1, g, g - 0.15, -0.08}};
        for (double[] c : cases) {
            double maxStep = c[0], limit = c[1], want = c[2], bias = c[3];
            double[] ground = new double[4];
            for (int i = 0; i < 4; i++) ground[i] = 64 + g * x[i];
            com.yourname.cbcautotarget.walker.core.StancePlanner p = new com.yourname.cbcautotarget.walker.core.StancePlanner(4, maxStep);
            p.follow(x, z, limit);
            double[] off = new double[4];
            double tilt = 0;
            for (int t = 0; t < 1200; t++) {
                tilt = g - (off[0] + off[2] - off[1] - off[3]) / 20 + bias;
                p.level(tilt - p.slopeX(), 0, 0.05);
                off = p.step(false, new boolean[4], ground, 0.05);
            }
            check(Math.abs(p.slopeX() - want) < 1e-6, "цель наклона: " + p.slopeX() + " вместо " + want);
            double reach = (off[0] - off[1]) / 2;
            check(Math.abs(tilt - want) < 0.005 || Math.abs(reach - maxStep) < 1e-6 || limit == 0, "корпус не выровнялся: " + tilt + " вместо " + want);
        }
        V3 up = new V3(0, 1, 0), goal = new V3(-g, 1, 0).unit(), still = new V3(0, 0, 0);
        V3 push = com.yourname.cbcautotarget.walker.core.HullAssist.spin(up, goal, still, 100, 0.05);
        check(push.len() > 0 && up.rotate(push.unit(), 0.05).dot(goal) > up.dot(goal), "помощь не наклоняет по склону");
        check(com.yourname.cbcautotarget.walker.core.HullAssist.spin(goal, goal, still, 100, 0.05).len() == 0, "помощь борется с наклоном по склону");
    }

    static void terrain() {
        com.yourname.cbcautotarget.walker.core.StancePlanner p = new com.yourname.cbcautotarget.walker.core.StancePlanner(4, 1);
        boolean[] none = new boolean[4], first = {true, false, false, false};
        double[] flat = {64, 64, 64, 64}, step = {65, 64, 64, 64};
        double[] off = null;
        for (int i = 0; i < 80; i++) off = p.step(true, none, flat, 0.05);
        for (double o : off) check(o == 0, "ровная земля даёт поправку");
        for (int i = 0; i < 40; i++) off = p.step(true, first, step, 0.05);
        check(off[0] == 1 && off[1] == 0, "перенос на ступеньку: " + off[0]);
        check(!p.stance(0) && p.stance(1), "фазы опоры");
        for (int i = 0; i < 40; i++) off = p.step(true, none, step, 0.05);
        check(Math.abs(off[0] - 0.75) < 1e-9 && Math.abs(off[1] + 0.25) < 1e-9, "выравнивание корпуса: " + off[0] + " " + off[1]);
        double before = off[1];
        off = p.step(true, none, new double[]{64, 66, 64, 64}, 0.05);
        off = p.step(false, none, new double[]{64, 66, 64, 64}, 0.05);
        check(Math.abs(off[1] - before) <= 0.151, "опорная нога дёргается: " + (off[1] - before));
        for (int i = 0; i < 80; i++) p.step(false, none, step, 0.05);
        p.step(true, none, step, 0.05);
        p.step(false, none, step, 0.05);
        check(!p.stance(1), "нет паузы после остановки");
        for (int i = 0; i < 20; i++) p.step(false, none, step, 0.05);
        check(p.stance(1), "опора не вернулась после паузы");
        com.yourname.cbcautotarget.walker.core.StancePlanner h = new com.yourname.cbcautotarget.walker.core.StancePlanner(4, 3);
        for (int i = 0; i < 80; i++) off = h.step(true, none, flat, 0.05);
        for (int i = 0; i < 40; i++) off = h.step(true, none, new double[]{64, 64, 64, 62}, 0.05);
        check(off[3] < -1, "стопа над землёй не опустилась: " + off[3]);
    }

    static void balance(String dir) {
        PresetDef crawl = PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/quad_crawl.json")).preset();
        List<LegSpec> legs = List.of(synth(Side.LEFT, 1, 3, 3), synth(Side.RIGHT, 1, 3, 3), synth(Side.LEFT, 2, -3, 3), synth(Side.RIGHT, 2, -3, 3));
        Rig rig = new Rig(legs, new V3(1, 1, 1));
        double[] worst = new double[2];
        int[] lifts = new int[2];
        for (int mode = 0; mode < 2; mode++) {
            GaitEngine g = GaitEngine.of(rig, crawl, 1);
            g.balance(mode * 2, 0.1, mode * 1.5);
            V3 com = new V3(0, 0, 0);
            for (int i = 0; i < 4; i++) com = com.add(g.stand(i).mul(0.25));
            com = com.add(new V3(0, 3, 0));
            double[][] q = new double[4][];
            for (int i = 0; i < 4; i++) q[i] = zeros(legs.get(i));
            boolean[] ground = {true, true, true, true}, was = new boolean[4];
            worst[mode] = Double.MAX_VALUE;
            for (int t = 0; t < 800; t++) {
                g.sense(com, new V3(0, 1, 0), ground);
                GaitEngine.Out[] out = g.step(new WalkCommand(1, 0, 0), 0.025);
                for (int i = 0; i < 4; i++) {
                    LegKinematics.Fit f = new LegKinematics(legs.get(i)).fit(out[i].tip(), 0, 0, new V3(0, 1, 0), new V3(0, 1, 0), q[i]);
                    check(f != null, "перенос веса: цель вне досягаемости");
                    q[i] = f.solution().angles();
                    if (t > 200 && out[i].swing() && !was[i]) {
                        lifts[mode]++;
                        worst[mode] = Math.min(worst[mode], g.support());
                    }
                    was[i] = out[i].swing();
                }
            }
        }
        check(worst[1] >= 0.1 - 1e-9 && worst[1] > worst[0] + 0.05, "перенос веса не увеличил запас: " + worst[0] + " -> " + worst[1]);
        check(lifts[1] >= 4, "перенос веса заморозил походку: " + lifts[1]);
        System.out.println("balance: запас " + worst[0] + " -> " + worst[1] + ", отрывы " + lifts[0] + " / " + lifts[1]);

        GaitEngine g = GaitEngine.of(rig, crawl, 1);
        g.balance(2, 0.1, 1.5);
        g.sense(null, new V3(0, 1, 0), new boolean[4]);
        int held = 0, expired = 0;
        for (int t = 0; t < 600; t++) {
            GaitEngine.Out[] out = g.step(new WalkCommand(1, 0, 0), 0.025);
            if (g.hold() == 'c') {
                held++;
                for (GaitEngine.Out o : out) check(o.tip().y() - g.stand(0).y() < 0.05, "задержка заморозила ногу в переносе");
            }
            if (g.expired() == 'c') expired++;
        }
        check(held > 0 && expired > 1, "задержка без контакта не отпускает по таймауту: " + held + " " + expired);
    }

    static void belly() {
        com.yourname.cbcautotarget.walker.core.BellyLift b = new com.yourname.cbcautotarget.walker.core.BellyLift(1, 2);
        for (int i = 0; i < 40; i++) check(b.step(5, 0.05) == 0, "подъём на свободном месте");
        double lift = 0;
        for (int i = 0; i < 100; i++) lift = b.step(-1, 0.05);
        check(lift == 2, "подъём не упёрся в предел: " + lift);
        b = new com.yourname.cbcautotarget.walker.core.BellyLift(1, 2);
        double clear = 0.2;
        for (int i = 0; i < 600; i++) clear = 0.2 + b.step(clear, 0.05);
        check(Math.abs(clear - 1) < 0.01, "зазор не вышел на запас: " + clear);
        double held = b.step(clear, 0.05);
        for (int i = 0; i < 100; i++) check(Math.abs(b.step(1, 0.05) - held) < 1e-9, "подъём дрожит при зазоре == запасу");
        for (int i = 0; i < 100; i++) lift = b.step(Double.POSITIVE_INFINITY, 0.05);
        check(lift == 0, "подъём не опустился после лестницы: " + lift);
    }

    static void free(String dir) {
        PresetDef crawl = PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/quad_crawl.json")).preset();
        List<Rig> rigs = new java.util.ArrayList<>();
        for (int n : new int[]{4, 5, 6, 8}) {
            List<LegSpec> legs = new java.util.ArrayList<>();
            int rows = (n + 1) / 2;
            for (int i = 0; i < n; i++) legs.add(synth(i % 2 == 0 ? Side.LEFT : Side.RIGHT, i / 2 + 1, ((rows - 1) / 2.0 - i / 2) * 6, 3));
            rigs.add(new Rig(legs, new V3(1, 1, 1)));
        }
        rigs.add(new com.google.gson.Gson().fromJson(read(dir, "cnv16_rig.json"), Rig.class));
        for (Rig rig : rigs) {
            int n = rig.legs().size();
            com.yourname.cbcautotarget.walker.core.FreeGait g = com.yourname.cbcautotarget.walker.core.FreeGait.of(rig, crawl, 1, 1);
            g.balance(2, 0.1, 1.5);
            V3 com = new V3(0, 3, 0);
            for (int i = 0; i < n; i++) com = com.add(g.stand(i).mul(1.0 / n));
            double[][] q = new double[n][];
            for (int i = 0; i < n; i++) q[i] = zeros(rig.legs().get(i));
            boolean[] ground = new boolean[n];
            java.util.Arrays.fill(ground, true);
            GaitEngine.Out[] last = null;
            V3 lean = new V3(0, 0, 0);
            WalkCommand[] plan = {new WalkCommand(1, 0, 0), new WalkCommand(0, 0, 1), new WalkCommand(-1, 0, 0), WalkCommand.ZERO};
            int[] lifts = new int[n];
            int most = 0;
            for (WalkCommand c : plan) {
                double travel = 0;
                for (int t = 0; t < 800; t++) {
                    g.sense(com, new V3(0, 1, 0), ground);
                    GaitEngine.Out[] out = g.step(c, 0.025);
                    int air = 0, planted = -1;
                    for (int i = 0; i < n; i++) {
                        if (out[i].swing()) air++;
                        if (out[i].swing() && last != null && !last[i].swing()) {
                            lifts[i]++;
                            check(g.support() >= 0.1 - 1e-6, "free: отрыв без запаса " + n + " " + g.support());
                        }
                        if (last != null && !out[i].swing() && !last[i].swing()) planted = i;
                        LegKinematics.Fit f = new LegKinematics(rig.legs().get(i)).fit(out[i].tip(), 0, 0, new V3(0, 1, 0), new V3(0, 1, 0), q[i]);
                        check(f != null, "free: цель вне досягаемости " + n);
                        q[i] = f.solution().angles();
                        check(last == null || out[i].tip().sub(last[i].tip()).len() < 1.5, "free: скачок " + n);
                    }
                    if (planted >= 0) travel -= out[planted].tip().x() - last[planted].tip().x() + g.shift().x() - lean.x();
                    check(n - air >= 3, "free: опор меньше трёх " + n);
                    check(air == 0 || g.support() > 0, "free: центр масс вне опор " + n + " " + g.support());
                    most = Math.max(most, air);
                    last = out;
                    lean = g.shift();
                }
                if (c.vx() != 0) check(travel * c.vx() > 5, "free: корпус не идёт " + n + " " + travel);
            }
            for (int i = 0; i < n; i++) {
                check(lifts[i] >= 3, "free: нога не шагает " + n + " " + i);
                check(!last[i].swing() && last[i].tip().sub(g.stand(i)).len() < 0.5, "free: не вернулась в стойку " + n + " " + i);
            }
            check(n < 6 || most >= n / 2 - 1 && most <= n / 2, "free: одновременных переносов " + n + " " + most);
            java.util.Arrays.fill(ground, false);
            int expired = 0;
            for (int t = 0; t < 400; t++) {
                g.sense(com, new V3(0, 1, 0), ground);
                g.step(new WalkCommand(1, 0, 0), 0.025);
                if (g.expired() == 'c') expired++;
            }
            check(expired > 0, "free: без контакта не отпускает по таймауту " + n);
            System.out.println("free: ног " + n + ", одновременно в воздухе до " + most);
        }
    }

    static final double COM_X = 0.5, COM_Z = 0.3;

    static double[] rest(double[] x, double[] z, double[] len, double touch, double[] centre) {
        for (int h = 0; h < 4; h++) {
            int[] t = new int[3];
            for (int i = 0, k = 0; i < 4; i++) if (i != h) t[k++] = i;
            double[][] m = new double[3][4];
            for (int k = 0; k < 3; k++) m[k] = new double[]{1, x[t[k]], z[t[k]], len[t[k]] + touch};
            for (int c = 0; c < 3; c++) {
                int piv = c;
                for (int r = c + 1; r < 3; r++) if (Math.abs(m[r][c]) > Math.abs(m[piv][c])) piv = r;
                double[] tmp = m[c];
                m[c] = m[piv];
                m[piv] = tmp;
                for (int r = 0; r < 3; r++)
                    if (r != c) {
                        double f = m[r][c] / m[c][c];
                        for (int k = c; k < 4; k++) m[r][k] -= f * m[c][k];
                    }
            }
            double a = m[0][3] / m[0][0], b = m[1][3] / m[1][1], c = m[2][3] / m[2][2];
            double[] foot = new double[4];
            boolean ok = true;
            for (int i = 0; i < 4; i++) {
                foot[i] = a + b * x[i] + c * z[i] - len[i];
                ok &= foot[i] >= touch - 1e-9;
            }
            double d = (z[t[1]] - z[t[2]]) * (x[t[0]] - x[t[2]]) + (x[t[2]] - x[t[1]]) * (z[t[0]] - z[t[2]]);
            double l0 = ((z[t[1]] - z[t[2]]) * (COM_X - x[t[2]]) + (x[t[2]] - x[t[1]]) * (COM_Z - z[t[2]])) / d;
            double l1 = ((z[t[2]] - z[t[0]]) * (COM_X - x[t[2]]) + (x[t[0]] - x[t[2]]) * (COM_Z - z[t[2]])) / d;
            if (ok && l0 >= -1e-9 && l1 >= -1e-9 && 1 - l0 - l1 >= -1e-9) {
                centre[0] = a;
                return foot;
            }
        }
        throw new AssertionError("нет устойчивой опоры");
    }

    static void twist() {
        double[] x = {3, 3, -3, -3}, z = {-2, 2, -2, 2};
        double touch = 0.15, dt = 0.025, worst = 0, sag = 0;
        for (int hover = 0; hover < 4; hover++)
            for (double d : new double[]{0.2, 0.5}) {
                com.yourname.cbcautotarget.walker.core.StancePlanner p = new com.yourname.cbcautotarget.walker.core.StancePlanner(4, 2);
                p.follow(x, z, 0.36);
                double[] base = {5, 5, 5, 5}, ext = new double[4], c0 = new double[1], c1 = new double[1];
                base[hover] -= d;
                double[] foot = rest(x, z, base, touch, c0);
                double high = 0;
                for (double f : foot) high = Math.max(high, f - touch);
                check(Math.abs(high - d) < 1e-9, "стол не качается: " + high);
                for (int t = 0; t < 800; t++) {
                    double[] len = new double[4];
                    for (int i = 0; i < 4; i++) len[i] = base[i] + ext[i];
                    foot = rest(x, z, len, touch, c1);
                    p.twist(foot, ALL, 2, dt);
                    double[] off = p.step(false, new boolean[4], new double[]{Double.NaN, Double.NaN, Double.NaN, Double.NaN}, dt);
                    for (int i = 0; i < 4; i++) ext[i] += (-off[i] - ext[i]) * (1 - Math.exp(-dt / 0.3));
                }
                double gap = 0;
                for (double f : foot) gap = Math.max(gap, Math.abs(f - touch));
                worst = Math.max(worst, gap);
                sag = Math.max(sag, Math.abs(c1[0] - c0[0]));
                check(gap < 0.03, "зависшая нога не села: " + hover + " " + d + " зазор " + gap);
                check(Math.abs(c1[0] - c0[0]) <= d, "корпус просел больше разрыва: " + (c1[0] - c0[0]));
                for (int i = 0; i < 4; i++) check(Math.abs(p.twist(i)) <= 0.4 + 1e-9, "коррекция вышла за предел");
            }
        com.yourname.cbcautotarget.walker.core.StancePlanner p = new com.yourname.cbcautotarget.walker.core.StancePlanner(4, 2);
        p.follow(x, z, 0.36);
        for (int t = 0; t < 400; t++) {
            double[] tilted = new double[4];
            for (int i = 0; i < 4; i++) tilted[i] = touch + 0.05 * x[i] + 0.03 * z[i];
            p.twist(tilted, ALL, 2, dt);
            double[] swing = tilted.clone();
            swing[0] = Double.NaN;
            p.twist(swing, ALL, 2, dt);
        }
        for (int i = 0; i < 4; i++) check(Math.abs(p.twist(i)) < 1e-9, "наклонная земля или нога в переносе сдвинули стойку: " + p.twist(i));
        p.twist(new double[]{0.15, 0.15, 0.15, 0.6}, ALL, 0, dt);
        for (int i = 0; i < 4; i++) check(Math.abs(p.twist(i)) < 1e-9, "gain 0 не выключает: " + p.twist(i));
        System.out.println("twist: остаточный зазор " + worst + ", просадка корпуса " + sag);
    }

    static final boolean[] ALL = {true, true, true, true};

    record Rk1(V3[] feet, V3 com, double bodyMass, double[] legMass, double stride) {}

    static void footing(String dir) {
        Rk1 f = new Gson().fromJson(read(dir, "rk1_rig.json"), Rk1.class);
        com.yourname.cbcautotarget.walker.core.RigProfile p = com.yourname.cbcautotarget.walker.core.RigProfile.of(f.feet(), f.com(), f.bodyMass(), f.legMass(), f.stride());
        check(Math.abs(p.legShare() - 0.65) < 0.02, "доля массы ног: " + p.legShare());
        check(Math.abs(p.margin() - 2.14) < 0.1, "запас на четырёх стопах: " + p.margin());
        for (int i = 0; i < 4; i++) {
            check(Math.abs(p.margin3()[i]) < 0.1, "запас на трёх без ноги " + i + ": " + p.margin3()[i]);
            check(Math.abs(p.need()[i] - 1.2) < 0.1, "сдвиг до центра треугольника без ноги " + i + ": " + p.need()[i]);
        }
        check(p.shift() > 1.6 && p.shift() < 2.0, "оценка weight_shift: " + p.shift());
        check(Math.abs(p.tolerance() - 7.0 / 43 * 5.6 / 2) < 1e-9, "нижняя граница допуска: " + p.tolerance());
        check(p.warns(1.0) && !p.warns(2.0), "предупреждение о weight_shift");
        check(p.floor(0.1) == p.tolerance() && p.floor(1.0) == 1.0 && p.floor(0.3) == p.tolerance(), "нижняя граница запаса: " + p.floor(0.1));
        check(com.yourname.cbcautotarget.walker.core.RigProfile.of(f.feet(), f.com(), 1, new double[]{50, 50, 50, 50}, 12).floor(0.1) <= p.margin() / 2 + 1e-9, "граница запаса выше половины запаса на четырёх стопах");
        check(!com.yourname.cbcautotarget.walker.core.RigProfile.of(java.util.Arrays.copyOf(f.feet(), 3), f.com(), 15, new double[]{7, 7, 7}, 4).warns(0), "три ноги: оценки нет");

        com.yourname.cbcautotarget.walker.core.Anchor spring = new com.yourname.cbcautotarget.walker.core.Anchor(2, false), rigid = new com.yourname.cbcautotarget.walker.core.Anchor(2, true);
        check(spring.hold(0, false, 0) && spring.hold(0, true, 0) && spring.hold(0, false, 0), "один тик без контакта снял якорь");
        check(!spring.hold(0, false, 0), "два тика без контакта не сняли якорь");
        check(spring.hold(0, true, 0), "контакт не вернул якорь");
        check(spring.hold(1, true, 0), "счётчик чужой ноги");
        for (int t = 0; t < 40; t++) check(spring.hold(1, true, 5), "пружинный якорь снят за досягаемостью");
        for (int t = 0; t < 11; t++) check(rigid.hold(0, true, 0.5), "жёсткий якорь снят раньше 12 тиков, тик " + t);
        check(!rigid.hold(0, true, 0.5), "жёсткий якорь не снят за досягаемостью");
        check(rigid.hold(0, true, 0.2), "якорь не вернулся при возврате в досягаемость");
        for (int t = 0; t < 11; t++) rigid.hold(1, true, 0.5);
        check(rigid.hold(1, true, 0.3) && rigid.hold(1, true, 0.5), "счётчик выхода не сбрасывается");

        double[] x = {3, 3, -3, -3}, z = {-2, 2, -2, 2}, none = {Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        com.yourname.cbcautotarget.walker.core.StancePlanner hang = new com.yourname.cbcautotarget.walker.core.StancePlanner(4, 2);
        hang.follow(x, z, 0.36);
        boolean[] air3 = {true, true, true, false};
        double[] before = hang.step(false, new boolean[4], none, 0.025);
        for (int t = 0; t < 200; t++) {
            hang.twist(new double[]{0.15, 0.15, 0.15, 0.6}, air3, 1, 0.025);
            hang.step(false, new boolean[4], none, 0.025);
        }
        check(hang.twist(3) > 0.55 && hang.twist(3) <= 0.8 + 1e-9, "висящая стопа при трёх опорных не опустилась ниже потолка перекоса: " + hang.twist(3));
        for (int i = 0; i < 3; i++) check(hang.twist(i) == 0, "опорная нога сдвинута: " + i);
        double[] after = hang.step(false, new boolean[4], none, 0.025);
        check(Math.abs(after[3] - before[3]) > 0.05 && Math.abs(after[0] - before[0]) < 1e-9, "смещение корпуса или не той ноги");
        com.yourname.cbcautotarget.walker.core.StancePlanner two = new com.yourname.cbcautotarget.walker.core.StancePlanner(4, 2);
        two.follow(x, z, 0.36);
        for (int t = 0; t < 200; t++) two.twist(new double[]{0.15, 0.15, Double.NaN, 0.6}, new boolean[]{true, true, false, false}, 1, 0.025);
        for (int i = 0; i < 4; i++) check(two.twist(i) == 0, "при двух опорных нога опущена: " + i + " " + two.twist(i));
        System.out.println("footing: " + p.text());
    }

    static GaitEngine crawl4(String dir, boolean free) {
        PresetDef crawl = PresetDef.parse(read(dir, "../../src/main/resources/data/cbc_autotarget/walker/presets/quad_crawl.json")).preset();
        Rig rig = new Rig(List.of(synth(Side.LEFT, 1, 3, 3), synth(Side.RIGHT, 1, 3, 3), synth(Side.LEFT, 2, -3, 3), synth(Side.RIGHT, 2, -3, 3)), new V3(1, 1, 1));
        return free ? com.yourname.cbcautotarget.walker.core.FreeGait.of(rig, crawl, 1, 1) : GaitEngine.of(rig, crawl, 1);
    }

    static void contact(String dir) {
        int[] held = new int[2], expired = new int[2];
        double[] wait = {1.5, 0.3};
        for (int mode = 0; mode < 2; mode++) {
            GaitEngine g = crawl4(dir, false);
            g.balance(2, 0.1, 1.5, wait[mode]);
            g.sense(null, new V3(0, 1, 0), new boolean[4]);
            for (int t = 0; t < 1200; t++) {
                g.step(new WalkCommand(1, 0, 0), 0.025);
                if (g.hold() == 'c') held[mode]++;
                if (g.expired() == 'c') expired[mode]++;
            }
            check(expired[mode] > 1, "контакт: таймаут не срабатывает " + mode);
        }
        double each0 = (double) held[0] / expired[0], each1 = (double) held[1] / expired[1];
        check(each1 < each0 * 0.4, "короткий таймаут контакта не сократил ожидание: " + each0 + " -> " + each1);
        check(held[1] < held[0] * 0.6, "общее время ожидания не упало: " + held[0] + " -> " + held[1]);
        System.out.println("contact: ожидание на отрыв " + each0 * 0.025 + " с -> " + each1 * 0.025 + " с, всего " + held[0] + " -> " + held[1] + " тиков");
    }

    static int[] lifts(GaitEngine g, int loose, WalkCommand c, int ticks, boolean[] first) {
        V3 com = new V3(0, 3, 0);
        for (int i = 0; i < 4; i++) com = com.add(g.stand(i).mul(0.25));
        boolean[] ground = {true, true, true, true}, was = new boolean[4];
        if (loose >= 0) ground[loose] = false;
        int[] n = new int[4];
        double[] at = {-1, -1, -1, -1};
        for (int t = 0; t < ticks; t++) {
            g.sense(com, new V3(0, 1, 0), ground);
            GaitEngine.Out[] out = g.step(c, 0.025);
            for (int i = 0; i < 4; i++) {
                if (out[i].swing() && !was[i]) {
                    n[i]++;
                    if (at[i] < 0) at[i] = t * 0.025;
                }
                was[i] = out[i].swing();
            }
        }
        int firstLeg = 0;
        for (int i = 1; i < 4; i++) if (at[i] >= 0 && (at[firstLeg] < 0 || at[i] < at[firstLeg])) firstLeg = i;
        first[0] = firstLeg == loose && at[firstLeg] < 1.2;
        first[1] = firstLeg == 0 && at[0] < 0;
        return n;
    }

    static void loose(String dir) {
        GaitEngine base = crawl4(dir, true);
        base.balance(2, 0.1, 1.5, 0.5);
        double best = Double.MAX_VALUE;
        int early = -1;
        V3 com = new V3(0, 3, 0);
        for (int i = 0; i < 4; i++) com = com.add(base.stand(i).mul(0.25));
        boolean[] ground = {true, true, true, true}, was = new boolean[4];
        for (int t = 0; t < 400 && early < 0; t++) {
            base.sense(com, new V3(0, 1, 0), ground);
            GaitEngine.Out[] out = base.step(new WalkCommand(1, 0, 0), 0.025);
            for (int i = 0; i < 4; i++) if (out[i].swing() && early < 0) early = i;
            if (early >= 0) best = t * 0.025;
        }
        int pick = (early + 2) % 4;
        GaitEngine g = crawl4(dir, true);
        g.balance(2, 0.1, 1.5, 0.5);
        boolean[] first = new boolean[2];
        int[] n = lifts(g, pick, new WalkCommand(1, 0, 0), 120, first);
        check(first[0], "разгруженная нога не шагнула первой в первые 1,2 с: нога " + pick + ", без неё первой шагает " + early + " на " + best);
        GaitEngine still = crawl4(dir, true);
        still.balance(2, 0.1, 1.5, 0.5);
        int[] m = lifts(still, pick, WalkCommand.ZERO, 400, new boolean[2]);
        for (int i = 0; i < 4; i++) check(m[i] == 0, "на месте разгруженная нога топчется: " + i);
        GaitEngine dead = crawl4(dir, true);
        dead.balance(2, 0.1, 1.5, 0.5);
        int[] d = lifts(dead, pick, new WalkCommand(1, 0, 0), 2400, new boolean[2]);
        check(d[pick] <= 5, "нога без контакта лифтится без конца: " + d[pick]);
        GaitEngine tight = crawl4(dir, true);
        tight.balance(2, 0.8, 1.5, 0.5);
                int[] k = lifts(tight, -1, new WalkCommand(1, 0, 0), 400, new boolean[2]);
        check(k[0] + k[1] + k[2] + k[3] > 0, "запас выше INSET: ни одного отрыва за 10 с");
        System.out.println("loose: нога " + pick + " шагнула первой вместо " + early + " (" + n[pick] + " отрыв), на месте шагов нет");
    }

    static void poseRoundTrip(String dir) {
        com.google.gson.Gson gson = new com.google.gson.GsonBuilder().serializeSpecialFloatingPointValues().create();
        Rig rig = RigBuilder.build(load(dir)).rig();
        Rig back = gson.fromJson(gson.toJson(rig), Rig.class);
        check(back.equals(rig), "поза после сериализации изменилась");
        check(rig.fits(back, 0.1), "сохранённая поза не подходит к собственному скану");
        System.out.println("pose: круговая сериализация и fits ok");
    }
}
