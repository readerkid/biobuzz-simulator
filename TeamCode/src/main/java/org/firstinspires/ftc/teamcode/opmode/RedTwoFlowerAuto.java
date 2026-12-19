package org.firstinspires.ftc.teamcode.opmode;

import com.qualcomm.robotcore.eventloop.opmode.Autonomous;

@Autonomous(name = "Red Two Flower Auto", group = "Competition")
public final class RedTwoFlowerAuto extends TwoFlowerAuto {
    @Override protected boolean isBlue() { return false; }
}
