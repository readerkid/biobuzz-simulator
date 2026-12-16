package org.firstinspires.ftc.robotcore.external.navigation;

public class Pose2D {
    private final double xInches;
    private final double yInches;
    private final double headingRadians;

    public Pose2D(DistanceUnit distanceUnit, double x, double y, AngleUnit angleUnit, double heading) {
        xInches = distanceUnit.toInches(x);
        yInches = distanceUnit.toInches(y);
        headingRadians = angleUnit.toRadians(heading);
    }

    public double getX(DistanceUnit unit) {
        return unit.fromInches(xInches);
    }

    public double getY(DistanceUnit unit) {
        return unit.fromInches(yInches);
    }

    public double getHeading(AngleUnit unit) {
        return unit.fromRadians(headingRadians);
    }
}
