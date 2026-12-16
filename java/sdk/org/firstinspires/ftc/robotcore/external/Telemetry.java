package org.firstinspires.ftc.robotcore.external;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import sim.Runtime;

public class Telemetry {
    private final List<Line> lines = new ArrayList<>();
    private final Log log = new Log();
    private boolean autoClear = true;
    private int transmissionInterval = 250;
    private double lastTransmission = Double.NEGATIVE_INFINITY;

    public Item addData(String caption, Object value) {
        return addLine().addData(caption, value);
    }

    public Item addData(String caption, String format, Object... values) {
        return addLine().addData(caption, format, values);
    }

    public <T> Item addData(String caption, Func<T> value) {
        return addLine().addData(caption, value);
    }

    public <T> Item addData(String caption, String format, Func<T> value) {
        return addLine().addData(caption, format, value);
    }

    public Line addLine() {
        return addLine("");
    }

    public Line addLine(String caption) {
        Line line = new Line(caption);
        lines.add(line);
        return line;
    }

    public void clear() {
        lines.forEach(line -> line.items.removeIf(item -> !item.retained));
        lines.removeIf(line -> line.items.isEmpty());
    }

    public void clearAll() {
        lines.clear();
        log.clear();
    }

    public boolean update() {
        StringJoiner message = new StringJoiner(" | ");
        for (Line line : lines) {
            String formatted = line.format();
            if (!formatted.isEmpty()) {
                message.add(formatted);
            }
        }
        if (autoClear) {
            clear();
        }
        if (message.length() == 0) {
            return false;
        }
        Runtime runtime = Runtime.current();
        double now = runtime.seconds();
        if (now - lastTransmission + 1e-9 < transmissionInterval / 1000.0) return false;
        lastTransmission = now;
        runtime.logTelemetry(message.toString());
        return true;
    }

    public void setAutoClear(boolean autoClear) {
        this.autoClear = autoClear;
    }

    public boolean isAutoClear() {
        return autoClear;
    }

    public void setMsTransmissionInterval(int interval) {
        transmissionInterval = interval;
    }

    public int getMsTransmissionInterval() {
        return transmissionInterval;
    }

    public Log log() {
        return log;
    }

    public static class Item {
        private String caption;
        private Func<?> value;
        private boolean retained;

        private Item(String caption, Func<?> value, boolean retained) {
            this.caption = caption;
            this.value = value;
            this.retained = retained;
        }

        public String getCaption() {
            return caption;
        }

        public Item setCaption(String caption) {
            this.caption = caption;
            return this;
        }

        public Item setValue(Object value) {
            this.value = () -> value;
            return this;
        }

        public Item setValue(String format, Object... values) {
            return setValue(String.format(Locale.ROOT, format, values));
        }

        public Item setRetained(Boolean retained) {
            this.retained = Boolean.TRUE.equals(retained);
            return this;
        }

        public boolean isRetained() {
            return retained;
        }
    }

    public static class Line {
        private final String caption;
        private final List<Item> items = new ArrayList<>();

        private Line(String caption) {
            this.caption = caption;
        }

        public Item addData(String caption, Object value) {
            return addItem(caption, () -> value, false);
        }

        public Item addData(String caption, String format, Object... values) {
            return addData(caption, String.format(Locale.ROOT, format, values));
        }

        public <T> Item addData(String caption, Func<T> value) {
            return addItem(caption, value, true);
        }

        public <T> Item addData(String caption, String format, Func<T> value) {
            return addItem(caption, () -> String.format(Locale.ROOT, format, value.value()), true);
        }

        private Item addItem(String caption, Func<?> value, boolean retained) {
            Item item = new Item(caption, value, retained);
            items.add(item);
            return item;
        }

        private String format() {
            StringJoiner line = new StringJoiner("  ");
            if (!caption.isEmpty()) {
                line.add(caption);
            }
            for (Item item : items) {
                line.add(item.caption + ": " + item.value.value());
            }
            return line.toString();
        }
    }

    public static class Log {
        public void add(String line) {
            Runtime.current().logTelemetry(line);
        }

        public void add(String format, Object... args) {
            add(String.format(Locale.ROOT, format, args));
        }

        public void clear() {
            // Published log lines are an append-only simulation trace.
        }
    }
}
