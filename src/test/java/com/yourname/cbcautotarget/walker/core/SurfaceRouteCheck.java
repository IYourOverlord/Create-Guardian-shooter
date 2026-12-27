package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.List;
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
            route.plan(new V3(0.5, 2.5, 0.5), new V3(0, 1, 0), List.of(), 100);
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
        assert !r.reason().isEmpty() && r.path().get(r.path().size() - 1).equals(new SurfaceRoute.Node(20, 0, 0, 2)) : "nearest to an unreachable goal " + r.path();

        r = plan(floor, 10, 20, 0, 0);
        assert r.path().get(r.path().size() - 1).x() == 10 && r.reason().contains("незагруж") : "unloaded goal " + r.reason();

        double[] edge = {10};
        r = new SurfaceRoute((x, y, z) -> x > edge[0] ? SurfaceRoute.UNKNOWN : y < 0 ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 2.5, 1, 2, 2);
        r.goal(20, 0, 0);
        for (int i = 0; i < 1000; i++) {
            if (i == 500) edge[0] = 100;
            r.plan(new V3(0.5, 2.5, 0.5), new V3(0, 1, 0), List.of(), 100);
        }
        assert r.reason().isEmpty() && r.path().get(r.path().size() - 1).x() >= 19 : "route was not extended after loading " + r.reason();

        r = new SurfaceRoute((x, y, z) -> y == -1 && x > 8 && x < 12 && Math.abs(z) < 8 ? SurfaceRoute.AVOID : y < 0 ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 2.5, 1, 2, 2);
        r.goal(20, 0, 0);
        for (int i = 0; i < 1000 && r.path().isEmpty(); i++) r.plan(new V3(0.5, 2.5, 0.5), new V3(0, 1, 0), List.of(), 100);
        assert !r.path().isEmpty() && r.path().stream().noneMatch(n -> n.x() > 8 && n.x() < 12 && Math.abs(n.z()) < 8) : "stepped on an avoided surface " + r.path();
        r = plan(p -> floor.test(p) || p.x() > 10 && p.x() < 11 && p.y() < 30, 10, 9, 0, 0);
        assert r.path().stream().allMatch(n -> n.x() <= 10) : "route left the loaded area";

        Predicate<V3> low = p -> p.y() < 0 || p.x() > 10 && p.x() < 16 && p.y() < 4 && Math.abs(p.z()) < 9;
        r = tall(low, 24, 0, 0);
        assert !r.path().isEmpty() && r.path().stream().allMatch(n -> n.face() == 2 && n.y() == 0) : "climbed a ledge below standing height " + r.reason();

        Predicate<V3> mound = p -> p.y() < 0 || p.y() < Math.min(4, 6 - Math.max(Math.abs(Math.floor(p.x()) - 12), Math.abs(Math.floor(p.z()))));
        r = tall(mound, 26, 0, 0);
        assert r.path().stream().anyMatch(n -> n.y() == 4) && r.path().stream().allMatch(n -> Math.abs(n.z()) <= 2) : "went around a mound " + r.reason() + r.path();
        r = tall(mound, 12, 4, 0);
        assert !r.path().isEmpty() : "mound top " + r.reason();

        r = tall(floor, 20, 0, 0);
        for (int stall = 0; stall < 8; stall++) {
            for (int i = 0; i < 1000 && r.path().isEmpty(); i++) r.plan(new V3(0, 5.72, 0), new V3(0, 1, 0), List.of(), 100);
            assert !r.path().isEmpty() : "walled in by its own bans after " + stall + " stalls, " + r.reason();
            r.command(new V3(0, 5.72, 0), new Quaterniond(), false);
            r.command(new V3(0, 5.72, 0), new Quaterniond(), true);
        }

        Predicate<V3> perch = p -> p.y() < 0 || p.x() > 10 && p.y() < 40 || p.x() > 7 && p.y() > 9 && p.y() < 10 && Math.abs(p.z() - 0.5) < 2;
        r = tall(perch, 7, 10, 0);
        assert !r.path().isEmpty() && !r.reason().isEmpty() : "no way towards a small platform " + r.reason();
        SurfaceRoute.Node end = r.path().get(r.path().size() - 1);
        assert end.face() == 1 && Math.abs(end.y() - 10) < 8 : "stopped far from the platform " + end;

        r = route(floor, 1000);
        for (int i = 0; i < 200; i++) {
            r.goal(200 + i / 5 % 2 * 4, 0, 0);
            r.plan(new V3(0.5, 2.5, 0.5), new V3(0, 1, 0), List.of(), 10);
        }
        assert !r.path().isEmpty() : "a moving goal never got a route";
        r.goal(200, 0, 30);
        for (int i = 0; i < 1000; i++) r.plan(new V3(0.5, 2.5, 0.5), new V3(0, 1, 0), List.of(), 10);
        SurfaceRoute.Node last = r.path().get(r.path().size() - 1);
        assert Math.abs(last.x() - 200) <= 1 && Math.abs(last.z() - 30) <= 1 : "the last goal was lost " + last;

        for (int height : new int[]{5, 8}) {
            r = new SurfaceRoute((x, y, z) -> x >= 8 && x < 13 && y >= 0 && y < height && Math.abs(z) <= 2 ? SurfaceRoute.AVOID : y < 0 ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
            r.goal(24, 0, 0);
            for (int i = 0; i < 1000 && r.path().isEmpty(); i++) r.plan(new V3(0, 5.72, 0), new V3(0, 1, 0), List.of(), 100);
            assert r.path().get(r.path().size() - 1).x() >= 23 : "no way around leaves " + r.reason();
            assert r.path().stream().noneMatch(p -> p.x() >= 6 && p.x() < 15 && Math.abs(p.z()) <= 4) : "hull brushes leaves " + r.path();
        }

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
        Predicate<V3> roof = p -> p.y() < 0 || p.x() > 10 && p.y() < 14;
        for (double every : new double[]{1.5, 4, 7}) chase(roof, every);
        for (double up : new double[]{0.9, 0.7, 0.5}) {
            replanOnEdge(roof, up, 30, 14, 0);
            replanOnEdge(roof, up, -10, 0, 0);
        }
        straightLine(floor, 20, 8);
        shelf();
        awayFromEdge();
        clearOfPlatform();
        shelfBehindWall();
        sidestep(wall);
        turnBack(wall);
        detour();
        partition(0);
        partition(12);
        System.out.println("SurfaceRouteCheck ok");
    }

    private static void straightLine(Predicate<V3> solid, int x, int z) {
        WalkGait g = WalkGaitCheck.tall(WalkGaitCheck.rk2());
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> b < 0 ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        route.goal(x, 0, z);
        double walked = 0;
        for (int i = 0; i < 300 / DT && (i < 2 || !route.arrived()); i++) {
            V3 was = g.origin();
            route.plan(was, g.up(), g.supports(), 100);
            g.step(route.command(g.origin(), g.rot(), !g.stop().isEmpty()), DT, ground, (at, frame) -> true);
            walked += g.origin().sub(was).len();
        }
        assert route.arrived() && walked < Math.hypot(x, z) * 1.1 : "detour " + walked;
    }

    private static void sidestep(Predicate<V3> solid) {
        WalkGait g = WalkGaitCheck.tall(WalkGaitCheck.rk2());
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        double turned = 0;
        for (int z : new int[]{0, 16}) {
            route.goal(10, 22, z);
            turned = 0;
            for (int i = 0; i < 300 / DT && (i < 80 || !route.arrived()); i++) {
                route.plan(g.origin(), g.up(), g.supports(), 100);
                Quaterniond was = g.rot();
                g.step(route.command(g.origin(), was, !g.stop().isEmpty()), DT, ground, (at, frame) -> true);
                Quaterniond d = g.rot().mul(was.conjugate(new Quaterniond()), new Quaterniond());
                V3 up = g.up();
                turned += Math.abs(2 * (d.x * up.x() + d.y * up.y() + d.z * up.z()));
            }
        }
        assert route.arrived() && turned < 0.35 : "turned instead of sidestepping on a wall " + turned;
    }

    private static void turnBack(Predicate<V3> solid) {
        WalkGait g = WalkGaitCheck.tall(WalkGaitCheck.rk2());
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        for (int y : new int[]{22, 8}) {
            route.goal(10, y, 0);
            for (int i = 0; i < 300 / DT && (i < 80 || !route.arrived()); i++) {
                route.plan(g.origin(), g.up(), g.supports(), 100);
                g.step(route.command(g.origin(), g.rot(), !g.stop().isEmpty()), DT, ground, (at, frame) -> true);
            }
        }
        V3 face = WalkGait.rotate(g.rot(), new V3(1, 0, 0));
        assert route.arrived() && face.y() < -0.8 : "walked backwards down a wall " + face + g.origin() + " " + route.status();
    }

    private static void awayFromEdge() {
        Predicate<V3> solid = p -> p.y() < 0 || p.x() > 10 && p.y() < 60 && p.z() < 12;
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        route.goal(10, 50, -2);
        for (int i = 0; i < 1000 && route.path().isEmpty() && route.reason().isEmpty(); i++)
            route.plan(new V3(-14.5, 5.72, 12.5), new V3(0, 1, 0), List.of(), 100);
        assert route.reason().isEmpty() : "edge " + route.reason();
        for (SurfaceRoute.Node n : route.path()) assert n.face() != 1 || n.y() < 4 || n.z() <= 7 : "hugged the wall edge " + n;
    }

    private static void clearOfPlatform() {
        Predicate<V3> solid = p -> p.y() < 63 || p.x() > -37 && p.y() < (p.z() > 46 ? 125 : 85)
                || p.x() > -38 && p.z() > 42 && p.z() < 43 && p.y() < 120
                || p.x() > -56 && p.x() < -37 && p.y() > 76 && p.y() < 77 && p.z() > 10 && p.z() < 41;
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 6.7169, 1, 3, 2);
        route.goal(-51, 77, 25);
        for (int i = 0; i < 1000 && route.path().isEmpty() && route.reason().isEmpty(); i++)
            route.plan(new V3(-47.6234, 69.7169, 40.388), new V3(0, 1, 0), List.of(), 100);
        assert route.reason().isEmpty() && route.path().get(route.path().size() - 1).y() == 77 : "no way onto the platform " + route.reason();
        for (SurfaceRoute.Node n : route.path()) assert n.face() != 1 || n.y() < 72 || n.y() > 76 || n.z() >= 45 : "brushed the platform " + n;
    }

    private static void shelfBehindWall() {
        Predicate<V3> solid = p -> p.y() < 0 || p.x() > 10 && p.x() < 11 && p.y() < 20 || p.x() > 11 && p.y() > 2 && p.y() < 3;
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 6.7169, 1, 3, 2);
        route.goal(9, 0, 0);
        for (int i = 0; i < 1000 && route.path().isEmpty() && route.reason().isEmpty(); i++)
            route.plan(new V3(0.5, 6.7169, 0.5), new V3(0, 1, 0), List.of(), 100);
        assert !route.path().isEmpty() && route.reason().isEmpty() : "a shelf behind the wall blocked its foot " + route.reason();
    }

    private static void detour() {
        Predicate<V3> solid = p -> p.y() < 0 || p.x() > 14 && p.x() < 16 && p.z() > -8 && p.z() < 3 && p.y() < 10;
        WalkGait g = WalkGaitCheck.tall(WalkGaitCheck.rk2());
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        route.goal(46, 0, 0);
        double turned = 0;
        for (int i = 0; i < 300 / DT && (i < 80 || !route.arrived()); i++) {
            route.plan(g.origin(), g.up(), g.supports(), 100);
            Quaterniond was = g.rot();
            WalkCommand cmd = route.command(g.origin(), was, !g.stop().isEmpty());
            assert cmd.omega() == 0 || cmd.vx() != 0 || cmd.vz() != 0 : "turned in place on a detour " + g.origin();
            g.step(cmd, DT, ground, (at, frame) -> true);
            turned += Math.abs(2 * g.rot().mul(was.conjugate(new Quaterniond()), new Quaterniond()).y);
        }
        assert route.arrived() && turned < 0.7 : "turned on a detour " + turned;
    }

    private static void shelf() {
        Predicate<V3> solid = p -> p.y() < 0 || p.x() > 10 && p.y() < 30 || p.x() > 1 && p.x() <= 10 && p.y() > 13 && p.y() < 14 && p.z() > 4;
        WalkGait g = WalkGaitCheck.tall(WalkGaitCheck.rk2());
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        route.goal(5, 14, 16);
        for (int i = 0; i < 300 / DT; i++) {
            route.plan(g.origin(), g.up(), g.supports(), 100);
            g.step(route.command(g.origin(), g.rot(), !g.stop().isEmpty()), DT, ground, (at, frame) -> true);
            assert g.up().y() > -0.6 : "upside down under the shelf " + g.origin();
            assert !route.arrived() || g.origin().y() > 14 : "arrived below the shelf " + g.origin();
        }
    }

    private static void partition(int goalY) {
        Predicate<V3> solid = p -> p.y() < 0 || p.x() > 10 && p.y() < 30 || p.x() > 7 && p.x() <= 10 && p.z() > 12 && p.z() < 13 && p.y() < 10;
        WalkGait g = WalkGaitCheck.tall(WalkGaitCheck.rk2());
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        route.goal(9, goalY, 30);
        WalkGait.Room room = (at, frame) -> {
            for (double x = -3; x <= 3; x += 1)
                for (double y = -2.5; y <= 1; y += 0.5)
                    for (double z = -3; z <= 3; z += 1)
                        if (solid.test(at.add(WalkGait.rotate(frame, new V3(x, y, z))))) return false;
            return true;
        };
        for (int i = 0; i < 400 / DT && (i < 2 || !route.arrived()); i++) {
            route.plan(g.origin(), g.up(), g.supports(), 100);
            g.step(route.command(g.origin(), g.rot(), !g.stop().isEmpty()), DT, ground, room);
        }
        assert route.arrived() && g.origin().z() > 20 : "partition " + goalY + g.origin() + " " + route.status();
    }

    private static void chase(Predicate<V3> solid, double every) {
        int[][] trail = {{4, 0, 0}, {10, 5, 0}, {10, 10, 0}, {13, 14, 0}, {18, 14, 0}, {24, 14, 0}, {30, 14, 4}, {30, 14, 0}};
        WalkGait g = WalkGaitCheck.tall(WalkGaitCheck.rk2());
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        for (int i = 0; i < 400 / DT; i++) {
            int[] to = trail[Math.min(trail.length - 1, (int) (i * DT / every))];
            route.goal(to[0], to[1], to[2]);
            if (i % 2 == 0) route.plan(g.origin(), g.up(), g.supports(), 100);
            g.step(route.command(g.origin(), g.rot(), !g.stop().isEmpty()), DT, ground, (at, frame) -> true);
            if (i * DT > every * trail.length && route.arrived()) break;
        }
        assert route.arrived() && g.up().y() > 0.99 && g.origin().y() > 14 : "chase " + every + g.origin() + g.up() + " " + route.status() + " " + g.stop();
    }

    private static void replanOnEdge(Predicate<V3> solid, double upY, int x, int y, int z) {
        SurfaceRoute.Cells cells = (a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE;
        WalkGait g = WalkGaitCheck.tall(WalkGaitCheck.rk2());
        WalkGait.Ground ground = WalkGaitCheck.march(solid);
        SurfaceRoute route = new SurfaceRoute(cells, g.origin().y(), 1, 3, 2);
        route.goal(30, 14, 0);
        boolean replaced = false;
        for (int i = 0; i < 400 / DT && !(replaced && route.arrived()); i++) {
            if (!replaced && g.origin().y() > 14 && Math.abs(g.up().y() - upY) < 0.05) {
                for (int k = 0; k < 5 / DT; k++) g.step(WalkCommand.ZERO, DT, ground, (at, frame) -> true);
                route = new SurfaceRoute(cells, 5.7207, 1, 3, 2);
                route.goal(x, y, z);
                replaced = true;
            }
            route.plan(g.origin(), g.up(), g.supports(), 100);
            g.step(route.command(g.origin(), g.rot(), !g.stop().isEmpty()), DT, ground, (at, frame) -> true);
        }
        assert replaced && route.arrived() && g.up().y() > 0.99 : "hung on the edge " + upY + " to " + x + " " + replaced + g.origin() + g.up() + " " + route.status() + " " + g.stop();
    }

    private static SurfaceRoute tall(Predicate<V3> solid, int x, int y, int z) {
        SurfaceRoute route = new SurfaceRoute((a, b, c) -> solid.test(new V3(a + 0.5, b + 0.5, c + 0.5)) ? SurfaceRoute.SOLID : SurfaceRoute.FREE, 5.72, 1, 3, 2);
        route.goal(x, y, z);
        for (int i = 0; i < 1000 && route.path().isEmpty() && route.reason().isEmpty(); i++) route.plan(new V3(0, 5.72, 0), new V3(0, 1, 0), List.of(), 100);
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
                route.plan(g.origin(), g.up(), g.supports(), 100);
                Quaterniond rot = g.rot();
                g.step(route.command(g.origin(), rot, !g.stop().isEmpty()), DT, ground, (at, frame) -> true);
            }
            assert route.arrived() : "did not arrive at " + x + " " + y + " " + z + (tall ? " tall " : " ") + g.origin() + g.up() + " " + route.status() + " " + g.stop();
        }
    }
}
