package sim;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * Runs sim.Runtime in the browser (CheerpJ). The simulator JSON goes to
 * result.json and any Java console output goes to console.txt. A small
 * run-status.json tells the page whether the run finished.
 */
public final class BrowserRunner {
    private BrowserRunner() {
    }

    public static void main(String[] args) {
        String workDir = args.length > 0 ? args[0] : "/files/biobuzz/work";
        File work = new File(workDir);
        File resultFile = new File(work, "result.json");
        File consoleFile = new File(work, "console.txt");
        File statusFile = new File(work, "run-status.json");
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        String failure = null;
        ByteArrayOutputStream consoleBytes = new ByteArrayOutputStream();
        try {
            Files.createDirectories(work.toPath());
            BrowserCompile.cleanupSiblings(work);
            Files.writeString(statusFile.toPath(),
                    BrowserCompile.statusJson(false, "The Java run did not finish."), StandardCharsets.UTF_8);
            PrintStream fileOut = new PrintStream(new FileOutputStream(resultFile), false, "UTF-8");
            PrintStream errOut = new PrintStream(consoleBytes, false, "UTF-8");
            System.setOut(fileOut);
            System.setErr(errOut);
            try {
                Runtime.main(Arrays.copyOfRange(args, 1, args.length));
            } catch (Throwable error) {
                StringWriter trace = new StringWriter();
                error.printStackTrace(new PrintWriter(trace));
                failure = trace.toString();
            } finally {
                fileOut.flush();
                errOut.flush();
                System.setOut(originalOut);
                System.setErr(originalErr);
                fileOut.close();
                errOut.close();
            }
            String console = new String(consoleBytes.toByteArray(), StandardCharsets.UTF_8);
            if (!console.isEmpty()) {
                Files.writeString(consoleFile.toPath(), console, StandardCharsets.UTF_8);
            }
            Files.writeString(statusFile.toPath(),
                    BrowserCompile.statusJson(failure == null, failure), StandardCharsets.UTF_8);
        } catch (Throwable error) {
            System.setOut(originalOut);
            System.setErr(originalErr);
            StringWriter trace = new StringWriter();
            error.printStackTrace(new PrintWriter(trace));
            try {
                Files.createDirectories(work.toPath());
                Files.writeString(statusFile.toPath(),
                        BrowserCompile.statusJson(false, "Runner error: " + trace), StandardCharsets.UTF_8);
            } catch (Throwable ignored) {
                // Nothing else can report the failure.
            }
        }
    }
}
