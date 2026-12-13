package com.adtnext.engine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import javax.tools.ToolProvider;

/** java com.adtnext.engine.Build TARGET PROJECT. Target: resources, debug, install, run, clean. */
public class Build {
    private final File project;
    private final File sdk = new File(required("adtnext.sdk"));
    private final File out;
    private final File gen;
    private final List<Module> modules;
    private final Module app;
    private final List<File> jars = new ArrayList<>();
    private final List<Module> aarModules = new ArrayList<>();
    private final List<File> aars = new ArrayList<>();
    private File buildTools;
    private File androidJar;
    private int minSdk;
    private int targetSdk;

    public static void main(String[] args) {
        try {
            new Build(new File(args[1])).execute(args[0]);
        } catch (Fail e) {
            System.out.println("GAGAL: " + e.getMessage());
            System.exit(1);
        }
    }

    private static String required(String key) {
        String v = System.getProperty(key, "");
        if (v.isBlank() || v.startsWith("${")) {
            throw new Fail("Lokasi Android SDK belum diisi.");
        }
        return v;
    }

    private Build(File dir) {
        project = Module.canonical(dir);
        out = new File(project, "build/adtnext");
        gen = new File(project, "gen");
        modules = Module.graph(project);
        app = modules.get(modules.size() - 1);
    }

    private void execute(String target) {
        if (target.equals("clean")) {
            Tools.delete(new File(project, "build"));
            return;
        }
        if (!target.equals("resources") && "true".equals(app.props.getProperty("android.library"))) {
            throw new Fail("Ini library project. Jalankan project aplikasi yang memakainya.");
        }
        configure();
        collectDependencies();
        // Ditulis sebelum aapt2: editor tetap mengenali AndroidX walau resource masih error.
        writeClasspath();
        File base = resources();
        if (target.equals("resources")) {
            return;
        }
        File apk = pack(base, compileAndDex());
        File signed = sign(apk);
        System.out.println("APK siap: " + signed);
        if (target.equals("install") || target.equals("run")) {
            deploy(signed, target.equals("run"));
        }
    }

    // ---- konfigurasi -------------------------------------------------------

    private void configure() {
        org.w3c.dom.Element manifest = app.manifest().getDocumentElement();
        int manifestMin = 0;
        int manifestTarget = 0;
        org.w3c.dom.NodeList uses = manifest.getElementsByTagName("uses-sdk");
        if (uses.getLength() > 0) {
            org.w3c.dom.Element e = (org.w3c.dom.Element) uses.item(0);
            manifestMin = number(e.getAttribute("android:minSdkVersion"));
            manifestTarget = number(e.getAttribute("android:targetSdkVersion"));
        }
        androidJar = platform();
        String declared = app.props.getProperty("compile.platform", app.props.getProperty("target", ""));
        if (!declared.isEmpty() && !declared.equals(androidJar.getParentFile().getName())) {
            System.out.println("Catatan: platform " + declared + " tidak terpasang, dipakai "
                    + androidJar.getParentFile().getName());
        }
        int declaredMin = number(app.props.getProperty("min.sdk", ""));
        declaredMin = declaredMin > 0 ? declaredMin : manifestMin;
        minSdk = declaredMin > 0 ? declaredMin : 21;
        int chosen = number(app.props.getProperty("target.sdk", ""));
        int api = Sdk.api(androidJar.getParentFile().getName());
        int target = chosen > 0 ? chosen : manifestTarget > 0 ? manifestTarget : api > 0 ? api : minSdk;
        targetSdk = Math.max(target, minSdk);
        if (target < 24 && chosen == 0) {
            // Android 15+ menolak memasang app dengan target di bawah 24.
            targetSdk = Math.max(24, minSdk);
            System.out.println("Catatan: targetSdk " + target + " dinaikkan ke " + targetSdk
                    + " untuk build ini. Pilih sendiri di Properties > Android bila perlu.");
        } else if (targetSdk < 24) {
            System.out.println("Catatan: targetSdk " + targetSdk + " ditolak HP Android 15 ke atas.");
        }
        List<File> tools = Sdk.buildTools(sdk);
        if (tools.isEmpty()) {
            throw new Fail("Build-Tools (28 ke atas) tidak ada. Pasang lewat ADT Next > SDK Manager.");
        }
        String wanted = app.props.getProperty("build.tools", "");
        File exact = new File(sdk, "build-tools/" + wanted);
        if (!wanted.isEmpty() && !tools.contains(exact)) {
            System.out.println("Catatan: Build-Tools " + wanted + " tidak terpasang, dipakai "
                    + tools.get(tools.size() - 1).getName());
        }
        buildTools = tools.contains(exact) ? exact : tools.get(tools.size() - 1);
    }

    private File platform() {
        File jar = Platforms.pick(sdk, app.props, project);
        if (jar == null) {
            throw new Fail("Belum ada platform Android. Pasang lewat ADT Next > SDK Manager.");
        }
        return jar;
    }

    private static int number(String s) {
        String t = s.trim();
        return t.matches("\\d{1,3}") ? Integer.parseInt(t) : 0;
    }

    // ---- dependency --------------------------------------------------------

    private void collectDependencies() {
        Map<String, File> found = new LinkedHashMap<>();
        File home = new File(System.getProperty("adtnext.home",
                new File(System.getProperty("user.home"), ".adtnext").getPath()));
        List<File> all = new ArrayList<>();
        // Aplikasi didahulukan supaya versinya menang atas JAR bernama sama di library.
        for (int i = modules.size() - 1; i >= 0; i--) {
            File[] libs = modules.get(i).file("libs").listFiles(
                    (d, n) -> n.endsWith(".jar") || n.endsWith(".aar"));
            if (libs != null) {
                Arrays.sort(libs);
                all.addAll(Arrays.asList(libs));
            }
        }
        // ivy.xml aplikasi didahulukan; library project boleh punya ivy.xml sendiri.
        Set<String> artifacts = new HashSet<>();
        for (int i = modules.size() - 1; i >= 0; i--) {
            List<File> resolved = Deps.resolve(modules.get(i).dir,
                    new File(System.getProperty("adtnext.ivy", "ivy.jar")), home,
                    Boolean.getBoolean("adtnext.offline"));
            Set<String> mine = new HashSet<>();
            for (File f : resolved) {
                String artifact = f.getName().replaceFirst("-\\d[\\w.]*(-[A-Za-z0-9]+)?\\.(jar|aar)$", "");
                if (!artifacts.contains(artifact)) {
                    all.add(f);
                    mine.add(artifact);
                }
            }
            artifacts.addAll(mine);
        }
        for (File f : all) {
            File previous = found.putIfAbsent(f.getName(), f);
            if (previous != null && previous.length() != f.length()) {
                System.out.println("Catatan: " + f.getName() + " ada dua versi, dipakai " + previous);
            }
        }
        for (File f : found.values()) {
            if (f.getName().endsWith(".aar")) {
                explode(f);
            } else {
                jars.add(f);
            }
        }
    }

    /** Diekstrak ulang hanya kalau AAR berubah, supaya JAR yang sedang dibuka editor tidak diganti. */
    private void explode(File aar) {
        String name = aar.getName().replace(".aar", "");
        File into = new File(out, "aar/" + name);
        File stamp = new File(into, ".stamp");
        File classes = new File(into, name + ".jar");
        String state = aar.getAbsolutePath() + " " + aar.length() + " " + aar.lastModified();
        try {
            if (!stamp.isFile() || !Files.readString(stamp.toPath()).equals(state)) {
                Tools.delete(into);
                Tools.unzip(aar, into);
                File raw = new File(into, "classes.jar");
                if (raw.isFile()) {
                    Files.move(raw.toPath(), classes.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                write(stamp, state);
            }
        } catch (IOException e) {
            throw new Fail("Tidak bisa mengekstrak " + aar.getName() + ": " + e.getMessage());
        }
        aars.add(into);
        if (classes.isFile()) {
            jars.add(classes);
        }
        jars.addAll(Tools.files(new File(into, "libs"), ".jar"));
    }

    // ---- resource ----------------------------------------------------------

    private File resources() {
        out.mkdirs();
        gen.mkdirs();
        String aapt2 = new File(buildTools, "aapt2" + (Tools.windows() ? ".exe" : "")).getPath();
        List<File> resDirs = new ArrayList<>();
        List<File> manifests = new ArrayList<>();
        List<String> packages = new ArrayList<>();
        String pkg = app.packageName();
        for (File aar : aars) {
            resDirs.add(new File(aar, "res"));
            File m = new File(aar, "AndroidManifest.xml");
            if (m.isFile()) {
                manifests.add(m);
                String p = Module.parse(m).getDocumentElement().getAttribute("package");
                if (!p.isEmpty() && new File(aar, "R.txt").length() > 0) {
                    if (!packages.contains(p) && !p.equals(pkg)) {
                        packages.add(p);
                    }
                }
            }
        }
        for (Module m : modules) {
            resDirs.add(m.file("res"));
            if (m != app) {
                manifests.add(m.file("AndroidManifest.xml"));
                packages.add(m.packageName());
            }
        }
        File manifest = new File(out, "AndroidManifest.xml");
        ManifestMerger.merge(app.file("AndroidManifest.xml"), manifests, pkg, minSdk, targetSdk, manifest);

        List<String> link = new ArrayList<>(List.of(aapt2, "link", "-o", new File(out, "base.apk").getPath(),
                "-I", androidJar.getPath(), "--manifest", manifest.getPath(), "--java", gen.getPath(),
                "--debug-mode", "--auto-add-overlay", "--no-version-vectors",
                "--version-code", app.props.getProperty("version.code", "1"),
                "--version-name", app.props.getProperty("version.name", "1.0")));
        if (!packages.isEmpty()) {
            link.add("--extra-packages");
            link.add(String.join(":", packages));
        }
        int index = 0;
        for (File res : resDirs) {
            if (res.isDirectory() && !Tools.files(res, "").isEmpty()) {
                File zip = new File(out, "res" + (index++) + ".zip");
                zip.delete();
                Tools.run(project, List.of(aapt2, "compile", "--legacy", "--dir", res.getPath(),
                        "-o", zip.getPath()));
                link.add("-R");
                link.add(zip.getPath());
            }
        }
        List<File> assets = new ArrayList<>();
        aars.forEach(a -> assets.add(new File(a, "assets")));
        modules.forEach(m -> assets.add(m.file("assets")));
        for (File a : assets) {
            if (a.isDirectory()) {
                link.add("-A");
                link.add(a.getPath());
            }
        }
        Tools.run(project, link);
        writeBuildConfig(pkg);
        copyToLibraries();
        return new File(out, "base.apk");
    }

    private void writeBuildConfig(String pkg) {
        List<String> packages = new ArrayList<>(List.of(pkg));
        modules.stream().filter(m -> m != app).forEach(m -> packages.add(m.packageName()));
        for (String p : packages) {
            File f = new File(gen, p.replace('.', '/') + "/BuildConfig.java");
            f.getParentFile().mkdirs();
            write(f, "/** Dibuat ADT Next. */\npackage " + p + ";\n\npublic final class BuildConfig {\n"
                    + "    public static final boolean DEBUG = true;\n}\n");
        }
    }

    /** Seperti ADT: library project mendapat R.java di gen/ miliknya, supaya editornya bersih. */
    private void copyToLibraries() {
        for (Module m : modules) {
            if (m == app) {
                continue;
            }
            for (String name : List.of("R.java", "BuildConfig.java")) {
                String path = m.packageName().replace('.', '/') + "/" + name;
                File from = new File(gen, path);
                File to = new File(m.file("gen"), path);
                if (from.isFile()) {
                    to.getParentFile().mkdirs();
                    try {
                        Files.copy(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException e) {
                        throw new Fail("Tidak bisa menulis " + to);
                    }
                }
            }
        }
    }

    /** Daftar JAR untuk editor Eclipse, juga untuk library project yang dipakai. */
    private void writeClasspath() {
        StringBuilder b = new StringBuilder();
        jars.forEach(j -> b.append(j.getAbsolutePath()).append('\n'));
        for (Module m : modules) {
            File folder = new File(m.dir, "build/adtnext");
            folder.mkdirs();
            write(new File(folder, "classpath.txt"), b.toString());
        }
    }

    private static void write(File f, String text) {
        try {
            Files.writeString(f.toPath(), text);
        } catch (IOException e) {
            throw new Fail("Tidak bisa menulis " + f);
        }
    }

    // ---- compile dan dex ---------------------------------------------------

    private List<File> compileAndDex() {
        File classes = new File(out, "classes");
        Tools.delete(classes);
        classes.mkdirs();
        List<File> sources = new ArrayList<>();
        Map<String, File> unique = new LinkedHashMap<>();
        for (Module m : modules) {
            File src = m.file("src");
            for (File f : Tools.files(src, ".java")) {
                unique.put(src.toURI().relativize(f.toURI()).getPath(), f);
            }
        }
        // R.java dan BuildConfig terbaru menang atas sisa lama di gen/ milik library.
        for (File f : Tools.files(gen, ".java")) {
            unique.put(gen.toURI().relativize(f.toURI()).getPath(), f);
        }
        sources.addAll(unique.values());

        String sep = File.pathSeparator;
        File stubs = new File(buildTools, "core-lambda-stubs.jar");
        StringBuilder cp = new StringBuilder();
        jars.forEach(j -> cp.append(j.getPath()).append(sep));
        List<String> javac = new ArrayList<>(List.of("-source", "8", "-target", "8", "-g",
                "-Xlint:-options", "-encoding", Module.encodingOf(sources), "-d", classes.getPath(),
                "-bootclasspath", androidJar.getPath() + (stubs.isFile() ? sep + stubs.getPath() : ""),
                "-classpath", cp.toString()));
        sources.forEach(f -> javac.add(f.getPath()));
        if (ToolProvider.getSystemJavaCompiler() == null) {
            throw new Fail("Butuh JDK, bukan JRE.");
        }
        if (ToolProvider.getSystemJavaCompiler().run(null, System.out, System.out,
                javac.toArray(new String[0])) != 0) {
            throw new Fail("Kompilasi Java gagal.");
        }
        File appJar = new File(out, "classes.jar");
        zipClasses(classes, appJar);

        List<File> dexDirs = new ArrayList<>();
        if (minSdk < 21) {
            // Sebelum API 21 tidak ada multidex bawaan, jadi semua digabung ke satu DEX.
            List<File> all = new ArrayList<>(List.of(appJar));
            all.addAll(jars);
            File single = dex(new File(out, "dex-all"), all, List.of(), false);
            if (Tools.files(single, ".dex").size() > 1) {
                throw new Fail("Lebih dari 64K method. Naikkan Min SDK ke 21.");
            }
            dexDirs.add(single);
            return dexDirs;
        }
        dexDirs.add(dex(new File(out, "dex-app"), List.of(appJar), jars, false));
        if (!jars.isEmpty()) {
            dexDirs.add(dex(new File(out, "dex-libs"), jars, List.of(), true));
        }
        return dexDirs;
    }

    private static void zipClasses(File dir, File jar) {
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(jar))) {
            for (File f : Tools.files(dir, ".class")) {
                z.putNextEntry(new ZipEntry(dir.toURI().relativize(f.toURI()).getPath()));
                z.write(Files.readAllBytes(f.toPath()));
                z.closeEntry();
            }
        } catch (IOException e) {
            throw new Fail("Gagal membuat " + jar);
        }
    }

    /** DEX library hanya dibuat ulang kalau daftar JAR berubah. */
    private File dex(File dir, List<File> inputs, List<File> classpath, boolean cache) {
        File stampFile = new File(dir, "stamp");
        List<String> entries = new ArrayList<>();
        inputs.forEach(f -> entries.add(f.getPath() + ":" + crc(f)));
        String stamp = minSdk + "|" + buildTools + "|" + entries;
        try {
            if (cache && stampFile.isFile() && Files.readString(stampFile.toPath()).equals(stamp)) {
                return dir;
            }
        } catch (IOException e) {
            throw new Fail("Tidak bisa membaca cache dex.");
        }
        Tools.delete(dir);
        dir.mkdirs();
        List<String> d8 = new ArrayList<>(List.of(Tools.java(), "-cp",
                new File(buildTools, "lib/d8.jar").getPath(), "com.android.tools.r8.D8",
                "--debug", "--min-api", String.valueOf(minSdk), "--lib", androidJar.getPath(),
                "--output", dir.getPath()));
        for (File f : classpath) {
            d8.add("--classpath");
            d8.add(f.getPath());
        }
        inputs.forEach(f -> d8.add(f.getPath()));
        Tools.run(project, d8);
        write(stampFile, stamp);
        return dir;
    }

    private static long crc(File f) {
        CRC32 crc = new CRC32();
        try {
            crc.update(Files.readAllBytes(f.toPath()));
        } catch (IOException e) {
            throw new Fail("Tidak bisa membaca " + f);
        }
        return crc.getValue();
    }

    // ---- APK ---------------------------------------------------------------

    private File pack(File base, List<File> dexDirs) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        Map<String, Boolean> stored = new LinkedHashMap<>();
        try {
            try (ZipFile in = new ZipFile(base)) {
                for (ZipEntry e : Collections.list(in.entries())) {
                    try (InputStream is = in.getInputStream(e)) {
                        entries.put(e.getName(), is.readAllBytes());
                        stored.put(e.getName(), e.getMethod() == ZipEntry.STORED);
                    }
                }
            }
            int n = 1;
            for (File dir : dexDirs) {
                for (File dex : Tools.files(dir, ".dex")) {
                    entries.put("classes" + (n == 1 ? "" : n) + ".dex", Files.readAllBytes(dex.toPath()));
                    n++;
                }
            }
            List<File> nativeRoots = new ArrayList<>();
            modules.forEach(m -> nativeRoots.add(m.file("libs")));
            aars.forEach(a -> nativeRoots.add(new File(a, "jni")));
            for (File root : nativeRoots) {
                for (File so : Tools.files(root, ".so")) {
                    String name = "lib/" + root.toURI().relativize(so.toURI()).getPath();
                    entries.put(name, Files.readAllBytes(so.toPath()));
                    stored.put(name, true);
                }
            }
            for (File jar : jars) {
                try (ZipFile z = new ZipFile(jar)) {
                    for (ZipEntry e : Collections.list(z.entries())) {
                        String name = e.getName();
                        boolean resource = !e.isDirectory() && !name.endsWith(".class")
                                && (!name.startsWith("META-INF/") || name.startsWith("META-INF/services/"));
                        if (resource && !entries.containsKey(name)) {
                            try (InputStream is = z.getInputStream(e)) {
                                entries.put(name, is.readAllBytes());
                            }
                        }
                    }
                }
            }
            File apk = new File(out, "unaligned.apk");
            try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(apk))) {
                for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                    ZipEntry entry = new ZipEntry(e.getKey());
                    if (stored.getOrDefault(e.getKey(), false)) {
                        CRC32 crc = new CRC32();
                        crc.update(e.getValue());
                        entry.setMethod(ZipEntry.STORED);
                        entry.setSize(e.getValue().length);
                        entry.setCompressedSize(e.getValue().length);
                        entry.setCrc(crc.getValue());
                    }
                    z.putNextEntry(entry);
                    z.write(e.getValue());
                    z.closeEntry();
                }
            }
            return apk;
        } catch (IOException e) {
            throw new Fail("Gagal menyusun APK: " + e.getMessage());
        }
    }

    private File sign(File apk) {
        File aligned = new File(out, "aligned.apk");
        List<String> align = new ArrayList<>(List.of(
                new File(buildTools, "zipalign" + (Tools.windows() ? ".exe" : "")).getPath(), "-f"));
        String page = Platforms.version(buildTools.getName()).compareTo(Platforms.version("35")) >= 0 ? "-P 16" : "-p";
        String forced = System.getProperty("adtnext.zipalign", "");
        align.addAll(Arrays.asList((forced.isBlank() ? page : forced).split(" ")));
        align.addAll(List.of("4", apk.getPath(), aligned.getPath()));
        Tools.run(project, align);

        File key = new File(System.getProperty("user.home"), ".adtnext/debug.keystore");
        if (!key.isFile()) {
            key.getParentFile().mkdirs();
            Tools.run(project, List.of(new File(System.getProperty("java.home"), "bin/keytool").getPath(),
                    "-genkeypair", "-alias", "androiddebugkey", "-keyalg", "RSA", "-keysize", "2048",
                    "-validity", "10000", "-storepass", "android", "-keypass", "android",
                    "-dname", "CN=Android Debug,O=Android,C=US", "-keystore", key.getPath()));
        }
        File result = new File(project, "build/" + System.getProperty("adtnext.name", project.getName())
                + "-debug.apk");
        String signer = new File(buildTools, "lib/apksigner.jar").getPath();
        Tools.run(project, List.of(Tools.java(), "-jar", signer, "sign", "--ks", key.getPath(),
                "--ks-key-alias", "androiddebugkey", "--ks-pass", "pass:android",
                "--key-pass", "pass:android", "--out", result.getPath(), aligned.getPath()));
        Tools.run(project, List.of(Tools.java(), "-jar", signer, "verify", result.getPath()));
        return result;
    }

    private void deploy(File apk, boolean start) {
        List<String> adb = new ArrayList<>();
        adb.add(new File(sdk, "platform-tools/adb" + (Tools.windows() ? ".exe" : "")).getPath());
        String serial = System.getProperty("adtnext.device", "");
        adb.addAll(serial.isBlank() ? List.of("-d") : List.of("-s", serial));
        List<String> install = new ArrayList<>(adb);
        install.addAll(List.of("install", "-r", apk.getPath()));
        try {
            Tools.run(project, install);
        } catch (Fail e) {
            throw new Fail("Install gagal. Cek sambungan USB/Wi-Fi dan dialog di HP. Kalau tertulis "
                    + "UPDATE_INCOMPATIBLE, uninstall app lama dulu (datanya hilang).");
        }
        if (start) {
            String activity = MainLauncher.of(new File(out, "AndroidManifest.xml"));
            List<String> am = new ArrayList<>(adb);
            am.addAll(List.of("shell", "am", "start", "-n",
                    app.packageName() + "/" + activity.replace("$", "\\$")));
            Tools.run(project, am);
        }
    }

    private static final class MainLauncher {
        static String of(File manifest) {
            String name = ManifestMerger.launcher(manifest);
            if (name == null) {
                throw new Fail("App terpasang, tetapi tidak ada activity LAUNCHER untuk dibuka.");
            }
            return name;
        }
    }
}
