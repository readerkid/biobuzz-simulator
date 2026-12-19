package android.util;

import sim.Runtime;

/** Desktop stand-in for Android's logcat. Messages go to the run log. */
public final class Log {
    public static final int VERBOSE = 2;
    public static final int DEBUG = 3;
    public static final int INFO = 4;
    public static final int WARN = 5;
    public static final int ERROR = 6;
    public static final int ASSERT = 7;

    private Log() {
    }

    private static int write(int priority, String tag, String message) {
        Runtime runtime = Runtime.current();
        if (runtime != null) {
            runtime.logTelemetry(tag + ": " + message);
        }
        return 0;
    }

    public static int v(String tag, String message) { return write(VERBOSE, tag, message); }
    public static int v(String tag, String message, Throwable error) { return write(VERBOSE, tag, message); }
    public static int d(String tag, String message) { return write(DEBUG, tag, message); }
    public static int d(String tag, String message, Throwable error) { return write(DEBUG, tag, message); }
    public static int i(String tag, String message) { return write(INFO, tag, message); }
    public static int i(String tag, String message, Throwable error) { return write(INFO, tag, message); }
    public static int w(String tag, String message) { return write(WARN, tag, message); }
    public static int w(String tag, String message, Throwable error) { return write(WARN, tag, message); }
    public static int w(String tag, Throwable error) { return write(WARN, tag, String.valueOf(error)); }
    public static int e(String tag, String message) { return write(ERROR, tag, message); }
    public static int e(String tag, String message, Throwable error) { return write(ERROR, tag, message); }
    public static int wtf(String tag, String message) { return write(ASSERT, tag, message); }
    public static int wtf(String tag, String message, Throwable error) { return write(ASSERT, tag, message); }
    public static int wtf(String tag, Throwable error) { return write(ASSERT, tag, String.valueOf(error)); }

    public static int println(int priority, String tag, String message) {
        return write(priority, tag, message);
    }

    public static boolean isLoggable(String tag, int level) {
        return false;
    }

    public static String getStackTraceString(Throwable error) {
        if (error == null) return "";
        java.io.StringWriter writer = new java.io.StringWriter();
        error.printStackTrace(new java.io.PrintWriter(writer));
        return writer.toString();
    }
}
