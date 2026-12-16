package org.firstinspires.ftc.robotcore.external.navigation;

public class YawPitchRollAngles {
    private final double yaw, pitch, roll;
    private final long acquisitionTime;

    public YawPitchRollAngles(AngleUnit angleUnit, double yaw, double pitch, double roll,
                              long acquisitionTime) {
        this.yaw = angleUnit.toRadians(yaw);
        this.pitch = angleUnit.toRadians(pitch);
        this.roll = angleUnit.toRadians(roll);
        this.acquisitionTime = acquisitionTime;
    }

    public double getYaw(AngleUnit unit) {
        return unit.fromRadians(yaw);
    }

    public double getPitch(AngleUnit unit) {
        return unit.fromRadians(pitch);
    }

    public double getRoll(AngleUnit unit) {
        return unit.fromRadians(roll);
    }

    public long getAcquisitionTime() {
        return acquisitionTime;
    }
}
