package com.adtnext.eclipse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import javax.xml.parsers.DocumentBuilderFactory;

import com.adtnext.engine.Sdk;
import org.eclipse.core.resources.ICommand;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Membuat project baru atau mengubah project yang sudah ada. */
public final class ProjectSetup {
    private ProjectSetup() {
    }

    static Properties properties(IProject project) throws CoreException {
        Properties result = new Properties();
        IFile file = project.getFile("project.properties");
        if (file.exists()) {
            try (InputStream in = file.getContents(true)) {
                result.load(in);
            } catch (IOException e) {
                throw Activator.error("project.properties tidak terbaca", e);
            }
        }
        return result;
    }

    public static void create(IProject project, String pkg, String label, int minSdk,
            String platform, boolean appCompat, IProgressMonitor monitor) throws CoreException {
        project.create(monitor);
        project.open(monitor);
        String source = "src/" + pkg.replace('.', '/') + "/MainActivity.java";
        write(project, "AndroidManifest.xml", Templates.MANIFEST.replace("{pkg}", pkg), monitor);
        write(project, "res/values/strings.xml", Templates.STRINGS.replace("{label}", escape(label)), monitor);
        write(project, "res/layout/activity_main.xml", Templates.LAYOUT, monitor);
        write(project, source, Templates.ACTIVITY.replace("{pkg}", pkg), monitor);
        write(project, ".gitignore", "/bin/\n/build/\n/gen/\nlocal.properties\n", monitor);
        if (appCompat) {
            write(project, "ivy.xml", Templates.IVY, monitor);
            write(project, "AndroidManifest.xml", Templates.MANIFEST.replace("{pkg}", pkg).replace(
                    "@android:style/Theme.Material.Light", "@style/Theme.AppCompat.Light"), monitor);
            write(project, source, Templates.ACTIVITY.replace("{pkg}", pkg)
                    .replace("android.app.Activity", "androidx.appcompat.app.AppCompatActivity")
                    .replace("extends Activity", "extends AppCompatActivity"), monitor);
        }
        convert(project, Map.of("app.package", pkg, "app.activity", ".MainActivity",
                "min.sdk", String.valueOf(minSdk), "target", platform,
                "target.sdk", String.valueOf(Sdk.api(platform))), monitor);
    }

    static void setTarget(IProject project, String target, IProgressMonitor monitor) throws CoreException {
        Properties properties = properties(project);
        properties.setProperty("target.sdk", target);
        java.io.StringWriter out = new java.io.StringWriter();
        try {
            properties.store(out, "ADT Next");
        } catch (IOException e) {
            throw Activator.error("Gagal menulis project.properties", e);
        }
        write(project, "project.properties", out.toString(), monitor);
    }

    /** Menambahkan nature, builder, classpath, dan project.properties. Nilai lama dipertahankan. */
    public static void convert(IProject project, Map<String, String> values, IProgressMonitor monitor)
            throws CoreException {
        if (!project.getFile("AndroidManifest.xml").exists()) {
            throw Activator.error("AndroidManifest.xml tidak ada di root project.", null);
        }
        for (String name : new String[] { "src", "gen", "res", "libs" }) {
            mkdirs(project.getFolder(name), monitor);
        }
        writeProperties(project, values, monitor);

        IProjectDescription description = project.getDescription();
        List<String> natures = new ArrayList<>(List.of(description.getNatureIds()));
        for (String nature : new String[] { AndroidNature.ID, JavaCore.NATURE_ID }) {
            if (!natures.contains(nature)) {
                natures.add(nature);
            }
        }
        description.setNatureIds(natures.toArray(new String[0]));
        project.setDescription(description, monitor);

        // Builder resource harus jalan sebelum compiler Java.
        description = project.getDescription();
        List<ICommand> commands = new ArrayList<>(List.of(description.getBuildSpec()));
        commands.removeIf(c -> c.getBuilderName().equals(ResourceBuilder.ID));
        ICommand builder = description.newCommand();
        builder.setBuilderName(ResourceBuilder.ID);
        commands.add(0, builder);
        description.setBuildSpec(commands.toArray(new ICommand[0]));
        project.setDescription(description, monitor);

        IJavaProject java = JavaCore.create(project);
        java.setRawClasspath(new IClasspathEntry[] {
                JavaCore.newSourceEntry(project.getFolder("src").getFullPath()),
                JavaCore.newSourceEntry(project.getFolder("gen").getFullPath()),
                JavaCore.newContainerEntry(AndroidClasspath.PATH) },
                project.getFolder("bin").getFullPath(), monitor);
        for (String option : new String[] { JavaCore.COMPILER_COMPLIANCE, JavaCore.COMPILER_SOURCE,
                JavaCore.COMPILER_CODEGEN_TARGET_PLATFORM }) {
            java.setOption(option, JavaCore.VERSION_1_8);
        }
    }

    private static void writeProperties(IProject project, Map<String, String> values,
            IProgressMonitor monitor) throws CoreException {
        Properties properties = properties(project);
        Map<String, String> defaults = new java.util.LinkedHashMap<>();
        defaults.put("version.code", "1");
        defaults.put("version.name", "1.0");
        // Project lama sudah punya "target=android-N"; selain itu pakai platform terbaru.
        if (!properties.containsKey("target")) {
            List<java.io.File> installed = Sdk.platforms(new java.io.File(
                    Activator.get().getPreferenceStore().getString(PrefPage.SDK)));
            if (!installed.isEmpty()) {
                defaults.put("target", installed.get(installed.size() - 1).getName());
            }
        }
        if (!properties.containsKey("app.package") || !properties.containsKey("app.activity")) {
            readManifest(project, defaults);
        }
        defaults.putAll(values);
        defaults.forEach(properties::putIfAbsent);
        java.io.StringWriter out = new java.io.StringWriter();
        try {
            properties.store(out, "ADT Next");
        } catch (IOException e) {
            throw Activator.error("Gagal menulis project.properties", e);
        }
        write(project, "project.properties", out.toString(), monitor);
    }

    private static void readManifest(IProject project, Map<String, String> into) throws CoreException {
        try (InputStream in = project.getFile("AndroidManifest.xml").getContents(true)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Document xml = factory.newDocumentBuilder().parse(in);
            into.put("app.package", xml.getDocumentElement().getAttribute("package"));
            NodeList categories = xml.getElementsByTagName("category");
            for (int i = 0; i < categories.getLength(); i++) {
                Element category = (Element) categories.item(i);
                if (category.getAttribute("android:name").endsWith("category.LAUNCHER")) {
                    Element activity = (Element) category.getParentNode().getParentNode();
                    into.put("app.activity", activity.getAttribute("android:name"));
                }
            }
        } catch (Exception e) {
            throw Activator.error("AndroidManifest.xml tidak bisa dibaca: " + e.getMessage(), e);
        }
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("&", "&amp;").replace("<", "&lt;")
                .replace("'", "\\'").replace("\"", "\\\"");
    }

    private static void write(IProject project, String path, String content, IProgressMonitor monitor)
            throws CoreException {
        IFile file = project.getFile(path);
        mkdirs(file.getParent(), monitor);
        InputStream in = new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
        if (file.exists()) {
            file.setContents(in, true, true, monitor);
        } else {
            file.create(in, true, monitor);
        }
    }

    private static void mkdirs(IContainer container, IProgressMonitor monitor) throws CoreException {
        if (container instanceof IFolder && !container.exists()) {
            mkdirs(container.getParent(), monitor);
            IFolder folder = (IFolder) container;
            if (folder.getLocation().toFile().isDirectory()) {
                folder.refreshLocal(IFolder.DEPTH_INFINITE, monitor);
            } else {
                folder.create(true, true, monitor);
            }
        }
    }
}
