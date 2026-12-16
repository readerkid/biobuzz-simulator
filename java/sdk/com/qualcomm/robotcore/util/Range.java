package com.qualcomm.robotcore.util;

public final class Range {
    private Range() {
    }

    public static double clip(double number, double min, double max) {
        return Math.max(min, Math.min(max, number));
    }

    public static int clip(int number, int min, int max) {
        return Math.max(min, Math.min(max, number));
    }

    public static float clip(float number, float min, float max) {
        return Math.max(min, Math.min(max, number));
    }

    public static double scale(double number, double fromMin, double fromMax,
                               double toMin, double toMax) {
        return toMin + (number - fromMin) * (toMax - toMin) / (fromMax - fromMin);
    }
}
