package org.firstinspires.ftc.robotcore.external.navigation;

public enum CurrentUnit {
    AMPS(1), MILLIAMPS(0.001);

    private final double amps;

    CurrentUnit(double amps) {
        this.amps = amps;
    }

    public double convert(double current, CurrentUnit source) {
        return current * source.amps / amps;
    }
}
