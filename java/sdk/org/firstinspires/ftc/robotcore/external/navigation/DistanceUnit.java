package org.firstinspires.ftc.robotcore.external.navigation;

public enum DistanceUnit {
    METER(1), CM(0.01), MM(0.001), INCH(0.0254);

    private final double meters;

    DistanceUnit(double meters) {
        this.meters = meters;
    }

    public double fromUnit(DistanceUnit unit, double distance) {
        return distance * unit.meters / meters;
    }

    public double fromMeters(double distance) {
        return fromUnit(METER, distance);
    }

    public double fromCm(double distance) {
        return fromUnit(CM, distance);
    }

    public double fromMm(double distance) {
        return fromUnit(MM, distance);
    }

    public double fromInches(double distance) {
        return fromUnit(INCH, distance);
    }

    public double toMeters(double distance) {
        return METER.fromUnit(this, distance);
    }

    public double toCm(double distance) {
        return CM.fromUnit(this, distance);
    }

    public double toMm(double distance) {
        return MM.fromUnit(this, distance);
    }

    public double toInches(double distance) {
        return INCH.fromUnit(this, distance);
    }
}
