package com.adtnext.eclipse;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.core.runtime.Path;

/** Menjalankan build engine Ant (tertanam di plugin) terhadap project mana pun. */
public final class Engine {
    private Engine() {
    }

    static String pref(String key) throws CoreException {
        String value = Activator.get().getPreferenceStore().getString(key);
        if (value == null || value.isBlank() || !new File(value).isDirectory()) {
            throw Activator.error("Atur dulu " + key + " di Window > Preferences > ADT Next.", null);
        }
        return value;
    }

    private static File extract(String name) throws IOException {
        File target = Activator.get().getStateLocation().append(name).toFile();
        target.getParentFile().mkdirs();
        URL url = FileLocator.find(Activator.get().getBundle(), new Path(name), null);
        try (InputStream in = url.openStream()) {
            Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }

    public static void ant(IProject project, String target, List<String> extra,
            Consumer<String> output, IProgressMonitor monitor) throws CoreException {
        String jdk = pref(PrefPage.JDK);
        String antHome = pref(PrefPage.ANT);
        try {
            File script;
            synchronized (Engine.class) {
                extract("engine/adtnext-engine.jar");
                extract("engine/ivy.jar");
                script = extract("engine/build-android.xml");
            }
            List<String> command = new ArrayList<>(List.of(
                    new File(jdk, "bin/java").getPath(),
                    "-cp", new File(antHome, "lib/ant-launcher.jar").getPath(),
                    "-Dant.home=" + antHome,
                    "org.apache.tools.ant.launch.Launcher",
                    "-f", script.getPath(),
                    "-Dbasedir=" + project.getLocation().toOSString(),
                    "-Dapp.name=" + project.getName(),
                    "-Dsdk.dir=" + pref(PrefPage.SDK),
                    "-Doffline=" + Activator.get().getPreferenceStore().getBoolean(PrefPage.OFFLINE)));
            command.addAll(extra);
            command.add(target);
            int exit = exec(command, jdk, output, monitor);
            if (exit != 0) {
                throw Activator.error("Build gagal. Lihat Console \"ADT Next\".", null);
            }
        } catch (IOException e) {
            throw Activator.error("Tidak bisa menjalankan Ant: " + e.getMessage(), e);
        }
    }

    private static int exec(List<String> command, String jdk, Consumer<String> output,
            IProgressMonitor monitor) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().put("JAVA_HOME", jdk);
        Process process = builder.start();
        process.getOutputStream().close();
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), Charset.defaultCharset()))) {
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    output.accept(line);
                }
            } catch (IOException ignored) {
                // Proses dihentikan.
            }
        });
        reader.start();
        try {
            while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
                if (monitor.isCanceled()) {
                    process.descendants().forEach(ProcessHandle::destroy);
                    process.destroy();
                    throw new OperationCanceledException();
                }
            }
            reader.join(2000);
            return process.exitValue();
        } catch (InterruptedException e) {
            process.destroy();
            throw new OperationCanceledException();
        }
    }

    static String adb() throws CoreException {
        boolean windows = File.separatorChar == '\\';
        return new File(pref(PrefPage.SDK), "platform-tools/adb" + (windows ? ".exe" : "")).getPath();
    }

    /** Log app yang sedang berjalan sampai job dibatalkan. */
    public static void logcat(String serial, String pkg, Consumer<String> output, IProgressMonitor monitor)
            throws CoreException {
        try {
            String jdk = pref(PrefPage.JDK);
            StringBuilder pid = new StringBuilder();
            exec(List.of(adb(), "-s", serial, "shell", "pidof", "-s", pkg), jdk, pid::append, monitor);
            List<String> command = new ArrayList<>(List.of(adb(), "-s", serial, "logcat", "-v", "time"));
            if (pid.toString().trim().matches("\\d+")) {
                command.add("--pid=" + pid.toString().trim());
            } else {
                output.accept("App belum berjalan; hanya menampilkan crash.");
                command.addAll(List.of("AndroidRuntime:E", "*:S"));
            }
            exec(command, jdk, output, monitor);
        } catch (IOException e) {
            throw Activator.error("adb tidak bisa dijalankan: " + e.getMessage(), e);
        }
    }

    /** Serial HP yang berstatus "device". */
    public static List<String> devices(IProgressMonitor monitor) throws CoreException {
        List<String> serials = new ArrayList<>();
        try {
            exec(List.of(adb(), "devices"), pref(PrefPage.JDK), line -> {
                String[] parts = line.split("\t");
                if (parts.length == 2 && parts[1].equals("device")) {
                    serials.add(parts[0]);
                }
            }, monitor);
        } catch (IOException e) {
            throw Activator.error("adb tidak bisa dijalankan: " + e.getMessage(), e);
        }
        return serials;
    }
}
