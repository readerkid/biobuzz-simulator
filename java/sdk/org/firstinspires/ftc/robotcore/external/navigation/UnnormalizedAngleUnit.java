package org.firstinspires.ftc.robotcore.external.navigation;

public enum UnnormalizedAngleUnit {
    DEGREES, RADIANS;

    public double toRadians(double angle) {
        return this == RADIANS ? angle : Math.toRadians(angle);
    }

    public double fromRadians(double angle) {
        return this == RADIANS ? angle : Math.toDegrees(angle);
    }

    public double toDegrees(double angle) {
        return this == DEGREES ? angle : Math.toDegrees(angle);
    }

    public double fromDegrees(double angle) {
        return this == DEGREES ? angle : Math.toRadians(angle);
    }
}
