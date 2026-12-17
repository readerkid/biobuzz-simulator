package org.firstinspires.ftc.teamcode.opmode;

import com.bylazar.configurables.annotations.Configurable;
import com.qualcomm.robotcore.hardware.HardwareMap;
import com.qualcomm.robotcore.hardware.Servo;
import org.firstinspires.ftc.teamcode.RobotConfig;

/** Selects the shooter opening without commanding the servo during INIT. */
@Configurable
public final class ShooterSize {
    public static volatile double POLLEN_POSITION = 0.38;
    public static volatile double NECTAR_POSITION = 0.68;
    private static final double DEFAULT_BLOCKER_OPEN = 0.0;
    private static final double DEFAULT_BLOCKER_POLLEN = 0.50;
    private static final double DEFAULT_BLOCKER_NECTAR = 0.50;
    public static volatile double BLOCKER_OPEN_POSITION = DEFAULT_BLOCKER_OPEN;
    public static volatile double BLOCKER_POLLEN_CLOSED_POSITION = DEFAULT_BLOCKER_POLLEN;
    public static volatile double BLOCKER_NECTAR_CLOSED_POSITION = DEFAULT_BLOCKER_NECTAR;

    private final Servo servo;

    public ShooterSize(HardwareMap hardwareMap) {
        servo = hardwareMap.tryGet(Servo.class, RobotConfig.SHOOTER_SIZE_SERVO);
    }

    public boolean connected() {
        return servo != null;
    }

    static double blockerOpenPosition() {
        return validPositionOrDefault(BLOCKER_OPEN_POSITION, DEFAULT_BLOCKER_OPEN);
    }

    static double blockerBlockedPosition(boolean nectar) {
        return nectar
                ? validPositionOrDefault(BLOCKER_NECTAR_CLOSED_POSITION, DEFAULT_BLOCKER_NECTAR)
                : validPositionOrDefault(BLOCKER_POLLEN_CLOSED_POSITION, DEFAULT_BLOCKER_POLLEN);
    }

    private static double validPositionOrDefault(double position, double fallback) {
        return position >= 0 && position <= 1 ? position : fallback;
    }

    /** Called after START by the existing pollen/nectar toggle. */
    public void set(boolean nectar) {
        double position = nectar ? NECTAR_POSITION : POLLEN_POSITION;
        if (servo != null && Double.isFinite(position) && position >= 0 && position <= 1) {
            servo.setPosition(position);
        }
    }
}
