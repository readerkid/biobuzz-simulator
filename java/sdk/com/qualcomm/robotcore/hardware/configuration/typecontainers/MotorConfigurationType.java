package com.qualcomm.robotcore.hardware.configuration.typecontainers;

public class MotorConfigurationType {
    private final double ticksPerRev;
    private final double maxRPM;

    public MotorConfigurationType(double ticksPerRev, double maxRPM) {
        this.ticksPerRev = ticksPerRev;
        this.maxRPM = maxRPM;
    }

    public double getTicksPerRev() {
        return ticksPerRev;
    }

    public double getMaxRPM() {
        return maxRPM;
    }
}
