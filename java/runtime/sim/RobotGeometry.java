package sim;

/** Mechanism geometry measured from simulator/assets/main-robot.glb, in inches. */
final class RobotGeometry {
    // Robot-local axes: +forward, +left, +up. CAD Y-up is converted to this frame.
    static final double TURRET_PIVOT_FORWARD = -3.018; // Turret Stage simPivot
    static final double TURRET_PIVOT_LEFT = 0.180;
    static final double FLYWHEEL_FORWARD = -0.959; // Shooter Flywheel simPivot
    static final double FLYWHEEL_LEFT = 0.342;
    static final double FLYWHEEL_HEIGHT = 11.724;
    static final double FLYWHEEL_RADIUS = 1.42;
    static final double INTAKE_FORWARD = 6.616; // Intake Roller simPivot
    static final double INTAKE_LEFT = -0.057;
    static final double INTAKE_HEIGHT = 2.847;
    static final double INTAKE_RADIUS = 1.456;
    static final double INTAKE_HALF_WIDTH = 6.151;
    static final double INTAKE_FRONT = 8.072;

    private RobotGeometry() {
    }

    /** Ball center where it clears the front of the CAD flywheel and hood. */
    static double[] launchPoint(double x, double y, double yaw, double turret,
            double pieceRadius) {
        double relForward = FLYWHEEL_FORWARD - TURRET_PIVOT_FORWARD
                + FLYWHEEL_RADIUS + pieceRadius;
        double relLeft = FLYWHEEL_LEFT - TURRET_PIVOT_LEFT;
        double cosTurret = Math.cos(turret), sinTurret = Math.sin(turret);
        double localForward = TURRET_PIVOT_FORWARD
                + relForward * cosTurret - relLeft * sinTurret;
        double localLeft = TURRET_PIVOT_LEFT
                + relForward * sinTurret + relLeft * cosTurret;
        double cosYaw = Math.cos(yaw), sinYaw = Math.sin(yaw);
        return new double[] {
                x + localForward * cosYaw - localLeft * sinYaw,
                y + localForward * sinYaw + localLeft * cosYaw,
                FLYWHEEL_HEIGHT
        };
    }

    /** True when a floor piece touches the front intake roller cylinder. */
    static boolean inIntakeMouth(double x, double y, double yaw,
            double pieceX, double pieceY, double pieceRadius) {
        double dx = pieceX - x;
        double dy = pieceY - y;
        double along = dx * Math.cos(yaw) + dy * Math.sin(yaw);
        double side = -dx * Math.sin(yaw) + dy * Math.cos(yaw);
        double vertical = pieceRadius - INTAKE_HEIGHT;
        double reachSq = (INTAKE_RADIUS + pieceRadius) * (INTAKE_RADIUS + pieceRadius)
                - vertical * vertical;
        if (reachSq <= 0) return false;
        double reach = Math.sqrt(reachSq);
        return along >= INTAKE_FORWARD - reach && along <= INTAKE_FORWARD + reach
                && Math.abs(side - INTAKE_LEFT) <= INTAKE_HALF_WIDTH + pieceRadius;
    }

    /** Point just in front of the CAD intake roller where reverse power drops a piece. */
    static double[] intakeEjectPoint(double x, double y, double yaw) {
        double forward = INTAKE_FRONT + 0.5;
        return new double[] {
                x + Math.cos(yaw) * forward - Math.sin(yaw) * INTAKE_LEFT,
                y + Math.sin(yaw) * forward + Math.cos(yaw) * INTAKE_LEFT
        };
    }
}
