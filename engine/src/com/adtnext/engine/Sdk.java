package com.adtnext.engine;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/** Isi SDK yang terpasang, dibaca dari folder (tidak butuh internet). */
public final class Sdk {
    private Sdk() {
    }

    private static List<File> sorted(File dir, String mustContain) {
        File[] found = dir.listFiles(f -> new File(f, mustContain).isFile());
        if (found == null) {
            return List.of();
        }
        Arrays.sort(found, (a, b) -> Platforms.version(a.getName()).compareTo(Platforms.version(b.getName())));
        return Arrays.asList(found);
    }

    /** Folder platforms/android-*, urut dari terlama. */
    public static List<File> platforms(File sdk) {
        return sorted(new File(sdk, "platforms"), "android.jar");
    }

    /** Build-Tools yang punya d8 (28 ke atas), urut dari terlama. */
    public static List<File> buildTools(File sdk) {
        return sorted(new File(sdk, "build-tools"), "lib/d8.jar");
    }

    /** "android-37.0" menjadi 37; 0 kalau tidak dikenali. */
    public static int api(String platform) {
        String last = platform.substring(platform.lastIndexOf('-') + 1).trim();
        return last.matches("\\d{1,3}(\\.\\d+)?") ? (int) Double.parseDouble(last) : 0;
    }
}
