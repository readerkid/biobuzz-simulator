package org.firstinspires.ftc.teamcode.opmode;

import com.bylazar.configurables.annotations.Configurable;

/**
 * Panels-tunable values for Blue/Red Hive Garden Auto. Positions are written for blue in
 * Pedro inches; red uses the same numbers turned 180 degrees about the field center.
 * Changes take effect the next time the auto is INIT'd.
 */
@Configurable
public final class HiveGardenTuning {
    private HiveGardenTuning() {}

    // Flywheel speed comes from the TeleOp calibrations (see HiveGardenAuto.shotSpeed); trim it
    // with the D-pad in INIT.
    public static double SPIN_UP_SECONDS = 1.5;
    // The intake drives the transfer, pushing pollen past the open blocker into the flywheel.
    public static double FEED_SECONDS = 3.0;

    // GARDEN sweep (blue). The four POLLEN sit in a line against the rear wall (Y=144) from
    // the corner, roughly X 133-144. The robot turns to face +X at the approach point, slides
    // toward the wall to GARDEN_START_X, then drives intake-first along the wall into the
    // corner so the line feeds straight into the intake.
    public static double GARDEN_START_X = 112;
    public static double GARDEN_APPROACH_Y = 118;
    // Gap between the robot's side and the rear wall while it sweeps.
    public static double GARDEN_WALL_GAP = 1.0;
    // How far past touching the corner wall the sweep aims, so it finishes pressed in.
    public static double GARDEN_PUSH = 1.0;
    public static double GARDEN_DRIVE_IN_SECONDS = 1.2;
    public static double GARDEN_SWEEP_SECONDS = 1.5;
    // Intake keeps running against the corner this long to pull in the last POLLEN.
    public static double GARDEN_DWELL_SECONDS = 0.4;
    // Backed out of the corner to here before turning toward the shooting pose.
    public static double GARDEN_EXIT_X = 118;
    public static double GARDEN_EXIT_Y = 120;

    // Around the east side of the blue HIVE when it has tipped. BlueHiveParking models the
    // frame at X 94.5-95.5, Y 50-90 and keeps the robot center 14.7in clear: keep X >= 110.2.
    public static double DETOUR_X = 115;
    public static double DETOUR_NORTH_Y = 106;
    public static double DETOUR_SOUTH_Y = 34;
    public static double DETOUR_TIMEOUT_SECONDS = 6.0;
    // Don't start going around after this, so even the slowest detour (its timeout) plus the
    // feed finish at least 1s before PARK_START_SECONDS.
    public static double LAST_DETOUR_START_SECONDS = 15;

    // HIVE check on Limelight pipeline 1. The AprilTags are on the underside of each CELL.
    // The HIVE is a seesaw, so while the CELL we aim at is up its underside tilts toward our
    // side of the field and the camera should see its tags; once it tips the underside turns
    // away. NOT TESTED: watch "Pipeline 1 tags seen" in INIT with the HIVE both ways and
    // flip this if it is backwards.
    public static boolean AIMED_TAGS_VISIBLE_MEANS_TIPPED = false;
    public static double MIN_TAG_AREA_PERCENT = 0.05;
    public static double HIVE_CHECK_SECONDS = 0.5;
    public static int MIN_HIVE_FRAMES = 3;

    // Searching for POLLEN after the second shot (pipeline 0), only on our side of the field.
    // Gap kept between any part of the robot and the HIVE legs/frame side (and the FLOWERS).
    public static double LEG_CLEARANCE = 2.0;
    // Gap kept between any part of the robot and the field midline (X = 72).
    public static double MIDLINE_CLEARANCE = 1.0;
    // Extra room the search leaves when it picks its own spots (scan spots, pickups), so an
    // overshoot still stays inside the limits above.
    public static double PLAN_MARGIN = 1.5;
    // How fast it turns in place looking for POLLEN.
    public static double SCAN_DEGREES_PER_SECOND = 70;
    // Blue scan spots, visited nearest first after a full turn finds nothing (red mirrors
    // them). Each must leave room to turn: 13.7in from walls, clear of the HIVE and midline.
    public static double SCAN_1_X = 112, SCAN_1_Y = 122;
    public static double SCAN_2_X = 118, SCAN_2_Y = 72;
    public static double SCAN_3_X = 112, SCAN_3_Y = 24;
    // Everything before parking stops here, leaving 5s to drive to the LOADING ZONE.
    public static double PARK_START_SECONDS = 25;
}
