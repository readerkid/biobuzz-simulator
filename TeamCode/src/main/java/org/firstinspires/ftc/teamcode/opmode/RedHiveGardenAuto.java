package org.firstinspires.ftc.teamcode.opmode;

import com.qualcomm.robotcore.eventloop.opmode.Autonomous;
import org.firstinspires.ftc.teamcode.pedro.AllianceAutonomousPaths;
import org.firstinspires.ftc.teamcode.pedro.RedAlliancePaths;

/** Shoot preloads, collect the red GARDEN, check the HIVE on pipeline 1, shoot again. */
@Autonomous(name = "Red Hive Garden Auto", group = "Competition")
public final class RedHiveGardenAuto extends HiveGardenAuto {
    @Override
    protected boolean isBlue() { return false; }

    @Override
    protected AllianceAutonomousPaths createPaths() { return new RedAlliancePaths(); }
}
