package org.firstinspires.ftc.robotcore.external.navigation;

public class Position {
    public DistanceUnit unit;
    public double x, y, z;
    public long acquisitionTime;

    public Position() {
        this(DistanceUnit.METER, 0, 0, 0, 0);
    }

    public Position(DistanceUnit unit, double x, double y, double z, long acquisitionTime) {
        this.unit = unit;
        this.x = x;
        this.y = y;
        this.z = z;
        this.acquisitionTime = acquisitionTime;
    }

    public Position toUnit(DistanceUnit targetUnit) {
        return new Position(targetUnit, targetUnit.fromUnit(unit, x), targetUnit.fromUnit(unit, y),
                targetUnit.fromUnit(unit, z), acquisitionTime);
    }
}
