package com.qualcomm.robotcore.eventloop.opmode;

import sim.Runtime;

public abstract class LinearOpMode extends OpMode {
    private static final long STEP_MILLIS = 20;
    private boolean started;

    public abstract void runOpMode() throws InterruptedException;

    public void waitForStart() {
        if (!isStopRequested() && !started) {
            start();
        }
    }

    public final boolean opModeIsActive() {
        if (!started || isStopRequested()) {
            return false;
        }
        idle();
        return !isStopRequested();
    }

    public final boolean opModeInInit() {
        // A simulator run supplies the start signal without waiting for input.
        return false;
    }

    public final boolean isStarted() {
        return started;
    }

    public final void idle() {
        sleep(STEP_MILLIS);
    }

    public final void sleep(long milliseconds) {
        while (milliseconds > 0 && !isStopRequested()) {
            long step = Math.min(milliseconds, STEP_MILLIS);
            Runtime.current().step(step / 1000.0);
            milliseconds -= step;
        }
    }

    @Override
    public final void init() {
    }

    @Override
    public final void start() {
        super.start();
        started = true;
    }

    @Override
    public final void loop() {
    }
}
