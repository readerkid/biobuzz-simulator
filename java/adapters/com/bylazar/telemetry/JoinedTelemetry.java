package com.bylazar.telemetry;

import org.firstinspires.ftc.robotcore.external.Func;
import org.firstinspires.ftc.robotcore.external.Telemetry;

/** Routes the combined Driver Station and Panels output to the simulation trace once. */
public final class JoinedTelemetry extends Telemetry {
    private final Telemetry primary;

    public JoinedTelemetry(Telemetry primary, Telemetry panels) {
        this.primary = primary;
    }

    @Override
    public Item addData(String caption, Object value) {
        return primary.addData(caption, value);
    }

    @Override
    public Item addData(String caption, String format, Object... values) {
        return primary.addData(caption, format, values);
    }

    @Override
    public <T> Item addData(String caption, Func<T> value) {
        return primary.addData(caption, value);
    }

    @Override
    public <T> Item addData(String caption, String format, Func<T> value) {
        return primary.addData(caption, format, value);
    }

    @Override
    public Line addLine() {
        return primary.addLine();
    }

    @Override
    public Line addLine(String caption) {
        return primary.addLine(caption);
    }

    @Override
    public void clear() {
        primary.clear();
    }

    @Override
    public void clearAll() {
        primary.clearAll();
    }

    @Override
    public boolean update() {
        return primary.update();
    }

    @Override
    public void setAutoClear(boolean autoClear) {
        primary.setAutoClear(autoClear);
    }

    @Override
    public boolean isAutoClear() {
        return primary.isAutoClear();
    }

    @Override
    public void setMsTransmissionInterval(int interval) {
        primary.setMsTransmissionInterval(interval);
    }

    @Override
    public int getMsTransmissionInterval() {
        return primary.getMsTransmissionInterval();
    }

    @Override
    public Log log() {
        return primary.log();
    }
}
