package org.firstinspires.ftc.teamcode.opmode;

import com.pedropathing.math.Pose;

import org.firstinspires.ftc.teamcode.RobotConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Where the robot center may go on our alliance's side of the field (Pedro inches) and how
 * to get between two places without leaving it.
 *
 * <ul>
 * <li>Our side (manual G402): blue is X &gt; 72, red is X &lt; 72. The whole robot stays on our
 * side even while turning, so the center keeps {@link #ROBOT_RADIUS} plus
 * {@link HiveGardenTuning#MIDLINE_CLEARANCE} from X = 72.</li>
 * <li>HIVE frame: its base is 49.46in along X by 38.95in along Y, centered on the field (manual
 * 9.6.1), so the blue-side legs stand at X 96.7, Y 52.5 and 91.5. The team also measured a
 * panel between them at X 94.5-95.5, Y 50-90 (BlueHiveParking). Both are one keep-out box,
 * which the robot stays {@link HiveGardenTuning#LEG_CLEARANCE} away from with any heading.</li>
 * <li>FLOWERS: the two on our side, estimated from the field figure. The search won't turn in
 * place next to one or drive at POLLEN beside one; driving straight past one is allowed.</li>
 * </ul>
 * Red is the blue map turned 180 degrees about the field center.
 */
final class HiveSideMap {
    static final double FIELD = 144;
    static final double MIDLINE = 72;
    // Farthest any part of the square robot reaches from its center, at any heading.
    static final double ROBOT_RADIUS = Math.hypot(RobotConfig.ROBOT_LENGTH_INCHES / 2,
            RobotConfig.ROBOT_WIDTH_INCHES / 2);
    static final double POLLEN_RADIUS = 2.85 / 2;

    // Blue-side HIVE frame side (legs and panel).
    static final double BLUE_FRAME_MIN_X = 94.5, BLUE_FRAME_MAX_X = 72 + 49.46 / 2;
    static final double BLUE_FRAME_MIN_Y = 50, BLUE_FRAME_MAX_Y = 72 + 38.95 / 2;
    // Blue-side FLOWERS: on the right wall at Y 96 and the audience wall at X 96.
    static final double FLOWER_RADIUS = 3.5;
    static final double[][] BLUE_FLOWERS = {{FIELD - 3.5, 96}, {96, 3.5}};
    // Extra room added to the box corners used as waypoints, so legs between them pass.
    private static final double CORNER_MARGIN = 0.5;
    private static final double STEP = 0.5;
    // How far a drifted robot may be moved back inside, and how far past the limit it goes.
    static final double MAX_ESCAPE = 3.0;
    private static final double ESCAPE_EXTRA = 0.5;

    private final boolean blue;
    private final double frameMinX, frameMaxX, frameMinY, frameMaxY;
    private final double[][] flowers;

    HiveSideMap(boolean blue) {
        this.blue = blue;
        if (blue) {
            frameMinX = BLUE_FRAME_MIN_X;
            frameMaxX = BLUE_FRAME_MAX_X;
            frameMinY = BLUE_FRAME_MIN_Y;
            frameMaxY = BLUE_FRAME_MAX_Y;
            flowers = BLUE_FLOWERS;
        } else {
            frameMinX = FIELD - BLUE_FRAME_MAX_X;
            frameMaxX = FIELD - BLUE_FRAME_MIN_X;
            frameMinY = FIELD - BLUE_FRAME_MAX_Y;
            frameMaxY = FIELD - BLUE_FRAME_MIN_Y;
            flowers = new double[BLUE_FLOWERS.length][];
            for (int i = 0; i < flowers.length; i++) {
                flowers[i] = new double[] {FIELD - BLUE_FLOWERS[i][0], FIELD - BLUE_FLOWERS[i][1]};
            }
        }
    }

    static double frameClearance() {
        return ROBOT_RADIUS + HiveGardenTuning.LEG_CLEARANCE;
    }

    /** Robot-center X limit toward the midline. Blue stays above it, red below. */
    double sideLimitX() {
        double margin = ROBOT_RADIUS + HiveGardenTuning.MIDLINE_CLEARANCE;
        return blue ? MIDLINE + margin : MIDLINE - margin;
    }

    boolean onOurSide(double centerX) {
        return blue ? centerX >= sideLimitX() : centerX <= sideLimitX();
    }

    /** The whole POLLEN is on our side, so taking it can't be a G402 foul. */
    boolean pollenOnOurSide(Pose pollen) {
        return blue ? pollen.x() - POLLEN_RADIUS > MIDLINE : pollen.x() + POLLEN_RADIUS < MIDLINE;
    }

    /** Distance from the robot center to the HIVE frame keep-out box. */
    double distanceToFrame(double x, double y) {
        double dx = Math.max(Math.max(frameMinX - x, 0), x - frameMaxX);
        double dy = Math.max(Math.max(frameMinY - y, 0), y - frameMaxY);
        return Math.hypot(dx, dy);
    }

    boolean clearOfFrame(double x, double y) {
        return distanceToFrame(x, y) >= frameClearance() - 1e-9;
    }

    boolean clearOfFlowers(double x, double y) {
        for (double[] flower : flowers) {
            if (Math.hypot(x - flower[0], y - flower[1])
                    < ROBOT_RADIUS + FLOWER_RADIUS + HiveGardenTuning.LEG_CLEARANCE) {
                return false;
            }
        }
        return true;
    }

    /**
     * Our side and clear of the HIVE legs: the hard limits for anywhere the robot drives.
     * Walls are left to the caller (they only block), and FLOWERS to {@link #canTurnAt}.
     */
    boolean allowed(double x, double y) {
        return onOurSide(x) && clearOfFrame(x, y);
    }

    boolean allowed(Pose pose) {
        return allowed(pose.x(), pose.y());
    }

    /**
     * Allowed with {@link HiveGardenTuning#PLAN_MARGIN} to spare. Spots the search picks
     * itself (scan spots, pickup goals) use this, so a small overshoot still leaves the robot
     * inside the hard limits.
     */
    boolean allowedWithMargin(double x, double y) {
        double m = HiveGardenTuning.PLAN_MARGIN;
        return onOurSide(blue ? x - m : x + m) && distanceToFrame(x, y) >= frameClearance() + m;
    }

    /** A spot where the robot can also turn in place without touching a wall or FLOWER. */
    boolean canTurnAt(Pose pose) {
        double c = PedroPollenShootAndPark.TURN_CLEARANCE;
        return allowedWithMargin(pose.x(), pose.y()) && clearOfFlowers(pose.x(), pose.y())
                && pose.x() >= c && pose.x() <= FIELD - c && pose.y() >= c && pose.y() <= FIELD - c;
    }

    /**
     * The nearest allowed spot to a robot that has drifted slightly past a limit, or the pose
     * itself when it is already allowed. Null when it is more than
     * {@link #MAX_ESCAPE} away, which would mean something is badly wrong.
     */
    Pose escape(Pose pose) {
        if (allowed(pose)) return pose;
        // Normally step ESCAPE_EXTRA past the limit. A robot almost MAX_ESCAPE past a limit
        // has no room for that buffer, so try smaller buffers before giving up.
        for (double extra = ESCAPE_EXTRA; extra > 1e-6; extra /= 2) {
            Pose out = escaped(pose, extra);
            if (allowed(out) && moved(pose, out) <= MAX_ESCAPE) return out;
        }
        return null;
    }

    // The pose moved just far enough to be allowed, with 'extra' room past the limits.
    private Pose escaped(Pose pose, double extra) {
        double x = pose.x(), y = pose.y();
        double limit = sideLimitX();
        if (!onOurSide(x)) x = blue ? limit + extra : limit - extra;
        double needed = frameClearance() + extra;
        double distance = distanceToFrame(x, y);
        if (distance < needed) {
            double nearestX = Math.max(frameMinX, Math.min(frameMaxX, x));
            double nearestY = Math.max(frameMinY, Math.min(frameMaxY, y));
            if (distance > 1e-9) {
                // Push straight away from the nearest point of the box.
                x = nearestX + (x - nearestX) / distance * needed;
                y = nearestY + (y - nearestY) / distance * needed;
            } else {
                // Inside the box: leave through the nearest face, on our side of it.
                double outX = blue ? frameMaxX + needed : frameMinX - needed;
                double outY = y - frameMinY < frameMaxY - y ? frameMinY - needed : frameMaxY + needed;
                if (Math.abs(outX - x) <= Math.abs(outY - y)) x = outX; else y = outY;
            }
            if (!onOurSide(x)) x = blue ? limit + extra : limit - extra;
        }
        return new Pose(x, y, pose.heading());
    }

    private static double moved(Pose a, Pose b) {
        return Math.hypot(b.x() - a.x(), b.y() - a.y());
    }

    boolean segmentAllowed(Pose a, Pose b) {
        double length = Math.hypot(b.x() - a.x(), b.y() - a.y());
        int steps = Math.max(1, (int) Math.ceil(length / STEP));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            if (!allowed(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t)) return false;
        }
        return true;
    }

    /**
     * Shortest route from start to goal that keeps clear of the frame, going around its
     * corners on our side when the straight line is blocked. Waypoint headings blend from the
     * start heading to the goal heading. A start that drifted up to {@link #MAX_ESCAPE} past
     * a limit first gets a short straight leg back inside. Returns null when there is no route.
     */
    List<Pose> route(Pose start, Pose goal) {
        if (!allowed(goal)) return null;
        // A robot that drifted a little past a limit first steps straight back inside.
        Pose from = escape(start);
        if (from == null) return null;
        List<Pose> rest = plan(from, goal);
        if (rest != null && from != start) rest.add(0, start);
        return rest;
    }

    private List<Pose> plan(Pose start, Pose goal) {
        double c = frameClearance() + CORNER_MARGIN;
        List<Pose> nodes = new ArrayList<>();
        nodes.add(start);
        for (double[] corner : new double[][] {{frameMinX - c, frameMinY - c},
                {frameMaxX + c, frameMinY - c}, {frameMaxX + c, frameMaxY + c},
                {frameMinX - c, frameMaxY + c}}) {
            if (corner[0] >= 0 && corner[0] <= FIELD && corner[1] >= 0 && corner[1] <= FIELD
                    && allowed(corner[0], corner[1])) {
                nodes.add(new Pose(corner[0], corner[1]));
            }
        }
        nodes.add(goal);
        int n = nodes.size();
        double[] best = new double[n];
        int[] previous = new int[n];
        boolean[] done = new boolean[n];
        Arrays.fill(best, Double.POSITIVE_INFINITY);
        Arrays.fill(previous, -1);
        best[0] = 0;
        for (int round = 0; round < n; round++) {
            int u = -1;
            for (int i = 0; i < n; i++) {
                if (!done[i] && (u < 0 || best[i] < best[u])) u = i;
            }
            if (u < 0 || !Double.isFinite(best[u])) break;
            done[u] = true;
            for (int v = 0; v < n; v++) {
                if (done[v] || !segmentAllowed(nodes.get(u), nodes.get(v))) continue;
                double cost = best[u] + Math.hypot(nodes.get(v).x() - nodes.get(u).x(),
                        nodes.get(v).y() - nodes.get(u).y());
                if (cost < best[v]) {
                    best[v] = cost;
                    previous[v] = u;
                }
            }
        }
        if (!Double.isFinite(best[n - 1])) return null;
        List<Pose> points = new ArrayList<>();
        for (int i = n - 1; i >= 0; i = previous[i]) points.add(0, nodes.get(i));
        // Blend headings along the route so turning happens gradually.
        double total = best[n - 1];
        double turn = HiveGardenAuto.normalize(goal.heading() - start.heading());
        double travelled = 0;
        List<Pose> result = new ArrayList<>();
        result.add(start);
        for (int i = 1; i < points.size(); i++) {
            Pose p = points.get(i);
            travelled += Math.hypot(p.x() - points.get(i - 1).x(), p.y() - points.get(i - 1).y());
            double heading = i == points.size() - 1 ? goal.heading()
                    : start.heading() + turn * (total > 0 ? travelled / total : 1);
            result.add(new Pose(p.x(), p.y(), HiveGardenAuto.normalize(heading)));
        }
        return result;
    }
}
