package com.qualcomm.robotcore.hardware;

import com.qualcomm.robotcore.util.Range;

public class CRServo implements DcMotorSimple {
    private Direction direction = Direction.FORWARD;
    private double power;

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
    }

    @Override
    public double getPower() {
        return power;
    }

    public double effectivePower() {
        return power * direction.sign;
    }
}
