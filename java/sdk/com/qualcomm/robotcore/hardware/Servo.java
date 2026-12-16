package com.qualcomm.robotcore.hardware;

import com.qualcomm.robotcore.util.Range;

public class Servo {
    public enum Direction {
        FORWARD, REVERSE
    }

    private Direction direction = Direction.FORWARD;
    private double position;
    private double minPosition;
    private double maxPosition = 1;

    public void setDirection(Direction direction) {
        this.direction = direction;
    }

    public Direction getDirection() {
        return direction;
    }

    public void setPosition(double position) {
        this.position = Range.clip(position, 0, 1);
    }

    public double getPosition() {
        return position;
    }

    public void scaleRange(double min, double max) {
        min = Range.clip(min, 0, 1);
        max = Range.clip(max, 0, 1);
        if (min >= max) {
            throw new IllegalArgumentException("Servo range minimum must be less than its maximum");
        }
        minPosition = min;
        maxPosition = max;
    }

    public double physicalPosition() {
        double directionAdjusted = direction == Direction.REVERSE ? 1 - position : position;
        return Range.scale(directionAdjusted, 0, 1, minPosition, maxPosition);
    }
}
