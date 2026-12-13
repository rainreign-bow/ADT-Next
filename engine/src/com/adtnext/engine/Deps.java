package com.adtnext.engine;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Menyelesaikan ivy.xml dengan Apache Ivy. Hasil disimpan per project dan dipakai ulang. */
public class Deps {
    public static List<File> resolve(File project, File ivyJar, File home, boolean offline) {
        File ivy = new File(project, "ivy.xml");
        List<File> result = new ArrayList<>();
        if (!ivy.isFile()) {
            return result;
        }
        File out = new File(project, "build/adtnext/deps");
        File stamp = new File(project, "build/adtnext/deps.stamp");
        File repo = new File(home, "repo");
        repo.mkdirs();
        String hash = hash(ivy, new File(project, "ivysettings.xml"));
        try {
            if (!stamp.isFile() || !Files.readString(stamp.toPath()).equals(hash)) {
                run(project, ivyJar, home, ivy, out, offline);
                Files.writeString(stamp.toPath(), hash);
            }
        } catch (IOException e) {
            throw new Fail("Ivy gagal: " + e.getMessage());
        }
        File[] files = out.listFiles((d, n) -> n.endsWith(".jar") || n.endsWith(".aar"));
        if (files != null) {
            Arrays.sort(files);
            result.addAll(Arrays.asList(files));
        }
        return result;
    }

    private static void run(File project, File ivyJar, File home, File ivy, File out, boolean offline)
            throws IOException {
        Tools.delete(out);
        out.mkdirs();
        File settings = new File(project, "ivysettings.xml");
        if (!settings.isFile()) {
            settings = new File(out.getParentFile(), "ivysettings.xml");
            Files.writeString(settings.toPath(), settings(home, offline));
        }
        System.out.println("Menyelesaikan dependency" + (offline ? " (offline)" : "") + "...");
        Tools.run(project, List.of(Tools.java(), "-jar", ivyJar.getPath(),
                "-settings", settings.getPath(), "-ivy", ivy.getPath(), "-confs", "default",
                "-cache", new File(home, "ivy-cache").getPath(),
                "-retrieve", out.getPath().replace('\\', '/') + "/[organisation]-[artifact]-[revision].[ext]",
                "-types", "jar", "aar", "bundle"));
    }

    /** Offline: alamat online diganti folder kosong; cache Ivy tetap dipakai. */
    private static String settings(File home, boolean offline) {
        String repo = new File(home, "repo").toURI().toString();
        String google = offline ? new File(home, "offline").toURI().toString() : "https://dl.google.com/dl/android/maven2/";
        String central = offline ? google : "https://repo1.maven.org/maven2/";
        return """
                <ivysettings>
                  <settings defaultResolver="chain"/>
                  <resolvers>
                    <chain name="chain" returnFirst="true">
                      <ibiblio name="local" m2compatible="true" root="%s"/>
                      <ibiblio name="google" m2compatible="true" root="%s"/>
                      <ibiblio name="central" m2compatible="true" root="%s"/>
                    </chain>
                  </resolvers>
                </ivysettings>
                """.formatted(repo, google, central);
    }

    private static String hash(File... files) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (File f : files) {
                if (f.isFile()) {
                    digest.update(Files.readAllBytes(f.toPath()));
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new Fail("Tidak bisa membaca ivy.xml: " + e.getMessage());
        }
    }
}
