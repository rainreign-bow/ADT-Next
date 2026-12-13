package com.adtnext.eclipse;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Pembungkus sdkmanager dari Android Command-line Tools. Tanpa UI. */
public final class SdkTool {
    public static final class Item {
        public final String id;
        public String version = "";
        public String description = "";
        public boolean installed;
        public String update = "";

        Item(String id) {
            this.id = id;
        }
    }

    private final File sdk;
    private final File javaExe;

    public SdkTool(File sdk, File jdk) {
        this.sdk = sdk;
        this.javaExe = new File(jdk, "bin/java");
    }

    /** cmdline-tools/latest, atau versi tertinggi yang ada. */
    private File home() throws IOException {
        File root = new File(sdk, "cmdline-tools");
        File latest = new File(root, "latest");
        if (new File(latest, "lib").isDirectory()) {
            return latest;
        }
        File[] all = root.listFiles(f -> new File(f, "lib").isDirectory());
        if (all == null || all.length == 0) {
            throw new IOException("Android Command-line Tools belum ada di " + latest
                    + ". Unduh dari developer.android.com (bagian \"Command line tools only\").");
        }
        java.util.Arrays.sort(all);
        return all[all.length - 1];
    }

    private List<String> command(List<String> arguments) throws IOException {
        File home = home();
        List<String> command = new ArrayList<>();
        File jar = new File(home, "lib/sdkmanager-classpath.jar");
        if (jar.isFile()) {
            // Langsung lewat Java: ";" pada nama paket tidak dipotong oleh sdkmanager.bat.
            command.addAll(List.of(javaExe.getPath(), "-Dcom.android.sdklib.toolsdir=" + home.getPath(),
                    "-cp", jar.getPath(), "com.android.sdklib.tool.sdkmanager.SdkManagerCli"));
        } else {
            boolean windows = File.separatorChar == '\\';
            command.add(new File(home, "bin/sdkmanager" + (windows ? ".bat" : "")).getPath());
        }
        command.add("--sdk_root=" + sdk.getPath());
        command.addAll(arguments);
        return command;
    }

    /**
     * Menjalankan sdkmanager. Setiap kali muncul pertanyaan lisensi, askLicense menerima teksnya dan
     * jawabannya diteruskan; lisensi tidak pernah diterima otomatis.
     */
    private int run(List<String> arguments, Consumer<String> output, Predicate<String> askLicense,
            java.util.function.BooleanSupplier cancelled) throws IOException {
        Process process = new ProcessBuilder(command(arguments)).redirectErrorStream(true).start();
        Thread watcher = new Thread(() -> {
            while (process.isAlive()) {
                if (cancelled.getAsBoolean()) {
                    process.descendants().forEach(ProcessHandle::destroy);
                    process.destroy();
                }
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        watcher.setDaemon(true);
        watcher.start();
        StringBuilder line = new StringBuilder();
        StringBuilder license = new StringBuilder();
        try (Reader in = new InputStreamReader(process.getInputStream(), Charset.defaultCharset());
                OutputStream answer = process.getOutputStream()) {
            for (int c = in.read(); c >= 0; c = in.read()) {
                if (c == '\n' || c == '\r') {
                    if (line.length() > 0) {
                        output.accept(line.toString());
                        license.append(line).append('\n');
                        line.setLength(0);
                    }
                    continue;
                }
                line.append((char) c);
                // Pertanyaan tidak diakhiri baris baru.
                if (line.toString().endsWith("(y/N): ")) {
                    boolean yes = askLicense.test(license.toString() + line);
                    answer.write((yes ? "y\n" : "n\n").getBytes(StandardCharsets.UTF_8));
                    answer.flush();
                    license.setLength(0);
                    line.setLength(0);
                }
            }
            if (line.length() > 0) {
                output.accept(line.toString());
            }
        }
        try {
            return process.waitFor();
        } catch (InterruptedException e) {
            process.destroy();
            throw new IOException("Dibatalkan");
        }
    }

    public List<Item> list(Consumer<String> log, java.util.function.BooleanSupplier cancelled)
            throws IOException {
        List<String> lines = new ArrayList<>();
        int exit = run(List.of("--list"), lines::add, text -> false, cancelled);
        if (exit != 0) {
            lines.forEach(log);
            throw new IOException("sdkmanager --list gagal. Cek koneksi internet dan Console.");
        }
        return parse(lines);
    }

    static List<Item> parse(List<String> lines) {
        Map<String, Item> items = new LinkedHashMap<>();
        String section = "";
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("Installed packages") || line.startsWith("Available Packages")
                    || line.startsWith("Available Updates")) {
                section = line;
                continue;
            }
            String[] cells = line.split("\\|");
            String id = cells[0].trim();
            if (section.isEmpty() || cells.length < 2 || id.equals("Path") || id.equals("ID")
                    || id.startsWith("-")) {
                continue;
            }
            Item item = items.computeIfAbsent(id, Item::new);
            if (section.startsWith("Available Updates")) {
                item.update = cells[cells.length - 1].trim();
            } else {
                if (section.startsWith("Installed")) {
                    item.installed = true;
                }
                if (item.version.isEmpty()) {
                    item.version = cells[1].trim();
                    item.description = cells.length > 2 ? cells[2].trim() : "";
                }
            }
        }
        return new ArrayList<>(items.values());
    }

    public void change(boolean install, List<String> packages, Consumer<String> output,
            Predicate<String> askLicense, java.util.function.BooleanSupplier cancelled) throws IOException {
        File file = Files.createTempFile("adtnext-sdk", ".txt").toFile();
        file.deleteOnExit();
        Files.write(file.toPath(), packages);
        List<String> arguments = new ArrayList<>(List.of(install ? "--install" : "--uninstall",
                "--package_file=" + file.getPath()));
        if (run(arguments, output, askLicense, cancelled) != 0) {
            throw new IOException("sdkmanager gagal. Lihat Console \"ADT Next\".");
        }
    }
}
