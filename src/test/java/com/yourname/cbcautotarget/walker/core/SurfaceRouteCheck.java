package com.yourname.cbcautotarget.walker.core;

import java.util.function.Predicate;
import org.joml.Quaterniond;

public class SurfaceRouteCheck {
    private static final double DT = 0.025;

    private static SurfaceRoute route(Predicate<V3> solid, double loaded) {
        return new SurfaceRoute((x, y, z) -> x > loaded ? SurfaceRoute.UNKNOWN
                : solid.test(new V3(x + 0.5, y + 0.5, z + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 2.5, 1, 2, 2);
    }

    private static SurfaceRoute plan(Predicate<V3> solid, double loaded, int x, int y, int z) {
        SurfaceRoute route = route(solid, loaded);
        route.goal(x, y, z);
        for (int i = 0; i < 1000 && route.path().isEmpty() && route.reason().isEmpty(); i++)
            route.plan(new V3(0.5, 2.5, 0.5), new V3(0, 1, 0), 100);
        return route;
    }

    public static void main(String[] args) {
        Predicate<V3> floor = p -> p.y() < 0;
        SurfaceRoute r = plan(floor, 100, 20, 0, 0);
        assert !r.path().isEmpty() : "flat " + r.reason();

        Predicate<V3> pit = p -> p.y() < -12 || p.y() < 0 && !(p.x() > 8 && p.x() < 12 && Math.abs(p.z()) < 8);
        r = plan(pit, 100, 20, 0, 0);
        assert !r.path().isEmpty() : "pit " + r.reason();
        for (SurfaceRoute.Node n : r.path()) assert n.face() == 2 && n.y() == 0 && !(n.x() >= 8 && n.x() <= 11 && Math.abs(n.z() + 0.5) < 8) : "walked into the pit " + n;

        Predicate<V3> gap = p -> p.y() < 0 || p.x() > 10 && p.x() < 11 && p.y() < 30 && Math.abs(p.z() - 0.5) > 0.5 && Math.abs(p.z() - 0.5) < 30;
        r = plan(gap, 100, 20, 0, 0);
        for (SurfaceRoute.Node n : r.path()) assert n.x() != 10 || Math.abs(n.z()) >= 29 : "squeezed through a one block gap " + n;

        Predicate<V3> door = p -> p.y() < 0 || p.x() > 10 && p.x() < 11 && p.y() < 30 && Math.abs(p.z() - 0.5) > 1.5 && Math.abs(p.z() - 0.5) < 30;
        r = plan(door, 100, 20, 0, 0);
        assert r.path().stream().anyMatch(n -> n.x() == 10 && n.z() == 0 && n.y() == 0) : "narrow passage " + r.reason();

        Predicate<V3> behind = p -> p.y() < 0 || p.x() > 10 && p.x() < 11 && p.y() < 4 && Math.abs(p.z()) < 6;
        r = plan(behind, 100, 20, 0, 0);
        assert !r.path().isEmpty() && r.path().stream().allMatch(n -> n.y() == 0) : "goal behind a wall " + r.reason();

        Predicate<V3> wall = p -> p.y() < 0 || p.x() > 10;
        r = plan(wall, 100, 10, 8, 0);
        assert !r.path().isEmpty() && r.path().get(r.path().size() - 1).face() == 1 : "goal on a wall " + r.reason();

        r = plan(floor, 100, 20, 30, 0);
        assert r.path().isEmpty() && !r.reason().isEmpty() : "unreachable goal";

        r = plan(floor, 10, 20, 0, 0);
        assert r.path().isEmpty() && r.reason().contains("незагруж") : "unloaded goal " + r.reason();
        r = plan(p -> floor.test(p) || p.x() > 10 && p.x() < 11 && p.y() < 30, 10, 9, 0, 0);
        assert r.path().stream().allMatch(n -> n.x() <= 10) : "route left the loaded area";

        Predicate<V3> low = p -> p.y() < 0 || p.x() > 10 && p.x() < 16 && p.y() < 4 && Math.abs(p.z()) < 9;
        r = tall(low, 24, 0, 0);
        assert !r.path().isEmpty() && r.path().stream().allMatch(n -> n.face() == 2 && n.y() == 0) : "climbed a ledge below standing height " + r.reason();

        WalkGaitCheck.rig();
        walk(floor, false, 12, 0, 9);
        walk(floor, false, -15, 0, 0);
        walk(behind, false, 22, 0, 0);
        walk(wall, false, 10, 12, 0, -10, 0, 0);
        walk(p -> p.y() < 0 || p.x() > 10 && p.y() < 10, false, 25, 10, 4);
        walk(floor, true, -20, 0, 14);
        walk(wall, true, 10, 14, 0, -10, 0, 0);
        walk(p -> p.y() < 0 || p.x() > 10 && p.y() < 14, true, 30, 14, 0);
        walk(low, true, 26, 0, 0);
        System.out.println("SurfaceRouteCheck ok");
    }

    private static SurfaceRoute tall(Predicate<V3> solid, int x, int y, int z) {
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        route.goal(x, y, z);
        for (int i = 0; i < 1000 && route.path().isEmpty() && route.reason().isEmpty(); i++) route.plan(new V3(0, 5.72, 0), new V3(0, 1, 0), 100);
        return route;
    }

    private static void walk(Predicate<V3> solid, boolean tall, int... goals) {
        WalkGait g = tall ? WalkGaitCheck.tall(WalkGaitCheck.rk2()) : WalkGaitCheck.fresh(2);
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE,
                g.origin().y(), 1, tall ? 3 : 2, 2);
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        for (int leg = 0; leg < goals.length; leg += 3) {
            int x = goals[leg], y = goals[leg + 1], z = goals[leg + 2];
            route.goal(x, y, z);
            for (int i = 0; i < 300 / DT && (i < 2 || !route.arrived()); i++) {
                route.plan(g.origin(), g.up(), 100);
                Quaterniond rot = g.rot();
                g.step(route.command(g.origin(), rot, !g.stop().isEmpty()), DT, ground, (at, frame) -> true);
            }
            assert route.arrived() : "did not arrive at " + x + " " + y + " " + z + (tall ? " tall " : " ") + g.origin() + g.up() + " " + route.status() + " " + g.stop();
        }
    }
}
