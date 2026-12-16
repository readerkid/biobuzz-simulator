package com.qualcomm.robotcore.hardware;

import com.qualcomm.robotcore.hardware.configuration.typecontainers.MotorConfigurationType;

public interface DcMotor extends DcMotorSimple {
    public enum RunMode {
        RUN_WITHOUT_ENCODER,
        RUN_USING_ENCODER,
        RUN_TO_POSITION,
        STOP_AND_RESET_ENCODER
    }

    public enum ZeroPowerBehavior {
        UNKNOWN, BRAKE, FLOAT
    }

    void setTargetPosition(int ticks);

    int getTargetPosition();

    int getCurrentPosition();

    boolean isBusy();

    void setMode(RunMode mode);

    RunMode getMode();

    void setZeroPowerBehavior(ZeroPowerBehavior behavior);

    ZeroPowerBehavior getZeroPowerBehavior();

    MotorConfigurationType getMotorType();

    void setMaxTicksPerSecond(double ticksPerSecond);

    double commandedPower();

    double effectivePower();

    void advance(double seconds);
}
