package com.qualcomm.hardware.limelightvision;

public class LLStatus {
    private final String name;
    private final int pipeline;
    private final double fps;
    private final double finalYaw;

    LLStatus(String name, int pipeline, double fps, double finalYaw) {
        this.name = name;
        this.pipeline = pipeline;
        this.fps = fps;
        this.finalYaw = finalYaw;
    }

    public String getName() {
        return name;
    }

    public int getPipelineIndex() {
        return pipeline;
    }

    public String getPipelineType() {
        return "AprilTag";
    }

    public double getFps() {
        return fps;
    }

    public double getFinalYaw() {
        return finalYaw;
    }
}
