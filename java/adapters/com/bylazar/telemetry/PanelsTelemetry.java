package com.bylazar.telemetry;

import org.firstinspires.ftc.robotcore.external.Telemetry;

/** Supplies the optional Panels sink expected by team OpModes. */
public final class PanelsTelemetry {
    public static final PanelsTelemetry INSTANCE = new PanelsTelemetry();

    private final Telemetry telemetry = new Telemetry();

    private PanelsTelemetry() {
    }

    public Telemetry getFtcTelemetry() {
        return telemetry;
    }
}
