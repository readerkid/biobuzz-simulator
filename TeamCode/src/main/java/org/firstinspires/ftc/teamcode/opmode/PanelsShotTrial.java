package org.firstinspires.ftc.teamcode.opmode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One immutable shooting setup and its four manually observed results. */
final class PanelsShotTrial {
    static final int CAPACITY = 4;
    enum Result { HIT, MISS, HIGH, LOW, NOT_FIRED }

    final int id;
    final String projectile;
    final double speedPercent;
    final double targetSpeed;
    final double hiveX, hiveY, x, y, heading, distance, entrySpeed, voltage, startSeconds;
    final boolean trackingAtStart;
    final List<Result> results = new ArrayList<>();
    boolean recording = true;
    double duration, minSpeed, speedSum, movement, headingChange, aimError;
    int samples;
    boolean trackingLost;

    PanelsShotTrial(int id, String projectile, double speedPercent, double targetSpeed,
                    double hiveX, double hiveY, double x, double y, double heading,
                    double actualSpeed, double voltage, double seconds, boolean tracking) {
        this.id = id;
        this.projectile = projectile;
        this.speedPercent = speedPercent;
        this.targetSpeed = targetSpeed;
        this.hiveX = hiveX;
        this.hiveY = hiveY;
        this.x = x;
        this.y = y;
        this.heading = heading;
        distance = Math.hypot(hiveX - x, hiveY - y);
        entrySpeed = actualSpeed;
        this.voltage = voltage;
        startSeconds = seconds;
        trackingAtStart = tracking;
        minSpeed = Double.POSITIVE_INFINITY;
    }

    void sample(double currentX, double currentY, double currentHeading, double actualSpeed,
                double targetAngle, double actualAngle, double seconds) {
        if (!recording) return;
        if (Double.isFinite(actualSpeed)) {
            minSpeed = Math.min(minSpeed, Math.abs(actualSpeed));
            speedSum += Math.abs(actualSpeed);
            samples++;
        }
        movement = Math.max(movement, Math.hypot(currentX - x, currentY - y));
        headingChange = Math.max(headingChange,
                Math.abs(Math.IEEEremainder(currentHeading - heading, 360)));
        if (Double.isFinite(targetAngle) && Double.isFinite(actualAngle)) {
            aimError = Math.max(aimError, Math.abs(targetAngle - actualAngle));
        } else {
            trackingLost = true;
        }
        duration = Math.max(0, seconds - startSeconds);
    }

    void finish(double seconds) {
        duration = Math.max(0, seconds - startSeconds);
        recording = false;
    }

    void score(Result result) {
        if (!recording && results.size() < CAPACITY) results.add(result);
    }

    void undo() {
        if (!recording && !results.isEmpty()) results.remove(results.size() - 1);
    }

    int count(Result result) {
        int count = 0;
        for (Result saved : results) if (saved == result) count++;
        return count;
    }

    boolean complete() { return !recording && results.size() == CAPACITY; }

    double averageSpeed() { return samples == 0 ? Double.NaN : speedSum / samples; }

    String csv() {
        StringBuilder row = new StringBuilder(String.format(Locale.US,
                "%d,%s,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%d,%b,%b,%b",
                id, projectile, hiveX, hiveY, x, y, heading, distance, speedPercent, targetSpeed,
                entrySpeed, samples == 0 ? Double.NaN : minSpeed, averageSpeed(), voltage,
                duration, movement, headingChange, aimError, samples,
                trackingAtStart, trackingLost, complete()));
        for (int i = 0; i < CAPACITY; i++) {
            row.append(',').append(i < results.size() ? results.get(i).name() : "UNSCORED");
        }
        for (Result result : Result.values()) row.append(',').append(count(result));
        row.append(',').append(results.size());
        return row.toString();
    }
}
