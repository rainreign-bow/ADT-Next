package com.adtnext.eclipse;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import com.adtnext.engine.Platforms;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.jdt.core.ClasspathContainerInitializer;
import org.eclipse.jdt.core.IClasspathContainer;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;

/** android.jar + libs/*.jar, dihitung dari Preferences sehingga .classpath tidak berisi path PC. */
public class AndroidClasspath extends ClasspathContainerInitializer {
    public static final IPath PATH = new Path("com.adtnext.eclipse.ANDROID");

    /** Dipanggil setelah Preferences berubah, supaya tidak perlu restart. */
    static void refreshAll() {
        Job.create("ADT Next: perbarui classpath", monitor -> {
            for (IProject project : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
                refresh(project);
            }
        }).schedule();
    }

    static void refresh(IProject project) throws CoreException {
        if (!project.isOpen() || !project.hasNature(JavaCore.NATURE_ID)) {
            return;
        }
        IJavaProject java = JavaCore.create(project);
        for (IClasspathEntry entry : java.getRawClasspath()) {
            IPath path = entry.getPath();
            if (entry.getEntryKind() == IClasspathEntry.CPE_CONTAINER && (path.equals(PATH)
                    || path.segment(0).startsWith("com.android.ide.eclipse.adt."))) {
                new AndroidClasspath().initialize(path, java);
            }
        }
        // JDT menyimpan cache isi JAR luar; paksa dibaca ulang.
        java.getJavaModel().refreshExternalArchives(new IJavaElement[] { java }, null);
    }

    @Override
    public void initialize(IPath containerPath, IJavaProject project) throws CoreException {
        String id = containerPath.segment(0);
        File root = project.getProject().getLocation().toFile();
        List<IClasspathEntry> entries = new ArrayList<>();
        String platform = "?";
        if (!id.endsWith("LIBRARIES") && !id.endsWith("DEPENDENCIES")) {
            String sdk = Activator.get().getPreferenceStore().getString(PrefPage.SDK);
            File android = Platforms.pick(new File(sdk), ProjectSetup.properties(project.getProject()), root);
            if (android != null) {
                entries.add(library(android));
                platform = android.getParentFile().getName();
            }
        }
        if (!id.endsWith("ANDROID_FRAMEWORK")) {
            addLibraries(project.getProject(), root, entries);
        }
        IClasspathEntry[] array = entries.toArray(new IClasspathEntry[0]);
        String description = id.endsWith("LIBRARIES") || id.endsWith("DEPENDENCIES")
                ? "Android Libraries" : "Android (" + platform + ")";
        IClasspathContainer container = new IClasspathContainer() {
            @Override
            public IClasspathEntry[] getClasspathEntries() {
                return array;
            }

            @Override
            public String getDescription() {
                return description;
            }

            @Override
            public int getKind() {
                return K_APPLICATION;
            }

            @Override
            public IPath getPath() {
                return containerPath;
            }
        };
        JavaCore.setClasspathContainer(containerPath, new IJavaProject[] { project },
                new IClasspathContainer[] { container }, null);
    }

    /** JAR dari hasil Sync terakhir (termasuk AAR dan Ivy), atau libs/ kalau belum pernah. */
    private static void addLibraries(IProject project, File root, List<IClasspathEntry> entries)
            throws CoreException {
        Set<String> names = new HashSet<>();
        File list = new File(root, "build/adtnext/classpath.txt");
        List<File> jars = new ArrayList<>();
        try {
            if (list.isFile()) {
                Files.readAllLines(list.toPath()).forEach(line -> jars.add(new File(line)));
            } else {
                File[] libs = new File(root, "libs").listFiles((dir, name) -> name.endsWith(".jar"));
                if (libs != null) {
                    jars.addAll(Arrays.asList(libs));
                }
            }
        } catch (IOException e) {
            throw Activator.error("Daftar library tidak terbaca", e);
        }
        for (File jar : jars) {
            if (jar.isFile() && names.add(jar.getAbsolutePath())) {
                entries.add(library(jar));
            }
        }
        // Library project yang juga dibuka di workspace.
        java.util.Properties props = ProjectSetup.properties(project);
        for (int i = 1; props.getProperty("android.library.reference." + i) != null; i++) {
            File target = new File(root, props.getProperty("android.library.reference." + i).trim());
            for (IProject other : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
                if (other.isOpen() && other.hasNature(JavaCore.NATURE_ID)
                        && same(other.getLocation().toFile(), target)) {
                    entries.add(JavaCore.newProjectEntry(other.getFullPath()));
                }
            }
        }
    }

    private static boolean same(File a, File b) {
        try {
            return a.getCanonicalFile().equals(b.getCanonicalFile());
        } catch (IOException e) {
            return false;
        }
    }

    private static IClasspathEntry library(File file) {
        return JavaCore.newLibraryEntry(new Path(file.getAbsolutePath()), null, null);
    }
}
