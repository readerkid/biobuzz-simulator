package com.qualcomm.robotcore.hardware;

import sim.Runtime;

public class ColorSensor {
    private static final int[] NO_PIECE = {0, 0, 0};
    private static final int[] POLLEN = {120, 110, 20};
    private static final int[] RED_NECTAR = {130, 25, 15};
    private static final int[] BLUE_NECTAR = {15, 25, 130};

    private boolean ledEnabled;

    public void enableLed(boolean enable) {
        ledEnabled = enable;
    }

    public int red() {
        return channels()[0];
    }

    public int green() {
        return channels()[1];
    }

    public int blue() {
        return channels()[2];
    }

    private int[] channels() {
        if (!ledEnabled) {
            return NO_PIECE;
        }
        return switch (Runtime.current().intakeColor()) {
            case 0 -> POLLEN;
            case 1 -> RED_NECTAR;
            case 2 -> BLUE_NECTAR;
            default -> NO_PIECE;
        };
    }
}
