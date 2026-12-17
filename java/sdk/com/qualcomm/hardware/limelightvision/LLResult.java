package com.qualcomm.hardware.limelightvision;

import java.util.Collections;
import java.util.List;
import org.firstinspires.ftc.robotcore.external.navigation.Pose3D;
import sim.Runtime;

public class LLResult {
    private final double tx;
    private final double ty;
    private final double ta;
    private final boolean valid;
    private final int pipeline;
    private final double timestamp;
    private final List<LLResultTypes.FiducialResult> fiducials;

    LLResult(double[] vision, int pipeline, double timestamp) {
        valid = vision != null;
        tx = valid ? vision[0] : 0;
        ty = valid ? vision[1] : 0;
        ta = valid ? vision[4] : 0;
        this.pipeline = pipeline;
        this.timestamp = timestamp;
        fiducials = valid && vision[3] >= 0
                ? Collections.singletonList(new LLResultTypes.FiducialResult(
                        (int) vision[3], tx, ty, ta, vision[2], timestamp))
                : Collections.emptyList();
    }

    public boolean isValid() {
        return valid;
    }

    public double getTx() {
        return tx;
    }

    public double getTy() {
        return ty;
    }

    public double getTa() {
        return ta;
    }

    public double getTxNC() {
        return tx;
    }

    public double getTyNC() {
        return ty;
    }

    public int getPipelineIndex() {
        return pipeline;
    }

    public long getStaleness() {
        return Math.round((Runtime.current().seconds() - timestamp) * 1000);
    }

    public double getTimestamp() {
        return timestamp;
    }

    public double getCaptureLatency() {
        return 0;
    }

    public double getTargetingLatency() {
        return 0;
    }

    public double getParseLatency() {
        return 0;
    }

    public Pose3D getBotpose() {
        // Angular detections alone do not supply the robot's field pose.
        return null;
    }

    public Pose3D getBotpose_MT2() {
        return getBotpose();
    }

    public List<LLResultTypes.FiducialResult> getFiducialResults() {
        return fiducials;
    }
}
