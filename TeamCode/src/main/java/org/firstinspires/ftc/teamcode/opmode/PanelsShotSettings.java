package org.firstinspires.ftc.teamcode.opmode;

/** Independent, actual flywheel percentages; nectar does not receive a second boost. */
final class PanelsShotSettings {
    enum Projectile { POLLEN, NECTAR }
    Projectile projectile = Projectile.POLLEN;
    private double pollenPercent;
    private double nectarPercent;

    PanelsShotSettings(double pollenPercent, double nectarPercent) {
        this.pollenPercent = clamp(pollenPercent, 62);
        this.nectarPercent = clamp(nectarPercent, 77.5);
    }

    double speedPercent() {
        return projectile == Projectile.NECTAR ? nectarPercent : pollenPercent;
    }

    void adjust(int points) {
        setSpeedPercent(speedPercent() + points);
    }

    void setSpeedPercent(double percent) {
        double next = clamp(percent, speedPercent());
        if (projectile == Projectile.NECTAR) nectarPercent = next;
        else pollenPercent = next;
    }

    private static double clamp(double value, double fallback) {
        return Double.isFinite(value) ? Math.max(1, Math.min(100, value)) : fallback;
    }
}
