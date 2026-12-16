package com.qualcomm.robotcore.hardware;

public interface DcMotorSimple {
    enum Direction {
        FORWARD(1), REVERSE(-1);

        final int sign;

        Direction(int sign) {
            this.sign = sign;
        }

        public Direction inverted() {
            return this == FORWARD ? REVERSE : FORWARD;
        }
    }

    void setDirection(Direction direction);

    Direction getDirection();

    void setPower(double power);

    double getPower();
}
