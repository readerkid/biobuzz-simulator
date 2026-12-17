package org.firstinspires.ftc.teamcode.opmode;

import com.bylazar.configurables.annotations.Configurable;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;
import org.firstinspires.ftc.teamcode.pedro.BlueAlliancePaths;

/** Flywheel speeds, including the fitted blue pollen model, come from PollenShotSpeed. */
@Configurable
@TeleOp(name = "Blue Pedro Turret TeleOp", group = "Competition")
public final class BluePedroTurretTeleOp extends AlliancePedroTurretTeleOp {
    public BluePedroTurretTeleOp() {
        super("Blue", new BlueAlliancePaths().start, 83, 83, 55);
    }
}
