package com.qualcomm.robotcore.eventloop.opmode;

import com.qualcomm.robotcore.hardware.Gamepad;
import com.qualcomm.robotcore.hardware.HardwareMap;
import org.firstinspires.ftc.robotcore.external.Telemetry;
import sim.Runtime;

public abstract class OpMode {
    public HardwareMap hardwareMap = new HardwareMap();
    public Telemetry telemetry = new Telemetry();
    public Gamepad gamepad1 = new Gamepad();
    public Gamepad gamepad2 = new Gamepad();
    private double runtimeOrigin;
    private boolean stopRequested;

    public abstract void init();

    public void init_loop() {
    }

    public void start() {
        resetRuntime();
    }

    public abstract void loop();

    public void stop() {
    }

    public double getRuntime() {
        return Runtime.current().seconds() - runtimeOrigin;
    }

    public void resetRuntime() {
        runtimeOrigin = Runtime.current().seconds();
    }

    public final void requestOpModeStop() {
        stopRequested = true;
    }

    public final boolean isStopRequested() {
        return stopRequested || !Runtime.current().active() || Thread.currentThread().isInterrupted();
    }
}
