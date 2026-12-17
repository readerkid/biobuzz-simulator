package org.firstinspires.ftc.teamcode.opmode;

import static com.pedropathing.api.Paths.line;

import com.pedropathing.follower.Follower;
import com.pedropathing.math.Pose;
import com.qualcomm.hardware.limelightvision.LLResult;
import com.qualcomm.hardware.limelightvision.Limelight3A;
import com.qualcomm.robotcore.hardware.ColorSensor;
import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.util.ElapsedTime;

import org.firstinspires.ftc.robotcore.external.Telemetry;
import org.firstinspires.ftc.teamcode.RobotConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * Looks for POLLEN with Limelight pipeline 0 and picks it up, only on our side of the field
 * and never closer than the allowed clearance to the HIVE legs ({@link HiveSideMap}).
 *
 * <p>It turns in place at a scan spot. When it sees POLLEN it waits for three frames to
 * agree on where it is (using Pedro's pose to put it on the field), turns to it and drives
 * the intake over it. Each pickup is counted by the transfer color sensor. When a full turn
 * finds nothing it drives to the next scan spot. Camera projection, the three-frame lock and
 * the color check are the team's, from PedroPollenShootAndPark.
 */
final class OwnSidePollenSearch {
    private static final double HEADING_TOLERANCE = Math.toRadians(5);
    private static final double POSITION_TOLERANCE = 1.5;
    private static final double ACQUIRE_SETTLE_SECONDS = 0.12;
    private static final double ACQUIRE_TIMEOUT_SECONDS = 0.7;
    private static final double ALIGN_TIMEOUT_SECONDS = 2.0;
    private static final double APPROACH_TIMEOUT_SECONDS = 5.0;
    private static final double MOVE_TIMEOUT_SECONDS = 5.0;
    private static final double FINISH_PICKUP_SECONDS = 0.35;
    private static final double BRAKE_SECONDS = 0.25;
    private static final double MAX_FRAME_AGE_MS = 150;

    enum Phase { MOVE, SCAN, ACQUIRE, ALIGN, APPROACH, FINISH, BRAKE, STUCK }

    private final Follower follower;
    private final Limelight3A limelight;
    private final DcMotorEx intake;
    private final ColorSensor transferColor;
    private final HiveSideMap map;
    private final DoubleSupplier seconds;
    private final ElapsedTime phaseTimer = new ElapsedTime();
    private final PollenPassCounter counter = new PollenPassCounter();
    private final PedroPollenShootAndPark.TargetSamples samples =
            new PedroPollenShootAndPark.TargetSamples();
    private final List<Pose> scanSpots = new ArrayList<>();

    private Phase phase = Phase.STUCK;
    private Pose scanAnchor;
    private Pose moveTarget;
    private Pose goal;
    private Pose activeBall;
    private Pose lastPickupBall;
    private double lastPickupTime = Double.NEGATIVE_INFINITY;
    private double scanHeading;
    private double scannedRadians;
    private double lastScanTime;
    private int nextSpot;
    private boolean yellow;
    private String vision = "NOT STARTED";

    OwnSidePollenSearch(Follower follower, Limelight3A limelight, DcMotorEx intake,
                        ColorSensor transferColor, HiveSideMap map, DoubleSupplier seconds) {
        this.follower = follower;
        this.limelight = limelight;
        this.intake = intake;
        this.transferColor = transferColor;
        this.map = map;
        this.seconds = seconds;
    }

    /** Blue scan spots from Panels; red uses them turned about the field center. */
    static List<Pose> scanSpots(boolean blue) {
        double[][] spots = {
                {HiveGardenTuning.SCAN_1_X, HiveGardenTuning.SCAN_1_Y},
                {HiveGardenTuning.SCAN_2_X, HiveGardenTuning.SCAN_2_Y},
                {HiveGardenTuning.SCAN_3_X, HiveGardenTuning.SCAN_3_Y}};
        List<Pose> result = new ArrayList<>();
        for (double[] spot : spots) {
            result.add(blue ? new Pose(spot[0], spot[1]) : new Pose(144 - spot[0], 144 - spot[1]));
        }
        return result;
    }

    void begin(boolean blue) {
        counter.reset();
        scanSpots.clear();
        scanSpots.addAll(scanSpots(blue));
        limelight.pipelineSwitch(RobotConfig.POLLEN_PIPELINE_INDEX);
        lastPickupBall = null;
        Pose current = follower.pose();
        // Start with the scan spot nearest the robot, then go around them in order.
        nextSpot = 0;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < scanSpots.size(); i++) {
            double d = Math.hypot(scanSpots.get(i).x() - current.x(), scanSpots.get(i).y() - current.y());
            if (d < nearest) {
                nearest = d;
                nextSpot = i;
            }
        }
        if (map.canTurnAt(current)) {
            startScan(current);
        } else {
            moveToNextSpot();
        }
    }

    int held() { return counter.count(); }

    boolean full() { return held() >= PedroPollenShootAndPark.POLLEN_CAPACITY; }

    void update() {
        yellow = PedroPollenShootAndPark.isYellow(transferColor.red(), transferColor.green(),
                transferColor.blue());
        int before = counter.count();
        counter.update(yellow, true, seconds.getAsDouble());
        if (full()) {
            intake.setPower(0);
            stopDrive();
            return;
        }
        // No pickup is possible while STUCK, so don't leave the intake running.
        intake.setPower(phase == Phase.STUCK ? 0 : 1);
        if (counter.count() > before && (phase == Phase.APPROACH || phase == Phase.FINISH)) {
            // The sensor saw it go in: stop pushing and look for the next one.
            rememberPickup();
            stopDrive();
            enter(Phase.BRAKE);
        }
        Pose current = follower.pose();
        switch (phase) {
            case MOVE:
                if (!follower.isBusy() && near(current, moveTarget, POSITION_TOLERANCE)) {
                    startScan(current);
                } else if (phaseTimer.seconds() >= MOVE_TIMEOUT_SECONDS) {
                    if (map.canTurnAt(current)) startScan(current); else moveToNextSpot();
                }
                break;
            case SCAN: {
                Pose ball = visibleBall(current, limelight.getLatestResult());
                if (ball != null) {
                    samples.reset();
                    stopDrive();
                    enter(Phase.ACQUIRE);
                    break;
                }
                double now = phaseTimer.seconds();
                double step = Math.toRadians(HiveGardenTuning.SCAN_DEGREES_PER_SECOND)
                        * Math.max(0, now - lastScanTime);
                lastScanTime = now;
                scanHeading += step;
                scannedRadians += step;
                if (scannedRadians >= 2 * Math.PI) {
                    moveToNextSpot();
                } else {
                    // Turn only, so odometry noise while turning can't drag the robot sideways.
                    follower.hold(new Pose(scanAnchor.x(), scanAnchor.y(), scanHeading), true);
                }
                break;
            }
            case ACQUIRE:
                if (phaseTimer.seconds() >= ACQUIRE_SETTLE_SECONDS) {
                    LLResult result = limelight.getLatestResult();
                    Pose sample = visibleBall(current, result);
                    if (sample != null && result != null) samples.add(sample, result.getTimestamp());
                    Pose locked = samples.agreed();
                    if (locked != null) {
                        Pose pickup = pickupGoal(current, locked, map);
                        if (pickup == null) {
                            resumeScan();
                        } else {
                            activeBall = locked;
                            goal = pickup;
                            follower.hold(new Pose(current.x(), current.y(), goal.heading()), true);
                            enter(Phase.ALIGN);
                        }
                        break;
                    }
                }
                if (phaseTimer.seconds() >= ACQUIRE_TIMEOUT_SECONDS) resumeScan();
                break;
            case ALIGN:
                if (Math.abs(HiveGardenAuto.normalize(current.heading() - goal.heading())) <= HEADING_TOLERANCE) {
                    if (near(current, goal, POSITION_TOLERANCE)) {
                        stopDrive();
                        enter(Phase.FINISH);
                    } else {
                        follower.follow(line(current, goal).constant(goal.heading()));
                        enter(Phase.APPROACH);
                    }
                } else if (phaseTimer.seconds() >= ALIGN_TIMEOUT_SECONDS) {
                    resumeScan();
                }
                break;
            case APPROACH:
                if (near(current, goal, POSITION_TOLERANCE)) {
                    stopDrive();
                    enter(Phase.FINISH);
                } else if (phaseTimer.seconds() >= APPROACH_TIMEOUT_SECONDS) {
                    resumeScan();
                }
                break;
            case FINISH:
                if (phaseTimer.seconds() >= FINISH_PICKUP_SECONDS) {
                    rememberPickup();
                    enter(Phase.BRAKE);
                }
                break;
            case BRAKE:
                if (phaseTimer.seconds() >= BRAKE_SECONDS) {
                    // Scan again from here when it is a safe place to turn.
                    if (map.canTurnAt(current)) startScan(current); else moveToNextSpot();
                }
                break;
            case STUCK:
                stopDrive();
                break;
        }
    }

    void end() {
        intake.setPower(0);
        stopDrive();
    }

    /**
     * Where the robot center should drive to so the intake (front of the robot) passes over
     * the POLLEN, or null if that spot, or the straight drive to it, isn't allowed.
     */
    static Pose pickupGoal(Pose robot, Pose ball, HiveSideMap map) {
        if (!map.pollenOnOurSide(ball)) return null;
        double dx = ball.x() - robot.x(), dy = ball.y() - robot.y();
        double distance = Math.hypot(dx, dy);
        if (distance < 1e-6) return null;
        double heading = Math.atan2(dy, dx);
        double travel = Math.max(0, distance - PedroPollenShootAndPark.INTAKE_FORWARD_OFFSET
                + PedroPollenShootAndPark.PICKUP_OVERTRAVEL);
        Pose goal = new Pose(robot.x() + dx / distance * travel, robot.y() + dy / distance * travel,
                heading);
        // The robot is square, so at a diagonal heading its corners reach farther toward a
        // wall than half its length.
        double c = Math.abs(Math.cos(heading)), s = Math.abs(Math.sin(heading));
        double halfX = c * RobotConfig.ROBOT_LENGTH_INCHES / 2
                + s * RobotConfig.ROBOT_WIDTH_INCHES / 2;
        double halfY = s * RobotConfig.ROBOT_LENGTH_INCHES / 2
                + c * RobotConfig.ROBOT_WIDTH_INCHES / 2;
        if (goal.x() < halfX || goal.x() > HiveSideMap.FIELD - halfX
                || goal.y() < halfY || goal.y() > HiveSideMap.FIELD - halfY) {
            return null;
        }
        // The goal keeps the planning margin so an overshoot stays inside the limits. Keep the
        // drive clear of the FLOWERS too, so it never goes for POLLEN inside one.
        return map.allowedWithMargin(goal.x(), goal.y()) && map.segmentAllowed(robot, goal)
                && map.clearOfFlowers(goal.x(), goal.y())
                && map.clearOfFlowers(robot.x(), robot.y()) ? goal : null;
    }

    /** The POLLEN pipeline 0 sees right now, placed on the field, if it is one we may take. */
    private Pose visibleBall(Pose robot, LLResult result) {
        if (result == null) return reject("NO CAMERA FRAME");
        if (!result.isValid()) return reject("NO TARGET");
        if (result.getStaleness() > MAX_FRAME_AGE_MS) return reject("FRAME TOO OLD");
        if (result.getPipelineIndex() != RobotConfig.POLLEN_PIPELINE_INDEX) return reject("WAITING FOR PIPELINE 0");
        if (!Double.isFinite(result.getTa()) || result.getTa() < PedroPollenShootAndPark.MIN_AREA_PERCENT) {
            return reject("TARGET TOO SMALL");
        }
        // Portrait camera mount: horizontal is raw ty and vertical is -tx, as in the team auto.
        Pose ball = PedroPollenShootAndPark.ballFieldPose(robot, result.getTy(), -result.getTx());
        if (ball == null) return reject("TARGET OFF FIELD OR OUT OF RANGE");
        if (!map.pollenOnOurSide(ball)) return reject("TARGET ON OTHER ALLIANCE'S SIDE");
        if (lastPickupBall != null && seconds.getAsDouble() - lastPickupTime < 1.0
                && near(ball, lastPickupBall, 6.0)) {
            return reject("JUST PICKED UP OR TRIED THERE");
        }
        if (pickupGoal(robot, ball, map) == null) return reject("CAN'T REACH: HIVE LEGS, WALL OR MIDLINE");
        vision = "TARGET ACCEPTED";
        return ball;
    }

    private Pose reject(String reason) {
        vision = reason;
        return null;
    }

    private void startScan(Pose at) {
        scanAnchor = at;
        scanHeading = at.heading();
        scannedRadians = 0;
        lastScanTime = 0;
        enter(Phase.SCAN);
        follower.hold(new Pose(at.x(), at.y(), scanHeading), true);
    }

    // Starts a fresh full turn from where the robot is after a target didn't work out.
    private void resumeScan() {
        // Treat a target we gave up on like a pickup, so the scan does not lock it again
        // straight away and can finish its turn.
        if (activeBall != null) rememberPickup();
        goal = null;
        activeBall = null;
        Pose current = follower.pose();
        if (!map.canTurnAt(current)) {
            moveToNextSpot();
            return;
        }
        startScan(current);
    }

    private void moveToNextSpot() {
        Pose current = follower.pose();
        for (int tries = 0; tries < scanSpots.size(); tries++) {
            Pose spot = scanSpots.get(nextSpot);
            nextSpot = (nextSpot + 1) % scanSpots.size();
            if (near(current, spot, POSITION_TOLERANCE * 2)) continue;
            Pose target = new Pose(spot.x(), spot.y(), current.heading());
            List<Pose> points = map.route(current, target);
            if (points == null) continue;
            moveTarget = target;
            follower.follow(HiveGardenAuto.pathThrough(points));
            enter(Phase.MOVE);
            return;
        }
        // Nowhere safe to go (for example odometry put us inside a keep-out area): stay put.
        stopDrive();
        enter(Phase.STUCK);
    }

    private void rememberPickup() {
        lastPickupBall = activeBall;
        lastPickupTime = seconds.getAsDouble();
    }

    private void enter(Phase next) {
        phase = next;
        phaseTimer.reset();
    }

    private void stopDrive() {
        follower.stop();
        follower.drivetrain.stop();
    }

    private static boolean near(Pose a, Pose b, double tolerance) {
        return Math.hypot(a.x() - b.x(), a.y() - b.y()) <= tolerance;
    }

    void addTelemetry(Telemetry telemetry) {
        telemetry.addData("Search phase", phase);
        telemetry.addData("Pollen picked up", "%d / %d", held(), PedroPollenShootAndPark.POLLEN_CAPACITY);
        telemetry.addData("Search vision", vision);
        telemetry.addData("Transfer yellow", yellow);
        if (goal != null) telemetry.addData("Pickup goal", goal);
    }
}
