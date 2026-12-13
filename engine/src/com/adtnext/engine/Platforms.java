package com.adtnext.engine;

import java.io.File;
import java.util.Arrays;
import java.util.Properties;

/** Memilih platform; dipakai mesin build dan editor supaya hasilnya sama. */
public final class Platforms {
    private Platforms() {
    }

    public static String version(String name) {
        StringBuilder b = new StringBuilder();
        for (String part : name.split("\\D+")) {
            if (!part.isEmpty()) {
                b.append(String.format("%06d.", Integer.parseInt(part)));
            }
        }
        return b.toString();
    }

    /** android.jar, atau null kalau SDK tidak punya platform. */
    public static File pick(File sdk, Properties props, File project) {
        String declared = props.getProperty("compile.platform", props.getProperty("target", ""));
        File exact = new File(sdk, "platforms/" + declared + "/android.jar");
        File[] all = new File(sdk, "platforms").listFiles(f -> new File(f, "android.jar").isFile());
        if (all == null || all.length == 0) {
            return null;
        }
        Arrays.sort(all, (a, b) -> version(a.getName()).compareTo(version(b.getName())));
        // Pilihan project selalu dipakai kalau terpasang; selain itu platform terbaru.
        if (exact.isFile()) {
            return exact;
        }
        return new File(all[all.length - 1], "android.jar");
    }
}
