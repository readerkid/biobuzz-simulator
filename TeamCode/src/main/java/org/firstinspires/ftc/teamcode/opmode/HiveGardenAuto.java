package org.firstinspires.ftc.teamcode.opmode;

import static com.pedropathing.api.Paths.line;
import static com.pedropathing.api.Paths.path;
import static com.pedropathing.ivy.commands.Commands.instant;
import static com.pedropathing.ivy.commands.Commands.lazy;
import static com.pedropathing.ivy.commands.Commands.waitMs;
import static com.pedropathing.ivy.commands.Commands.waitUntil;
import static com.pedropathing.ivy.groups.Groups.race;
import static com.pedropathing.ivy.groups.Groups.sequential;
import static com.pedropathing.ivy.pedro.PedroCommands.follow;

import com.bylazar.telemetry.JoinedTelemetry;
import com.bylazar.telemetry.PanelsTelemetry;
import com.pedropathing.follower.Follower;
import com.pedropathing.ivy.Command;
import com.pedropathing.ivy.Scheduler;
import com.pedropathing.math.Pose;
import com.pedropathing.paths.Path;
import com.qualcomm.hardware.limelightvision.LLResult;
import com.qualcomm.hardware.limelightvision.LLResultTypes;
import com.qualcomm.hardware.limelightvision.Limelight3A;
import com.qualcomm.robotcore.eventloop.opmode.OpMode;
import com.qualcomm.robotcore.hardware.ColorSensor;
import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.hardware.DcMotorSimple;
import com.qualcomm.robotcore.hardware.Gamepad;
import com.qualcomm.robotcore.util.ElapsedTime;

import org.firstinspires.ftc.teamcode.RobotConfig;
import org.firstinspires.ftc.teamcode.pedro.AllianceAutonomousPaths;
import org.firstinspires.ftc.teamcode.pedro.Constants;

import java.util.ArrayList;
import java.util.List;

import static org.firstinspires.ftc.teamcode.opmode.HiveGardenTuning.*;

/**
 * BIOBUZZ autonomous:
 * <ol>
 * <li>Shoots the preloads from the alliance shooting pose.</li>
 * <li>Sweeps the four POLLEN out of our GARDEN.</li>
 * <li>Returns to the shooting pose and checks the HIVE with Limelight pipeline 1.</li>
 * <li>Not tipped: shoots there. Tipped: the other CELL is up now, so it drives around the HIVE
 * to the matching pose on the far side and shoots from there.</li>
 * <li>Switches to pipeline 0 and searches for more POLLEN, only on our side of the field and
 * keeping clear of the HIVE legs ({@link OwnSidePollenSearch}, {@link HiveSideMap}).</li>
 * <li>At {@link HiveGardenTuning#PARK_START_SECONDS} it drives around the HIVE to the LOADING
 * ZONE park pose, keeping the same clearances.</li>
 * </ol>
 *
 * <p>Field coordinates are Pedro inches: X=0 is the red ALLIANCE wall, Y=0 the audience wall.
 * Blue geometry is written out below; red uses the same geometry rotated 180 degrees about the
 * field center, the way the team mirrored its other red routes.
 */
public abstract class HiveGardenAuto extends OpMode {
    static final int HIVE_PIPELINE_INDEX = 1;
    static final double AUTO_LIMIT_SECONDS = 30;

    private static final int MAX_TRIM_POINTS = 10;
    private static final double TICKS_PER_POINT =
            TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND / 100;

    private static final double POSITION_TOLERANCE = 1.5;
    private static final double HEADING_TOLERANCE = Math.toRadians(5);
    private static final double SETTLE_TIMEOUT_SECONDS = 4.0;
    static final double HALF_ROBOT = RobotConfig.ROBOT_LENGTH_INCHES / 2;

    // Each HIVE's two CELLs, from Blue/RedPedroTurretTeleOp: blue at X 83 with its starting
    // upward CELL at Y 83 and the other at Y 55; red at X 57, upward Y 57, other Y 83.
    static final double BLUE_HIVE_X = 83, BLUE_UP_CELL_Y = 83, BLUE_OTHER_CELL_Y = 55;
    static final double RED_HIVE_X = 57, RED_UP_CELL_Y = 57, RED_OTHER_CELL_Y = 83;

    // AprilTag IDs from manual 9.9: blue rear CELL 42-45, blue audience CELL 38-41,
    // red rear CELL 30-33, red audience CELL 34-37. Each alliance aims at the CELL that
    // starts up: blue rear, red audience. See HiveGardenTuning for the tipped rule.
    static final int[] BLUE_AIMED_CELL_TAGS = {42, 43, 44, 45};
    static final int[] RED_AIMED_CELL_TAGS = {34, 35, 36, 37};
    private static final double MAX_FRAME_AGE_MS = 150;

    // Blue GARDEN and detour waypoints, built from the Panels values when called.
    static double gardenSweepY() { return 144 - HALF_ROBOT - GARDEN_WALL_GAP; }
    static Pose blueGardenApproach() { return new Pose(GARDEN_START_X, GARDEN_APPROACH_Y, 0); }
    static Pose blueGardenWall() { return new Pose(GARDEN_START_X, gardenSweepY(), 0); }
    static Pose blueGardenCorner() { return new Pose(144 - HALF_ROBOT + GARDEN_PUSH, gardenSweepY(), 0); }
    static Pose blueGardenExit() { return new Pose(GARDEN_EXIT_X, GARDEN_EXIT_Y, 0); }
    static Pose blueDetourNorth() { return new Pose(DETOUR_X, DETOUR_NORTH_Y, Math.toRadians(270)); }
    static Pose blueDetourSouth() { return new Pose(DETOUR_X, DETOUR_SOUTH_Y, Math.toRadians(90)); }

    enum HiveCheck { NOT_TIPPED, TIPPED, NO_DECISION }

    private final ElapsedTime timer = new ElapsedTime();
    private final ElapsedTime spinTimer = new ElapsedTime();
    private final Gamepad previousButtons = new Gamepad();
    private Follower follower;
    private DcMotorEx intake;
    private AutoShooter shooter;
    private ShooterSize shooterSize;
    private String shotSpeed = "-";
    private Limelight3A limelight;
    private ColorSensor transferColor;
    private AllianceAutonomousPaths route;
    private HiveSideMap map;
    private OwnSidePollenSearch search;
    private Pose shootingPose;
    private Pose otherSidePose;
    private Command routine;
    private int trimPoints;
    private String phase = "INIT";
    private String stopReason = "NONE";
    private HiveCheck hiveCheck = HiveCheck.NO_DECISION;
    // The HIVE tipped too late to go around, so the robot is still full.
    private boolean keptPollen;
    private int hiveFrames;
    private int hiveFramesWithAimedTags;
    private double lastFrameTimestamp = Double.NaN;
    private String lastTagsSeen = "none";
    private Double previousHoldTranslationScale;
    private Double previousHoldHeadingScale;

    protected abstract AllianceAutonomousPaths createPaths();

    protected abstract boolean isBlue();

    // Robot-center X at or below this stops the run; 0 means no limit.
    protected double minimumFieldX() { return 0; }

    /** Blue poses as-is; red poses rotated 180 degrees about the field center. */
    final Pose forAlliance(Pose bluePose) {
        return isBlue() ? bluePose : rotateAboutFieldCenter(bluePose);
    }

    static Pose rotateAboutFieldCenter(Pose pose) {
        return new Pose(144 - pose.x(), 144 - pose.y(), normalize(pose.heading() + Math.PI));
    }

    /**
     * The shooting pose reflected across the line midway between the HIVE's two CELLs, keeping
     * the same X so the robot stays on our side of the field. It is the same distance from the
     * other CELL, so the same flywheel speed works, and the heading is turned so the fixed
     * turret points at the other CELL at the same angle as before.
     */
    static Pose otherSidePose(Pose shooting, double hiveX, double cellY, double otherCellY) {
        double y = cellY + otherCellY - shooting.y();
        double bearing = Math.atan2(cellY - shooting.y(), hiveX - shooting.x()) - shooting.heading();
        double heading = Math.atan2(otherCellY - y, hiveX - shooting.x()) - bearing;
        return new Pose(shooting.x(), y, normalize(heading));
    }

    static HiveCheck decide(int frames, int framesWithAimedCellTags) {
        return decide(frames, framesWithAimedCellTags, AIMED_TAGS_VISIBLE_MEANS_TIPPED);
    }

    /** Goes by whether most fresh pipeline 1 frames show the aimed CELL's tags. */
    static HiveCheck decide(int frames, int framesWithAimedCellTags, boolean visibleMeansTipped) {
        if (frames < MIN_HIVE_FRAMES) return HiveCheck.NO_DECISION;
        boolean visible = framesWithAimedCellTags * 2 > frames;
        return visible == visibleMeansTipped ? HiveCheck.TIPPED : HiveCheck.NOT_TIPPED;
    }

    static boolean showsAimedCell(List<Integer> ids, List<Double> areas, int[] aimedTags) {
        for (int i = 0; i < ids.size(); i++) {
            if (areas.get(i) < MIN_TAG_AREA_PERCENT) continue;
            for (int tag : aimedTags) {
                if (ids.get(i) == tag) return true;
            }
        }
        return false;
    }

    /** One Pedro path through the points, turning gradually between their headings. */
    static Path pathThrough(List<Pose> points) {
        Path[] legs = new Path[points.size() - 1];
        for (int i = 1; i < points.size(); i++) {
            Pose a = points.get(i - 1), b = points.get(i);
            legs[i - 1] = line(a, b).linear(a, b);
        }
        return legs.length == 1 ? legs[0] : path(legs);
    }

    // Runs cleanup when the body ends for any reason. A Sequential's own end forwards the
    // end to its children, and setEnd replaces that, so wrap it instead of overriding it.
    private static Command withCleanup(Command body, Runnable cleanup) {
        return Command.build()
                .setStart(body::start)
                .setExecute(body::execute)
                .setDone(body::done)
                .setEnd(reason -> {
                    body.end(reason);
                    cleanup.run();
                });
    }

    @Override
    public final void init() {
        telemetry = new JoinedTelemetry(telemetry, PanelsTelemetry.INSTANCE.getFtcTelemetry());
        Scheduler.reset();
        Constants.drivetrainConfig.manualBrakeMode.set(true);
        // The search turns in place with hold(pose, true), like Pedro Pollen Shoot And Park.
        previousHoldTranslationScale = Constants.foresightConfig.holdPointTranslationalScaling.get();
        previousHoldHeadingScale = Constants.foresightConfig.holdPointHeadingScaling.get();
        PedroPollenShootAndPark.configureTurnOnlyHolds(Constants.foresightConfig);
        route = createPaths();
        map = new HiveSideMap(isBlue());
        follower = Constants.create(hardwareMap);
        follower.holdEnd.set(true);
        follower.setPose(route.start);
        intake = hardwareMap.get(DcMotorEx.class, RobotConfig.INTAKE_MOTOR);
        intake.setPower(0);
        // Matches the other autos: positive power pulls pollen in and feeds the shooter.
        intake.setDirection(DcMotorSimple.Direction.REVERSE);
        shootingPose = route.shooting;
        otherSidePose = isBlue()
                ? otherSidePose(shootingPose, BLUE_HIVE_X, BLUE_UP_CELL_Y, BLUE_OTHER_CELL_Y)
                : otherSidePose(shootingPose, RED_HIVE_X, RED_UP_CELL_Y, RED_OTHER_CELL_Y);
        shooter = new AutoShooter(hardwareMap, aimedShotSpeed(false));
        shooterSize = new ShooterSize(hardwareMap);
        transferColor = hardwareMap.get(ColorSensor.class, RobotConfig.TRANSFER_COLOR_SENSOR);
        transferColor.enableLed(true);
        limelight = hardwareMap.get(Limelight3A.class, RobotConfig.LIMELIGHT);
        limelight.pipelineSwitch(HIVE_PIPELINE_INDEX);
        limelight.start();
        search = new OwnSidePollenSearch(follower, limelight, intake, transferColor, map, timer::seconds);
        trimPoints = 0;
        previousButtons.copy(gamepad1);
        showTelemetry();
    }

    @Override
    public final void init_loop() {
        // Same flywheel trim controls as Red/Blue Shoot Leave Park.
        if (gamepad1.x && !previousButtons.x) {
            trimPoints = 0;
        } else {
            int change = (gamepad1.dpad_up && !previousButtons.dpad_up ? 1 : 0)
                    - (gamepad1.dpad_down && !previousButtons.dpad_down ? 1 : 0)
                    + (gamepad1.dpad_right && !previousButtons.dpad_right ? 5 : 0)
                    - (gamepad1.dpad_left && !previousButtons.dpad_left ? 5 : 0);
            trimPoints = Math.max(-MAX_TRIM_POINTS, Math.min(MAX_TRIM_POINTS, trimPoints + change));
        }
        previousButtons.copy(gamepad1);
        follower.update();
        double target = shooter.baseTarget() + trimPoints * TICKS_PER_POINT;
        telemetry.addData("Flywheel speed", "Trim %+d points | Target %.0f%% (%.0f ticks/s)",
                trimPoints, target / TICKS_PER_POINT, target);
        telemetry.addLine("D-pad up/down adjusts 1 point. Right/left adjusts 5. X resets.");
        // Lets the calibrator see what pipeline 1 reports from the starting spot.
        sampleHive();
        showTelemetry();
    }

    @Override
    public final void start() {
        follower.setPose(route.start);
        timer.reset();
        shooter.start(!isBlue(), trimPoints * TICKS_PER_POINT);
        // Pollen opening, set after START like the TeleOps (nothing moves during INIT).
        shooterSize.set(false);
        keptPollen = false;
        Command scoring = withCleanup(sequential(
                // 1. Preloads.
                instant(() -> {
                    phase = "TO SHOOTING POSE";
                    spinUp();
                }),
                lazy(() -> driveTo(shootingPose, SETTLE_TIMEOUT_SECONDS)),
                lazy(this::shoot),
                // 2. GARDEN pollen.
                lazy(this::sweepGarden),
                // 3. Back to the shooting pose, flywheel spinning on the way.
                instant(() -> {
                    phase = "RETURN TO SHOOTING POSE";
                    spinUp();
                }),
                lazy(() -> driveTo(shootingPose, SETTLE_TIMEOUT_SECONDS)),
                // 4. Is the CELL we aim at still up?
                lazy(this::checkHive),
                // 5. Shoot here, or go around the HIVE and shoot from the other side.
                lazy(this::shootAfterCheck),
                // 6. Look for more POLLEN on our side until it is time to park. Skipped when
                // the robot kept its POLLEN because the HIVE tipped too late to go around.
                lazy(() -> keptPollen ? instant(() -> { }) : Command.build()
                        .setStart(() -> {
                            phase = "SEARCHING FOR POLLEN";
                            search.begin(isBlue());
                        })
                        .setExecute(search::update)
                        .setDone(search::full)
                        .setEnd(reason -> search.end()))),
                () -> {
                    intake.setPower(0);
                    shooter.finishShooting();
                    stopDrive();
                });
        routine = sequential(
                scoring.until(() -> timer.seconds() >= PARK_START_SECONDS),
                // 7. Park, cut off at the end of AUTO.
                lazy(this::park).until(() -> timer.seconds() >= AUTO_LIMIT_SECONDS),
                instant(() -> finish("ROUTINE COMPLETE")));
        Scheduler.schedule(routine);
    }

    @Override
    public final void loop() {
        Pose pose = follower.pose();
        if (!Double.isFinite(pose.x()) || !Double.isFinite(pose.y())
                || !Double.isFinite(pose.heading())) {
            cancelAndFinish("INVALID POSE");
        } else if (minimumFieldX() > 0 && pose.x() <= minimumFieldX()) {
            cancelAndFinish("BLUE X BOUNDARY");
        } else if (isBlue() ? pose.x() < HiveSideMap.MIDLINE + HiveSideMap.ROBOT_RADIUS
                : pose.x() > HiveSideMap.MIDLINE - HiveSideMap.ROBOT_RADIUS) {
            // Stop before any part of the square robot can cross the midline. Planned poses
            // keep a full robot radius plus MIDLINE_CLEARANCE from it.
            cancelAndFinish("CROSSED MIDLINE");
        } else if (timer.seconds() >= AUTO_LIMIT_SECONDS) {
            cancelAndFinish("30 SECOND STOP");
        } else {
            Scheduler.execute();
        }
        follower.update();
        // With a tuned speed, AutoShooter only regulates the flywheel from here.
        shooter.update();
        showTelemetry();
    }

    // Speed for the shot from the shooting pose or the other side: both are about 37.2in from
    // their CELL, so both use the shared autonomous speed (PollenShotSpeed.AUTO_POLLEN_PERCENT).
    private double aimedShotSpeed(boolean otherSide) {
        Pose from = otherSide ? otherSidePose : shootingPose;
        double cellX = isBlue() ? BLUE_HIVE_X : RED_HIVE_X;
        double cellY = isBlue() ? (otherSide ? BLUE_OTHER_CELL_Y : BLUE_UP_CELL_Y)
                : (otherSide ? RED_OTHER_CELL_Y : RED_UP_CELL_Y);
        shotSpeed = String.format(java.util.Locale.US, "%s: %.1fin, %.1f%% before trim",
                otherSide ? "other side" : "shooting pose", Math.hypot(cellX - from.x(), cellY - from.y()),
                PollenShotSpeed.autoTarget() / TICKS_PER_POINT);
        return PollenShotSpeed.forAutoShooter();
    }

    private void spinUp() {
        shooter.spinUp();
        spinTimer.reset();
    }

    // Feeds the held pollen once the flywheel has had its spin-up time, which usually
    // passed while driving.
    private Command shoot() {
        phase = "SHOOTING";
        return sequential(
                waitUntil(() -> spinTimer.seconds() >= SPIN_UP_SECONDS),
                instant(() -> {
                    shooter.openBlocker();
                    intake.setPower(1);
                }),
                waitMs(FEED_SECONDS * 1000))
                .setEnd(reason -> {
                    intake.setPower(0);
                    shooter.finishShooting();
                });
    }

    private Command sweepGarden() {
        Pose approach = forAlliance(blueGardenApproach());
        Pose wall = forAlliance(blueGardenWall());
        Pose corner = forAlliance(blueGardenCorner());
        Pose exit = forAlliance(blueGardenExit());
        return sequential(
                instant(() -> phase = "TO GARDEN"),
                driveTo(approach, SETTLE_TIMEOUT_SECONDS),
                instant(() -> {
                    phase = "GARDEN SWEEP";
                    intake.setPower(1);
                }),
                driveTo(wall, GARDEN_DRIVE_IN_SECONDS),
                // The corner leg ends pressed into the wall when its timeout runs out.
                driveTo(corner, GARDEN_SWEEP_SECONDS),
                waitMs(GARDEN_DWELL_SECONDS * 1000),
                instant(() -> phase = "LEAVING GARDEN"),
                driveTo(exit, SETTLE_TIMEOUT_SECONDS),
                instant(() -> intake.setPower(0)));
    }

    private Command checkHive() {
        phase = "CHECKING HIVE";
        hiveFrames = 0;
        hiveFramesWithAimedTags = 0;
        return sequential(
                instant(() -> follower.hold(shootingPose)),
                race(
                        Command.build().setExecute(this::sampleHive).setDone(() -> false),
                        waitMs(HIVE_CHECK_SECONDS * 1000)),
                instant(() -> {
                    hiveCheck = decide(hiveFrames, hiveFramesWithAimedTags);
                    // Done with the HIVE; the search needs the POLLEN pipeline.
                    limelight.pipelineSwitch(RobotConfig.POLLEN_PIPELINE_INDEX);
                }));
    }

    // Counts each fresh pipeline 1 frame once, and whether it shows the aimed CELL's tags.
    private void sampleHive() {
        LLResult result = limelight.getLatestResult();
        if (result == null || result.getPipelineIndex() != HIVE_PIPELINE_INDEX
                || result.getStaleness() > MAX_FRAME_AGE_MS
                || result.getTimestamp() == lastFrameTimestamp) {
            return;
        }
        lastFrameTimestamp = result.getTimestamp();
        List<LLResultTypes.FiducialResult> tags = result.getFiducialResults();
        List<Integer> ids = new ArrayList<>();
        List<Double> areas = new ArrayList<>();
        if (tags != null) {
            for (LLResultTypes.FiducialResult tag : tags) {
                ids.add(tag.getFiducialId());
                areas.add(tag.getTargetArea());
            }
        }
        lastTagsSeen = ids.isEmpty() ? "none" : ids.toString();
        hiveFrames++;
        if (showsAimedCell(ids, areas, isBlue() ? BLUE_AIMED_CELL_TAGS : RED_AIMED_CELL_TAGS)) {
            hiveFramesWithAimedTags++;
        }
    }

    private Command shootAfterCheck() {
        if (hiveCheck != HiveCheck.TIPPED) {
            // NO_DECISION (no usable frames) shoots here, the same as not tipped.
            return lazy(this::shoot);
        }
        if (timer.seconds() > LAST_DETOUR_START_SECONDS) {
            // A tipped CELL points down; keep the pollen for TELEOP instead.
            return instant(() -> {
                shooter.finishShooting();
                phase = "TIPPED, NO TIME TO GO AROUND: KEEPING POLLEN";
                keptPollen = true;
            });
        }
        Pose current = follower.pose();
        Pose north = forAlliance(blueDetourNorth());
        Pose south = forAlliance(blueDetourSouth());
        Path around = path(
                line(current, north).linear(current, north),
                line(north, south).linear(north, south),
                line(south, otherSidePose).linear(south, otherSidePose));
        return sequential(
                instant(() -> {
                    phase = "GOING AROUND HIVE";
                    // The other CELL: TeleOp's speed for that shot.
                    shooter.setTunedSpeed(aimedShotSpeed(true));
                }),
                race(sequential(follow(follower, around), waitUntil(this::settledAtOtherSide)),
                        waitMs(DETOUR_TIMEOUT_SECONDS * 1000)),
                lazy(() -> {
                    if (settledAtOtherSide()) return shoot();
                    // The detour timed out and Ivy's follow keeps driving after a race timeout:
                    // stop, and keep the POLLEN instead of shooting from the wrong place.
                    return instant(() -> {
                        stopDrive();
                        shooter.finishShooting();
                        phase = "DETOUR TIMEOUT: KEEPING POLLEN";
                        keptPollen = true;
                    });
                }));
    }

    private boolean settledAtOtherSide() {
        return !follower.isBusy() && settled(follower.pose(), otherSidePose);
    }

    // Around the HIVE legs to the team's LOADING ZONE park pose, same clearances as the search.
    private Command park() {
        phase = "PARKING";
        intake.setPower(0);
        Pose current = follower.pose();
        Pose parkPose = route.park;
        // Already in the LOADING ZONE by position: no hold here, because the routine's next
        // step ends the run and stops the drivetrain.
        if (near(current, parkPose)) return instant(() -> { });
        List<Pose> points = map.route(current, parkPose);
        if (points == null) {
            return instant(() -> {
                phase = "NO SAFE PARK ROUTE: HOLDING";
                finish("NO SAFE PARK ROUTE");
            });
        }
        return sequential(follow(follower, pathThrough(points)), waitUntil(() -> !follower.isBusy()));
    }

    // Straight line with the heading turning along the way; ends once settled at the target
    // or when the timeout runs out.
    private Command driveTo(Pose target, double timeoutSeconds) {
        return lazy(() -> {
            Pose current = follower.pose();
            if (settled(current, target)) return instant(() -> follower.hold(target));
            return sequential(
                    race(
                            sequential(follow(follower, line(current, target).linear(current, target)),
                                    waitUntil(() -> !follower.isBusy() && settled(follower.pose(), target))),
                            waitMs(timeoutSeconds * 1000)),
                    // Ivy's follow keeps driving after a race timeout. A natural finish waits
                    // for !follower.isBusy() and settled(); anything else is a timeout, so
                    // stop the drivetrain before the next step (shoot, dwell or turn) runs.
                    instant(() -> {
                        if (follower.isBusy() || !settled(follower.pose(), target)) stopDrive();
                    }));
        });
    }

    private static boolean near(Pose pose, Pose target) {
        return Math.hypot(pose.x() - target.x(), pose.y() - target.y()) <= POSITION_TOLERANCE;
    }

    private static boolean settled(Pose pose, Pose target) {
        return near(pose, target)
                && Math.abs(normalize(pose.heading() - target.heading())) <= HEADING_TOLERANCE;
    }

    static double normalize(double radians) {
        return Math.atan2(Math.sin(radians), Math.cos(radians));
    }

    private void stopDrive() {
        follower.stop();
        follower.drivetrain.stop();
    }

    private void showTelemetry() {
        telemetry.addData("Phase", phase);
        telemetry.addData("Stop reason", stopReason);
        telemetry.addData("Seconds", "%.1f", timer.seconds());
        telemetry.addData("Hive check", "%s (%d of %d frames show aimed CELL tags)",
                hiveCheck, hiveFramesWithAimedTags, hiveFrames);
        telemetry.addData("Pipeline 1 tags seen", lastTagsSeen);
        telemetry.addData("Shooting pose", route.shooting);
        telemetry.addData("Other side pose", otherSidePose);
        telemetry.addData("Shot speed", shotSpeed);
        telemetry.addData("Our side limit (robot center X)", "%.1f", map.sideLimitX());
        telemetry.addData("Pose", follower.pose());
        if ("SEARCHING FOR POLLEN".equals(phase)) search.addTelemetry(telemetry);
        if (shooter != null) shooter.addTelemetry(telemetry);
        telemetry.update();
    }

    private void cancelAndFinish(String reason) {
        if (routine != null) Scheduler.cancel(routine);
        finish(reason);
    }

    private void finish(String reason) {
        if ("NONE".equals(stopReason)) stopReason = reason;
        intake.setPower(0);
        shooter.finishShooting();
        stopDrive();
    }

    @Override
    public final void stop() {
        if (routine != null) Scheduler.cancel(routine);
        Scheduler.reset();
        if (follower != null) stopDrive();
        if (intake != null) intake.setPower(0);
        if (shooter != null) {
            shooter.finishShooting();
            shooter.stop();
        }
        if (limelight != null) {
            // Leave the camera on the pollen pipeline the other modes expect.
            limelight.pipelineSwitch(RobotConfig.POLLEN_PIPELINE_INDEX);
            limelight.stop();
        }
        // Don't carry the turn-only hold setting into another OpMode.
        if (previousHoldTranslationScale != null) {
            Constants.foresightConfig.holdPointTranslationalScaling.set(previousHoldTranslationScale);
            Constants.foresightConfig.holdPointHeadingScaling.set(previousHoldHeadingScale);
        }
    }
}
