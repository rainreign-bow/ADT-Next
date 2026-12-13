package com.adtnext.eclipse;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import com.adtnext.engine.Sdk;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.resources.WorkspaceJob;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.List;
import org.eclipse.ui.dialogs.ElementListSelectionDialog;
import org.eclipse.ui.dialogs.PropertyPage;
import org.eclipse.jface.viewers.LabelProvider;

/** Tab "Android" di Properties project, seperti ADT lama. Menulis ke project.properties. */
public class AndroidPropertyPage extends PropertyPage {
    private static final String LATEST = "(terbaru yang terpasang)";
    private static final String MANIFEST = "(ikuti manifest)";
    private static final String AUTO = "(otomatis)";
    private static final String REFERENCE = "android.library.reference.";

    private Combo platform;
    private Combo minSdk;
    private Combo targetSdk;
    private Combo buildTools;
    private Button library;
    private List libraries;

    private IProject project() {
        return Adapters.adapt(getElement(), IProject.class);
    }

    @Override
    protected Control createContents(Composite parent) {
        Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(2, false));
        if (!project().getFile("AndroidManifest.xml").exists()) {
            new Label(area, SWT.NONE).setText("Bukan project Android (tidak ada AndroidManifest.xml).");
            setValid(false);
            return area;
        }
        platform = combo(area, "Compile dengan (build target):", SWT.READ_ONLY);
        minSdk = combo(area, "Minimum SDK:", SWT.DROP_DOWN);
        targetSdk = combo(area, "Target SDK:", SWT.DROP_DOWN);
        buildTools = combo(area, "Build-Tools:", SWT.READ_ONLY);

        Button manager = new Button(area, SWT.PUSH);
        manager.setText("SDK Manager...");
        manager.addListener(SWT.Selection, e -> {
            new SdkDialog(getShell()).open();
            String[] keep = { platform.getText(), buildTools.getText() };
            fillSdk();
            select(platform, keep[0]);
            select(buildTools, keep[1]);
        });
        new Label(area, SWT.NONE);

        library = new Button(area, SWT.CHECK);
        library.setText("Is Library");
        library.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        Label caption = new Label(area, SWT.NONE);
        caption.setText("Library project yang dipakai:");
        caption.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        libraries = new List(area, SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.heightHint = 90;
        libraries.setLayoutData(data);
        Composite side = new Composite(area, SWT.NONE);
        side.setLayout(new GridLayout());
        side.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
        button(side, "Tambah...", this::addLibrary);
        button(side, "Buang", () -> {
            if (libraries.getSelectionIndex() >= 0) {
                libraries.remove(libraries.getSelectionIndex());
            }
        });
        load();
        return area;
    }

    private static Combo combo(Composite area, String caption, int style) {
        new Label(area, SWT.NONE).setText(caption);
        Combo combo = new Combo(area, style);
        combo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        return combo;
    }

    private static void button(Composite parent, String text, Runnable action) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(text);
        button.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        button.addListener(SWT.Selection, e -> action.run());
    }

    private void fillSdk() {
        File sdk = new File(Activator.get().getPreferenceStore().getString(PrefPage.SDK));
        platform.setItems(LATEST);
        Sdk.platforms(sdk).forEach(f -> platform.add(f.getName()));
        buildTools.setItems(AUTO);
        Sdk.buildTools(sdk).forEach(f -> buildTools.add(f.getName()));
    }

    /** Nilai yang tidak terpasang tetap ditampilkan supaya tidak diam-diam berubah. */
    private static void select(Combo combo, String value) {
        if (combo.indexOf(value) < 0) {
            combo.add(value);
        }
        combo.select(combo.indexOf(value));
    }

    private void load() {
        Properties p;
        try {
            p = ProjectSetup.properties(project());
        } catch (CoreException e) {
            setErrorMessage(e.getStatus().getMessage());
            setValid(false);
            return;
        }
        fillSdk();
        select(platform, p.getProperty("compile.platform", p.getProperty("target", LATEST)));
        select(buildTools, p.getProperty("build.tools", AUTO));
        for (Combo combo : new Combo[] { minSdk, targetSdk }) {
            combo.setItems(MANIFEST, "16", "19", "21", "23", "24", "26", "28", "29", "30", "31", "33", "34",
                    "35", "36", "37");
        }
        minSdk.setText(p.getProperty("min.sdk", MANIFEST));
        targetSdk.setText(p.getProperty("target.sdk", MANIFEST));
        library.setSelection("true".equals(p.getProperty("android.library")));
        libraries.removeAll();
        for (int i = 1; p.getProperty(REFERENCE + i) != null; i++) {
            libraries.add(p.getProperty(REFERENCE + i));
        }
    }

    private void addLibrary() {
        java.util.List<IProject> candidates = new java.util.ArrayList<>();
        for (IProject other : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
            if (other.isOpen() && !other.equals(project()) && other.getFile("AndroidManifest.xml").exists()) {
                candidates.add(other);
            }
        }
        ElementListSelectionDialog dialog = new ElementListSelectionDialog(getShell(), new LabelProvider() {
            @Override
            public String getText(Object element) {
                return ((IProject) element).getName();
            }
        });
        dialog.setTitle("Tambah library project");
        dialog.setMessage("Project Android yang terbuka di workspace:");
        dialog.setElements(candidates.toArray());
        if (dialog.open() == org.eclipse.jface.window.Window.OK) {
            IProject chosen = (IProject) dialog.getFirstResult();
            String path = relative(project().getLocation().toFile(), chosen.getLocation().toFile());
            if (libraries.indexOf(path) < 0) {
                libraries.add(path);
            }
        }
    }

    /** Path relatif seperti ADT; beda drive di Windows memakai path penuh. */
    static String relative(File from, File to) {
        try {
            return from.toPath().relativize(to.toPath()).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            return to.getAbsolutePath().replace('\\', '/');
        }
    }

    private static boolean valid(String value) {
        return value.equals(MANIFEST) || value.matches("[1-9]\\d?");
    }

    @Override
    public boolean performOk() {
        if (platform == null) {
            return true;
        }
        if (!valid(minSdk.getText().trim()) || !valid(targetSdk.getText().trim())) {
            setErrorMessage("Min/Target SDK harus angka level API.");
            return false;
        }
        try {
            save(project(), platform.getText(), minSdk.getText().trim(), targetSdk.getText().trim(),
                    buildTools.getText(), library.getSelection(), libraries.getItems());
            return true;
        } catch (CoreException e) {
            setErrorMessage(e.getStatus().getMessage());
            return false;
        }
    }

    static void save(IProject project, String platform, String min, String target, String tools,
            boolean isLibrary, String[] references) throws CoreException {
        Properties p = ProjectSetup.properties(project);
        p.remove("compile.platform");
        set(p, "target", platform.equals(LATEST) ? null : platform);
        set(p, "min.sdk", min.equals(MANIFEST) ? null : min);
        set(p, "target.sdk", target.equals(MANIFEST) ? null : target);
        set(p, "build.tools", tools.equals(AUTO) ? null : tools);
        set(p, "android.library", isLibrary ? "true" : null);
        p.stringPropertyNames().stream().filter(k -> k.startsWith(REFERENCE)).forEach(p::remove);
        for (int i = 0; i < references.length; i++) {
            p.setProperty(REFERENCE + (i + 1), references[i]);
        }
        StringWriter out = new StringWriter();
        try {
            p.store(out, "ADT Next");
        } catch (IOException e) {
            throw Activator.error("Gagal menulis project.properties", e);
        }
        IFile file = project.getFile("project.properties");
        ByteArrayInputStream in = new ByteArrayInputStream(out.toString().getBytes(StandardCharsets.ISO_8859_1));
        if (file.exists()) {
            file.setContents(in, true, true, null);
        } else {
            file.create(in, true, null);
        }
        WorkspaceJob job = new WorkspaceJob("ADT Next: terapkan setelan " + project.getName()) {
            @Override
            public IStatus runInWorkspace(IProgressMonitor monitor) throws CoreException {
                AndroidClasspath.refresh(project);
                project.build(IncrementalProjectBuilder.FULL_BUILD, monitor);
                return Status.OK_STATUS;
            }
        };
        job.setRule(ResourcesPlugin.getWorkspace().getRoot());
        job.schedule();
    }

    private static void set(Properties p, String key, String value) {
        if (value == null) {
            p.remove(key);
        } else {
            p.setProperty(key, value);
        }
    }

    @Override
    protected void performDefaults() {
        if (platform != null) {
            load();
        }
        super.performDefaults();
    }
}
