package org.firstinspires.ftc.teamcode.opmode;

/** Flywheel speed estimates and feedback from the measured encoder speed. */
final class TuningFlywheelControl {
    static final double FULL_SPEED_TICKS_PER_SECOND = 2300;
    private static final double NECTAR_SPEED_MULTIPLIER = 1.25;
    private static final double AUTO_PROPORTIONAL_GAIN = 0.7;
    private static final double TELEOP_PROPORTIONAL_GAIN = 4.0;
    private static final double INTEGRAL_GAIN = 1.2;
    private static final double SPEED_TOLERANCE = 0.03;
    // Two encoder velocity steps on the Hub. Ignore single-step jitter at steady speed.
    private static final double SPEED_CHANGE_TICKS_PER_SECOND = 40;
    private static final double STEADY_SECONDS = 0.6;

    private final double fullSpeed;
    private final boolean teleOp;
    private boolean settling;
    private double referenceSpeed;
    private double steadySeconds;
    private double previousTarget;
    private double integral;

    TuningFlywheelControl(double fullSpeed) {
        // Keep the autonomous controller's existing, field-tuned response.
        this(fullSpeed, false);
    }

    static TuningFlywheelControl forTeleOp(double fullSpeed) {
        return new TuningFlywheelControl(fullSpeed, true);
    }

    private TuningFlywheelControl(double fullSpeed, boolean teleOp) {
        this.fullSpeed = fullSpeed;
        this.teleOp = teleOp;
    }

    static boolean tooFast(double target, double actual) {
        return target > 0 && Math.abs(actual) > target * (1 + SPEED_TOLERANCE);
    }

    static boolean atSpeed(double target, double actual) {
        return Double.isFinite(target) && target > 0 && Double.isFinite(actual)
                && Math.abs(actual) >= target * (1 - SPEED_TOLERANCE) && !tooFast(target, actual);
    }

    static double targetForMode(double pollenTarget, boolean nectar, double fullSpeed) {
        return Math.max(0, Math.min(fullSpeed,
                pollenTarget * (nectar ? NECTAR_SPEED_MULTIPLIER : 1)));
    }

    static double speedForDistance(double distance) {
        if (!Double.isFinite(distance)) return 1495;
        double inches = Math.max(35, Math.min(50, distance));
        // Shallower-shooter trials: 61% at 35 in, 63% at 41 in, 68% at 50 in.
        if (inches <= 41) return 1403 + (1449 - 1403) * (inches - 35) / 6;
        return (1449 + (1564 - 1449) * (inches - 41) / 9);
    }

    double power(double target, double actual, double seconds) {
        if (!(target > 0) || !Double.isFinite(target) || !Double.isFinite(actual)) {
            integral = 0;
            previousTarget = 0;
            settling = false;
            return 0;
        }
        double speed = Math.abs(actual);
        // A series of small distance changes can lower the target by hundreds of ticks/s.
        // Drop leftover acceleration power even when no single change is a large step.
        if (previousTarget == 0 || Math.abs(target - previousTarget) > fullSpeed * 0.01
                || (teleOp && integral > 0 && tooFast(target, speed))) {
            integral = 0;
            settling = teleOp;
            referenceSpeed = speed;
            steadySeconds = 0;
        }
        previousTarget = target;
        double speedError = target - speed;
        double error = speedError / fullSpeed;
        double gain = teleOp ? TELEOP_PROPORTIONAL_GAIN : AUTO_PROPORTIONAL_GAIN;
        double base = target / fullSpeed + gain * error;
        double dt = Double.isFinite(seconds) ? Math.max(0, Math.min(0.1, seconds)) : 0;
        // The wheel was still accelerating after two seconds on the Hub. Start integrating
        // only near the target or once speed has plateaued (e.g. with a weak battery).
        if (settling && Math.abs(speedError) > target * SPEED_TOLERANCE) {
            if (Math.abs(speed - referenceSpeed) >= SPEED_CHANGE_TICKS_PER_SECOND) {
                referenceSpeed = speed;
                steadySeconds = 0;
            } else {
                steadySeconds += dt;
            }
            if (steadySeconds < STEADY_SECONDS) return Math.max(0, Math.min(1, base));
        }
        settling = false;
        double nextIntegral = integral + INTEGRAL_GAIN * error * dt;
        double candidate = base + nextIntegral;
        // Stop accumulating error when the motor cannot apply any more correction.
        if ((candidate <= 1 || error < 0) && (candidate >= 0 || error > 0)) {
            integral = nextIntegral;
        }
        return Math.max(0, Math.min(1, base + integral));
    }
}
