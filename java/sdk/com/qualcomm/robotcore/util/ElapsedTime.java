package com.qualcomm.robotcore.util;

import sim.Runtime;

public class ElapsedTime {
    public enum Resolution {
        SECONDS, MILLISECONDS
    }

    private final Resolution resolution;
    private double origin;

    public ElapsedTime() {
        this(Resolution.SECONDS);
    }

    public ElapsedTime(Resolution resolution) {
        this.resolution = resolution;
        origin = Runtime.current().seconds();
    }

    public ElapsedTime(long startTime) {
        resolution = Resolution.SECONDS;
        origin = startTime / 1_000_000_000.0;
    }

    public void reset() {
        origin = Runtime.current().seconds();
    }

    public double seconds() {
        return Runtime.current().seconds() - origin;
    }

    public double milliseconds() {
        return seconds() * 1000;
    }

    public long nanoseconds() {
        return Math.round(seconds() * 1_000_000_000);
    }

    public double time() {
        return resolution == Resolution.SECONDS ? seconds() : milliseconds();
    }

    public double startTime() {
        return resolution == Resolution.SECONDS ? origin : origin * 1000;
    }
}
