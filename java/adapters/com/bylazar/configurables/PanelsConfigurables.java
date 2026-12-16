package com.bylazar.configurables;

/** Allows the OpMode to use its normal configurable defaults without a Panels server. */
public final class PanelsConfigurables {
    public static final PanelsConfigurables INSTANCE = new PanelsConfigurables();

    private PanelsConfigurables() {
    }

    public void refreshClass(Class<?> configurable) {
        // The simulator reads the original fields directly.
    }
}
