package com.qualcomm.robotcore.hardware;

import com.qualcomm.robotcore.hardware.configuration.typecontainers.MotorConfigurationType;
import com.qualcomm.robotcore.util.Range;
import java.util.EnumMap;
import java.util.Map;
import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.CurrentUnit;

public final class SimDcMotor implements DcMotorEx {
    private static final double DEFAULT_TICKS_PER_SECOND = 2800;
    private static final double DEFAULT_TICKS_PER_REVOLUTION = 537.7;

    private final Map<RunMode, PIDFCoefficients> gains = new EnumMap<>(RunMode.class);
    private double ticksPerRevolution = DEFAULT_TICKS_PER_REVOLUTION;
    private Direction direction = Direction.FORWARD;
    private RunMode mode = RunMode.RUN_WITHOUT_ENCODER;
    private ZeroPowerBehavior zeroPowerBehavior = ZeroPowerBehavior.FLOAT;
    private double power;
    private Double velocityCommand;
    private double rawPosition;
    private double logicalVelocity;
    private double maxTicksPerSecond = DEFAULT_TICKS_PER_SECOND;
    private int rawTarget;
    private int targetTolerance = 5;
    private boolean enabled = true;

    @Override
    public void setDirection(Direction direction) {
        this.direction = direction;
    }

    @Override
    public Direction getDirection() {
        return direction;
    }

    @Override
    public void setPower(double power) {
        this.power = Range.clip(power, -1, 1);
        velocityCommand = null;
    }

    @Override
    public double getPower() {
        return power;
    }

    @Override
    public void setTargetPosition(int ticks) {
        rawTarget = ticks * direction.sign;
    }

    @Override
    public int getTargetPosition() {
        return rawTarget * direction.sign;
    }

    @Override
    public int getCurrentPosition() {
        return (int) Math.round(rawPosition * direction.sign);
    }

    @Override
    public boolean isBusy() {
        return mode == RunMode.RUN_TO_POSITION
                && Math.abs(rawTarget - rawPosition) > targetTolerance;
    }

    @Override
    public void setMode(RunMode mode) {
        this.mode = mode;
        if (mode == RunMode.STOP_AND_RESET_ENCODER) {
            rawPosition = 0;
            logicalVelocity = 0;
            setPower(0);
        }
    }

    @Override
    public RunMode getMode() {
        return mode;
    }

    @Override
    public void setZeroPowerBehavior(ZeroPowerBehavior behavior) {
        zeroPowerBehavior = behavior;
    }

    @Override
    public ZeroPowerBehavior getZeroPowerBehavior() {
        return zeroPowerBehavior;
    }

    @Override
    public void setMaxTicksPerSecond(double ticksPerSecond) {
        if (!Double.isFinite(ticksPerSecond) || ticksPerSecond <= 0) {
            throw new IllegalArgumentException("Motor speed must be finite and positive");
        }
        maxTicksPerSecond = ticksPerSecond;
    }

    /**
     * Apply a configured FTC motor type: encoder resolution and free speed.
     * Called by the simulator runtime when a motor is created for a role.
     */
    public void applyMotorConfiguration(double ticksPerRevolution, double maxTicksPerSecond) {
        if (!Double.isFinite(ticksPerRevolution) || ticksPerRevolution <= 0) {
            throw new IllegalArgumentException("Encoder ticks per revolution must be finite and positive");
        }
        if (!Double.isFinite(maxTicksPerSecond) || maxTicksPerSecond <= 0) {
            throw new IllegalArgumentException("Motor speed must be finite and positive");
        }
        this.ticksPerRevolution = ticksPerRevolution;
        this.maxTicksPerSecond = maxTicksPerSecond;
    }

    @Override
    public double commandedPower() {
        if (!enabled || mode == RunMode.STOP_AND_RESET_ENCODER) {
            return 0;
        }
        double demand = velocityCommand == null
                ? power : Range.clip(velocityCommand / maxTicksPerSecond, -1, 1);
        if (mode == RunMode.RUN_TO_POSITION) {
            return isBusy() ? Math.copySign(Math.abs(demand),
                    (rawTarget - rawPosition) * direction.sign) : 0;
        }
        return demand;
    }

    @Override
    public double effectivePower() {
        return commandedPower() * direction.sign;
    }

    @Override
    public void advance(double seconds) {
        double movement = effectivePower() * maxTicksPerSecond * seconds;
        if (mode == RunMode.RUN_TO_POSITION && Math.abs(movement) > Math.abs(rawTarget - rawPosition)) {
            movement = rawTarget - rawPosition;
        }
        rawPosition += movement;
        logicalVelocity = seconds > 0 ? movement / seconds * direction.sign : 0;
    }

    @Override
    public void setVelocity(double ticksPerSecond) {
        velocityCommand = ticksPerSecond;
        if (mode == RunMode.RUN_WITHOUT_ENCODER) {
            mode = RunMode.RUN_USING_ENCODER;
        }
    }

    @Override
    public void setVelocity(double angularRate, AngleUnit unit) {
        setVelocity(unit.getUnnormalized().toRadians(angularRate) * ticksPerRevolution / (2 * Math.PI));
    }

    @Override
    public double getVelocity() {
        return logicalVelocity;
    }

    @Override
    public double getVelocity(AngleUnit unit) {
        return unit.getUnnormalized().fromRadians(getVelocity() * (2 * Math.PI) / ticksPerRevolution);
    }

    @Override
    public void setTicksPerRevolution(double ticksPerRevolution) {
        if (!Double.isFinite(ticksPerRevolution) || ticksPerRevolution <= 0) {
            throw new IllegalArgumentException("Encoder ticks per revolution must be finite and positive");
        }
        this.ticksPerRevolution = ticksPerRevolution;
    }

    @Override
    public void setMotorEnable() {
        enabled = true;
    }

    @Override
    public void setMotorDisable() {
        enabled = false;
    }

    @Override
    public boolean isMotorEnabled() {
        return enabled;
    }

    @Override
    public void setTargetPositionTolerance(int tolerance) {
        targetTolerance = Math.max(0, tolerance);
    }

    @Override
    public int getTargetPositionTolerance() {
        return targetTolerance;
    }

    @Override
    public MotorConfigurationType getMotorType() {
        return new MotorConfigurationType(ticksPerRevolution, maxTicksPerSecond * 60 / ticksPerRevolution);
    }

    @Override
    public PIDFCoefficients getPIDFCoefficients(RunMode mode) {
        PIDFCoefficients coefficients = gains.get(mode);
        return coefficients == null ? new PIDFCoefficients(0, 0, 0, 0)
                : new PIDFCoefficients(coefficients);
    }

    @Override
    public void setPIDFCoefficients(RunMode mode, PIDFCoefficients coefficients) {
        gains.put(mode, new PIDFCoefficients(coefficients));
    }

    @Override
    public double getCurrent(CurrentUnit unit) {
        return unit.convert(Math.abs(commandedPower()) * 3, CurrentUnit.AMPS);
    }
}
