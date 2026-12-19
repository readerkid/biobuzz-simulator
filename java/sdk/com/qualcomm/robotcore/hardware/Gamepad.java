package com.qualcomm.robotcore.hardware;

public class Gamepad {
    public float left_stick_x, left_stick_y, right_stick_x, right_stick_y;
    public float left_trigger, right_trigger;
    public boolean a, b, x, y;
    public boolean circle, cross, square, triangle;
    public boolean dpad_up, dpad_down, dpad_left, dpad_right;
    public boolean left_bumper, right_bumper, left_stick_button, right_stick_button;
    public boolean start, back, guide, options, share, ps, touchpad;

    public void copy(Gamepad other) {
        if (other == null) return;
        left_stick_x = other.left_stick_x;
        left_stick_y = other.left_stick_y;
        right_stick_x = other.right_stick_x;
        right_stick_y = other.right_stick_y;
        left_trigger = other.left_trigger;
        right_trigger = other.right_trigger;
        a = other.a;
        b = other.b;
        x = other.x;
        y = other.y;
        circle = other.circle;
        cross = other.cross;
        square = other.square;
        triangle = other.triangle;
        dpad_up = other.dpad_up;
        dpad_down = other.dpad_down;
        dpad_left = other.dpad_left;
        dpad_right = other.dpad_right;
        left_bumper = other.left_bumper;
        right_bumper = other.right_bumper;
        left_stick_button = other.left_stick_button;
        right_stick_button = other.right_stick_button;
        start = other.start;
        back = other.back;
        guide = other.guide;
        options = other.options;
        share = other.share;
        ps = other.ps;
        touchpad = other.touchpad;
    }
}
