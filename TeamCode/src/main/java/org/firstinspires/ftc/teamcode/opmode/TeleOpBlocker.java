package org.firstinspires.ftc.teamcode.opmode;

/** The driver can hold A through spin-up and recovery between balls. */
final class TeleOpBlocker {
    // Confirm recovery across multiple encoder readings before opening. Close immediately.
    static final double READY_SECONDS = 0.08;
    private double readySince = Double.NaN;

    boolean shouldOpen(boolean requested, double target, double actual, double now) {
        if (!Double.isFinite(now) || !TuningFlywheelControl.atSpeed(target, actual)) {
            readySince = Double.NaN;
            return false;
        }
        if (!Double.isFinite(readySince) || now < readySince) readySince = now;
        return requested && now >= readySince + READY_SECONDS;
    }
}
