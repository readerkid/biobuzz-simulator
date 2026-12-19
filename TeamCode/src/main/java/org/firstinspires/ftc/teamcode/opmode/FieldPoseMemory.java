package org.firstinspires.ftc.teamcode.opmode;

import com.pedropathing.localization.Localizer;
import com.pedropathing.math.Pose;
import com.qualcomm.hardware.gobilda.GoBildaPinpointDriver;
import com.qualcomm.robotcore.hardware.HardwareMap;

import org.firstinspires.ftc.teamcode.RobotConfig;

import java.util.function.BooleanSupplier;

/** Last valid field coordinates from a running Pedro OpMode, separate for each alliance. */
final class FieldPoseMemory {
    enum Source {
        AUTOMATIC, LIVE_PINPOINT, SAVED, AUTO_START;

        // Resolve again at START so physical motion during INIT isn't lost.
        Source resolve(Pose live, Pose saved) {
            if (this != AUTOMATIC) return this;
            return !valid(live) && valid(saved) ? SAVED : LIVE_PINPOINT;
        }
    }

    interface Store {
        Pose load(boolean blue);
        void save(boolean blue, Pose pose);
    }

    // The Robot Controller supplies persistent storage at launch. Desktop simulations run in memory.
    static volatile Store store = new Store() {
        private final Pose[] poses = new Pose[2];
        public Pose load(boolean blue) { return poses[blue ? 0 : 1]; }
        public void save(boolean blue, Pose pose) { poses[blue ? 0 : 1] = pose; }
    };

    private final boolean blue;
    private final BooleanSupplier ready;
    private Localizer autoLocalizer;
    private Pose latest;
    private long lastSave;

    FieldPoseMemory(HardwareMap hardwareMap, boolean blue) {
        this.blue = blue;
        GoBildaPinpointDriver pinpoint = hardwareMap.get(GoBildaPinpointDriver.class, RobotConfig.PINPOINT);
        ready = () -> pinpoint.getDeviceStatus() == GoBildaPinpointDriver.DeviceStatus.READY;
    }

    FieldPoseMemory(boolean blue, BooleanSupplier ready) {
        this.blue = blue;
        this.ready = ready;
    }

    static boolean valid(Pose pose) {
        // A reset Pinpoint can drift a fraction of an inch away from (0, 0).
        return pose != null && Double.isFinite(pose.heading())
                && pose.x() >= 4 && pose.x() <= 140 && pose.y() >= 4 && pose.y() <= 140;
    }

    Pose saved() {
        Pose pose = store.load(blue);
        return valid(pose) ? pose : null;
    }

    // Seed Pinpoint and the backup together, even if STOP comes before the first loop.
    void startAuto(Localizer localizer, Pose start) {
        localizer.setPose(start);
        autoLocalizer = localizer;
        record(start);
    }

    // Called after stopping the drivetrain. Updating only the localizer cannot restart a path.
    void finishAuto() {
        if (autoLocalizer == null) return; // Cancelled during INIT.
        try {
            autoLocalizer.update();
            Pose measured = autoLocalizer.pose();
            if (ready.getAsBoolean() && valid(measured)) latest = measured;
        } finally {
            save();
        }
    }

    // Never checkpoint during INIT. Periodic checkpoints cover unexpected power loss.
    void record(Pose pose) {
        if (!ready.getAsBoolean() || !valid(pose)) return;
        long now = System.nanoTime();
        boolean first = latest == null;
        latest = pose;
        if (first || now - lastSave >= 1_000_000_000L) {
            save();
            lastSave = now;
        }
    }

    void save() {
        if (latest != null) store.save(blue, latest);
    }
}
