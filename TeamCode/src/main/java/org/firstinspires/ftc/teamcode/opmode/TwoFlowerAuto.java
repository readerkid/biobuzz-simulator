package org.firstinspires.ftc.teamcode.opmode;

import com.pedropathing.follower.Follower;
import com.pedropathing.math.Pose;
import com.qualcomm.hardware.gobilda.GoBildaPinpointDriver;
import com.qualcomm.robotcore.eventloop.opmode.OpMode;
import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorSimple;
import com.qualcomm.robotcore.hardware.Servo;
import com.qualcomm.robotcore.util.ElapsedTime;

import org.firstinspires.ftc.teamcode.RobotConfig;
import org.firstinspires.ftc.teamcode.pedro.BlueAlliancePaths;
import org.firstinspires.ftc.teamcode.pedro.Constants;
import org.firstinspires.ftc.teamcode.pedro.RedAlliancePaths;

import java.util.ArrayList;
import java.util.List;

/** Shoot twice at the starting CELL, then shoot the second flower batch at the tipped CELL. */
public abstract class TwoFlowerAuto extends OpMode {
    private enum Phase { INIT, AIM, FEED, CLEAR_BALL, LOWER, APPROACH, CREEP, UP, DOWN, BACK_OUT, PARK, DONE }
    private static final double WALL_EXIT_INCHES = 8;
    // Front-right axle offsets from robot center, measured from the team's Main Robot CAD.
    private static final double FRONT_WHEEL_FORWARD = 5.72;
    private static final double RIGHT_WHEEL_OFFSET = 8.13;
    private static final double ZONE_DEPTH = 12;
    private static final double BLUE_ZONE_FAR_Y = 25;

    private final ElapsedTime clock = new ElapsedTime();
    private Follower follower;
    private FieldPoseMemory poseMemory;
    private GoBildaPinpointDriver pinpoint;
    private DcMotor intake;
    private FlowerIntake flower;
    private AutoShooter shooter;
    private ShooterSize size;
    private HiveSideMap map;
    private Pose start, park, staging, approach, goal;
    private FlowerPickup pickup;
    private Phase phase;
    private int flowerIndex;
    private double phaseStart;
    private boolean previousBrakeMode;
    private String status;

    protected abstract boolean isBlue();

    // Pinpoint tracks the center. Square the back against the end wall, centered on the CELL.
    static Pose wallStart(boolean blue) {
        double halfLength = RobotConfig.ROBOT_LENGTH_INCHES / 2;
        return blue
                ? new Pose(HiveGardenAuto.BLUE_HIVE_X, HiveSideMap.FIELD - halfLength, -Math.PI / 2)
                : new Pose(HiveGardenAuto.RED_HIVE_X, halfLength, Math.PI / 2);
    }

    // Keep the fixed turret aimed at the original CELL until the second pickup.
    static Pose shotPose(boolean blue, int flowersCollected) {
        Pose shot = blue ? new BlueAlliancePaths().shooting : new RedAlliancePaths().shooting;
        double x = blue ? HiveGardenAuto.BLUE_HIVE_X : HiveGardenAuto.RED_HIVE_X;
        double y = blue ? HiveGardenAuto.BLUE_UP_CELL_Y : HiveGardenAuto.RED_UP_CELL_Y;
        double otherY = blue ? HiveGardenAuto.BLUE_OTHER_CELL_Y : HiveGardenAuto.RED_OTHER_CELL_Y;
        Pose aimed = new Pose(shot.x(), shot.y(), Math.atan2(y - shot.y(), x - shot.x()));
        return flowersCollected == 2 ? HiveGardenAuto.otherSidePose(aimed, x, y, otherY) : aimed;
    }

    // Move diagonally away from the wall and midline without turning until the corners clear.
    static Pose wallExit(boolean blue) {
        Pose wall = wallStart(blue);
        double y = wall.y() + (blue ? -WALL_EXIT_INCHES : WALL_EXIT_INCHES);
        return new Pose(shotPose(blue, 0).x(), y, wall.heading());
    }

    // Blue faces +Y at the far end of the loading zone. Only the front-right wheel
    // enters, halfway across the zone and five inches past its end tape. Red mirrors it.
    static Pose parkPose(boolean blue) {
        Pose bluePark = new Pose(HiveSideMap.FIELD - ZONE_DEPTH / 2 - RIGHT_WHEEL_OFFSET,
                BLUE_ZONE_FAR_Y + 5 - FRONT_WHEEL_FORWARD, Math.PI / 2);
        return blue ? bluePark : HiveGardenAuto.rotateAboutFieldCenter(bluePark);
    }

    // Finish turning well clear of the second flower, then back into the calibrated shot.
    static Pose blueFinalTurn() {
        return new Pose(90, 27, shotPose(true, 2).heading());
    }

    // At the Blue wall the square robot fits with 2 inches to spare, but cannot turn in
    // place. Check its actual projected width here. Elsewhere keep the full turning radius.
    static boolean clearAtWall(boolean blue, Pose pose) {
        double fromWall = blue ? HiveSideMap.FIELD - pose.y() : pose.y();
        if (fromWall < 0 || fromWall > RobotConfig.ROBOT_LENGTH_INCHES / 2 + WALL_EXIT_INCHES) {
            return false;
        }
        return footprintOnSide(blue, pose);
    }

    private static boolean footprintOnSide(boolean blue, Pose pose) {
        double halfSpan = (RobotConfig.ROBOT_LENGTH_INCHES * Math.abs(Math.cos(pose.heading()))
                + RobotConfig.ROBOT_WIDTH_INCHES * Math.abs(Math.sin(pose.heading()))) / 2;
        double toMidline = blue ? pose.x() - HiveSideMap.MIDLINE : HiveSideMap.MIDLINE - pose.x();
        return toMidline >= halfSpan + HiveGardenTuning.MIDLINE_CLEARANCE;
    }

    // The corrected pickup is too close to the line to turn. Only allow a square,
    // end-wall-facing robot here, with the same physical clearance as at the start.
    static boolean clearAtSecondFlower(Pose pose, Pose approach) {
        return pose.y() >= RobotConfig.ROBOT_LENGTH_INCHES / 2 && pose.y() <= approach.y() + 2
                && Math.abs(HiveGardenAuto.normalize(pose.heading() - approach.heading())) <= Math.toRadians(8)
                && footprintOnSide(true, pose);
    }

    private boolean shiftedPickup() {
        return isBlue() && flowerIndex == 1 && approach != null && approach.x() < staging.x();
    }

    private boolean onOurSide(Pose pose) {
        return map.onOurSide(pose.x())
                || (phase == Phase.AIM && flowerIndex == 0 && clearAtWall(isBlue(), pose))
                || (shiftedPickup() && clearAtSecondFlower(pose, approach));
    }

    @Override public final void init() {
        flower = new FlowerIntake(hardwareMap.get(Servo.class, RobotConfig.FLOWER_INTAKE_SERVO));
        map = new HiveSideMap(isBlue());
        start = wallStart(isBlue());
        park = parkPose(isBlue());
        previousBrakeMode = Constants.drivetrainConfig.manualBrakeMode.get();
        Constants.drivetrainConfig.manualBrakeMode.set(true);
        follower = Constants.create(hardwareMap);
        poseMemory = new FieldPoseMemory(hardwareMap, isBlue());
        follower.holdEnd.set(true);
        follower.setPose(start);
        pinpoint = hardwareMap.get(GoBildaPinpointDriver.class, RobotConfig.PINPOINT);
        intake = hardwareMap.get(DcMotor.class, RobotConfig.INTAKE_MOTOR);
        intake.setPower(0);
        intake.setDirection(DcMotorSimple.Direction.REVERSE);
        intake.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
        shooter = new AutoShooter(hardwareMap, PollenShotSpeed.forAutoShooter());
        size = new ShooterSize(hardwareMap);
        flowerIndex = 0;
        phase = Phase.INIT;
        status = "Back against end wall, turret straight ahead";
        showTelemetry();
    }

    @Override public final void init_loop() {
        flower.update();
        follower.update();
        showTelemetry();
    }

    @Override public final void start() {
        clock.reset();
        if (pinpoint.getDeviceStatus() != GoBildaPinpointDriver.DeviceStatus.READY) {
            finish("Pinpoint not ready");
            return;
        }
        poseMemory.startAuto(follower.localizer, start);
        flower.setUp(true);
        shooter.start(true, 0);
        size.set(false);
        aim();
    }

    @Override public final void loop() {
        flower.update();
        if (phase != Phase.DONE) {
            follower.update();
            poseMemory.record(follower.pose());
            Pose pose = follower.pose();
            if (clock.seconds() >= HiveGardenAuto.AUTO_LIMIT_SECONDS) {
                finish("30 second stop");
            } else if (pinpoint.getDeviceStatus() != GoBildaPinpointDriver.DeviceStatus.READY
                    || !Double.isFinite(pose.x()) || !Double.isFinite(pose.y())
                    || !Double.isFinite(pose.heading()) || !onOurSide(pose)) {
                finish("Check odometry or side boundary");
            } else {
                update(pose);
                shooter.update();
            }
        }
        showTelemetry();
    }

    private void update(Pose pose) {
        double now = clock.seconds();
        double elapsed = now - phaseStart;
        // Leave the flower straight back before allowing a turn toward park.
        if (now >= HiveGardenTuning.PARK_START_SECONDS && phase != Phase.PARK
                && phase != Phase.BACK_OUT) {
            if (phase == Phase.CREEP || phase == Phase.UP || phase == Phase.DOWN) {
                stopDrive();
                intake.setPower(0);
                flower.setUp(true);
                drive(Phase.BACK_OUT, staging);
            } else {
                park();
            }
            return;
        }
        switch (phase) {
            case AIM:
                boolean aimed = arrived(pose);
                boolean ready = flowerIndex == 0 ? shooter.readyToFeed(now)
                        : elapsed >= HiveGardenTuning.SPIN_UP_SECONDS;
                if (aimed && ready) {
                    status = flowerIndex == 2 ? "Tipped cell" : "Starting cell";
                    shooter.openBlocker();
                    intake.setPower(1);
                    enter(Phase.FEED);
                } else if (elapsed >= 6) {
                    status = aimed ? "Shooter speed timeout" : "Aim timeout";
                    park();
                } else if (aimed && !ready) {
                    status = "Waiting for shooter speed";
                }
                break;
            case FEED:
                if (elapsed < HiveGardenTuning.FEED_SECONDS) break;
                if (flowerIndex == 2) {
                    park();
                } else {
                    // Keep holding the shot pose through both clearing and lowering.
                    shooter.finishShooting();
                    flower.setUp(true);
                    intake.setPower(-1);
                    status = "Clearing before flower " + (flowerIndex + 1);
                    enter(Phase.CLEAR_BALL);
                }
                break;
            case CLEAR_BALL:
                if (elapsed < FlowerPickup.CLEAR_BALL_SECONDS) break;
                intake.setPower(0);
                flower.setUp(false);
                status = "Lowering for flower " + (flowerIndex + 1);
                enter(Phase.LOWER);
                break;
            case LOWER:
                if (elapsed < FlowerPickup.LOWER_SECONDS) break;
                staging = FlowerPickup.staging(isBlue(), flowerIndex);
                approach = FlowerPickup.approach(isBlue(), flowerIndex);
                status = "Approaching flower " + (flowerIndex + 1);
                drive(Phase.APPROACH, approach);
                break;
            case APPROACH:
                if (arrived(pose)) {
                    intake.setPower(1);
                    status = "Collecting flower " + (flowerIndex + 1);
                    pickup = new FlowerPickup(approach, pose, now);
                    follower.manual(Math.max(0, Math.min(0.25, FlowerPickup.CREEP_POWER)), 0, 0);
                    enter(Phase.CREEP);
                } else if (elapsed >= 4) {
                    status = "Approach timeout";
                    park();
                }
                break;
            case CREEP:
                FlowerPickup.Result result = pickup.update(pose, now);
                if (result == FlowerPickup.Result.MOVING) break;
                stopDrive();
                status = "Flower " + (flowerIndex + 1) + ": " + result;
                if (result == FlowerPickup.Result.CONTACT) {
                    flower.setUp(true);
                    enter(Phase.UP);
                } else {
                    // No confirmed contact. Don't push harder or wiggle in free space.
                    drive(Phase.BACK_OUT, staging);
                }
                break;
            case UP:
                if (elapsed >= FlowerPickup.WIGGLE_UP_SECONDS) {
                    flower.setUp(false);
                    enter(Phase.DOWN);
                }
                break;
            case DOWN:
                if (elapsed >= FlowerPickup.WIGGLE_DOWN_SECONDS) {
                    drive(Phase.BACK_OUT, staging);
                }
                break;
            case BACK_OUT:
                if (arrived(pose)) {
                    if (now >= HiveGardenTuning.PARK_START_SECONDS) {
                        park();
                    } else {
                        intake.setPower(0);
                        flower.setUp(true);
                        flowerIndex++;
                        aim();
                    }
                } else if (elapsed >= 2) {
                    finish("Could not back away from flower");
                }
                break;
            case PARK:
                if (arrived(pose)) finish("Parked");
                break;
            default:
                break;
        }
    }

    private void enter(Phase next) {
        phase = next;
        phaseStart = clock.seconds();
    }

    private void aim() {
        status = flowerIndex == 2 ? "Tipped cell" : "Starting cell";
        shooter.spinUp();
        drive(Phase.AIM, shotPose(isBlue(), flowerIndex));
    }

    private void drive(Phase next, Pose target) {
        boolean fromWall = phase == Phase.INIT;
        Pose current = fromWall ? start : follower.pose();
        goal = target;
        enter(next);
        if (Math.hypot(current.x() - target.x(), current.y() - target.y()) < 0.5) {
            follower.hold(target);
            return;
        }
        List<Pose> points = route(next, fromWall ? wallExit(isBlue()) : current, target);
        if (points == null) {
            finish("No route to " + next);
            return;
        }
        if (fromWall) points.add(0, current);
        follower.follow(HiveGardenAuto.pathThrough(points));
    }

    private List<Pose> route(Phase next, Pose current, Pose target) {
        if (next == Phase.APPROACH && shiftedPickup()) {
            List<Pose> points = map.route(current, staging);
            if (points != null) points.add(target);
            return points;
        }
        if (next == Phase.BACK_OUT && shiftedPickup()) {
            // Back straight away from the flower, then undo the shift before turning.
            List<Pose> points = new ArrayList<>();
            points.add(current);
            if (Math.hypot(current.x() - approach.x(), current.y() - approach.y()) > 0.5) {
                points.add(approach);
            }
            points.add(target);
            return points;
        }
        if (next == Phase.AIM && isBlue() && flowerIndex == 2) {
            Pose turn = blueFinalTurn();
            if (!map.segmentAllowed(turn, target)) return null;
            List<Pose> points = map.route(current, turn);
            if (points != null) points.add(target);
            return points;
        }
        if (next == Phase.PARK && shiftedPickup() && !map.onOurSide(current.x())) {
            // Parking cutoff during the final slide or before the creep.
            List<Pose> points = map.route(staging, target);
            if (points != null) points.add(0, current);
            return points;
        }
        return map.route(current, target);
    }

    private boolean arrived(Pose pose) {
        return !follower.isBusy() && Math.hypot(pose.x() - goal.x(), pose.y() - goal.y()) <= 1.5
                && Math.abs(HiveGardenAuto.normalize(pose.heading() - goal.heading())) <= Math.toRadians(4);
    }

    private void park() {
        intake.setPower(0);
        shooter.finishShooting();
        flower.setUp(true);
        drive(Phase.PARK, park);
    }

    private void stopDrive() {
        follower.stop();
        follower.drivetrain.stop();
    }

    private void finish(String reason) {
        status = reason;
        phase = Phase.DONE;
        stop();
    }

    @Override public final void stop() {
        if (follower != null) stopDrive();
        Constants.drivetrainConfig.manualBrakeMode.set(previousBrakeMode);
        if (intake != null) intake.setPower(0);
        if (shooter != null) {
            shooter.finishShooting();
            shooter.stop();
        }
        if (flower != null && phase != Phase.INIT) flower.setUp(true);
        if (poseMemory != null) poseMemory.finishAuto();
    }

    private void showTelemetry() {
        telemetry.addData("Phase", phase);
        telemetry.addData("Status", status);
        telemetry.addData("Pinpoint", pinpoint.getDeviceStatus());
        if (phase == Phase.INIT) {
            telemetry.addData("Start X / Y / deg", "%.1f / %.1f / %.1f",
                    start.x(), start.y(), (Math.toDegrees(start.heading()) + 360) % 360);
            telemetry.addData("Shot target (ticks/s)", "%.0f", shooter.baseTarget());
            telemetry.addData("Clear / lower (s)", "%.2f / %.2f",
                    FlowerPickup.CLEAR_BALL_SECONDS, FlowerPickup.LOWER_SECONDS);
            telemetry.addData("Flower 2 approach X (in)", "%.1f", FlowerPickup.approach(isBlue(), 1).x());
        }
        telemetry.addData("Pose", follower.pose());
        telemetry.addData("Seconds", "%.2f", clock.seconds());
        if (phase == Phase.CREEP) {
            telemetry.addData("Forward (in)", "%.2f", pickup.progress(follower.pose()));
        }
        shooter.addTelemetry(telemetry);
        telemetry.update();
    }
}
