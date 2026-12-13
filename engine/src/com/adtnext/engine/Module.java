package com.adtnext.engine;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;

/** Satu project: aplikasi atau library project gaya ADT. Tidak pernah mengubah file aslinya. */
public class Module {
    public final File dir;
    public final Properties props = new Properties();
    public final List<Module> references = new ArrayList<>();

    private Module(File dir) {
        this.dir = dir;
    }

    public static Properties load(File file) {
        Properties p = new Properties();
        if (file.isFile()) {
            try (InputStream in = Files.newInputStream(file.toPath())) {
                p.load(in);
            } catch (IOException e) {
                throw new Fail("Tidak bisa membaca " + file + ": " + e.getMessage());
            }
        }
        return p;
    }

    /** Project utama beserta library-nya; urutan hasil: library terdalam dulu, aplikasi terakhir. */
    public static List<Module> graph(File root) {
        List<Module> ordered = new ArrayList<>();
        visit(canonical(root), ordered, new ArrayList<>());
        return ordered;
    }

    private static Module visit(File dir, List<Module> done, List<File> stack) {
        for (Module m : done) {
            if (m.dir.equals(dir)) {
                return m;
            }
        }
        if (stack.contains(dir)) {
            throw new Fail("Library project saling merujuk: " + dir);
        }
        if (!new File(dir, "AndroidManifest.xml").isFile()) {
            throw new Fail("Bukan project Android (tidak ada AndroidManifest.xml): " + dir
                    + "\nCek android.library.reference di project.properties.");
        }
        stack.add(dir);
        Module module = new Module(dir);
        module.props.putAll(load(new File(dir, "project.properties")));
        for (int i = 1; module.props.getProperty("android.library.reference." + i) != null; i++) {
            String ref = module.props.getProperty("android.library.reference." + i).trim();
            File target = new File(ref).isAbsolute() ? new File(ref) : new File(dir, ref);
            module.references.add(visit(canonical(target), done, stack));
        }
        stack.remove(dir);
        done.add(module);
        return module;
    }

    static File canonical(File f) {
        try {
            return f.getCanonicalFile();
        } catch (IOException e) {
            return f.getAbsoluteFile();
        }
    }

    public File file(String name) {
        return new File(dir, name);
    }

    public Document manifest() {
        return parse(file("AndroidManifest.xml"));
    }

    public String packageName() {
        String pkg = manifest().getDocumentElement().getAttribute("package");
        if (pkg.isEmpty()) {
            pkg = props.getProperty("app.package", "");
        }
        if (pkg.isEmpty()) {
            throw new Fail("Atribut package tidak ada di " + file("AndroidManifest.xml"));
        }
        return pkg;
    }

    public static Document parse(File file) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return f.newDocumentBuilder().parse(file);
        } catch (Exception e) {
            throw new Fail("XML rusak: " + file + ": " + e.getMessage());
        }
    }

    /** File lama ADT di Windows sering Cp1252, bukan UTF-8. */
    static String encodingOf(List<File> sources) {
        for (File f : sources) {
            try {
                StandardCharsets.UTF_8.newDecoder()
                        .decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(f.toPath())));
            } catch (java.nio.charset.CharacterCodingException e) {
                return "windows-1252";
            } catch (IOException e) {
                throw new Fail("Tidak bisa membaca " + f);
            }
        }
        return "UTF-8";
    }
}
