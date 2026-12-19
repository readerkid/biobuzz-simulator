package org.firstinspires.ftc.teamcode.opmode;

import com.qualcomm.robotcore.eventloop.opmode.Autonomous;

@Autonomous(name = "Blue Two Flower Auto", group = "Competition")
public final class BlueTwoFlowerAuto extends TwoFlowerAuto {
    @Override protected boolean isBlue() { return true; }
}
