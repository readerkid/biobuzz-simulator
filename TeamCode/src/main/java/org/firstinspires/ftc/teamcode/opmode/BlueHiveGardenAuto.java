package org.firstinspires.ftc.teamcode.opmode;

import com.qualcomm.robotcore.eventloop.opmode.Autonomous;
import org.firstinspires.ftc.teamcode.pedro.AllianceAutonomousPaths;
import org.firstinspires.ftc.teamcode.pedro.BlueAlliancePaths;

/** Shoot preloads, collect the blue GARDEN, check the HIVE on pipeline 1, shoot again. */
@Autonomous(name = "Blue Hive Garden Auto", group = "Competition")
public final class BlueHiveGardenAuto extends HiveGardenAuto {
    @Override
    protected boolean isBlue() { return true; }

    // Same boundary as Blue Shoot Leave Park.
    @Override
    protected double minimumFieldX() { return BlueShootLeavePark.MINIMUM_FIELD_X; }

    @Override
    protected AllianceAutonomousPaths createPaths() { return new BlueAlliancePaths(); }
}
