package com.qualcomm.hardware.limelightvision;

import sim.Runtime;

public class Limelight3A {
    private final String name;
    private int pipeline;
    private int pollRate = 100;
    private boolean running;
    private double orientationYaw;
    private double nextPoll;
    private LLResult latest;

    public Limelight3A(String name) {
        this.name = name;
    }

    public void start() {
        running = true;
        nextPoll = Runtime.current().seconds();
    }

    public void stop() {
        running = false;
    }

    public void pause() {
        stop();
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isConnected() {
        return true;
    }

    public void setPollRateHz(int rateHz) {
        if (rateHz <= 0) {
            throw new IllegalArgumentException("Limelight poll rate must be positive");
        }
        pollRate = rateHz;
    }

    public boolean pipelineSwitch(int index) {
        if (index < 0 || index > 9) {
            return false;
        }
        if (pipeline != index) {
            pipeline = index;
            nextPoll = Runtime.current().seconds();
        }
        return true;
    }

    public LLStatus getStatus() {
        return new LLStatus(name, pipeline, running ? pollRate : 0, orientationYaw);
    }

    public boolean updateRobotOrientation(double yaw) {
        orientationYaw = yaw;
        return true;
    }

    public LLResult getLatestResult() {
        if (running) {
            Runtime runtime = Runtime.current();
            double now = runtime.seconds();
            if (now >= nextPoll) {
                latest = new LLResult(runtime.vision(pipeline), pipeline, now);
                nextPoll = now + 1.0 / pollRate;
            }
        }
        return latest;
    }
}
