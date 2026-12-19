package org.firstinspires.ftc.teamcode;

/** Hardware names and robot-specific measurements. */
public final class RobotConfig {
    public static final String FRONT_LEFT_MOTOR = "frontLeftMotor";
    public static final String BACK_LEFT_MOTOR = "backLeftMotor";
    public static final String FRONT_RIGHT_MOTOR = "frontRightMotor";
    public static final String BACK_RIGHT_MOTOR = "backRightMotor";
    public static final String INTAKE_MOTOR = "intake";
    // Flower intake arm. These values were not in the uploaded OpMode files;
    // the simulator does not model the arm position, so any valid servo travel works here.
    public static final String FLOWER_INTAKE_SERVO = "flowerIntake";
    public static final double FLOWER_INTAKE_UP = 0.75;
    public static final double FLOWER_INTAKE_DOWN = 0.25;
    public static final String SHOOTER_MOTOR = "shooter";
    public static final int PEDRO_SHOOTER_REDUCTION_PERCENT = 3;
    public static final String TURRET_MOTOR = "turret";
    // Device type is being confirmed; the intake autonomous does not map the hood.
    public static final String HOOD = "hood";
    public static final String TRANSFER_COLOR_SENSOR = "transferColor";
    public static final String BLOCKER_SERVO = "blocker";
    public static final String SHOOTER_SIZE_SERVO = "shooterSize";
    public static final String IMU = "imu";
    public static final String PINPOINT = "pinpoint";
    public static final String LIMELIGHT = "limelight";
    public static final String LIMELIGHT_IP = "172.29.0.1";
    public static final int POLLEN_PIPELINE_INDEX = 0;
    public static final double ROBOT_LENGTH_INCHES = 18.0;
    public static final double ROBOT_WIDTH_INCHES = 18.0;

    // X pod: positive is left of the tracking point.
    public static final double PINPOINT_X_OFFSET_INCHES = -0.752;
    // Y pod: positive is forward of the tracking point. Calibrated as -1.769 while the
    // strafe pod's direction was reversed; flipped along with it. Re-run Pod Offset
    // Calibration to confirm.
    public static final double PINPOINT_Y_OFFSET_INCHES = 1.769;

    private RobotConfig() {
    }
}
