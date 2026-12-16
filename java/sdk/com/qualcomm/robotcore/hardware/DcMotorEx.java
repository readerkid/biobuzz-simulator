package com.qualcomm.robotcore.hardware;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.CurrentUnit;

public interface DcMotorEx extends DcMotor {
    void setVelocity(double ticksPerSecond);

    void setVelocity(double angularRate, AngleUnit unit);

    double getVelocity();

    double getVelocity(AngleUnit unit);

    void setTicksPerRevolution(double ticksPerRevolution);

    void setMotorEnable();

    void setMotorDisable();

    boolean isMotorEnabled();

    void setTargetPositionTolerance(int tolerance);

    int getTargetPositionTolerance();

    PIDFCoefficients getPIDFCoefficients(RunMode mode);

    void setPIDFCoefficients(RunMode mode, PIDFCoefficients coefficients);

    default void setVelocityPIDFCoefficients(double p, double i, double d, double f) {
        setPIDFCoefficients(RunMode.RUN_USING_ENCODER, new PIDFCoefficients(p, i, d, f));
    }

    double getCurrent(CurrentUnit unit);
}
