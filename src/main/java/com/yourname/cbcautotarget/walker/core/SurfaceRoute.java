package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;

public final class SurfaceRoute {
    public static final int FREE = 0, SOLID = 1, UNKNOWN = 2, AVOID = 3;

    public interface Cells {
        int at(int x, int y, int z);
    }

    public record Node(int x, int y, int z, int face) {
        public V3 normal() {
            int[] n = FACES[face];
            return new V3(n[0], n[1], n[2]);
        }

        public V3 surface() {
            return new V3(x + 0.5, y + 0.5, z + 0.5).sub(normal().mul(0.5));
        }

        private Node move(int[] d, int k, int to) {
            return new Node(x + d[0] * k, y + d[1] * k, z + d[2] * k, to);
        }
    }

    private record Open(Node node, double f) {}

    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int CEILING = 3;
    private static final int LIMIT = 30000;
    private static final int STALL = 12000;
    private static final double CORNER = 4;
    private static final double KEEP = 0.8;
    private static final double GREED = 1.5;
    private static final double PASSED = 1.5;
    private static final double LOST = 10;
    private static final double TURN_ONLY = 0.35;
    private static final double SQUARE = 0.08;
    private static final double LEVEL = 0.9;
    private static final int LOOK = 4;
    private static final int SIGHT = 12;
    private static final int FAR = 24;
    private static final double SIDE = Math.toRadians(60);
    private static final double BEHIND = Math.toRadians(120);
    private static final double AHEAD = 0.25;
    private static final int MOVED = 2;
    private static final int CHECK = 20;
    private static final int RETRY = 100;
    private static final double CROWDED = 4;
    private static final double BESIDE = 8;
    private static final double CLOSE = 2.5;
    private static final double NEARBY = 1.5;
    private static final int BERTH = 2;
    private static final double STILL = 0.3;
    private static final int PATIENCE = 200;
    private static final int STUCK_TRIES = 12;
    private static final int LEDGE = Integer.MIN_VALUE;
    private static final int BARRIER = LEDGE + 1;

    private final Cells cells;
    private final double stand;
    private final int half, reach, step, tall;
    private final Map<Node, Integer> seen = new HashMap<>();
    private final Map<Node, Boolean> valid = new HashMap<>();
    private final Map<Node, Double> cost = new HashMap<>();
    private final Map<Node, Node> parent = new HashMap<>();
    private final List<V3> blocked = new ArrayList<>();
    private final Map<Node, Double> tight = new HashMap<>();
    private final Set<Node> previous = new HashSet<>();
    private final PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.f(), b.f()));
    private int[] goal, next;
    private List<Node> path = List.of();
    private String reason = "";
    private boolean searching, arrived, waiting, gaveUp, stale, beyond, about;
    private int at, ticks, expanded, tries, idle, improved;
    private Node best;
    private double near;
    private V3 rested, faced;

    public SurfaceRoute(Cells cells, double stand, int half, int reach, int maxStep) {
        this.cells = cells;
        this.stand = stand;
        this.half = half;
        this.reach = reach;
        this.step = maxStep;
        this.tall = Math.max(maxStep + 1, (int) Math.ceil(stand));
    }

    public String shape() {
        return "stand=" + stand + " half=" + half + " reach=" + reach + " step=" + step + " beside=" + BESIDE;
    }

    public String terrain() {
        StringBuilder out = new StringBuilder();
        seen.forEach((n, v) -> {
            if (v == FREE || v.equals(seen.get(new Node(n.x, n.y, n.z - 1, 0)))) return;
            int z = n.z;
            while (v.equals(seen.get(new Node(n.x, n.y, z + 1, 0)))) z++;
            out.append(n.x).append(',').append(n.y).append(',').append(n.z).append(',').append(z).append(',').append(v).append(';');
        });
        return out.toString();
    }

    public List<Node> path() {
        return path;
    }

    public boolean arrived() {
        return arrived;
    }

    public String reason() {
        return reason;
    }

    public String status() {
        return !reason.isEmpty() ? "маршрут: " + reason : arrived ? "маршрут: точка достигнута" : searching ? "маршрут: поиск" : "ходьба по маршруту";
    }

    public void goal(int x, int y, int z) {
        int[] last = next != null ? next : goal;
        if (last != null && Math.max(Math.abs(x - last[0]), Math.max(Math.abs(y - last[1]), Math.abs(z - last[2]))) <= MOVED) return;
        next = new int[]{x, y, z};
        if (!searching) retarget();
    }

    private void retarget() {
        goal = next;
        next = null;
        tries = 0;
        ticks = 0;
        gaveUp = false;
        reason = "";
        arrived = false;
        stale = true;
    }

    private void drop() {
        previous.clear();
        previous.addAll(path);
        path = List.of();
        searching = false;
        arrived = false;
    }

    public void plan(V3 origin, V3 up, List<WalkGait.Hit> feet, int budget) {
        if (next != null && !searching) retarget();
        if (goal == null || gaveUp) return;
        ticks++;
        if (searching) search(budget);
        else if (path.isEmpty() || stale || beyond && ticks >= RETRY) {
            if (reason.isEmpty() || ticks >= RETRY) start(origin, up, feet);
        } else if (ticks % CHECK == 0) {
            seen.clear();
            valid.clear();
            for (int i = at + 1; i < Math.min(path.size(), at + 2 * LOOK); i++)
                if (!valid(path.get(i))) {
                    drop();
                    return;
                }
        }
    }

    private void start(V3 origin, V3 up, List<WalkGait.Hit> feet) {
        ticks = 0;
        seen.clear();
        tight.clear();
        valid.clear();
        cost.clear();
        parent.clear();
        open.clear();
        if (!path.isEmpty()) {
            previous.clear();
            previous.addAll(path);
        }
        expanded = 0;
        improved = 0;
        near = Double.MAX_VALUE;
        beyond = cell(goal[0], goal[1], goal[2]) == UNKNOWN;
        boolean level = up.dot(new Node(0, 0, 0, cardinal(up)).normal()) >= LEVEL;
        if (level) seed(nearest(origin.sub(up.mul(stand)), cardinal(up)));
        if (open.isEmpty()) for (WalkGait.Hit foot : feet) {
            V3 p = foot.at().add(foot.normal().mul(0.5));
            seed(new Node((int) Math.floor(p.x()), (int) Math.floor(p.y()), (int) Math.floor(p.z()), cardinal(foot.normal())));
        }
        if (open.isEmpty()) seed(nearest(origin.sub(up.mul(stand)), cardinal(up)));
        if (open.isEmpty()) {
            fail("нет опоры под машиной");
            return;
        }
        searching = true;
    }

    private void seed(Node node) {
        if (node == null || !stands(node)) return;
        cost.put(node, 0.0);
        open.add(new Open(node, 0));
    }

    private void fail(String why) {
        reason = why;
        path = List.of();
        stale = false;
        searching = false;
        ticks = 0;
    }

    private Node nearest(V3 point, int face) {
        int[] n = FACES[face];
        int x = (int) Math.floor(point.x() + n[0] * 0.5), y = (int) Math.floor(point.y() + n[1] * 0.5), z = (int) Math.floor(point.z() + n[2] * 0.5);
        Node best = null;
        double least = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++) {
                    Node node = new Node(x + dx, y + dy, z + dz, face);
                    double d = node.surface().sub(point).len();
                    if (d < least && stands(node)) {
                        best = node;
                        least = d;
                    }
                }
        return best;
    }

    private void search(int budget) {
        while (budget > 0 && !open.isEmpty() && expanded < LIMIT && expanded - improved < STALL) {
            Node node = open.poll().node();
            double left = Math.sqrt(Math.pow(node.x - goal[0], 2) + Math.pow(node.y - goal[1], 2) + Math.pow(node.z - goal[2], 2));
            if (left < near) {
                near = left;
                best = node;
                improved = expanded;
            }
            if (Math.max(Math.abs(node.x - goal[0]), Math.max(Math.abs(node.y - goal[1]), Math.abs(node.z - goal[2]))) <= 1) {
                follow(node, "");
                return;
            }
            budget--;
            expanded++;
            expand(node);
        }
        if (open.isEmpty() || expanded >= LIMIT || expanded - improved >= STALL) {
            if (!blocked.isEmpty() && reason.isEmpty()) {
                blocked.clear();
                searching = false;
                return;
            }
            follow(best, beyond ? "точка в незагруженной области, путь к краю" : "цель недоступна, путь до ближайшего места");
        }
    }

    private void follow(Node end, String why) {
        List<Node> out = new ArrayList<>();
        for (Node n = end; n != null; n = parent.get(n)) out.add(0, n);
        path = out;
        at = 0;
        searching = false;
        stale = false;
        reason = why;
        ticks = 0;
    }

    private void expand(Node c) {
        int[] n = FACES[c.face];
        for (int t = 0; t < 6; t++) {
            if (t / 2 == c.face / 2) continue;
            int[] d = FACES[t];
            Node ahead = c.move(d, 1, c.face);
            if (wall(ahead, n)) offer(c, new Node(c.x, c.y, c.z, t ^ 1), 1 + CORNER);
            else if (free(ahead)) {
                int k = 0;
                while (k <= step && !solid(ahead.move(n, -k - 1, c.face))) k++;
                if (k <= step) offer(c, ahead.move(n, -k, c.face), 1 + k);
                else if (clear(ahead, n, -tall, -1)) offer(c, ahead.move(n, -1, t), 1 + CORNER);
            } else
                for (int k = 1; k <= step; k++) {
                    Node over = ahead.move(n, k, c.face);
                    if (!free(c.move(n, k, c.face))) break;
                    if (stands(over)) {
                        offer(c, over, 1 + k);
                        break;
                    }
                }
            for (int s = t + 1; s < 6; s++) {
                if (s / 2 == c.face / 2 || s / 2 == t / 2) continue;
                Node side = c.move(FACES[s], 1, c.face), corner = ahead.move(FACES[s], 1, c.face);
                if (stands(ahead) && stands(side) && stands(corner)) offer(c, corner, Math.sqrt(2));
            }
        }
    }

    // ponytail: weighted A* (greed 1.5) may return a route longer than the shortest one; upgrade path is a coarser graph for far goals
    private void offer(Node from, Node to, double price) {
        if (to.face == CEILING || blocked(to) || !valid(to)) return;
        double g = cost.get(from) + price * (previous.contains(to) ? KEEP : 1) * tight.computeIfAbsent(to, this::crowding);
        if (g >= cost.getOrDefault(to, Double.MAX_VALUE)) return;
        cost.put(to, g);
        parent.put(to, from);
        double dx = to.x - goal[0], dy = to.y - goal[1], dz = to.z - goal[2];
        open.add(new Open(to, g + GREED * Math.sqrt(dx * dx + dy * dy + dz * dz)));
    }

    private int cell(int x, int y, int z) {
        return seen.computeIfAbsent(new Node(x, y, z, 0), k -> cells.at(x, y, z));
    }

    private boolean free(Node n) {
        return cell(n.x, n.y, n.z) == FREE;
    }

    private boolean solid(Node n) {
        return cell(n.x, n.y, n.z) == SOLID;
    }

    private boolean avoid(Node n) {
        return cell(n.x, n.y, n.z) == AVOID;
    }

    private boolean stands(Node n) {
        return free(n) && solid(n.move(FACES[n.face], -1, n.face));
    }

    private boolean clear(Node c, int[] n, int from, int to) {
        for (int j = from; j <= to; j++)
            if (!free(c.move(n, j, c.face))) return false;
        return true;
    }

    private boolean wall(Node ahead, int[] n) {
        for (int j = 0; j < tall; j++)
            if (!solid(ahead.move(n, j, ahead.face))) return false;
        return true;
    }

    // ponytail: the stance is a square hull box plus four square feet, the box may shift by up to the foot reach away from a neighbouring face, so heading and leg links are not modelled; the gait room check stops the rest and the node gets banned
    private boolean valid(Node c) {
        return valid.computeIfAbsent(c, this::fits);
    }

    private boolean fits(Node c) {
        if (!stands(c)) return false;
        int[] n = FACES[c.face], u = FACES[c.face / 2 == 0 ? 2 : 0], v = FACES[c.face / 2 == 2 ? 2 : 4];
        int low = Math.max(0, Math.min(step, (int) stand - 1)), high = (int) Math.ceil(stand) + half;
        for (int i = -half - 1; i <= half + 1; i++)
            for (int k = -half - 1; k <= half + 1; k++)
                for (int j = low; j <= high; j++)
                    if (avoid(c.move(u, i, c.face).move(v, k, c.face).move(n, j, c.face))) return false;
        for (int[] axis : new int[][]{u, v}) {
            int run = 1;
            for (int side = -1; side <= 1; side += 2)
                for (int d = 1; d <= 2 * half && clear(c.move(axis, side * d, c.face), n, low, high); d++) run++;
            if (run < 2 * half + 1) return false;
        }
        for (int i = -1; i <= 1; i++)
            for (int k = -1; k <= 1; k++) {
                Node foot = c.move(u, i * (reach + 1), c.face).move(v, k * (reach + 1), c.face);
                if (solid(foot.move(n, step, c.face)) && !solid(foot.move(n, tall - 1, c.face))
                        && ground(c, n, u, v, i * (reach + 1), k * (reach + 1)) == LEDGE) return false;
            }
        int[] shifts = {0, half + 1, -half - 1, reach, -reach};
        for (int du : shifts)
            for (int dv : shifts) {
                Node middle = c.move(u, du, c.face).move(v, dv, c.face);
                boolean room = true;
                for (int i = -half; i <= half && room; i++)
                    for (int k = -half; k <= half && room; k++)
                        room = clear(middle.move(u, i, c.face).move(v, k, c.face), n, low, high);
                if (!room) continue;
                int held = 0;
                for (int i = -1; i <= 1; i += 2)
                    for (int k = -1; k <= 1; k += 2) {
                        Node foot = middle.move(u, i * reach, c.face).move(v, k * reach, c.face);
                        for (int j = -step - 1; j <= step; j++)
                            if (solid(foot.move(n, j, c.face))) {
                                held++;
                                break;
                            }
                    }
                if (held >= 3) return true;
            }
        return false;
    }

    public WalkCommand command(V3 origin, Quaterniondc rot, boolean stuck) {
        if (path.isEmpty()) {
            waiting &= stuck;
            return WalkCommand.ZERO;
        }
        V3 up = WalkGait.rotate(rot, new V3(0, 1, 0));
        if (waiting && stuck) return WalkCommand.ZERO;
        waiting = stuck;
        V3 face = WalkGait.rotate(rot, new V3(1, 0, 0));
        if (rested == null || arrived || origin.sub(rested).len() > STILL || face.sub(faced).len() > STILL) {
            rested = origin;
            faced = face;
            idle = 0;
        }
        if (stuck || ++idle > PATIENCE) {
            idle = 0;
            Node ahead = path.get(Math.min(path.size() - 1, at + LOOK));
            V3 way = ahead.surface().sub(origin).across(path.get(at).normal());
            if (way.len() > 1e-6) blocked.add(origin.add(way.unit().mul(reach + 1)));
            drop();
            if (++tries > STUCK_TRIES) {
                reason = "путь не проходится, задайте другую точку";
                gaveUp = true;
                blocked.clear();
            }
            return WalkCommand.ZERO;
        }
        if (up.dot(path.get(at).normal()) < 0.5)
            for (int i = at + 1; i < path.size(); i++)
                if (up.dot(path.get(i).normal()) > LEVEL && Math.abs(path.get(i).surface().sub(origin).dot(up) + stand) < stand / 2) {
                    at = i;
                    break;
                }
        while (at + 1 < path.size()) {
            Node a = path.get(at), b = path.get(at + 1);
            if (a.face != b.face) {
                if (up.dot(b.normal()) <= LEVEL) break;
            } else {
                V3 along = b.surface().sub(a.surface()).across(a.normal()).unit();
                if (a.surface().sub(origin).dot(along) >= PASSED) break;
            }
            at++;
        }
        Node here = path.get(at);
        V3 n = here.normal();
        int to = at;
        while (to + 1 < path.size() && to - at < LOOK && path.get(to + 1).face == here.face) to++;
        while (to + 1 < path.size() && to - at < SIGHT && path.get(to + 1).face == here.face && path.get(to + 1).surface().sub(origin).across(n).len() < LOST && straight(here, path.get(to + 1))) to++;
        V3 dir = path.get(to).surface().sub(origin).across(n);
        boolean corner = to + 1 < path.size() && path.get(to + 1).face != here.face;
        if (to == path.size() - 1 && up.dot(n) >= LEVEL && Math.abs(path.get(to).surface().sub(origin).dot(up) + stand) < stand / 2 && dir.len() < (walled(path.get(to)) ? stand + 1 : PASSED)) {
            arrived = true;
            return WalkCommand.ZERO;
        }
        arrived = false;
        if (!corner && dir.len() > LOST + stand || here.surface().sub(origin).len() > 2 * LOST + stand) {
            drop();
            return WalkCommand.ZERO;
        }
        if (corner) {
            Node next = path.get(to + 1);
            V3 over = next.normal();
            if (over.dot(path.get(to).surface().sub(next.surface())) > 0) over = over.mul(-1);
            V3 side = dir.sub(over.mul(dir.dot(over))), lean = side.len() > 1 ? side.unit() : side;
            dir = over.mul(4).add(lean);
        }
        if (up.dot(n) < LEVEL) {
            int k = at;
            while (k > 0 && path.get(k - 1).face == here.face) k--;
            if (!corner && k > 0) {
                V3 from = path.get(k - 1).normal();
                dir = from.dot(path.get(k).surface().sub(path.get(k - 1).surface())) > 0 ? from : from.mul(-1);
            }
            V3 local = WalkGait.rotate(rot.conjugate(new Quaterniond()), dir);
            return Math.abs(local.x()) >= Math.abs(local.z()) ? new WalkCommand(Math.signum(local.x()), 0, 0) : new WalkCommand(0, Math.signum(local.z()), 0);
        }
        V3 local = WalkGait.rotate(rot.conjugate(new Quaterniond()), dir);
        double angle = Math.atan2(local.z(), local.x());
        int far = at;
        while (far + 1 < path.size() && far - at < FAR && path.get(far + 1).face == here.face) far++;
        V3 run = path.get(far).surface().sub(origin).across(n);
        double off = Math.IEEEremainder(angle, Math.PI / 2);
        if (Math.abs(off) > TURN_ONLY) off = 0;
        if (n.y() < 0.5 && run.len() > PASSED) {
            V3 ahead = WalkGait.rotate(rot.conjugate(new Quaterniond()), run);
            double course = Math.atan2(ahead.z(), ahead.x());
            about = Math.abs(course) > (about ? AHEAD : BEHIND);
            if (about) return new WalkCommand(0, 0, Math.signum(course));
        }
        if (n.y() >= 0.5 && run.len() >= stand) {
            V3 ahead = WalkGait.rotate(rot.conjugate(new Quaterniond()), run);
            double course = Math.atan2(ahead.z(), ahead.x());
            if (Math.abs(course) > SIDE) return new WalkCommand(0, 0, Math.signum(course));
            if (Math.abs(Math.IEEEremainder(angle - course, 2 * Math.PI)) < TURN_ONLY) off = Math.abs(course) < AHEAD ? 0 : course;
        }
        return new WalkCommand(Math.cos(angle), Math.sin(angle), Math.abs(off) < SQUARE ? 0 : off * 2);
    }

    private boolean blocked(Node c) {
        V3 body = c.surface().add(c.normal().mul(stand));
        for (V3 p : blocked)
            if (body.sub(p).len() < reach) return true;
        return false;
    }

    private double crowding(Node c) {
        int[] n = FACES[c.face], u = FACES[c.face / 2 == 0 ? 2 : 0], v = FACES[c.face / 2 == 2 ? 2 : 4];
        int wide = reach + BERTH, near = wide + 1;
        for (int i = -wide; i <= wide; i++)
            for (int k = -wide; k <= wide; k++)
                for (int j = step + 1; j <= (int) stand && Math.max(Math.abs(i), Math.abs(k)) < near; j++)
                    {
                    Node at = c.move(u, i, c.face).move(v, k, c.face).move(n, j, c.face);
                    if (avoid(at) || solid(at) && j >= ground(c, n, u, v, i, k)) near = Math.max(Math.abs(i), Math.abs(k));
                }
        double price = near <= reach ? BESIDE : near == reach + 1 ? CLOSE : near <= wide ? NEARBY : 1;
        for (int i = -1; i <= 1; i++)
            for (int k = -1; k <= 1; k++)
                if (!footing(c.move(u, i * (reach + 1), c.face).move(v, k * (reach + 1), c.face), n)) return Math.max(price, CROWDED);
        return price;
    }

    private boolean footing(Node foot, int[] n) {
        for (int j = -tall; j <= step; j++)
            if (solid(foot.move(n, j, foot.face))) return true;
        return false;
    }

    private int ground(Node c, int[] n, int[] u, int[] v, int i, int k) {
        int h = 0, m = Math.max(Math.abs(i), Math.abs(k));
        for (int d = 1; d <= m; d++) {
            Node column = c.move(u, (int) Math.round((double) i * d / m), c.face).move(v, (int) Math.round((double) k * d / m), c.face);
            while (h > -tall && !solid(column.move(n, h - 1, c.face))) h--;
            for (int rise = 1; solid(column.move(n, h, c.face)); rise++, h++)
                if (rise > step) return wall(column, n) ? BARRIER : LEDGE;
        }
        return h;
    }

    private boolean straight(Node a, Node b) {
        int n = Math.max(Math.abs(b.x - a.x), Math.max(Math.abs(b.y - a.y), Math.abs(b.z - a.z)));
        for (int i = 1; i < n; i++) {
            double k = (double) i / n;
            Node c = new Node((int) Math.round(a.x + (b.x - a.x) * k), (int) Math.round(a.y + (b.y - a.y) * k), (int) Math.round(a.z + (b.z - a.z) * k), a.face);
            if (!valid(c) || blocked(c) || crowding(c) > 1) return false;
        }
        return true;
    }

    private boolean walled(Node c) {
        int[] n = FACES[c.face];
        for (int t = 0; t < 6; t++) {
            if (t / 2 == c.face / 2) continue;
            for (int d = 1; d <= tall; d++)
                if (wall(c.move(FACES[t], d, c.face), n)) return true;
        }
        return false;
    }

    private static int cardinal(V3 v) {
        int best = 2;
        double most = -2;
        for (int f = 0; f < 6; f++) {
            double d = v.x() * FACES[f][0] + v.y() * FACES[f][1] + v.z() * FACES[f][2];
            if (f != CEILING && d > most) {
                most = d;
                best = f;
            }
        }
        return best;
    }
}
