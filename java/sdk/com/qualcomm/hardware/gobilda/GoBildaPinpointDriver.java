package com.qualcomm.hardware.gobilda;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit;
import org.firstinspires.ftc.robotcore.external.navigation.Pose2D;
import org.firstinspires.ftc.robotcore.external.navigation.UnnormalizedAngleUnit;
import sim.Runtime;

public class GoBildaPinpointDriver {
    public enum EncoderDirection {
        FORWARD, REVERSED
    }

    public enum GoBildaOdometryPods {
        goBILDA_SWINGARM_POD, goBILDA_4_BAR_POD
    }

    public enum DeviceStatus {
        NOT_READY, READY, CALIBRATING, FAULT_NO_PODS_DETECTED,
        FAULT_X_POD_NOT_DETECTED, FAULT_Y_POD_NOT_DETECTED,
        FAULT_IMU_RUNAWAY, FAULT_BAD_READ
    }

    public DeviceStatus getDeviceStatus() {
        return DeviceStatus.READY;
    }

    private double worldOriginX, worldOriginY;
    private double reportedOriginX, reportedOriginY;
    private double headingOffset;
    private double x, y, heading;
    private double vx, vy, omega;

    // Runtime supplies field odometry directly, so pod geometry does not alter its measurements.
    public void setOffsets(double xOffset, double yOffset, DistanceUnit unit) {
    }

    public void setEncoderResolution(double ticksPerUnit, DistanceUnit unit) {
    }

    public void setEncoderResolution(GoBildaOdometryPods pods) {
    }

    public void setEncoderDirections(EncoderDirection xDirection, EncoderDirection yDirection) {
    }

    public void resetPosAndIMU() {
        // Reset odometry to zero at the current field pose without a start-pose warning.
        // A later setPosition(startPose) performs the mismatch check.
        Runtime runtime = Runtime.current();
        double[] world = runtime.pose();
        worldOriginX = world[0];
        worldOriginY = world[1];
        reportedOriginX = 0;
        reportedOriginY = 0;
        headingOffset = -world[2];
        update();
    }

    public void recalibrateIMU() {
        update();
    }

    public void setPosition(Pose2D position) {
        Runtime runtime = Runtime.current();
        double[] world = runtime.pose();
        runtime.recordPinpointPosition(position.getX(DistanceUnit.INCH),
                position.getY(DistanceUnit.INCH), position.getHeading(AngleUnit.RADIANS));
        worldOriginX = world[0];
        worldOriginY = world[1];
        reportedOriginX = position.getX(DistanceUnit.INCH);
        reportedOriginY = position.getY(DistanceUnit.INCH);
        headingOffset = position.getHeading(AngleUnit.RADIANS) - world[2];
        update();
    }

    public void update() {
        Runtime runtime = Runtime.current();
        double[] world = runtime.pose();
        double[] velocity = runtime.velocity();
        double cosine = Math.cos(headingOffset);
        double sine = Math.sin(headingOffset);
        double dx = world[0] - worldOriginX;
        double dy = world[1] - worldOriginY;
        x = reportedOriginX + cosine * dx - sine * dy;
        y = reportedOriginY + sine * dx + cosine * dy;
        heading = world[2] + headingOffset;
        vx = cosine * velocity[0] - sine * velocity[1];
        vy = sine * velocity[0] + cosine * velocity[1];
        omega = velocity[2];
    }

    public double getPosX(DistanceUnit unit) {
        return unit.fromInches(x);
    }

    public double getPosY(DistanceUnit unit) {
        return unit.fromInches(y);
    }

    public double getHeading(AngleUnit unit) {
        return unit.fromRadians(heading);
    }

    public double getVelX(DistanceUnit unit) {
        return unit.fromInches(vx);
    }

    public double getVelY(DistanceUnit unit) {
        return unit.fromInches(vy);
    }

    public double getHeadingVelocity(UnnormalizedAngleUnit unit) {
        return unit.fromRadians(omega);
    }

    public Pose2D getPosition() {
        return new Pose2D(DistanceUnit.INCH, x, y, AngleUnit.RADIANS, heading);
    }
}
