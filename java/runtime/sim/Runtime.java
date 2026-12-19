package sim;

import com.qualcomm.robotcore.eventloop.opmode.LinearOpMode;
import com.qualcomm.robotcore.eventloop.opmode.OpMode;
import com.qualcomm.robotcore.hardware.CRServo;
import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.hardware.Servo;
import com.qualcomm.robotcore.hardware.SimDcMotor;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

public final class Runtime {
    private static Runtime instance;
    private static final double DT = 0.02;
    private static final double DRIVE_MOTOR_TIME_CONSTANT = 0.06;
    private static final double HIVE_TIP_SWING = Math.PI / 3;
    private static final double HIVE_TIP_ANIMATION_SECONDS = 0.36;
    private static final double HIVE_PIVOT_Y = 72.0;
    private static final double HIVE_PIVOT_Z = 43.95;
    private static final double HIVE_DOWN_Z = 36.230;
    private static final double FIELD = 144;
    private static final double GRAVITY = 386.09;
    // TeamCode measures the shooter flywheel saturating at 2260-2300 ticks/s
    // (TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND = 2300).
    private static final double SHOOTER_FULL_SPEED_TICKS_PER_SECOND = 2300.0;
    // Full-speed launch speed calibrated to the TeamCode autonomous pollen
    // tuning: 56% of 2300 ticks/s hits the CELL opening from the 37.2 in
    // shooting pose. From the top flywheel/hood launch gap, 56% gives about
    // 230 in/s and passes through both alliance openings; the default OpMode's
    // untuned full-speed command is not a calibrated shot.
    private static final double SHOOTER_FULL_EXIT_SPEED = 410.0;
    private static final double POLLEN_LAUNCH_DEGREES = 60.0;
    private static final double NECTAR_LAUNCH_DEGREES = 57.0;
    private static final int AUTO_TICKS = 1500;
    private static final int TRANSITION_TICKS = 400;
    private static final int TELEOP_TICKS = 6000;
    private static final int TOTAL_TICKS = AUTO_TICKS + TRANSITION_TICKS + TELEOP_TICKS;
    private static final int TELEOP_START_TICK = AUTO_TICKS + TRANSITION_TICKS;
    private static final int NECTAR_UNLOCK_TICK = TELEOP_START_TICK + (TELEOP_TICKS - 3000);
    private static final double WHEEL_RADIUS_INCHES = 104.0 / (2 * 25.4);
    // Default motor type: goBILDA 5202/5203 Yellow Jacket 312 RPM. Its defaults
    // match the original simulated motor (537.7 ticks/rev, 2800 ticks/s).
    private static final double DEFAULT_TICKS_PER_REVOLUTION = 537.7;
    private static final double DEFAULT_MAX_TICKS_PER_SECOND = 2800.0;
    private static final double DEFAULT_FREE_RPM =
            DEFAULT_MAX_TICKS_PER_SECOND * 60.0 / DEFAULT_TICKS_PER_REVOLUTION;
    private static final int[] MOTOR_ROLES = {0, 1, 2, 3, 4, 6, 7};
    private static final int[] DEFAULT_ORIENTATIONS = {-1, 1, -1, 1, 1, 1, -1, 1, 1};

    private record MotorSpec(String id, String label, double freeRpm,
            double ticksPerRev, double maxTicksPerSecond) {
        double speedScale() { return freeRpm / DEFAULT_FREE_RPM; }
    }

    private static final MotorSpec DEFAULT_MOTOR_SPEC = new MotorSpec(
            "gobilda312", "goBILDA 312 RPM", DEFAULT_FREE_RPM,
            DEFAULT_TICKS_PER_REVOLUTION, DEFAULT_MAX_TICKS_PER_SECOND);
    // CELL opening geometry from the official BIOBUZZ field CAD (am-5850).
    // Opening profile is a 20 x 14 in. gable/pentagon; plane tilts ~30 deg from vertical.
    private static final double OPENING_X = 84.708;
    private static final double OPENING_Y = 88.623;
    private static final double OPENING_Z = 57.302;
    private static final double OPENING_HALF_WIDTH = 9.95;
    private static final double OPENING_BOTTOM = -4.58;
    private static final double OPENING_SHOULDER = 2.80;
    private static final double OPENING_PEAK = 9.32;
    private static final double OPENING_DEPTH = 11.0;
    private static final double OPENING_NORMAL_H = 0.8720;
    private static final double OPENING_NORMAL_Z = 0.4895;
    private static final double OPENING_TILT_DEGREES = 29.3;
    private static final double LOADING_ZONE_X = 132.0;
    private static final double LOADING_ZONE_Y0 = 25.0;
    private static final double LOADING_ZONE_Y1 = 48.0;
    private static final double[][] FLOWERS = {{140, 96}, {48, 140}, {4, 48}, {96, 4}};
    private static final double[] HIVE_BRACE_X = {47.7, 96.7};
    private static final double HIVE_BRACE_CENTER_Y = 72.0;
    private static final double HIVE_BRACE_HALF_LENGTH = 19.5;
    private static final double HIVE_BRACE_HALF_WIDTH = 0.7;
    private static final double FLOWER_RADIUS = 4.9;
    private static final double FLOWER_STRUCTURE_RADIUS = 4.2;
    private static final double FLOWER_OPENING_RADIUS = 2.6;
    // Middle ring sits about 4.0-5.35 in above tiles; top opening is 21.5 in.
    private static final double FLOWER_SCORING_BOTTOM = 5.35;
    private static final double FLOWER_SCORING_TOP = 20.35;
    private static final double FLOWER_TOP_Z = 21.5;
    private static final double POLLEN_RADIUS = 1.425;
    private static final double NECTAR_RADIUS = 1.81;
    private static final double[] HIVE_CELLS = {
            84.708, 88.623, 0.8720, 0.4895,
            84.808, 52.126, -0.8599, -0.5104,
            59.292, 55.377, -0.8720, 0.4895,
            59.192, 91.874, 0.8599, -0.5104,
    };
    private double[][][] hiveCellPolygons = new double[0][][];

    private record Location(double x, double y) {
        Location mirror() { return new Location(FIELD - x, FIELD - y); }
    }

    private static final class Flower {
        final double x, y;
        final List<Piece> contents = new ArrayList<>();
        double top;

        Flower(double x, double y) {
            this.x = x;
            this.y = y;
        }
    }

    private static final class Piece {
        double x, y, height, vx, vy, vz;
        int kind;
        Shot shot;

        Piece(double x, double y, int kind) {
            this.x = x;
            this.y = y;
            this.kind = kind;
        }
    }

    private static final class Shot {
        final int id, kind;
        final double launch;
        final double launchSpeed, launchAngle;
        final List<double[]> points = new ArrayList<>();
        double closestDistance = Double.POSITIVE_INFINITY;
        double closestHeight = Double.NaN;
        double closestTime = Double.NaN, closestX, closestY;
        double outcomeX = Double.NaN, outcomeY, outcomeZ;
        String outcome = "";
        double outcomeAt = -1;
        boolean planeCrossed;
        double crossTime, crossH, crossK, crossX, crossY, crossZ;
        String crossOutcome = "";
        double firstCrossTime = Double.NaN, firstCrossX, firstCrossY, firstCrossZ;

        Shot(int id, int kind, double launch, double x, double y, double height,
                double launchSpeed, double launchAngle) {
            this.id = id;
            this.kind = kind;
            this.launch = launch;
            this.launchSpeed = launchSpeed;
            this.launchAngle = launchAngle;
            record(launch, x, y, height);
        }

        void record(double time, double x, double y, double height) {
            double[] point = {time, x, y, height};
            if (!points.isEmpty() && Math.abs(points.get(points.size() - 1)[0] - time) < 1e-9) {
                points.set(points.size() - 1, point);
            } else {
                points.add(point);
            }
        }

        void finish(String result, double time, double x, double y, double height) {
            if (outcome.isEmpty()) {
                outcome = result;
                outcomeAt = time;
                outcomeX = x;
                outcomeY = y;
                outcomeZ = height;
            }
        }
    }

    private final boolean red;
    private final int activeNectarKind;
    private double openingX, openingY, openingNormalY;
    private final String[] names;
    private final int[] polarity = new int[4];
    private final int[] orientations = new int[9];
    private final MotorSpec[] motorSpecs = new MotorSpec[9];
    private final double[] motorSpeedFactor = new double[9];
    private final String wheelLayout;
    private final Flower[] flowers = new Flower[FLOWERS.length];
    private final List<Piece> ground = new ArrayList<>();
    private final List<Piece> air = new ArrayList<>();
    private final List<Integer> cargo = new ArrayList<>();
    private final List<Shot> shots = new ArrayList<>();
    private int nextShotId = 1;
    private record LogEntry(double time, String message) {}

    private final List<LogEntry> events = new ArrayList<>();
    private final List<LogEntry> telemetry = new ArrayList<>();
    private final StringBuilder frames = new StringBuilder();
    private final double width, length;
    private final boolean realtime, feederOpensLow, pollenPortrait;
    private final int intakePolarity;
    private OpMode op;
    private int ticks, cellPollen, cellNectar, tips;
    private double driveFl, driveFr, driveBl, driveBr;
    private double hiveSwing, hiveSwingFrom, hiveSwingTo;
    private int hiveSwingTicks = -1;
    private double x, y, yaw, turret, hood, intake, shooter, shooterVelocity, cooldown;
    private double vx, vy, omega;
    private int intakeColor = -1, intakeColorUntil = -4;
    private long wallClockOrigin;
    private double wheelAngle, intakeAngle;
    private double frontLeftAngle, frontRightAngle, backLeftAngle, backRightAngle, shooterAngle;
    private boolean feederOpen;
    private boolean startedOnWall;
    private boolean contactWall;
    private boolean contactBrace;
    private boolean contactFlower;
    private boolean contactHive;
    private boolean finished;
    private int autoTips, autoLeave, autoPark, teleopPark;
    private int autoHive, teleopHive, flowerPoints, flowerPiecePoints, flowerBonusPoints;
    private int gardenPoints, gardenPiecesCount, cellPoints, cellPiecesCount;
    private int autoScore, teleopScore, totalScore;
    private int nectarEntered, g410Violations;
    private int lastG418LogTick = -100;
    private String flowerDetailJson = "[]";
    private final boolean hasExpectedStart;
    private final double expectedStartX, expectedStartY, expectedStartHeading;
    private boolean pinpointChecked;

    static final class AutoComplete extends Error {
        private static final long serialVersionUID = 1L;

        AutoComplete() { super(null, null, false, false); }
    }

    Runtime(String[] args) {
        red = args[1].equals("red");
        cellPollen = 0;
        cellNectar = 3;
        updateOpeningForTips();
        width = Double.parseDouble(args[6]);
        length = Double.parseDouble(args[7]);
        realtime = args.length > 9 && Boolean.parseBoolean(args[9]);
        intakePolarity = args.length > 10 ? Integer.parseInt(args[10]) : 1;
        feederOpensLow = args.length > 11 && Boolean.parseBoolean(args[11]);
        pollenPortrait = args.length > 12 && Boolean.parseBoolean(args[12]);
        hasExpectedStart = args.length > 15 && !args[13].isBlank()
                && !args[14].isBlank() && !args[15].isBlank();
        expectedStartX = hasExpectedStart ? Double.parseDouble(args[13]) : Double.NaN;
        expectedStartY = hasExpectedStart ? Double.parseDouble(args[14]) : Double.NaN;
        expectedStartHeading = hasExpectedStart ? Math.toRadians(Double.parseDouble(args[15])) : Double.NaN;
        activeNectarKind = red ? 2 : 1;
        yaw = Math.toRadians(Double.parseDouble(args[5]));
        double xMargin = wallRadius();
        double yMargin = (Math.abs(Math.sin(yaw)) * length + Math.abs(Math.cos(yaw)) * width) / 2;
        x = clamp(Double.parseDouble(args[3]), xMargin, FIELD - xMargin);
        y = clamp(Double.parseDouble(args[4]), yMargin, FIELD - yMargin);
        startedOnWall = x <= xMargin + 1e-6 || x >= FIELD - xMargin - 1e-6
                || y <= yMargin + 1e-6 || y >= FIELD - yMargin - 1e-6;
        names = args[2].split(",", -1);
        for (int i = 0; i < polarity.length; i++) {
            polarity[i] = args[8].charAt(i) == '-' ? -1 : 1;
        }
        if (args.length > 17 && args[17] != null && args[17].matches("[+-]{9}")) {
            for (int i = 0; i < orientations.length; i++) {
                orientations[i] = args[17].charAt(i) == '-' ? -1 : 1;
            }
        } else {
            for (int i = 0; i < polarity.length; i++) orientations[i] = polarity[i];
            orientations[4] = 1;
            orientations[5] = 1;
            orientations[6] = intakePolarity;
            orientations[7] = 1;
            orientations[8] = 1;
        }
        String[] motorTypeTokens = null;
        if (args.length > 16 && args[16] != null && !args[16].isBlank()) {
            motorTypeTokens = args[16].split(",", -1);
            if (motorTypeTokens.length != 9) {
                throw new IllegalArgumentException("Enter a motor type for each of the nine devices.");
            }
        }
        for (int i = 0; i < motorSpecs.length; i++) {
            motorSpecs[i] = DEFAULT_MOTOR_SPEC;
        }
        for (int role : MOTOR_ROLES) {
            motorSpecs[role] = motorTypeTokens == null
                    ? DEFAULT_MOTOR_SPEC : parseMotorSpec(motorTypeTokens[role].trim());
        }
        for (int i = 0; i < motorSpecs.length; i++) {
            motorSpeedFactor[i] = motorSpecs[i].speedScale();
        }
        String requestedLayout = args.length > 18 && args[18] != null && !args[18].isBlank()
                ? args[18].trim().toLowerCase(java.util.Locale.ROOT) : "x";
        if (!requestedLayout.equals("x") && !requestedLayout.equals("o")
                && !requestedLayout.equals("tank")) {
            throw new IllegalArgumentException("Unknown wheel layout: " + args[18]);
        }
        wheelLayout = requestedLayout;

        for (int f = 0; f < FLOWERS.length; f++) {
            Flower flower = new Flower(FLOWERS[f][0], FLOWERS[f][1]);
            flowers[f] = flower;
            for (int i = 0; i < 4; i++) {
                Piece pollen = new Piece(flower.x, flower.y, 0);
                flower.contents.add(pollen);
            }
            restackFlower(flower);
        }
        double pollenDiameter = 2.85;
        for (int i = 0; i < 4; i++) {
            Location redPollen = new Location((i + 0.5) * pollenDiameter, pollenDiameter / 2);
            Location bluePollen = redPollen.mirror();
            ground.add(new Piece(redPollen.x, redPollen.y, 0));
            ground.add(new Piece(bluePollen.x, bluePollen.y, 0));
        }
        for (int i = 0; i < 4; i++) cargo.add(0);

        if (hasExpectedStart && !startMatchesExpected()) {
            log(String.format(java.util.Locale.ROOT,
                    "Start warning: field pose (%.1f, %.1f, %.0f deg) differs from OpMode startingPose (%.1f, %.1f, %.0f deg). Select the OpMode start preset.",
                    x, y, displayHeading(), expectedStartX, expectedStartY, expectedStartDisplayHeading()));
        } else if (hasExpectedStart) {
            log(String.format(java.util.Locale.ROOT,
                    "Field pose matches OpMode startingPose (%.1f, %.1f, %.0f deg)",
                    expectedStartX, expectedStartY, expectedStartDisplayHeading()));
        }
        if (footprintInsideField(x, y, yaw) || parkPoints() != 0 || overlapsBrace(x, y, yaw)
                || touchesFlower(x, y, yaw) || overlapsHiveCell(x, y, yaw)
                || (red ? x + xMargin > FIELD / 2 : x - xMargin < FIELD / 2)) {
            log("Practice start: pose does not meet the wall, alliance half, flower, hive structure, or loading zone setup");
        }
        if (hasNonDefaultHardware()) log(hardwareSummary());
    }

    private static boolean isMotorRole(int index) {
        return index == 0 || index == 1 || index == 2 || index == 3
                || index == 4 || index == 6 || index == 7;
    }

    private static String formatMotorNumber(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    private static MotorSpec presetMotor(String id, String label, double rpm, double ticksPerRev) {
        return new MotorSpec(id, label, rpm, ticksPerRev, rpm * ticksPerRev / 60.0);
    }

    private static MotorSpec parseMotorSpec(String token) {
        if (token == null || token.isBlank() || token.equals("-")) return DEFAULT_MOTOR_SPEC;
        switch (token) {
            case "gobilda312": return DEFAULT_MOTOR_SPEC;
            case "gobilda435": return presetMotor("gobilda435", "goBILDA 435 RPM", 435, 384.5);
            case "gobilda223": return presetMotor("gobilda223", "goBILDA 223 RPM", 223, 751.8);
            case "gobilda117": return presetMotor("gobilda117", "goBILDA 117 RPM", 117, 1425.1);
            case "gobilda60": return presetMotor("gobilda60", "goBILDA 60 RPM", 60, 2786.2);
            case "gobilda1150": return presetMotor("gobilda1150", "goBILDA 1150 RPM", 1150, 145.1);
            case "gobilda1620": return presetMotor("gobilda1620", "goBILDA 1620 RPM", 1620, 103.8);
            case "revhd20": return presetMotor("revhd20", "REV HD Hex 20:1 (300 RPM)", 300, 560);
            case "revhd40": return presetMotor("revhd40", "REV HD Hex 40:1 (150 RPM)", 150, 1120);
            case "revcorehex": return presetMotor("revcorehex", "REV Core Hex (125 RPM)", 125, 288);
            case "neverest20": return presetMotor("neverest20", "NeveRest Orbital 20 (344 RPM)", 344, 537.6);
            default:
                if (token.startsWith("custom:")) return customMotorSpec(token);
                throw new IllegalArgumentException("Unknown motor type: " + token);
        }
    }

    private static MotorSpec customMotorSpec(String token) {
        String[] parts = token.split(":", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException(
                    "Custom motor type must be custom:RPM:ticksPerRev, got " + token);
        }
        final double rpm;
        final double ticksPerRev;
        try {
            rpm = Double.parseDouble(parts[1]);
            ticksPerRev = Double.parseDouble(parts[2]);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(
                    "Custom motor type must be custom:RPM:ticksPerRev, got " + token);
        }
        if (!Double.isFinite(rpm) || rpm <= 0 || rpm > 12000) {
            throw new IllegalArgumentException("Custom motor RPM must be greater than 0 and at most 12000.");
        }
        if (!Double.isFinite(ticksPerRev) || ticksPerRev <= 0 || ticksPerRev > 100000) {
            throw new IllegalArgumentException(
                    "Custom motor encoder ticks per revolution must be greater than 0 and at most 100000.");
        }
        double maxTicksPerSecond = rpm * ticksPerRev / 60.0;
        if (!Double.isFinite(maxTicksPerSecond) || maxTicksPerSecond <= 0
                || maxTicksPerSecond > 1000000) {
            throw new IllegalArgumentException(
                    "Custom motor RPM times ticks per revolution must give at most 1,000,000 ticks/s.");
        }
        return new MotorSpec(token, "Custom " + formatMotorNumber(rpm) + " RPM",
                rpm, ticksPerRev, maxTicksPerSecond);
    }

    private boolean hasNonDefaultHardware() {
        if (!wheelLayout.equals("x")) return true;
        for (int role : MOTOR_ROLES) {
            if (!motorSpecs[role].id.equals(DEFAULT_MOTOR_SPEC.id)) return true;
        }
        for (int i = 0; i < orientations.length; i++) {
            if (orientations[i] != DEFAULT_ORIENTATIONS[i]) return true;
        }
        return false;
    }

    private static String mountSign(int value) {
        return value < 0 ? "-" : "+";
    }

    private String hardwareSummary() {
        StringBuilder text = new StringBuilder("Hardware setup: drive ");
        boolean sameDrive = true;
        for (int role = 1; role < 4; role++) {
            if (motorSpecs[role].ticksPerRev != motorSpecs[0].ticksPerRev
                    || motorSpecs[role].maxTicksPerSecond != motorSpecs[0].maxTicksPerSecond) {
                sameDrive = false;
            }
        }
        if (sameDrive) {
            text.append(motorSpecs[0].label).append(" x4 (~")
                    .append(Math.round(60 * motorSpeedFactor[0])).append(" in/s)");
        } else {
            text.append("FL ").append(motorSpecs[0].label)
                    .append(", FR ").append(motorSpecs[1].label)
                    .append(", BL ").append(motorSpecs[2].label)
                    .append(", BR ").append(motorSpecs[3].label);
        }
        text.append(", intake ").append(motorSpecs[6].label)
                .append(", shooter ").append(motorSpecs[7].label)
                .append(", turret ").append(motorSpecs[4].label)
                .append(", wheel layout ");
        switch (wheelLayout) {
            case "o" -> text.append("Mecanum O (strafe reversed)");
            case "tank" -> text.append("Tank (no strafing)");
            default -> text.append("Mecanum X");
        }
        text.append(", mounting FL").append(mountSign(orientations[0]))
                .append(" FR").append(mountSign(orientations[1]))
                .append(" BL").append(mountSign(orientations[2]))
                .append(" BR").append(mountSign(orientations[3]))
                .append(" turret").append(mountSign(orientations[4]))
                .append(" hood").append(mountSign(orientations[5]))
                .append(" intake").append(mountSign(orientations[6]))
                .append(" shooter").append(mountSign(orientations[7]))
                .append(" feed").append(mountSign(orientations[8]));
        return text.toString();
    }

    private boolean startMatchesExpected() {
        return Math.hypot(x - expectedStartX, y - expectedStartY) <= 0.75
                && Math.abs(wrap(yaw - expectedStartHeading)) <= Math.toRadians(2.5);
    }

    private double displayHeading() {
        double degrees = Math.toDegrees(wrap(yaw));
        return degrees < 0 ? degrees + 360 : degrees;
    }

    private double expectedStartDisplayHeading() {
        double degrees = Math.toDegrees(wrap(expectedStartHeading));
        return degrees < 0 ? degrees + 360 : degrees;
    }

    private Location onSide(Location blue) { return red ? blue.mirror() : blue; }

    public static Runtime current() { return instance; }

    /** Apply the configured motor type to a device created for a named role. */
    public void configureMotor(String name, SimDcMotor motor) {
        if (name == null || motor == null || names == null) return;
        for (int index = 0; index < names.length && index < motorSpecs.length; index++) {
            if (names[index].equals(name) && isMotorRole(index)) {
                MotorSpec spec = motorSpecs[index];
                motor.applyMotorConfiguration(spec.ticksPerRev, spec.maxTicksPerSecond);
                return;
            }
        }
    }

    public double seconds() { return ticks * DT; }
    public boolean active() { return ticks < AUTO_TICKS && !finished; }
    public double yawRadians() { return yaw; }
    public double[] pose() { return new double[] {x, y, yaw}; }
    public double[] velocity() { return new double[] {vx, vy, omega}; }
    public int intakeColor() { return ticks < intakeColorUntil ? intakeColor : -1; }
    public int nectarEntered() { return nectarEntered; }

    public void recordPinpointPosition(double px, double py, double heading) {
        if (pinpointChecked) return;
        pinpointChecked = true;
        if (Math.hypot(x - px, y - py) > 0.75
                || Math.abs(wrap(yaw - heading)) > Math.toRadians(2.5)) {
            double setDegrees = Math.toDegrees(wrap(heading));
            if (setDegrees < 0) setDegrees += 360;
            log(String.format(java.util.Locale.ROOT,
                    "Start warning: Pinpoint pose set to (%.1f, %.1f, %.0f deg) differs from simulator field start (%.1f, %.1f, %.0f deg). Select the OpMode start preset.",
                    px, py, setDegrees, x, y, displayHeading()));
        }
    }

    public double[] vision() {
        double cameraOffset = length / 2 - 2;
        double dx = openingX - (x + Math.cos(yaw) * cameraOffset);
        double dy = openingY - (y + Math.sin(yaw) * cameraOffset);
        double distance = Math.hypot(dx, dy);
        double tx = Math.toDegrees(wrap(yaw - Math.atan2(dy, dx)));
        if (Math.abs(tx) > 31 || distance > 132) return null;
        int tagId = red ? (tips % 2 == 0 ? 35 : 32) : (tips % 2 == 0 ? 43 : 39);
        return new double[] {tx, Math.toDegrees(Math.atan2(OPENING_Z - 8.0, distance)), distance,
                tagId, 650 / Math.max(1, distance * distance)};
    }

    public double[] vision(int pipeline) {
        if (!pollenPortrait || pipeline != 0) return vision();
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        double nearest = Double.POSITIVE_INFINITY;
        double[] result = null;
        List<Piece> targets = new ArrayList<>(ground);
        for (Flower flower : flowers) {
            for (Piece piece : flower.contents) {
                if (piece.kind == 0) {
                    targets.add(new Piece(flower.x, flower.y, 0));
                    break;
                }
            }
        }
        for (Piece piece : targets) {
            if (piece.kind != 0) continue;
            double dx = piece.x - x;
            double dy = piece.y - y;
            double forward = dx * cos + dy * sin - 7.5;
            double right = dx * sin - dy * cos;
            if (forward <= 0) continue;
            double range = Math.hypot(forward, right);
            double horizontal = Math.toDegrees(Math.atan2(right, forward));
            double down = Math.toDegrees(Math.atan2(8.5 - 2.85 / 2, forward));
            if (range >= nearest || range > 132 || Math.abs(horizontal) > 23 || down > 30) continue;
            nearest = range;
            // The team's portrait camera reports horizontal in ty and downward in tx.
            result = new double[] {down, horizontal, range, -1, 55 / (range * range)};
        }
        return result;
    }

    public void log(String message) {
        if (events.size() < 600) {
            events.add(new LogEntry(seconds(), message));
        }
    }

    public void logTelemetry(String message) {
        if (telemetry.size() < 200) {
            telemetry.add(new LogEntry(seconds(), message));
        }
    }

    private List<String> logMessages() {
        List<LogEntry> all = new ArrayList<>(events.size() + telemetry.size());
        all.addAll(events);
        all.addAll(telemetry);
        all.sort(Comparator.comparingDouble(LogEntry::time));
        List<String> lines = new ArrayList<>(all.size());
        for (LogEntry entry : all) {
            lines.add(String.format(java.util.Locale.ROOT, "%.2f  %s", entry.time(), entry.message()));
        }
        return lines;
    }

    private Object device(int index) { return op == null ? null : op.hardwareMap.devices.get(names[index]); }

    private double motor(int index) {
        return device(index) instanceof DcMotor motor ? motor.effectivePower()
                : device(index) instanceof CRServo servo ? servo.effectivePower() : 0;
    }

    private double orientedServo(int index, double fallback) {
        if (!(device(index) instanceof Servo servo)) return fallback;
        double position = servo.physicalPosition();
        return orientations[index] < 0 ? 1 - position : position;
    }

    private double turretAngle(DcMotor motor) {
        double ticksPer90 = 377.0 * (motorSpecs[4].ticksPerRev / DEFAULT_TICKS_PER_REVOLUTION);
        return Math.toRadians(clamp((double) (motor.getCurrentPosition() * orientations[4])
                / (ticksPer90 / 90.0), -90, 90));
    }

    public void step(double seconds) {
        if (finished || ticks >= AUTO_TICKS) throw new AutoComplete();
        if (!Double.isFinite(seconds) || seconds < 0) return;
        int count = Math.min(AUTO_TICKS - ticks, (int) Math.ceil(seconds / DT - 1e-8));
        for (int i = 0; i < count; i++) {
            if (realtime && wallClockOrigin == 0) wallClockOrigin = System.nanoTime();
            tick(true);
            if (realtime) {
                long deadline = wallClockOrigin + ticks * 20_000_000L;
                long remaining;
                while ((remaining = deadline - System.nanoTime()) > 0
                        && !Thread.currentThread().isInterrupted()) {
                    LockSupport.parkNanos(remaining);
                }
            }
        }
    }

    private double wallRadius() {
        return (Math.abs(Math.cos(yaw)) * length + Math.abs(Math.sin(yaw)) * width) / 2;
    }

    private static double pieceRadius(int kind) { return kind == 0 ? POLLEN_RADIUS : NECTAR_RADIUS; }

    private void restackFlower(Flower flower) {
        double z = 0;
        for (Piece piece : flower.contents) {
            double radius = pieceRadius(piece.kind);
            piece.x = flower.x;
            piece.y = flower.y;
            piece.height = z + radius;
            piece.vx = 0;
            piece.vy = 0;
            piece.vz = 0;
            z += radius * 2;
        }
        flower.top = z;
    }

    private void addToFlower(Flower flower, Piece piece) {
        double radius = pieceRadius(piece.kind);
        piece.x = flower.x;
        piece.y = flower.y;
        piece.height = flower.top + radius;
        piece.vx = 0;
        piece.vy = 0;
        piece.vz = 0;
        flower.contents.add(piece);
        flower.top += radius * 2;
    }

    private Flower flowerAt(double px, double py, double radius) {
        for (Flower flower : flowers) {
            if (Math.hypot(px - flower.x, py - flower.y) <= radius) return flower;
        }
        return null;
    }

    private static double[][] convexHull(List<double[]> points) {
        points.sort((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        List<double[]> hull = new ArrayList<>();
        for (double[] point : points) {
            while (hull.size() >= 2 && cross2(hull.get(hull.size() - 2), hull.get(hull.size() - 1), point) <= 0) {
                hull.remove(hull.size() - 1);
            }
            hull.add(point);
        }
        int lowerSize = hull.size();
        for (int i = points.size() - 2; i >= 0; i--) {
            double[] point = points.get(i);
            while (hull.size() > lowerSize && cross2(hull.get(hull.size() - 2), hull.get(hull.size() - 1), point) <= 0) {
                hull.remove(hull.size() - 1);
            }
            hull.add(point);
        }
        hull.remove(hull.size() - 1);
        return hull.toArray(new double[0][]);
    }

    private static double cross2(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    private void refreshHiveCellPolygons() {
        boolean flipped = (tips & 1) == 1;
        double blueSwing = flipped && !red ? -HIVE_TIP_SWING : 0;
        double redSwing = flipped && red ? HIVE_TIP_SWING : 0;
        hiveCellPolygons = buildHiveCellPolygons(blueSwing, redSwing);
    }

    private static double[][][] buildHiveCellPolygons(double blueSwing, double redSwing) {
        double[][] profile = {
                {-OPENING_HALF_WIDTH - 0.75, OPENING_BOTTOM - 0.72},
                {OPENING_HALF_WIDTH + 0.75, OPENING_BOTTOM - 0.72},
                {OPENING_HALF_WIDTH + 0.75, OPENING_SHOULDER + 0.55},
                {0, OPENING_PEAK + 0.92},
                {-OPENING_HALF_WIDTH - 0.75, OPENING_SHOULDER + 0.55},
        };
        double[][][] polygons = new double[4][][];
        for (int cell = 0; cell < 4; cell++) {
            double cx = HIVE_CELLS[cell * 4];
            double cy = HIVE_CELLS[cell * 4 + 1];
            double ny = HIVE_CELLS[cell * 4 + 2];
            double nz = HIVE_CELLS[cell * 4 + 3];
            double cz = (cell == 0 || cell == 2) ? OPENING_Z : HIVE_DOWN_Z;
            double swing = cell < 2 ? blueSwing : redSwing;
            double cos = Math.cos(swing), sin = Math.sin(swing);
            double dy = cy - HIVE_PIVOT_Y, dz = cz - HIVE_PIVOT_Z;
            cy = HIVE_PIVOT_Y + dy * cos - dz * sin;
            double rotatedNY = ny * cos - nz * sin;
            double rotatedNZ = ny * sin + nz * cos;
            ny = rotatedNY;
            nz = rotatedNZ;
            double upY = -nz;
            double upZ = ny;
            if (upZ < 0) {
                upY = -upY;
                upZ = -upZ;
            }
            List<double[]> points = new ArrayList<>();
            for (double nOffset : new double[] {0.16, -OPENING_DEPTH}) {
                for (double[] point : profile) {
                    points.add(new double[] {cx + point[0], cy + upY * point[1] + ny * nOffset});
                }
            }
            polygons[cell] = convexHull(points);
        }
        return polygons;
    }

    private boolean touchesFlowerAt(double testX, double testY, double angle, double radius) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (double[] flower : FLOWERS) {
            double dx = flower[0] - testX;
            double dy = flower[1] - testY;
            double along = dx * cos + dy * sin;
            double side = -dx * sin + dy * cos;
            double nearestAlong = clamp(along, -length / 2, length / 2);
            double nearestSide = clamp(side, -width / 2, width / 2);
            if (Math.hypot(along - nearestAlong, side - nearestSide) <= radius) return true;
        }
        return false;
    }

    private boolean touchesFlower(double testX, double testY, double angle) {
        return touchesFlowerAt(testX, testY, angle, FLOWER_RADIUS);
    }

    private boolean overlapsHiveCell(double testX, double testY, double angle) {
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double hl = length / 2, hw = width / 2;
        double[][] robot = {
                {testX + hl * cos - hw * sin, testY + hl * sin + hw * cos},
                {testX + hl * cos + hw * sin, testY + hl * sin - hw * cos},
                {testX - hl * cos + hw * sin, testY - hl * sin - hw * cos},
                {testX - hl * cos - hw * sin, testY - hl * sin + hw * cos},
        };
        for (double[][] polygon : hiveCellPolygons) {
            if (polygonsIntersect(robot, polygon)) return true;
        }
        return false;
    }

    private static boolean polygonsIntersect(double[][] a, double[][] b) {
        for (double[][] polygon : new double[][][] {a, b}) {
            for (int i = 0; i < polygon.length; i++) {
                double[] p = polygon[i];
                double[] q = polygon[(i + 1) % polygon.length];
                double nx = -(q[1] - p[1]);
                double ny = q[0] - p[0];
                double aMin = Double.POSITIVE_INFINITY, aMax = Double.NEGATIVE_INFINITY;
                double bMin = Double.POSITIVE_INFINITY, bMax = Double.NEGATIVE_INFINITY;
                for (double[] point : a) {
                    double projection = point[0] * nx + point[1] * ny;
                    aMin = Math.min(aMin, projection);
                    aMax = Math.max(aMax, projection);
                }
                for (double[] point : b) {
                    double projection = point[0] * nx + point[1] * ny;
                    bMin = Math.min(bMin, projection);
                    bMax = Math.max(bMax, projection);
                }
                if (aMax < bMin - 1e-9 || bMax < aMin - 1e-9) return false;
            }
        }
        return true;
    }

    private boolean overlapsBrace(double testX, double testY, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (double braceX : HIVE_BRACE_X) {
            double dx = braceX - testX;
            double dy = HIVE_BRACE_CENTER_Y - testY;
            double halfLength = length / 2;
            double halfWidth = width / 2;
            double braceW = HIVE_BRACE_HALF_WIDTH;
            double braceL = HIVE_BRACE_HALF_LENGTH;
            if (Math.abs(dx) < braceW + Math.abs(cos) * halfLength + Math.abs(sin) * halfWidth
                    && Math.abs(dy) < braceL + Math.abs(sin) * halfLength + Math.abs(cos) * halfWidth
                    && Math.abs(dx * cos + dy * sin) < halfLength + braceW * Math.abs(cos)
                            + braceL * Math.abs(sin)
                    && Math.abs(dy * cos - dx * sin) < halfWidth + braceW * Math.abs(sin)
                            + braceL * Math.abs(cos)) {
                return true;
            }
        }
        return false;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double wrap(double angle) { return Math.atan2(Math.sin(angle), Math.cos(angle)); }

    private String obstacleAt(double testX, double testY, double angle) {
        if (overlapsBrace(testX, testY, angle)) return "brace";
        if (touchesFlowerAt(testX, testY, angle, FLOWER_STRUCTURE_RADIUS)) return "flower";
        if (overlapsHiveCell(testX, testY, angle)) return "cell";
        return null;
    }

    private void tick(boolean powered) {
        double driveDecay = Math.exp(-DT / DRIVE_MOTOR_TIME_CONSTANT);
        double driveAlpha = 1.0 - driveDecay;
        if (powered) {
            driveFl += (motor(0) * orientations[0] - driveFl) * driveAlpha;
            driveFr += (motor(1) * orientations[1] - driveFr) * driveAlpha;
            driveBl += (motor(2) * orientations[2] - driveBl) * driveAlpha;
            driveBr += (motor(3) * orientations[3] - driveBr) * driveAlpha;
        } else {
            driveFl *= driveDecay;
            driveFr *= driveDecay;
            driveBl *= driveDecay;
            driveBr *= driveDecay;
        }
        double fl = driveFl;
        double fr = driveFr;
        double bl = driveBl;
        double br = driveBr;
        double sfl = fl * motorSpeedFactor[0];
        double sfr = fr * motorSpeedFactor[1];
        double sbl = bl * motorSpeedFactor[2];
        double sbr = br * motorSpeedFactor[3];
        double forward = (sfl + sfr + sbl + sbr) * 15;
        double left = (-sfl + sfr + sbl - sbr) * 13;
        if (wheelLayout.equals("o")) {
            left = -left;
        } else if (wheelLayout.equals("tank")) {
            left = 0;
        }
        double turn = (-sfl + sfr - sbl + sbr) * 0.95;
        double priorX = x, priorY = y, priorYaw = yaw;
        yaw = wrap(yaw + turn * DT);
        double nextX = x + (forward * Math.cos(yaw) - left * Math.sin(yaw)) * DT;
        double nextY = y + (forward * Math.sin(yaw) + left * Math.cos(yaw)) * DT;
        double xRadius = wallRadius();
        double yRadius = (Math.abs(Math.sin(yaw)) * length + Math.abs(Math.cos(yaw)) * width) / 2;
        double boundedX = clamp(nextX, xRadius, FIELD - xRadius);
        double boundedY = clamp(nextY, yRadius, FIELD - yRadius);
        boolean hit = nextX != boundedX || nextY != boundedY;
        String obstacle = obstacleAt(boundedX, boundedY, yaw);
        if (obstacle != null) {
            yaw = priorYaw;
            boolean support = obstacle.equals("brace");
            boolean flower = obstacle.equals("flower");
            boolean cell = obstacle.equals("cell");
            if (support && !contactBrace) log("Robot contacted a hive support");
            if (flower && !contactFlower) log("Robot contacted a FLOWER tube (G415/G418)");
            if (cell && !contactHive) log("Robot contacted a HIVE CELL (G415/G417)");
            contactBrace = support;
            contactFlower = flower;
            contactHive = cell;
        } else {
            x = boundedX;
            y = boundedY;
            contactBrace = false;
            contactFlower = false;
            contactHive = false;
        }
        if (hit && !contactWall) log("Robot contacted the perimeter");
        contactWall = hit;
        vx = (x - priorX) / DT;
        vy = (y - priorY) / DT;
        omega = wrap(yaw - priorYaw) / DT;

        if (powered) {
            for (Object device : op.hardwareMap.devices.values()) {
                if (device instanceof DcMotor motor) motor.advance(DT);
            }
        }
        turret = device(4) instanceof DcMotor motor
                ? turretAngle(motor)
                : (orientedServo(4, 0.5) - 0.5) * Math.PI;
        hood = orientedServo(5, 0);
        intake = powered ? motor(6) * orientations[6] : 0;
        Object shooterDevice = device(7);
        shooterVelocity = powered && shooterDevice instanceof DcMotorEx encoder
                ? Math.abs(encoder.getVelocity()) : 0;
        shooter = clamp(shooterVelocity / SHOOTER_FULL_SPEED_TICKS_PER_SECOND, 0, 1);
        // Non-default flywheels spin at their actual shaft speed, without the
        // extra motor-RPM scaling on top of the encoder velocity. The default
        // motor keeps the original capped animation exactly.
        double shooterSpin = motorSpecs[7].id.equals(DEFAULT_MOTOR_SPEC.id)
                ? shooter
                : clamp(shooterVelocity / motorSpecs[7].maxTicksPerSecond, 0, 1) * motorSpeedFactor[7];
        wheelAngle += forward * DT / 2;
        double radiansAtFullWheelPower = 60 * DT / WHEEL_RADIUS_INCHES;
        frontLeftAngle += sfl * radiansAtFullWheelPower;
        frontRightAngle += sfr * radiansAtFullWheelPower;
        backLeftAngle += sbl * radiansAtFullWheelPower;
        backRightAngle += sbr * radiansAtFullWheelPower;
        intakeAngle += intake * DT * 16 * motorSpeedFactor[6];
        shooterAngle += shooterSpin * DT * 31 * orientations[7];
        if (intake > 0.1 && cargo.size() < 4 && !collectFromFlower()) collect();
        if (intake < -0.1 && !cargo.isEmpty() && cooldown <= 0) {
            double[] eject = RobotGeometry.intakeEjectPoint(x, y, yaw);
            ground.add(new Piece(clamp(eject[0], 2, FIELD - 2), clamp(eject[1], 2, FIELD - 2),
                    cargo.remove(0)));
            cooldown = 0.25;
        }
        double feederPosition = orientedServo(8, feederOpensLow ? 1 : 0);
        feederOpen = feederOpensLow ? feederPosition < 0.1 : feederPosition > 0.55;
        // The intake motor drives the transfer and pushes preloaded or collected
        // pieces past the open blocker into the flywheel.
        if (powered && shooter > 0.32 && intake > 0.1 && cooldown <= 0
                && feederOpen && !cargo.isEmpty()) fire();
        cooldown -= DT;
        updateProjectiles();
        advanceHiveTipAnimation();
        ticks++;
        if (ticks == AUTO_TICKS) {
            autoLeave = leavePoints();
            autoPark = parkPoints();
            log("AUTO ended: LEAVE " + autoLeave + ", AUTO PARK " + autoPark
                    + ", HIVE TIPS " + tips + " (" + tips * 20 + ")");
        }
        if (ticks == TELEOP_START_TICK) {
            autoTips = tips;
            log("Transition ended (8 s). TELEOP started (2:00). Tips completed before now count as AUTO.");
        }
        if (ticks == NECTAR_UNLOCK_TICK) {
            log("Last 60 seconds of MATCH: all remaining NECTAR unlocked (G426).");
            enterAvailableNectar();
        }
        if (ticks == TOTAL_TICKS) finishMatch();
        if ((ticks <= AUTO_TICKS && ticks % 5 == 0)
                || (ticks > AUTO_TICKS && (ticks - AUTO_TICKS) % 25 == 0)) capture();
    }

    private boolean collectFromFlower() {
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        for (Flower flower : flowers) {
            double dx = flower.x - x;
            double dy = flower.y - y;
            double along = dx * cos + dy * sin;
            double side = -dx * sin + dy * cos;
            if (along < RobotGeometry.INTAKE_FORWARD
                    || along > length / 2 + FLOWER_STRUCTURE_RADIUS + 0.75
                    || Math.abs(side - RobotGeometry.INTAKE_LEFT) > RobotGeometry.INTAKE_HALF_WIDTH) {
                continue;
            }
            if (flower.contents.isEmpty()) return false;
            Piece bottom = flower.contents.get(0);
            if (bottom.kind != 0) {
                if (ticks > lastG418LogTick + 50) {
                    log("G418: robot may not remove NECTAR from the bottom of a FLOWER");
                    lastG418LogTick = ticks;
                }
                return false;
            }
            flower.contents.remove(0);
            restackFlower(flower);
            cargo.add(0);
            intakeColor = 0;
            intakeColorUntil = ticks + 6;
            log("Intake removed pollen from the FLOWER bottom");
            return true;
        }
        return false;
    }

    private void collect() {
        for (Iterator<Piece> iter = ground.iterator(); iter.hasNext();) {
            Piece piece = iter.next();
            if (RobotGeometry.inIntakeMouth(x, y, yaw, piece.x, piece.y,
                    pieceRadius(piece.kind))) {
                if (piece.kind != 0 && flowerAt(piece.x, piece.y, FLOWER_STRUCTURE_RADIUS) != null) {
                    if (ticks > lastG418LogTick + 50) {
                        log("G418: robot may not remove NECTAR from the bottom of a FLOWER");
                        lastG418LogTick = ticks;
                    }
                    continue;
                }
                iter.remove();
                cargo.add(piece.kind);
                intakeColor = piece.kind;
                intakeColorUntil = ticks + 6;
                log(piece.kind == 0 ? "Intake collected pollen" : "Intake collected nectar");
                return;
            }
        }
    }

    private void fire() {
        int kind = cargo.get(0);
        if ((hood >= 0.5) != (kind != 0)) {
            log("Hood set to the wrong size for the next piece");
            cooldown = 0.65;
            return;
        }
        cargo.remove(0);
        double angle = yaw + turret;
        double speed = SHOOTER_FULL_EXIT_SPEED * shooter;
        double elevation = Math.toRadians(hood >= 0.5
                ? NECTAR_LAUNCH_DEGREES : POLLEN_LAUNCH_DEGREES);
        double[] mouth = RobotGeometry.launchPoint(x, y, yaw, turret, pieceRadius(kind));
        Piece piece = new Piece(mouth[0], mouth[1], kind);
        piece.height = mouth[2];
        piece.vx = Math.cos(angle) * speed * Math.cos(elevation);
        piece.vy = Math.sin(angle) * speed * Math.cos(elevation);
        piece.vz = speed * Math.sin(elevation);
        piece.shot = new Shot(nextShotId++, kind, seconds(), piece.x, piece.y, piece.height,
                speed, Math.toDegrees(elevation));
        shots.add(piece.shot);
        air.add(piece);
        log(kind == 0 ? "Launched pollen" : "Launched nectar");
        cooldown = 0.45;
    }

    private double openingSign() { return openingNormalY >= 0 ? 1 : -1; }

    private double planeDistance(double px, double py, double pz) {
        return (py - openingY) * openingNormalY + (pz - OPENING_Z) * OPENING_NORMAL_Z;
    }

    private double[] openingLocal(double px, double py, double pz) {
        double ky = -openingSign() * OPENING_NORMAL_Z;
        return new double[] {px - openingX, (py - openingY) * ky + (pz - OPENING_Z) * Math.abs(openingNormalY)};
    }

    private static double openingRoof(double h) {
        double a = Math.abs(h);
        if (a > OPENING_HALF_WIDTH) return Double.NEGATIVE_INFINITY;
        return OPENING_SHOULDER + (1 - a / OPENING_HALF_WIDTH) * (OPENING_PEAK - OPENING_SHOULDER);
    }

    private static boolean inOpening(double h, double k) {
        return Math.abs(h) <= OPENING_HALF_WIDTH && k >= OPENING_BOTTOM && k <= openingRoof(h);
    }

    private static String classify(Shot shot) {
        if (!shot.crossOutcome.isEmpty()) return shot.crossOutcome;
        if (shot.closestDistance <= OPENING_HALF_WIDTH) {
            return shot.closestHeight > OPENING_Z ? "over" : "under";
        }
        return "miss";
    }

    private static void finishMiss(Shot shot, double now, double fallbackX, double fallbackY,
            double fallbackZ) {
        if (!shot.outcome.isEmpty()) return;
        String outcome = classify(shot);
        if (!shot.crossOutcome.isEmpty()) {
            shot.finish(outcome, shot.crossTime, shot.crossX, shot.crossY, shot.crossZ);
        } else if (outcome.equals("miss")) {
            shot.finish(outcome, now, clamp(fallbackX, 0, FIELD), clamp(fallbackY, 0, FIELD),
                    Math.max(0, fallbackZ));
        } else {
            shot.finish(outcome, shot.closestTime, shot.closestX, shot.closestY, shot.closestHeight);
        }
    }

    private void updateProjectiles() {
        double now = seconds();
        for (Iterator<Piece> iter = air.iterator(); iter.hasNext();) {
            Piece piece = iter.next();
            double previousX = piece.x, previousY = piece.y, previousHeight = piece.height;
            piece.x += piece.vx * DT;
            piece.y += piece.vy * DT;
            piece.height += piece.vz * DT - 0.5 * GRAVITY * DT * DT;
            piece.vz -= GRAVITY * DT;
            double distance = Math.hypot(piece.x - openingX, piece.y - openingY);
            Shot shot = piece.shot;
            if (shot != null) {
                if (distance < shot.closestDistance) {
                    shot.closestDistance = distance;
                    shot.closestHeight = piece.height;
                    shot.closestTime = now;
                    shot.closestX = piece.x;
                    shot.closestY = piece.y;
                }
                shot.record(now, piece.x, piece.y, Math.max(0, piece.height));
            }
            if (previousHeight > FLOWER_TOP_Z && piece.height <= FLOWER_TOP_Z) {
                Flower targetFlower = null;
                for (Flower flower : flowers) {
                    if (Math.hypot(piece.x - flower.x, piece.y - flower.y) <= FLOWER_OPENING_RADIUS) {
                        targetFlower = flower;
                        break;
                    }
                }
                if (targetFlower != null) {
                    if (shot != null) {
                        shot.record(now, piece.x, piece.y, FLOWER_TOP_Z);
                        shot.finish("flower", now, piece.x, piece.y, FLOWER_TOP_Z);
                    }
                    iter.remove();
                    addToFlower(targetFlower, piece);
                    if (piece.kind == 0) {
                        log("Pollen entered a FLOWER");
                    } else {
                        if (ticks < NECTAR_UNLOCK_TICK) {
                            g410Violations++;
                            log("G410 violation: NECTAR entered a FLOWER before the last 60 seconds");
                        }
                        log("Nectar entered a FLOWER");
                    }
                    continue;
                }
            }
            double before = planeDistance(previousX, previousY, previousHeight);
            double after = planeDistance(piece.x, piece.y, piece.height);
            boolean entered = false;
            boolean forwardCrossing = before > 0 && after <= 0;
            boolean reverseCrossing = before <= 0 && after > 0;
            if (forwardCrossing || reverseCrossing) {
                double span = before - after;
                double fraction = Math.abs(span) > 1e-9 ? clamp(before / span, 0, 1) : 1;
                double hitX = previousX + (piece.x - previousX) * fraction;
                double hitY = previousY + (piece.y - previousY) * fraction;
                double hitZ = previousHeight + (piece.height - previousHeight) * fraction;
                double[] local = openingLocal(hitX, hitY, hitZ);
                double h = local[0], k = local[1];
                if (shot != null && Double.isNaN(shot.firstCrossTime)) {
                    shot.firstCrossTime = now;
                    shot.firstCrossX = hitX;
                    shot.firstCrossY = hitY;
                    shot.firstCrossZ = hitZ;
                    shot.record(now, hitX, hitY, hitZ);
                }
                if (forwardCrossing && inOpening(h, k)) {
                    if (shot != null) {
                        shot.record(now, hitX, hitY, hitZ);
                        shot.finish("in", now, hitX, hitY, hitZ);
                    }
                    iter.remove();
                    entered = true;
                    if (piece.kind == 0) cellPollen++; else cellNectar++;
                    log("Piece entered the hive cell");
                    if (cellShouldTip()) {
                        int spilledPollen = cellPollen, spilledNectar = cellNectar;
                        double tippedX = openingX;
                        double tippedNormalY = openingNormalY;
                        double tippedBaseY = tippedNormalY >= 0
                                ? HIVE_CELLS[3 * 4 + 1] : HIVE_CELLS[1 * 4 + 1];
                        tips++;
                        cellPollen = 0;
                        cellNectar = 0;
                        log("Simulated hive tip (+20)");
                        startHiveTipAnimation();
                        updateOpeningForTips();
                        spillCellContents(spilledPollen, spilledNectar,
                                tippedX, tippedBaseY, tippedNormalY);
                        enterAvailableNectar();
                    }
                } else if (forwardCrossing && shot != null && !shot.planeCrossed) {
                    shot.planeCrossed = true;
                    shot.crossTime = now;
                    shot.crossH = h;
                    shot.crossK = k;
                    shot.crossX = hitX;
                    shot.crossY = hitY;
                    shot.crossZ = hitZ;
                    if (Math.abs(h) <= OPENING_HALF_WIDTH && k >= OPENING_BOTTOM) {
                        shot.crossOutcome = "over";
                    } else if (Math.abs(h) <= OPENING_HALF_WIDTH) {
                        shot.crossOutcome = "under";
                    } else {
                        shot.crossOutcome = "miss";
                    }
                }
            }
            if (entered) continue;
            boolean outOfField = piece.x < 0 || piece.x > FIELD || piece.y < 0 || piece.y > FIELD;
            if (piece.height <= 0 || outOfField) {
                if (shot != null) finishMiss(shot, now, piece.x, piece.y, piece.height);
                iter.remove();
                String suffix = shot != null && shot.outcome.equals("over") ? " (over opening)"
                        : shot != null && shot.outcome.equals("under") ? " (under opening)" : "";
                if (outOfField) {
                    log("Piece missed the hive" + suffix + " (out of field, removed)");
                } else {
                    piece.height = 0;
                    ground.add(piece);
                    log("Piece missed the hive" + suffix);
                }
            }
        }
    }

    private boolean cellShouldTip() {
        // Event Field Setup Guide calibration: 8 POLLEN, or 3 POLLEN + 3 NECTAR
        // (each upward CELL starts with 3 NECTAR, so its first tip needs 3 POLLEN).
        return cellPollen >= 8 || (cellPollen >= 3 && cellNectar >= 3);
    }

    private int activeCellIndex() {
        int parity = tips & 1;
        return red ? (parity == 0 ? 2 : 3) : (parity == 0 ? 0 : 1);
    }

    private void updateOpeningForTips() {
        boolean flipped = (tips & 1) == 1;
        int cell = activeCellIndex();
        openingX = HIVE_CELLS[cell * 4];
        if (red) {
            openingY = flipped ? HIVE_CELLS[0 * 4 + 1] : HIVE_CELLS[2 * 4 + 1];
            openingNormalY = flipped ? OPENING_NORMAL_H : -OPENING_NORMAL_H;
        } else {
            openingY = flipped ? HIVE_CELLS[2 * 4 + 1] : HIVE_CELLS[0 * 4 + 1];
            openingNormalY = flipped ? -OPENING_NORMAL_H : OPENING_NORMAL_H;
        }
        refreshHiveCellPolygons();
    }

    private void startHiveTipAnimation() {
        hiveSwingFrom = hiveSwing;
        hiveSwingTo = (tips & 1) == 0 ? 0 : (red ? HIVE_TIP_SWING : -HIVE_TIP_SWING);
        hiveSwingTicks = 0;
    }

    private void advanceHiveTipAnimation() {
        if (hiveSwingTicks < 0) return;
        hiveSwingTicks++;
        double progress = Math.min(1, hiveSwingTicks * DT / HIVE_TIP_ANIMATION_SECONDS);
        double eased = progress * progress * (3 - 2 * progress);
        hiveSwing = hiveSwingFrom + (hiveSwingTo - hiveSwingFrom) * eased;
        if (progress >= 1) hiveSwingTicks = -1;
    }

    private void spillCellContents(int spilledPollen, int spilledNectar,
            double originX, double originY, double sideNormalY) {
        int total = spilledPollen + spilledNectar;
        List<Piece> spilledPieces = new ArrayList<>();
        // The tipped CELL lowers on its own side and dumps its contents there.
        double baseAngle = Math.atan2(sideNormalY, 0);
        for (int index = 0; index < total; index++) {
            int kind = index < spilledNectar ? activeNectarKind : 0;
            double radius = pieceRadius(kind);
            double spillX = 0, spillY = 0;
            boolean placed = false;
            for (int attempt = 0; attempt < 96 && !placed; attempt++) {
                double angle = baseAngle + index * 2.399963229728653 + attempt * 0.713;
                double distance = 4.2 + 1.35 * Math.sqrt(index * 3.0 + attempt);
                double candidateX = originX + Math.cos(angle) * distance;
                double candidateY = originY + Math.sin(angle) * distance;
                if (spillSpotFree(candidateX, candidateY, radius, spilledPieces, sideNormalY)) {
                    spillX = candidateX;
                    spillY = candidateY;
                    placed = true;
                }
            }
            if (!placed) {
                for (double py = radius + 0.75; py <= FIELD - radius - 0.75 && !placed; py += 2.0) {
                    for (double px = radius + 0.75; px <= FIELD - radius - 0.75; px += 2.0) {
                        if (spillSpotFree(px, py, radius, spilledPieces, sideNormalY)) {
                            spillX = px;
                            spillY = py;
                            placed = true;
                            break;
                        }
                    }
                }
            }
            if (!placed) continue;
            Piece piece = new Piece(spillX, spillY, kind);
            spilledPieces.add(piece);
        }
        ground.addAll(spilledPieces);
    }

    private boolean spillSpotFree(double px, double py, double radius,
            List<Piece> pending, double sideNormalY) {
        if (px < radius + 0.75 || px > FIELD - radius - 0.75
                || py < radius + 0.75 || py > FIELD - radius - 0.75) {
            return false;
        }
        double side = sideNormalY >= 0 ? 1 : -1;
        if ((py - HIVE_PIVOT_Y) * side <= radius + 0.5) return false;
        if (flowerAt(px, py, FLOWER_STRUCTURE_RADIUS + radius) != null) return false;
        if (overlapsHiveStructure(px, py, radius)) return false;
        for (double braceX : HIVE_BRACE_X) {
            if (Math.abs(px - braceX) <= radius + HIVE_BRACE_HALF_WIDTH
                    && Math.abs(py - HIVE_BRACE_CENTER_Y) <= HIVE_BRACE_HALF_LENGTH + radius) {
                return false;
            }
        }
        double dx = px - x, dy = py - y;
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        if (Math.abs(dx * cos + dy * sin) <= length / 2 + radius
                && Math.abs(-dx * sin + dy * cos) <= width / 2 + radius) {
            return false;
        }
        for (Piece other : ground) {
            if (Math.hypot(px - other.x, py - other.y)
                    < radius + pieceRadius(other.kind) + 0.6) return false;
        }
        for (Piece other : pending) {
            if (Math.hypot(px - other.x, py - other.y)
                    < radius + pieceRadius(other.kind) + 0.6) return false;
        }
        return true;
    }

    private static boolean pointInPolygon(double px, double py, double[][] polygon) {
        boolean positive = false, negative = false;
        for (int i = 0; i < polygon.length; i++) {
            double[] a = polygon[i];
            double[] b = polygon[(i + 1) % polygon.length];
            double cross = (b[0] - a[0]) * (py - a[1]) - (b[1] - a[1]) * (px - a[0]);
            if (cross > 1e-9) positive = true;
            else if (cross < -1e-9) negative = true;
            if (positive && negative) return false;
        }
        return true;
    }

    private static double pointSegmentDistance(double px, double py,
            double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay;
        double lengthSquared = dx * dx + dy * dy;
        double t = lengthSquared > 0
                ? clamp(((px - ax) * dx + (py - ay) * dy) / lengthSquared, 0, 1) : 0;
        return Math.hypot(px - (ax + dx * t), py - (ay + dy * t));
    }

    private boolean overlapsHiveStructure(double px, double py, double radius) {
        for (double[][] polygon : hiveCellPolygons) {
            if (pointInPolygon(px, py, polygon)) return true;
            for (int i = 0; i < polygon.length; i++) {
                double[] a = polygon[i];
                double[] b = polygon[(i + 1) % polygon.length];
                if (pointSegmentDistance(px, py, a[0], a[1], b[0], b[1])
                        < radius + 0.35) return true;
            }
        }
        return false;
    }

    private String phase() {
        if (ticks <= AUTO_TICKS) return "AUTO";
        if (ticks < TELEOP_START_TICK) return "TRANSITION";
        return "TELEOP";
    }

    private void capture() {
        if (!frames.isEmpty()) frames.append(',');
        double[] mouth = RobotGeometry.launchPoint(x, y, yaw, turret,
                hood >= 0.5 ? NECTAR_RADIUS : POLLEN_RADIUS);
        frames.append(String.format(java.util.Locale.ROOT,
                "{\"t\":%.2f,\"phase\":\"%s\",\"x\":%.3f,\"y\":%.3f,\"yaw\":%.4f,\"turret\":%.4f,"
                + "\"hood\":%.3f,\"intake\":%.3f,\"shooter\":%.3f,\"shooterVelocity\":%.1f,"
                + "\"launchAngle\":%.1f,\"launchX\":%.3f,\"launchY\":%.3f,\"launchZ\":%.3f,"
                + "\"wheelAngle\":%.4f,\"wheelAngles\":[%.4f,%.4f,%.4f,%.4f],"
                + "\"intakeAngle\":%.4f,\"shooterAngle\":%.4f,\"feederOpen\":%b,"
                + "\"hive\":%d,\"cellPollen\":%d,\"cellNectar\":%d,\"tips\":%d,\"hiveSwing\":%.4f,"
                + "\"cargo\":%s,\"pieces\":[",
                seconds(), phase(), x, y, yaw, turret, hood, intake, shooter, shooterVelocity,
                hood >= 0.5 ? NECTAR_LAUNCH_DEGREES : POLLEN_LAUNCH_DEGREES,
                mouth[0], mouth[1], mouth[2],
                wheelAngle, frontLeftAngle, frontRightAngle, backLeftAngle, backRightAngle, intakeAngle,
                shooterAngle, feederOpen, cellPollen + cellNectar, cellPollen, cellNectar, tips, hiveSwing, cargo));
        boolean first = true;
        for (List<Piece> pieces : List.of(ground, air)) {
            for (Piece piece : pieces) {
                if (!first) frames.append(',');
                frames.append(String.format(java.util.Locale.ROOT, "[%.2f,%.2f,%d,%.2f]",
                        piece.x, piece.y, piece.kind, piece.height));
                first = false;
            }
        }
        frames.append("],\"flowerPieces\":[");
        first = true;
        for (Flower flower : flowers) {
            for (Piece piece : flower.contents) {
                if (!first) frames.append(',');
                frames.append(String.format(java.util.Locale.ROOT, "[%.2f,%.2f,%d,%.2f]",
                        flower.x, flower.y, piece.kind, piece.height));
                first = false;
            }
        }
        frames.append(']');
        if (pollenPortrait) {
            frames.append(",\"pollenVision\":").append(Arrays.toString(vision(0)));
        }
        frames.append('}');
    }

    private void enterAvailableNectar() {
        int allowed = ticks >= NECTAR_UNLOCK_TICK ? 5 : Math.min(5, tips);
        while (nectarEntered < allowed) {
            double spawnX = 0;
            double spawnY = 0;
            for (int attempt = 0; attempt < 18; attempt++) {
                double blueX = 135.0 + (attempt % 3) * 2.5;
                double blueY = 28.0 + ((nectarEntered + attempt * 2) % 6) * 3.2;
                Location candidate = onSide(new Location(blueX, blueY));
                double dx = candidate.x - x, dy = candidate.y - y;
                double cos = Math.cos(yaw), sin = Math.sin(yaw);
                double along = dx * cos + dy * sin;
                double side = -dx * sin + dy * cos;
                if (Math.abs(along) < length / 2 + 2.2 && Math.abs(side) < width / 2 + 2.2) continue;
                boolean occupied = false;
                for (Piece piece : ground) {
                    if (Math.hypot(piece.x - candidate.x, piece.y - candidate.y) < 3.4) {
                        occupied = true;
                        break;
                    }
                }
                if (occupied) continue;
                spawnX = candidate.x;
                spawnY = candidate.y;
                break;
            }
            if (spawnX == 0 && spawnY == 0) {
                Location fallback = onSide(new Location(136.5, 30.0));
                spawnX = fallback.x;
                spawnY = fallback.y;
            }
            ground.add(new Piece(spawnX, spawnY, activeNectarKind));
            nectarEntered++;
            log("Human entered NECTAR through own LOADING ZONE (" + nectarEntered + "/5, G426/G427)");
        }
    }

    private static boolean circleOverlapsRect(double px, double py, double radius,
            double rx, double ry, double rw, double rh) {
        double nx = clamp(px, rx, rx + rw);
        double ny = clamp(py, ry, ry + rh);
        return Math.hypot(px - nx, py - ny) <= radius + 1e-9;
    }

    private void finishMatch() {
        teleopPark = parkPoints();
        autoHive = autoTips * 20;
        teleopHive = (tips - autoTips) * 20;
        int totalFlower = 0, totalPieces = 0, totalBonus = 0;
        StringBuilder detail = new StringBuilder("[");
        for (int index = 0; index < flowers.length; index++) {
            Flower flower = flowers[index];
            int qualifying = 0;
            double topBlue = -1, topRed = -1;
            double bottomBlue = Double.POSITIVE_INFINITY, bottomRed = Double.POSITIVE_INFINITY;
            for (Piece piece : flower.contents) {
                double radius = pieceRadius(piece.kind);
                double bottom = piece.height - radius;
                double top = piece.height + radius;
                if (!(top > FLOWER_SCORING_BOTTOM && bottom < FLOWER_SCORING_TOP)) continue;
                qualifying++;
                if (piece.kind == 1) {
                    topBlue = Math.max(topBlue, piece.height);
                    bottomBlue = Math.min(bottomBlue, piece.height);
                } else if (piece.kind == 2) {
                    topRed = Math.max(topRed, piece.height);
                    bottomRed = Math.min(bottomRed, piece.height);
                }
            }
            String owner = "none";
            int ownerKind = 0;
            if (topBlue >= 0 && topBlue >= topRed) {
                owner = "blue";
                ownerKind = 1;
            } else if (topRed >= 0) {
                owner = "red";
                ownerKind = 2;
            }
            double bottomHeight = Double.POSITIVE_INFINITY;
            int bottomKind = 0;
            if (bottomBlue < bottomHeight) {
                bottomHeight = bottomBlue;
                bottomKind = 1;
            }
            if (bottomRed < bottomHeight) {
                bottomHeight = bottomRed;
                bottomKind = 2;
            }
            int piecePoints = ownerKind == activeNectarKind ? 2 * qualifying : 0;
            int bonusPoints = bottomKind == activeNectarKind ? 5 : 0;
            totalPieces += piecePoints;
            totalBonus += bonusPoints;
            totalFlower += piecePoints + bonusPoints;
            if (index > 0) detail.append(',');
            detail.append("{\"flower\":").append(index + 1)
                    .append(",\"owner\":").append(json(owner))
                    .append(",\"scoringPieces\":").append(qualifying)
                    .append(",\"activePoints\":").append(piecePoints + bonusPoints)
                    .append(",\"bottomBonus\":").append(bonusPoints == 5)
                    .append('}');
        }
        detail.append(']');
        flowerDetailJson = detail.toString();
        flowerPiecePoints = totalPieces;
        flowerBonusPoints = totalBonus;
        flowerPoints = totalFlower;

        double[] garden = red ? new double[] {1.9, 1.9, 22.7, 2.0}
                : new double[] {119.4, 140.1, 22.7, 2.0};
        gardenPiecesCount = 0;
        for (Piece piece : ground) {
            if (circleOverlapsRect(piece.x, piece.y, pieceRadius(piece.kind),
                    garden[0], garden[1], garden[2], garden[3])) {
                gardenPiecesCount++;
            }
        }
        gardenPoints = gardenPiecesCount;
        cellPiecesCount = cellPollen + cellNectar;
        cellPoints = cellPiecesCount * 2;
        autoScore = autoLeave + autoPark + autoHive;
        teleopScore = teleopPark + teleopHive + flowerPoints + gardenPoints + cellPoints;
        totalScore = autoScore + teleopScore;
        log("Match ended: FLOWER " + flowerPoints + " (pieces " + flowerPiecePoints
                + ", bottom bonus " + flowerBonusPoints + "), GARDEN " + gardenPoints
                + " (" + gardenPiecesCount + " pieces), CELL " + cellPoints + " ("
                + cellPiecesCount + " pieces), TELEOP PARK " + teleopPark);
        log("Score estimate: AUTO " + autoScore + " (leave " + autoLeave + ", park "
                + autoPark + ", hive " + autoHive + ") + TELEOP " + teleopScore
                + " (park " + teleopPark + ", hive " + teleopHive + ", flower "
                + flowerPoints + ", garden " + gardenPoints + ", cell " + cellPoints
                + ") = " + totalScore);
    }

    private boolean footprintInsideField(double testX, double testY, double angle) {
        double rx = (Math.abs(Math.cos(angle)) * length + Math.abs(Math.sin(angle)) * width) / 2;
        double ry = (Math.abs(Math.sin(angle)) * length + Math.abs(Math.cos(angle)) * width) / 2;
        return testX > rx + 0.01 && testX < FIELD - rx - 0.01
                && testY > ry + 0.01 && testY < FIELD - ry - 0.01;
    }

    private int leavePoints() {
        return startedOnWall && footprintInsideField(x, y, yaw) ? 3 : 0;
    }

    private int parkPoints() {
        Location position = onSide(new Location(x, y));
        double rx = wallRadius();
        double ry = (Math.abs(Math.sin(yaw)) * length + Math.abs(Math.cos(yaw)) * width) / 2;
        return position.x + rx > LOADING_ZONE_X && position.y - ry < LOADING_ZONE_Y1
                && position.y + ry > LOADING_ZONE_Y0 ? 5 : 0;
    }

    private String openingJson() {
        double ky = -openingSign() * OPENING_NORMAL_Z;
        double kz = Math.abs(openingNormalY);
        return String.format(java.util.Locale.ROOT,
                "{\"height\":%.2f,\"radius\":%.2f,\"center\":[%.3f,%.3f,%.3f],"
                + "\"normal\":[0,%.4f,%.4f],\"right\":[1,0,0],\"up\":[0,%.4f,%.4f],"
                + "\"halfWidth\":%.2f,\"bottom\":%.2f,\"shoulder\":%.2f,\"peak\":%.2f,"
                + "\"depth\":%.2f,\"tiltDegrees\":%.1f}",
                OPENING_Z, OPENING_HALF_WIDTH, openingX, openingY, OPENING_Z,
                openingNormalY, OPENING_NORMAL_Z, ky, kz, OPENING_HALF_WIDTH,
                OPENING_BOTTOM, OPENING_SHOULDER, OPENING_PEAK, OPENING_DEPTH, OPENING_TILT_DEGREES);
    }

    private String shotsJson() {
        StringBuilder out = new StringBuilder("[");
        for (Shot shot : shots) {
            if (out.length() > 1) out.append(',');
            out.append("{\"id\":").append(shot.id)
                    .append(",\"kind\":").append(shot.kind)
                    .append(",\"launch\":").append(String.format(java.util.Locale.ROOT, "%.2f", shot.launch))
                    .append(",\"launchSpeed\":").append(String.format(java.util.Locale.ROOT, "%.2f", shot.launchSpeed))
                    .append(",\"launchAngle\":").append(String.format(java.util.Locale.ROOT, "%.2f", shot.launchAngle))
                    .append(",\"crossHeight\":").append(Double.isNaN(shot.firstCrossTime)
                            ? "null" : String.format(java.util.Locale.ROOT, "%.2f", shot.firstCrossZ))
                    .append(",\"crossPos\":[").append(Double.isNaN(shot.firstCrossTime)
                            ? "0,0,0" : String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f",
                                    shot.firstCrossX, shot.firstCrossY, shot.firstCrossZ))
                    .append("],\"outcome\":").append(json(shot.outcome))
                    .append(",\"outcomeAt\":").append(shot.outcomeAt < 0 ? "null"
                            : String.format(java.util.Locale.ROOT, "%.2f", shot.outcomeAt))
                    .append(",\"closestHeight\":").append(Double.isFinite(shot.closestHeight)
                            ? String.format(java.util.Locale.ROOT, "%.2f", shot.closestHeight) : "0")
                    .append(",\"closestDistance\":").append(Double.isFinite(shot.closestDistance)
                            ? String.format(java.util.Locale.ROOT, "%.2f", shot.closestDistance) : "0")
                    .append(",\"closestTime\":").append(Double.isFinite(shot.closestTime)
                            ? String.format(java.util.Locale.ROOT, "%.2f", shot.closestTime) : "null")
                    .append(",\"closestPos\":[").append(Double.isFinite(shot.closestTime)
                            ? String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f",
                                    shot.closestX, shot.closestY, shot.closestHeight) : "0,0,0")
                    .append("],\"outcomePos\":[").append(Double.isFinite(shot.outcomeX)
                            ? String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f",
                                    shot.outcomeX, shot.outcomeY, shot.outcomeZ) : "0,0,0")
                    .append("]")
                    .append(",\"points\":[");
            boolean first = true;
            for (double[] point : shot.points) {
                if (!first) out.append(',');
                out.append(String.format(java.util.Locale.ROOT, "[%.2f,%.2f,%.2f,%.2f]",
                        point[0], point[1], point[2], point[3]));
                first = false;
            }
            out.append("]}");
        }
        return out.append(']').toString();
    }

    private static String json(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (char ch : value.toCharArray()) {
            if (ch < 32 || ch == '\\' || ch == '"') out.append(String.format("\\u%04x", (int) ch));
            else out.append(ch);
        }
        return out.append('"').toString();
    }

    private String resultJson() {
        return "{\"leave\":" + autoLeave
                + ",\"park\":" + (autoPark + teleopPark)
                + ",\"hive\":" + (tips * 20)
                + ",\"autoPark\":" + autoPark
                + ",\"teleopPark\":" + teleopPark
                + ",\"autoHive\":" + autoHive
                + ",\"teleopHive\":" + teleopHive
                + ",\"flower\":" + flowerPoints
                + ",\"flowerOwned\":" + flowerPiecePoints
                + ",\"flowerBottom\":" + flowerBonusPoints
                + ",\"garden\":" + gardenPoints
                + ",\"gardenPieces\":" + gardenPiecesCount
                + ",\"cell\":" + cellPoints
                + ",\"cellPieces\":" + cellPiecesCount
                + ",\"autoScore\":" + autoScore
                + ",\"teleopScore\":" + teleopScore
                + ",\"score\":" + totalScore
                + ",\"tips\":" + tips
                + ",\"autoTips\":" + autoTips
                + ",\"flowerDetail\":" + flowerDetailJson
                + ",\"nectarEntered\":" + nectarEntered
                + ",\"g410Violations\":" + g410Violations
                + "}";
    }

    public static void main(String[] args) throws Exception {
        instance = new Runtime(args);
        Runtime sim = instance;
        PrintWriter output = new PrintWriter(System.out);
        System.setOut(System.err);
        sim.capture();
        String failure = "";
        try {
            Class<? extends OpMode> type = Class.forName(args[0]).asSubclass(OpMode.class);
            sim.op = type.getDeclaredConstructor().newInstance();
            sim.op.hardwareMap.setConfiguredNames(Arrays.asList(sim.names));
            if (sim.op instanceof LinearOpMode linear) {
                sim.log("Autonomous started");
                linear.runOpMode();
                sim.log("OpMode returned");
            } else {
                sim.op.init();
                try {
                    sim.op.init_loop();
                    sim.op.resetRuntime();
                    sim.op.start();
                    sim.log("Autonomous started");
                    while (!sim.op.isStopRequested()) {
                        sim.op.loop();
                        sim.step(DT);
                    }
                    sim.log(sim.active() ? "OpMode requested stop" : "Autonomous period ended");
                } finally {
                    sim.op.stop();
                }
            }
        } catch (AutoComplete done) {
            sim.log("Autonomous period ended");
        } catch (Throwable error) {
            StringWriter trace = new StringWriter();
            error.printStackTrace(new PrintWriter(trace));
            failure = trace.toString();
            sim.log("OpMode failed");
        }
        if (sim.op != null) {
            List<String> unmapped = sim.op.hardwareMap.devices.entrySet().stream()
                    .filter(entry -> entry.getValue() instanceof DcMotor || entry.getValue() instanceof Servo
                            || entry.getValue() instanceof CRServo)
                    .map(java.util.Map.Entry::getKey).filter(name -> !List.of(sim.names).contains(name))
                    .sorted().toList();
            if (!unmapped.isEmpty()) sim.log("Actuators without a hardware role: " + unmapped);
        }
        sim.finished = true;
        while (sim.ticks < AUTO_TICKS) sim.tick(false);
        while (sim.ticks < TOTAL_TICKS) sim.tick(false);
        for (Shot shot : sim.shots) {
            if (shot.outcome.isEmpty()) {
                double[] last = shot.points.get(shot.points.size() - 1);
                finishMiss(shot, sim.seconds(), last[1], last[2], last[3]);
            }
        }
        output.print("{\"frames\":[" + sim.frames + "],\"events\":["
                + String.join(",", sim.logMessages().stream().map(Runtime::json).toList()) + "],\"shots\":"
                + sim.shotsJson() + ",\"opening\":" + sim.openingJson() + ",\"result\":"
                + sim.resultJson() + ",\"error\":" + json(failure) + "}");
        output.flush();
    }
}
