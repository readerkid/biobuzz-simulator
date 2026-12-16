package org.firstinspires.ftc.robotcore.external.navigation;

public enum AngleUnit {
    DEGREES(180), RADIANS(Math.PI);

    private final double halfTurn;

    AngleUnit(double halfTurn) {
        this.halfTurn = halfTurn;
    }

    public double normalize(double angle) {
        double fullTurn = 2 * halfTurn;
        double wrapped = angle % fullTurn;
        if (wrapped >= halfTurn) {
            return wrapped - fullTurn;
        }
        if (wrapped < -halfTurn) {
            return wrapped + fullTurn;
        }
        return wrapped;
    }

    public double fromUnit(AngleUnit unit, double angle) {
        return normalize(angle * halfTurn / unit.halfTurn);
    }

    public double fromDegrees(double angle) {
        return fromUnit(DEGREES, angle);
    }

    public double fromRadians(double angle) {
        return fromUnit(RADIANS, angle);
    }

    public double toDegrees(double angle) {
        return DEGREES.fromUnit(this, angle);
    }

    public double toRadians(double angle) {
        return RADIANS.fromUnit(this, angle);
    }

    public static double normalizeDegrees(double angle) {
        return DEGREES.normalize(angle);
    }

    public static double normalizeRadians(double angle) {
        return RADIANS.normalize(angle);
    }

    public UnnormalizedAngleUnit getUnnormalized() {
        return this == DEGREES ? UnnormalizedAngleUnit.DEGREES : UnnormalizedAngleUnit.RADIANS;
    }
}
