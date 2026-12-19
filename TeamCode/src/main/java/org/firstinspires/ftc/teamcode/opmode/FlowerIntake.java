package org.firstinspires.ftc.teamcode.opmode;

import com.qualcomm.robotcore.hardware.HardwareMap;
import com.qualcomm.robotcore.hardware.Servo;
import com.qualcomm.robotcore.hardware.ServoImplEx;
import com.qualcomm.robotcore.util.ElapsedTime;

import org.firstinspires.ftc.teamcode.RobotConfig;

/** Both Auto and TeleOp acquire the flower arm at the middle of its travel. */
final class FlowerIntake {
    static final double MIDPOINT_SECONDS = 0.30;
    private static final double MIDPOINT =
            (RobotConfig.FLOWER_INTAKE_DOWN + RobotConfig.FLOWER_INTAKE_UP) / 2;

    // One physical arm across both alliances. Remember the requested endpoint, even if
    // STOP interrupts the midpoint move. The SDK cannot measure the arm while unpowered.
    interface Store {
        boolean flowerUp();
        void saveFlowerUp(boolean up);
    }

    // The Robot Controller replaces this in-memory store at launch.
    static volatile Store store = new Store() {
        private boolean up = true;
        public boolean flowerUp() { return up; }
        public void saveFlowerUp(boolean up) { this.up = up; }
    };

    private final Servo servo;
    private final ElapsedTime timer = new ElapsedTime();
    private final boolean routeTogglesThroughMiddle;
    private boolean movingToMiddle;
    private boolean up;
    private double commandedPosition = Double.NaN;

    static FlowerIntake raiseIfPresent(HardwareMap hardwareMap) {
        return new FlowerIntake(hardwareMap.tryGet(Servo.class, RobotConfig.FLOWER_INTAKE_SERVO));
    }

    FlowerIntake(Servo servo) {
        this(servo, false);
    }

    static FlowerIntake startTeleOp(Servo servo) {
        return new FlowerIntake(servo, true);
    }

    private FlowerIntake(Servo servo, boolean teleOp) {
        this.servo = servo;
        routeTogglesThroughMiddle = teleOp;
        up = !teleOp || store.flowerUp();
        if (servo == null) return;
        if (!teleOp) store.saveFlowerUp(true);
        // The arm can sag while unpowered. Its last command cannot tell us how far.
        // Use the same first target that raises the arm successfully in autonomous.
        moveToMiddle();
        if (servo instanceof ServoImplEx) ((ServoImplEx) servo).setPwmEnable();
    }

    private void moveToMiddle() {
        command(MIDPOINT);
        movingToMiddle = true;
        timer.reset();
    }

    void update() {
        if (movingToMiddle) advance(timer.seconds());
    }

    void advance(double elapsedSinceCommand) {
        if (!movingToMiddle || elapsedSinceCommand < MIDPOINT_SECONDS) return;
        movingToMiddle = false;
        commandEndpoint();
    }

    void setUp(boolean requestedUp) {
        if (requestedUp == up) return;
        up = requestedUp;
        if (servo == null) return;
        store.saveFlowerUp(up);
        // An early trigger press changes the destination of the pending move.
        if (movingToMiddle) return;
        if (routeTogglesThroughMiddle) moveToMiddle();
        else commandEndpoint(); // Preserve autonomous's fast contact wiggle.
    }

    boolean moving() { return movingToMiddle; }
    boolean targetUp() { return up; }
    double commandedPosition() { return commandedPosition; }

    private void commandEndpoint() {
        command(up ? RobotConfig.FLOWER_INTAKE_UP : RobotConfig.FLOWER_INTAKE_DOWN);
    }

    private void command(double position) {
        servo.setPosition(position);
        commandedPosition = position;
    }
}
