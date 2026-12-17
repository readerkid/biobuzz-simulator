package org.firstinspires.ftc.teamcode.opmode;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.math.Pose;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;
import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.hardware.DcMotorSimple;
import com.qualcomm.robotcore.hardware.Servo;
import com.qualcomm.robotcore.hardware.VoltageSensor;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import org.firstinspires.ftc.teamcode.RobotConfig;

/** Four-shot tuning through the Panels page; gamepad sticks remain available for driving. */
@Configurable
@TeleOp(name = "Blue Panels Shooter Tuning", group = "Test")
public final class PanelsShooterTuning extends PedroHiveTurretAim {
    public static double START_POLLEN_PERCENT = 62;
    public static double START_NECTAR_PERCENT = 77.5;
    public static double FULL_SPEED_TICKS_PER_SECOND = 2300;

    private DcMotor intake;
    private DcMotorEx flywheel;
    private Servo blocker;
    private TuningFlywheelControl control;
    private PanelsShotSettings settings;
    private PanelsShotTuningWeb.Channel channel;
    private ProjectileShotLog log;
    private PanelsShotTrial trial;
    private PanelsShotTrial lastSaved;
    private boolean started, shooterOn, intakeOn, blockerOpen, downHive;
    private boolean saveError;
    private double fullSpeed, previousUpdate;
    private int nextTrialId, savedTrials;
    private String message = "Waiting for START";

    @Override public void init() {
        super.init();
        intake = hardwareMap.get(DcMotor.class, RobotConfig.INTAKE_MOTOR);
        intake.setPower(0);
        intake.setDirection(DcMotorSimple.Direction.FORWARD);
        intake.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
        flywheel = hardwareMap.get(DcMotorEx.class, RobotConfig.SHOOTER_MOTOR);
        flywheel.setPower(0);
        flywheel.setDirection(DcMotorSimple.Direction.FORWARD);
        flywheel.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.FLOAT);
        flywheel.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
        blocker = hardwareMap.get(Servo.class, RobotConfig.BLOCKER_SERVO);
        settings = new PanelsShotSettings(START_POLLEN_PERCENT, START_NECTAR_PERCENT);
        channel = PanelsShotTuningWeb.attach();
        started = false;
        nextTrialId = 1;
        try { log = new ProjectileShotLog(hardwareMap.appContext); }
        catch (IOException exception) { message = "Cannot create shot file: " + exception.getMessage(); }
        publish(null, 0, 0, Double.NaN, Double.NaN);
    }

    @Override public void init_loop() {
        // Ignore all pre-START commands. Mapping hardware and creating the file do not move it.
        for (PanelsShotTuningWeb.Command command : channel.drain()) channel.acknowledge(command);
        publish(null, 0, 0, Double.NaN, Double.NaN);
        telemetry.addLine("Panels tuner: http://192.168.43.1:8001/shooter-tuning/");
        super.init_loop();
    }

    @Override public void start() {
        settings = new PanelsShotSettings(START_POLLEN_PERCENT, START_NECTAR_PERCENT);
        channel.drain();
        super.start();
        fullSpeed = Double.isFinite(FULL_SPEED_TICKS_PER_SECOND) && FULL_SPEED_TICKS_PER_SECOND > 0
                ? FULL_SPEED_TICKS_PER_SECOND : 2300;
        control = new TuningFlywheelControl(fullSpeed);
        previousUpdate = getRuntime();
        shooterOn = true;
        intakeOn = false;
        blockerOpen = false;
        started = true;
        blocker.setPosition(ShooterSize.blockerBlockedPosition(nectarSelected()));
        message = log == null ? "Shot file unavailable; restart after fixing storage"
                : "Ready. Choose projectile and speed, then start a four-shot burst.";
    }

    @Override protected boolean shooterSizeButton() { return false; }
    @Override protected boolean turretAimEnabled() { return started && shooterOn; }
    @Override protected boolean nectarSelected() {
        return settings != null && settings.projectile == PanelsShotSettings.Projectile.NECTAR;
    }
    @Override protected double hiveY() { return downHive ? 55 : 83; }

    @Override protected void afterAimUpdate(Pose pose, double targetAngle, double actualAngle) {
        double now = getRuntime();
        double actualSpeed = Math.abs(flywheel.getVelocity());
        for (PanelsShotTuningWeb.Command command : channel.drain()) {
            handle(command, pose, actualSpeed, targetAngle, actualAngle, now);
            channel.acknowledge(command);
        }
        if (trial != null && trial.recording) {
            trial.sample(pose.x(), pose.y(), Math.toDegrees(pose.heading()), actualSpeed,
                    targetAngle, actualAngle, now);
        }
        boolean firing = trial != null && trial.recording;
        double target = shooterOn ? (trial != null ? trial.targetSpeed
                : fullSpeed * settings.speedPercent() / 100) : 0;
        double power = control.power(target, actualSpeed, now - previousUpdate);
        previousUpdate = now;
        flywheel.setPower(-power);
        double intakePower = FixedTurretIntakeShooterTeleOp.INTAKE_POWER;
        if (firing && nectarSelected()) intakePower *= 0.75;
        intake.setPower(firing || intakeOn ? intakePower : 0);
        blocker.setPosition(firing || blockerOpen ? ShooterSize.blockerOpenPosition()
                : ShooterSize.blockerBlockedPosition(nectarSelected()));
        telemetry.addData("Panels tuner", "http://192.168.43.1:8001/shooter-tuning/");
        telemetry.addData("Trial", message);
        telemetry.addData("Projectile / speed", "%s / %.1f%%", settings.projectile, settings.speedPercent());
        telemetry.addData("Shooter target / actual (ticks/s)", "%.0f / %.0f", target, actualSpeed);
        telemetry.addData("Saved bursts", savedTrials);
        publish(pose, target, actualSpeed, targetAngle, actualAngle);
    }

    private void handle(PanelsShotTuningWeb.Command command, Pose pose, double actualSpeed,
                        double targetAngle, double actualAngle, double now) {
        boolean idle = trial == null;
        if (command.action == PanelsShotTuningWeb.Action.STOP_ALL) {
            if (trial != null && trial.recording) finishBurst(now);
            shooterOn = false;
            intakeOn = false;
            blockerOpen = false;
            message = "Motors off and blocker closed. Any pending results are retained.";
            return;
        }
        if (command.trialId != (trial == null ? 0 : trial.id)) {
            message = "Ignored an old trial command; refresh the page.";
            return;
        }
        switch (command.action) {
            case POLLEN: if (idle) settings.projectile = PanelsShotSettings.Projectile.POLLEN; break;
            case NECTAR: if (idle) settings.projectile = PanelsShotSettings.Projectile.NECTAR; break;
            case PLUS_ONE: if (idle) settings.adjust(1); break;
            case SET_SPEED: if (idle) settings.setSpeedPercent(command.speedPercent); break;
            case PLUS_FIVE: if (idle) settings.adjust(5); break;
            case MINUS_ONE: if (idle) settings.adjust(-1); break;
            case MINUS_FIVE: if (idle) settings.adjust(-5); break;
            case HIVE_UP: if (idle) downHive = false; break;
            case HIVE_DOWN: if (idle) downHive = true; break;
            case SHOOTER:
                if (trial != null && trial.recording) finishBurst(now);
                shooterOn = !shooterOn;
                break;
            case INTAKE: if (idle) intakeOn = !intakeOn; break;
            case BLOCKER: if (idle) blockerOpen = !blockerOpen; break;
            case START_BURST:
                if (!idle) break;
                if (!shooterOn || !hasFieldPose() || log == null) {
                    message = "Turn shooter on and check Pedro pose and shot file before recording.";
                    break;
                }
                trial = new PanelsShotTrial(nextTrialId++, settings.projectile.name(), settings.speedPercent(),
                        fullSpeed * settings.speedPercent() / 100, hiveX(), hiveY(), pose.x(), pose.y(),
                        Math.toDegrees(pose.heading()), actualSpeed, batteryVolts(), now,
                        Double.isFinite(targetAngle) && Double.isFinite(actualAngle));
                saveError = false;
                intakeOn = false;
                blockerOpen = false;
                message = "Feeding. Press Finish feeding now after the four shots, then mark each result.";
                break;
            case FINISH_BURST: if (trial != null && trial.recording) finishBurst(now); break;
            case CLEAR_TRIAL:
                if (trial != null) {
                    trial = null;
                    saveError = false;
                    intakeOn = false;
                    blockerOpen = false;
                    message = "Trial cleared without saving. Ready for another burst.";
                }
                break;
            case CLEAR_CSV:
                if (idle && log != null) {
                    try {
                        log.clear();
                        savedTrials = 0;
                        lastSaved = null;
                        message = "Current session CSV cleared. Older session files are kept.";
                    } catch (IOException exception) {
                        message = "Could not clear CSV: " + exception.getMessage();
                    }
                }
                break;
            case UNDO: if (trial != null) { trial.undo(); saveError = false; } break;
            case RETRY_SAVE: if (trial != null && trial.complete()) saveTrial(); break;
            default:
                if (trial == null || trial.recording || trial.complete()) break;
                try {
                    trial.score(PanelsShotTrial.Result.valueOf(command.action.name()));
                    message = "Marked " + trial.results.size() + " of 4 results.";
                    if (trial.complete()) saveTrial();
                } catch (IllegalArgumentException ignored) { }
        }
    }

    private void finishBurst(double now) {
        trial.finish(now);
        intakeOn = false;
        blockerOpen = false;
        message = "Feed stopped. Mark shots 1 through 4 in order.";
    }

    private void saveTrial() {
        try {
            log.append(trial);
            savedTrials++;
            lastSaved = trial;
            message = "Saved " + trial.projectile + " burst: " + trial.count(PanelsShotTrial.Result.HIT) + "/4 made.";
            trial = null;
            saveError = false;
        } catch (IOException exception) {
            saveError = true;
            message = "Save failed; results retained. Retry save: " + exception.getMessage();
        }
    }

    private void publish(Pose pose, double target, double actual, double targetAngle, double actualAngle) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("running", started);
        data.put("message", message);
        data.put("phase", trial == null ? "READY" : trial.recording ? "FIRING" : "SCORING");
        data.put("projectile", settings.projectile.name());
        data.put("speedPercent", settings.speedPercent());
        data.put("shooterOn", shooterOn);
        data.put("intakeOn", intakeOn || trial != null && trial.recording);
        data.put("blockerOpen", blockerOpen || trial != null && trial.recording);
        data.put("x", pose == null ? null : number(pose.x()));
        data.put("y", pose == null ? null : number(pose.y()));
        data.put("heading", pose == null ? null : number(Math.toDegrees(pose.heading())));
        data.put("hiveX", hiveX());
        data.put("hiveY", hiveY());
        data.put("distance", pose == null ? null : number(Math.hypot(hiveX() - pose.x(), hiveY() - pose.y())));
        data.put("targetSpeed", number(target));
        data.put("actualSpeed", number(actual));
        data.put("tracking", Double.isFinite(targetAngle) && Double.isFinite(actualAngle));
        data.put("voltage", number(batteryVolts()));
        data.put("trialId", trial == null ? 0 : trial.id);
        data.put("results", trial == null ? new ArrayList<>() : new ArrayList<>(trial.results));
        data.put("lastResults", lastSaved == null ? new ArrayList<>() : new ArrayList<>(lastSaved.results));
        data.put("saveError", saveError);
        data.put("savedTrials", savedTrials);
        data.put("filename", log == null ? null : log.filename());
        channel.publish(data);
    }

    private static Double number(double value) { return Double.isFinite(value) ? value : null; }

    private double batteryVolts() {
        for (VoltageSensor sensor : hardwareMap.voltageSensor) {
            double value = sensor.getVoltage();
            if (Double.isFinite(value) && value > 0) return value;
        }
        return Double.NaN;
    }

    @Override public void stop() {
        if (intake != null) intake.setPower(0);
        if (flywheel != null) flywheel.setPower(0);
        if (started && blocker != null) blocker.setPosition(ShooterSize.blockerBlockedPosition(nectarSelected()));
        if (trial != null && log != null) {
            if (trial.recording) trial.finish(getRuntime());
            // Preserve unfinished observations as complete=false, never as four misses.
            saveTrial();
        }
        started = false;
        shooterOn = false;
        intakeOn = false;
        blockerOpen = false;
        if (!saveError) message = "Stopped. Shot files remain available to download.";
        if (channel != null) {
            publish(null, 0, 0, Double.NaN, Double.NaN);
            channel.close();
        }
        super.stop();
    }
}
