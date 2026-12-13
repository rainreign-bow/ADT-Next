package com.adtnext.engine;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class Tools {
    private Tools() {
    }

    static boolean windows() {
        return File.separatorChar == '\\';
    }

    static String java() {
        return new File(System.getProperty("java.home"), "bin/java").getPath();
    }

    static String run(File dir, List<String> command) {
        try {
            Process p = new ProcessBuilder(command).directory(dir).redirectErrorStream(true).start();
            p.getOutputStream().close();
            String out = new String(p.getInputStream().readAllBytes(), Charset.defaultCharset());
            int exit = p.waitFor();
            if (!out.isBlank()) {
                System.out.print(out);
            }
            if (exit != 0) {
                throw new Fail("Perintah gagal (" + exit + "): " + new File(command.get(0)).getName());
            }
            return out;
        } catch (IOException | InterruptedException e) {
            throw new Fail("Tidak bisa menjalankan " + command.get(0) + ": " + e.getMessage());
        }
    }

    static List<File> files(File dir, String suffix) {
        List<File> list = new ArrayList<>();
        if (dir.isDirectory()) {
            try (Stream<java.nio.file.Path> s = Files.walk(dir.toPath())) {
                s.filter(Files::isRegularFile).map(java.nio.file.Path::toFile)
                        .filter(f -> f.getName().endsWith(suffix)).sorted().forEach(list::add);
            } catch (IOException e) {
                throw new Fail("Tidak bisa membaca folder " + dir);
            }
        }
        return list;
    }

    static void delete(File f) {
        if (!f.exists()) {
            return;
        }
        try (Stream<java.nio.file.Path> s = Files.walk(f.toPath())) {
            s.sorted(Comparator.reverseOrder()).map(java.nio.file.Path::toFile).forEach(File::delete);
        } catch (IOException e) {
            throw new Fail("Tidak bisa menghapus " + f);
        }
    }

    static void unzip(File zip, File into) {
        try (ZipFile z = new ZipFile(zip)) {
            String root = into.getCanonicalPath() + File.separator;
            Enumeration<? extends ZipEntry> entries = z.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                File target = new File(into, e.getName());
                if (!target.getCanonicalPath().startsWith(root)) {
                    throw new Fail("Isi arsip mencurigakan: " + zip);
                }
                if (!e.isDirectory()) {
                    target.getParentFile().mkdirs();
                    try (InputStream in = z.getInputStream(e)) {
                        Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        } catch (IOException e) {
            throw new Fail("Tidak bisa membuka " + zip + ": " + e.getMessage());
        }
    }
}
