package org.firstinspires.ftc.teamcode.opmode;

import android.content.Context;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Separate format and folder preserve all of the earlier pollen-only trials. */
final class ProjectileShotLog {
    private static final Object LOCK = new Object();
    static final String HEADER = "session,trial_id,projectile,hive_x_in,hive_y_in,x_in,y_in,"
            + "heading_deg,distance_in,speed_percent,target_ticks_s,entry_ticks_s,min_ticks_s,"
            + "mean_ticks_s,battery_v,feed_seconds,movement_in,heading_change_deg,max_aim_error_deg,"
            + "samples,tracking_at_start,tracking_lost,complete,shot_1,shot_2,shot_3,shot_4,"
            + "hits,misses,high,low,not_fired,scored";
    private final File file;

    ProjectileShotLog(Context context) throws IOException {
        this(directory(context));
    }

    ProjectileShotLog(File directory) throws IOException {
        synchronized (LOCK) {
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create shot folder");
            SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            file = File.createTempFile("projectile-shots-" + format.format(new Date()) + "-", ".csv", directory);
            try (FileWriter writer = new FileWriter(file)) { writer.write(HEADER + "\n"); }
        }
    }

    String filename() { return file.getName(); }

    void clear() throws IOException {
        synchronized (LOCK) {
            try (FileWriter writer = new FileWriter(file, false)) { writer.write(HEADER + "\n"); }
        }
    }

    void append(PanelsShotTrial trial) throws IOException {
        synchronized (LOCK) {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(file.getName() + "," + trial.csv() + "\n");
            }
        }
    }

    static String export(Context context, String filename) throws IOException {
        return export(directory(context), filename);
    }

    static String export(File directory, String filename) throws IOException {
        synchronized (LOCK) {
            File[] files = directory.listFiles((dir, name) ->
                    name.startsWith("projectile-shots-") && name.endsWith(".csv")
                            && (filename == null || filename.equals(name)));
            StringBuilder csv = new StringBuilder(HEADER).append('\n');
            if (files != null) {
                Arrays.sort(files);
                for (File file : files) {
                    try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                        reader.readLine(); // Each session is independently readable and includes its own header.
                        String row;
                        while ((row = reader.readLine()) != null) csv.append(row).append('\n');
                    }
                }
            }
            return csv.toString();
        }
    }

    private static File directory(Context context) {
        return new File(context.getFilesDir(), "projectile-shot-logs");
    }
}
