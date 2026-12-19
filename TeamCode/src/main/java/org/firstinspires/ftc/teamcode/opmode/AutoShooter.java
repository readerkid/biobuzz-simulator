package org.firstinspires.ftc.teamcode.opmode;

import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.hardware.DcMotorSimple;
import com.qualcomm.robotcore.hardware.HardwareMap;
import com.qualcomm.robotcore.hardware.Servo;
import com.qualcomm.robotcore.hardware.ServoImplEx;
import com.qualcomm.robotcore.util.ElapsedTime;

import org.firstinspires.ftc.teamcode.RobotConfig;
import org.firstinspires.ftc.teamcode.util.ShooterVelocity;
import org.firstinspires.ftc.robotcore.external.Telemetry;

/**
 * The shooter, turret and blocker as the autonomous modes use them, set up the same way as
 * Fixed Turret Intake Shooter TeleOp: the turret optionally holds where it starts, and the blocker stays
 * closed except while feeding pollen into the spinning flywheel. The intake drives the
 * transfer, so the caller feeds by running the intake while the blocker is open.
 */
final class AutoShooter {
    private final ShooterVelocity shooter;
    private final DcMotorEx flywheel;
    private final TuningFlywheelControl tuningControl;
    private double baseTarget;
    private double tunedTarget;
    private double trimTicksPerSecond;
    private final ElapsedTime speedTimer = new ElapsedTime();
    private TeleOpBlocker speedCheck;
    private boolean spinning;
    private final DcMotor turret;
    private final Servo blocker;

    AutoShooter(HardwareMap hardwareMap, double tunedSpeedTicksPerSecond) {
        flywheel = hardwareMap.get(DcMotorEx.class, RobotConfig.SHOOTER_MOTOR);
        double reduction = RobotConfig.PEDRO_SHOOTER_REDUCTION_PERCENT / 100.0;
        baseTarget = Math.max(0, tunedSpeedTicksPerSecond
                - reduction * TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND);
        tunedTarget = baseTarget;
        if (tunedSpeedTicksPerSecond > 0) {
            shooter = null;
            tuningControl = new TuningFlywheelControl(TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND);
            flywheel.setPower(0);
            flywheel.setDirection(DcMotorSimple.Direction.FORWARD);
            flywheel.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.FLOAT);
            flywheel.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
        } else {
            shooter = new ShooterVelocity(flywheel, reduction);
            tuningControl = null;
        }
        turret = hardwareMap.get(DcMotor.class, RobotConfig.TURRET_MOTOR);
        blocker = hardwareMap.get(Servo.class, RobotConfig.BLOCKER_SERVO);
        turret.setPower(0);
        turret.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.BRAKE);
    }

    double baseTarget() { return baseTarget; }

    /**
     * Changes the tuned speed between shots (same meaning as the constructor's, so the Pedro
     * reduction still applies), keeping the trim given to start(). Only for tuned speeds.
     */
    void setTunedSpeed(double tunedSpeedTicksPerSecond) {
        if (tuningControl == null || !(tunedSpeedTicksPerSecond > 0)) return;
        baseTarget = Math.max(0, tunedSpeedTicksPerSecond - RobotConfig.PEDRO_SHOOTER_REDUCTION_PERCENT
                / 100.0 * TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND);
        tunedTarget = Math.max(0, Math.min(TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND,
                baseTarget + trimTicksPerSecond));
    }

    /** Call at START: nothing moves during INIT. */
    void start(boolean holdTurret, double trimTicksPerSecond) {
        this.trimTicksPerSecond = trimTicksPerSecond;
        tunedTarget = Math.max(0, Math.min(TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND,
                baseTarget + trimTicksPerSecond));
        if (holdTurret) {
            turret.setTargetPosition(turret.getCurrentPosition());
            turret.setMode(DcMotor.RunMode.RUN_TO_POSITION);
            turret.setPower(FixedTurretIntakeShooterTeleOp.TURRET_HOLD_POWER);
        } else {
            // No encoder correction or powered turret movement in this mode.
            turret.setPower(0);
            turret.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
        }
        setBlocker(ShooterSize.blockerBlockedPosition(false));
    }

    void spinUp() {
        spinning = true;
        speedCheck = new TeleOpBlocker();
        speedTimer.reset();
        if (shooter != null) shooter.setEnabled(true);
    }

    /** For tuned shots, require the same sustained encoder speed as the TeleOp blocker. */
    boolean readyToFeed(double now) {
        return spinning && tuningControl != null
                && speedCheck.shouldOpen(true, tunedTarget, flywheel.getVelocity(), now);
    }

    void openBlocker() {
        setBlocker(ShooterSize.blockerOpenPosition());
    }

    /** Closes the blocker and stops the flywheel; leaves the turret setting unchanged. */
    void finishShooting() {
        setBlocker(ShooterSize.blockerBlockedPosition(false));
        stopFlywheel();
    }

    void stop() {
        stopFlywheel();
        turret.setPower(0);
    }

    private void setBlocker(double position) {
        blocker.setPosition(position);
        if (blocker instanceof ServoImplEx) ((ServoImplEx) blocker).setPwmEnable();
    }

    private void stopFlywheel() {
        spinning = false;
        if (shooter != null) shooter.stop();
        else {
            tuningControl.power(0, 0, 0);
            flywheel.setPower(0);
        }
    }

    void update() {
        if (shooter != null) shooter.update();
        else if (spinning) {
            double seconds = speedTimer.seconds();
            speedTimer.reset();
            flywheel.setPower(-tuningControl.power(tunedTarget, flywheel.getVelocity(), seconds));
        }
    }

    void addTelemetry(Telemetry telemetry) {
        if (shooter != null) shooter.addTelemetry(telemetry);
        else {
            telemetry.addData("Shooter target / actual (ticks/s)", "%.0f / %.0f",
                    spinning ? tunedTarget : 0, Math.abs(flywheel.getVelocity()));
        }
    }
}
