package org.firstinspires.ftc.teamcode.vision;

import com.qualcomm.hardware.limelightvision.Limelight3A;
import org.firstinspires.ftc.robotcore.external.Telemetry;

/** Mirrors camera status to desktop telemetry while the OpMode reads simulated detections. */
public final class LimelightCameraPreview implements AutoCloseable {
    private final Limelight3A camera;
    private String trackingStatus = "";
    private boolean closed;

    private LimelightCameraPreview(Limelight3A camera) {
        this.camera = camera;
    }

    public static LimelightCameraPreview start(Limelight3A camera) {
        return new LimelightCameraPreview(camera);
    }

    public void setTrackingStatus(String text) {
        trackingStatus = text;
    }

    public void addTelemetry(Telemetry telemetry) {
        telemetry.addData("Preview status", camera.isRunning() && !closed
                ? "Simulated Limelight detections" : "Simulated Limelight idle");
        if (!closed && !trackingStatus.isEmpty()) {
            telemetry.addData("Preview tracking", trackingStatus);
        }
    }

    @Override
    public void close() {
        closed = true;
    }
}
