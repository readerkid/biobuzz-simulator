package sim;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Compiles an uploaded OpMode inside the browser (CheerpJ) for the static
 * simulator. Imports arrive in /str as flat files plus a tab-separated
 * manifest; they are copied to package folders under /files before javac runs.
 */
public final class BrowserCompile {
    private static final String ADAPTERS = "/app/adapters";
    private static final String TEAM = "/app/team";

    private BrowserCompile() {
    }

    public static void main(String[] args) {
        String workDir = args.length > 0 ? args[0] : "/files/biobuzz/work";
        String manifest = args.length > 1 ? args[1] : "-";
        String target = args.length > 2 ? args[2] : "-";
        String classpath = args.length > 3 ? args[3] : "";
        File work = new File(workDir);
        File statusFile = new File(work, "compile-status.json");
        try {
            cleanupSiblings(work);
            Path srcRoot = work.toPath().resolve("src").normalize();
            Files.createDirectories(srcRoot);
            List<String> roots = new ArrayList<>();
            if (!"-".equals(manifest)) {
                for (String line : Files.readAllLines(new File(manifest).toPath(), StandardCharsets.UTF_8)) {
                    if (line.isBlank()) {
                        continue;
                    }
                    String[] parts = line.split("\t", 3);
                    if (parts.length != 3) {
                        throw new IOException("The import manifest is invalid.");
                    }
                    int index;
                    try {
                        index = Integer.parseInt(parts[0]);
                    } catch (NumberFormatException error) {
                        throw new IOException("The import manifest is invalid.");
                    }
                    if (index < 0 || index > 100) {
                        throw new IOException("The import manifest is invalid.");
                    }
                    Path destination = srcRoot.resolve(index + "/" + parts[1]).normalize();
                    if (!destination.startsWith(srcRoot)) {
                        throw new IOException("The import path is invalid.");
                    }
                    Files.createDirectories(destination.getParent());
                    Files.copy(new File(parts[2]).toPath(), destination, StandardCopyOption.REPLACE_EXISTING);
                    String root = srcRoot.resolve(String.valueOf(index)).toString();
                    if (!roots.contains(root)) {
                        roots.add(root);
                    }
                }
            }
            File classes = new File(work, "classes");
            Files.createDirectories(classes.toPath());
            String error = null;
            if (!"-".equals(target)) {
                JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
                if (compiler == null) {
                    throw new IOException("The Java compiler is not available in this browser.");
                }
                DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
                StringBuilder log = new StringBuilder();
                try (StandardJavaFileManager files = compiler.getStandardFileManager(
                        diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
                    List<String> sourcepath = new ArrayList<>();
                    sourcepath.add(ADAPTERS);
                    sourcepath.addAll(roots);
                    sourcepath.add(TEAM);
                    List<String> options = List.of(
                            "-d", classes.getPath(),
                            "-classpath", classes.getPath() + ":" + classpath,
                            "-sourcepath", String.join(":", sourcepath),
                            "-Xprefer:source", "-encoding", "UTF-8", "-proc:none");
                    Iterable<? extends JavaFileObject> units =
                            files.getJavaFileObjectsFromStrings(List.of(target));
                    StringWriter output = new StringWriter();
                    Boolean compiled = compiler.getTask(output, files, diagnostics, options, null, units).call();
                    boolean failed = !Boolean.TRUE.equals(compiled);
                    for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
                        String source = diagnostic.getSource() == null
                                ? "" : readableSource(diagnostic.getSource().getName(), workDir);
                        String kind = diagnostic.getKind().toString().toLowerCase(Locale.ROOT);
                        if (source.isEmpty()) {
                            log.append(kind).append(": ");
                        } else {
                            log.append(source).append(':').append(diagnostic.getLineNumber())
                                    .append(": ").append(kind).append(": ");
                        }
                        log.append(diagnostic.getMessage(Locale.ROOT)).append('\n');
                        if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                            failed = true;
                        }
                    }
                    if (!output.toString().isBlank()) {
                        log.append(output.toString().trim()).append('\n');
                    }
                    if (failed) {
                        String message = log.toString().trim();
                        error = message.isEmpty() ? "Java compilation failed." : message;
                    }
                }
            }
            Files.writeString(statusFile.toPath(), statusJson(error == null, error), StandardCharsets.UTF_8);
        } catch (Throwable failure) {
            StringWriter trace = new StringWriter();
            failure.printStackTrace(new PrintWriter(trace));
            try {
                Files.createDirectories(work.toPath());
                Files.writeString(statusFile.toPath(),
                        statusJson(false, "Compiler error: " + trace), StandardCharsets.UTF_8);
            } catch (Throwable ignored) {
                // Nothing else can report the failure.
            }
        }
    }

    /**
     * Removes earlier run folders for this browser tab so IndexedDB storage
     * stays small. Folders of other open tabs are left alone; folders from
     * tabs that have been closed for more than a day are removed.
     */
    static void cleanupSiblings(File work) {
        File parent = work.getParentFile();
        if (parent == null) {
            return;
        }
        File[] children = parent.listFiles();
        if (children != null) {
            for (File child : children) {
                if (!child.getPath().equals(work.getPath())) {
                    deleteTree(child);
                }
            }
        }
        File root = parent.getParentFile();
        if (root == null || !"biobuzz".equals(root.getName())) {
            return;
        }
        File[] tabs = root.listFiles();
        if (tabs == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L;
        for (File tab : tabs) {
            if (tab.getPath().equals(parent.getPath())) {
                continue;
            }
            long newest = newestModified(tab);
            if (newest > 0 && newest < cutoff) {
                deleteTree(tab);
            }
        }
    }

    private static long newestModified(File file) {
        long newest = file.lastModified();
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                long value = newestModified(child);
                if (value > newest) {
                    newest = value;
                }
            }
        }
        return newest;
    }

    static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteTree(child);
            }
        }
        file.delete();
    }

    static String statusJson(boolean ok, String message) {
        if (ok) {
            return "{\"ok\":true}";
        }
        return "{\"ok\":false,\"error\":" + quote(message == null ? "Java failed." : message) + "}";
    }

    static String quote(String value) {
        StringBuilder text = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> text.append("\\\"");
                case '\\' -> text.append("\\\\");
                case '\n' -> text.append("\\n");
                case '\r' -> text.append("\\r");
                case '\t' -> text.append("\\t");
                case '\b' -> text.append("\\b");
                case '\f' -> text.append("\\f");
                default -> {
                    if (c < 0x20) {
                        text.append(String.format("\\u%04x", (int) c));
                    } else {
                        text.append(c);
                    }
                }
            }
        }
        return text.append('"').toString();
    }

    private static String readableSource(String path, String workDir) {
        String clean = path.replace('\\', '/');
        String marker = workDir.replace('\\', '/') + "/src/";
        int at = clean.indexOf(marker);
        if (at >= 0) {
            String rest = clean.substring(at + marker.length());
            int slash = rest.indexOf('/');
            return slash >= 0 ? rest.substring(slash + 1) : rest;
        }
        if (clean.startsWith("/app/team/")) {
            return "TeamCode/" + clean.substring("/app/team/".length());
        }
        if (clean.startsWith("/app/adapters/")) {
            return "adapters/" + clean.substring("/app/adapters/".length());
        }
        return clean;
    }
}
