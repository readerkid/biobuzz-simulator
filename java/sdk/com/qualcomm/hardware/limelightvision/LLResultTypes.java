package com.qualcomm.hardware.limelightvision;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit;
import org.firstinspires.ftc.robotcore.external.navigation.Pose3D;
import org.firstinspires.ftc.robotcore.external.navigation.Position;
import org.firstinspires.ftc.robotcore.external.navigation.YawPitchRollAngles;

public final class LLResultTypes {
    private LLResultTypes() {
    }

    public static class FiducialResult {
        private final int id;
        private final double tx;
        private final double ty;
        private final double targetArea;
        private final double distanceInches;
        private final long acquisitionTime;

        FiducialResult(int id, double tx, double ty, double targetArea,
                double distanceInches, double timestamp) {
            this.id = id;
            this.tx = tx;
            this.ty = ty;
            this.targetArea = targetArea;
            this.distanceInches = distanceInches;
            acquisitionTime = Math.round(timestamp * 1_000_000_000);
        }

        public int getFiducialId() {
            return id;
        }

        public double getTargetXDegrees() {
            return tx;
        }

        public double getTargetYDegrees() {
            return ty;
        }

        public double getTargetArea() {
            return targetArea;
        }

        public Pose3D getTargetPoseCameraSpace() {
            // Camera space uses X right, Y down and Z through the lens.
            double range = DistanceUnit.METER.fromInches(distanceInches);
            double azimuth = Math.toRadians(tx);
            double elevation = Math.toRadians(ty);
            Position position = new Position(DistanceUnit.METER, range * Math.sin(azimuth),
                    -range * Math.tan(elevation), range * Math.cos(azimuth), acquisitionTime);
            return new Pose3D(position,
                    new YawPitchRollAngles(AngleUnit.DEGREES, 0, 0, 0, acquisitionTime));
        }
    }
}
