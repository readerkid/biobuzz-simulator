package org.firstinspires.ftc.teamcode.opmode;

import com.bylazar.configurables.annotations.Configurable;

import org.firstinspires.ftc.teamcode.RobotConfig;

/**
 * The team's flywheel speeds for POLLEN shots at a HIVE CELL, in one place. Every TeleOp and
 * autonomous gets its speed here, so a new calibration only needs changing in this file.
 *
 * <p>TeleOp, by distance from the robot center (Pedro pose) to the CELL, in inches:
 * <ul>
 * <li>POLLEN at the CELL at X 83, Y 83 (blue's starting-up CELL): linear fit to the six
 * selected Panels pollen settings at 26.9-49.9 inches.</li>
 * <li>Every other shot, and NECTAR: {@link TuningFlywheelControl#speedForDistance} less the
 * Pedro shooter reduction.</li>
 * </ul>
 * For NECTAR the TeleOps then add the driver trim and apply the nectar boost in
 * {@link TuningFlywheelControl#targetForMode} (1.25x).
 *
 * <p>Autonomous: its own hand-tuned value, {@link #AUTO_POLLEN_PERCENT}. Every autonomous shot
 * is from an alliance shooting pose about 37.2in from the CELL, where the TeleOp model asks for
 * 60.1%, but in AUTO that overshot badly (seen 12-16), while the team's Shoot Leave Park tuning
 * of 56% hit. Why AUTO and TeleOp differ at the same speed isn't known yet; until it is, AUTO
 * keeps its own number. Autos shoot only POLLEN, so the nectar boost never applies to them.
 */
@Configurable
public final class PollenShotSpeed {
    private PollenShotSpeed() { }

    static final double FIT_CELL_X = 83, FIT_CELL_Y = 83;
    static final double FIT_INTERCEPT_PERCENT = 52.992;
    static final double FIT_POINTS_PER_INCH = 0.19114;

    /**
     * Actual flywheel percent for every autonomous POLLEN shot: the Shoot Leave Park tuning
     * (59% set, less the 3% Pedro reduction). Trim it in Panels or with the D-pad in INIT.
     */
    public static double AUTO_POLLEN_PERCENT = 56;

    private static final double FULL = TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND;
    private static final double REDUCTION = FULL * RobotConfig.PEDRO_SHOOTER_REDUCTION_PERCENT / 100.0;

    /** The flywheel target itself, in ticks per second, as the TeleOps run it. */
    static double target(double cellX, double cellY, double distance, boolean nectar) {
        if (!nectar && Double.isFinite(distance) && cellX == FIT_CELL_X && cellY == FIT_CELL_Y) {
            double percent = FIT_INTERCEPT_PERCENT + FIT_POINTS_PER_INCH * distance;
            return FULL * Math.max(0, Math.min(100, percent)) / 100;
        }
        return TuningFlywheelControl.speedForDistance(distance) - REDUCTION;
    }

    /** The autonomous flywheel target itself, in ticks per second. */
    static double autoTarget() {
        return FULL * Math.max(0, Math.min(100, AUTO_POLLEN_PERCENT)) / 100;
    }

    /**
     * The autonomous target in the form AutoShooter takes: it subtracts the Pedro reduction
     * itself, so this adds it back and the flywheel ends up at {@link #autoTarget}.
     */
    static double forAutoShooter() {
        return autoTarget() + REDUCTION;
    }
}
