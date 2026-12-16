package com.qualcomm.robotcore.hardware;

import com.qualcomm.hardware.rev.RevHubOrientationOnRobot;
import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.YawPitchRollAngles;
import sim.Runtime;

public class IMU {
    public static class Parameters {
        public RevHubOrientationOnRobot orientationOnRobot;

        public Parameters(RevHubOrientationOnRobot orientationOnRobot) {
            this.orientationOnRobot = orientationOnRobot;
        }
    }

    private double yawOffset;

    public boolean initialize(Parameters parameters) {
        return true;
    }

    public void resetYaw() {
        yawOffset = Runtime.current().yawRadians();
    }

    public YawPitchRollAngles getRobotYawPitchRollAngles() {
        Runtime runtime = Runtime.current();
        return new YawPitchRollAngles(AngleUnit.RADIANS, runtime.yawRadians() - yawOffset,
                0, 0, Math.round(runtime.seconds() * 1_000_000_000));
    }
}
