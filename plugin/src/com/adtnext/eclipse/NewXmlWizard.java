package com.adtnext.eclipse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.INewWizard;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.ide.IDE;

/** "Android XML File": pilih jenis, beri nama, file langsung berisi kerangka dan terbuka. */
public class NewXmlWizard extends Wizard implements INewWizard {
    public static class Open extends AbstractHandler {
        @Override
        public Object execute(ExecutionEvent event) {
            NewXmlWizard wizard = new NewXmlWizard();
            var selection = HandlerUtil.getCurrentSelection(event);
            wizard.init(PlatformUI.getWorkbench(), selection instanceof IStructuredSelection s
                    ? s : StructuredSelection.EMPTY);
            new WizardDialog(HandlerUtil.getActiveShell(event), wizard).open();
            return null;
        }
    }

    /** Jenis file: folder resource, pilihan root, dan isi awal. */
    enum Kind {
        LAYOUT("Layout", "layout", "LinearLayout", "RelativeLayout", "FrameLayout", "ScrollView",
                "androidx.constraintlayout.widget.ConstraintLayout", "androidx.recyclerview.widget.RecyclerView"),
        VALUES("Values (string, warna, style, dimen)", "values", "resources"),
        SHAPE("Drawable: shape", "drawable", "shape"),
        SELECTOR("Drawable: selector", "drawable", "selector"),
        VECTOR("Drawable: vector (ikon)", "drawable", "vector"),
        MENU("Menu", "menu", "menu"),
        ANIM("Animasi", "anim", "set", "alpha", "translate", "scale", "rotate"),
        COLOR("Color state list", "color", "selector"),
        XML("XML (preferences, file paths, config)", "xml", "PreferenceScreen", "paths",
                "network-security-config");

        final String label;
        final String folder;
        final String[] roots;

        Kind(String label, String folder, String... roots) {
            this.label = label;
            this.folder = folder;
            this.roots = roots;
        }

        String content(String root) {
            String ns = " xmlns:android=\"http://schemas.android.com/apk/res/android\"";
            String size = "\n    android:layout_width=\"match_parent\"\n    android:layout_height=\"match_parent\"";
            String head = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n";
            String open = head + "<" + root;
            String close = ">\n\n</" + root + ">\n";
            switch (this) {
            case LAYOUT:
                return open + ns + size
                        + (root.equals("LinearLayout") ? "\n    android:orientation=\"vertical\"" : "") + close;
            case VALUES:
                return open + close;
            case SHAPE:
                return open + ns + "\n    android:shape=\"rectangle\">\n\n    <solid android:color=\"#FFFFFF\" />\n"
                        + "    <corners android:radius=\"8dp\" />\n</shape>\n";
            case SELECTOR:
                return open + ns + ">\n\n    <item android:state_pressed=\"true\" android:drawable=\"@android:color/darker_gray\" />\n"
                        + "    <item android:drawable=\"@android:color/transparent\" />\n</selector>\n";
            case VECTOR:
                return open + ns + "\n    android:width=\"24dp\"\n    android:height=\"24dp\"\n"
                        + "    android:viewportWidth=\"24\"\n    android:viewportHeight=\"24\">\n\n"
                        + "    <path\n        android:fillColor=\"#000000\"\n        android:pathData=\"M12,2L22,22H2z\" />\n</vector>\n";
            case COLOR:
                return open + ns + ">\n\n    <item android:state_pressed=\"true\" android:color=\"#888888\" />\n"
                        + "    <item android:color=\"#000000\" />\n</selector>\n";
            default:
                // paths dan network-security-config tidak memakai namespace android.
                return open + (root.equals("paths") || root.equals("network-security-config") ? "" : ns) + close;
            }
        }
    }

    private IProject selected;
    private Page page;

    @Override
    public void init(IWorkbench workbench, IStructuredSelection selection) {
        setWindowTitle("Android XML File");
        IResource resource = Adapters.adapt(selection.getFirstElement(), IResource.class);
        if (resource != null) {
            selected = resource.getProject();
        } else if (workbench.getActiveWorkbenchWindow() != null) {
            IWorkbenchPage active = workbench.getActiveWorkbenchWindow().getActivePage();
            if (active != null && active.getActiveEditor() != null) {
                IFile file = Adapters.adapt(active.getActiveEditor().getEditorInput(), IFile.class);
                selected = file == null ? null : file.getProject();
            }
        }
    }

    @Override
    public void addPages() {
        page = new Page();
        addPage(page);
    }

    @Override
    public boolean performFinish() {
        try {
            IFile file = page.target();
            create(file.getParent());
            Kind kind = Kind.values()[page.kind.getSelectionIndex()];
            file.create(new ByteArrayInputStream(kind.content(page.root.getText().trim())
                    .getBytes(StandardCharsets.UTF_8)), false, null);
            if (PlatformUI.isWorkbenchRunning()
                    && PlatformUI.getWorkbench().getActiveWorkbenchWindow() != null) {
                IDE.openEditor(PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage(), file);
            }
            return true;
        } catch (PartInitException e) {
            return true; // File sudah dibuat; hanya editornya yang gagal terbuka.
        } catch (CoreException e) {
            page.setErrorMessage(e.getStatus().getMessage());
            return false;
        }
    }

    private static void create(IContainer folder) throws CoreException {
        if (folder instanceof IFolder f && !f.exists()) {
            create(f.getParent());
            f.create(true, true, null);
        }
    }

    private class Page extends WizardPage {
        Combo project;
        Combo kind;
        Text name;
        Combo root;
        Text qualifier;

        Page() {
            super("xml");
            setTitle("File XML Android baru");
            setDescription("File dibuat di folder res yang sesuai dengan kerangka siap pakai.");
        }

        @Override
        public void createControl(Composite parent) {
            Composite area = new Composite(parent, SWT.NONE);
            area.setLayout(new GridLayout(2, false));
            project = combo(area, "Project:", SWT.READ_ONLY);
            for (IProject p : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
                if (p.isOpen() && p.getFile("AndroidManifest.xml").exists()) {
                    project.add(p.getName());
                }
            }
            project.select(selected == null ? 0 : Math.max(0, project.indexOf(selected.getName())));
            kind = combo(area, "Jenis:", SWT.READ_ONLY);
            for (Kind k : Kind.values()) {
                kind.add(k.label);
            }
            kind.select(0);
            name = text(area, "Nama file:");
            root = combo(area, "Root element:", SWT.DROP_DOWN);
            qualifier = text(area, "Qualifier (opsional):");
            qualifier.setMessage("land, night, v31, sw600dp");
            kind.addListener(SWT.Selection, e -> {
                roots();
                validate();
            });
            roots();
            for (var widget : new org.eclipse.swt.widgets.Control[] { project, name, root, qualifier }) {
                widget.addListener(SWT.Modify, e -> validate());
            }
            setControl(area);
            validate();
            setErrorMessage(null);
            name.setFocus();
        }

        private void roots() {
            Kind k = Kind.values()[kind.getSelectionIndex()];
            root.setItems(k.roots);
            root.select(0);
        }

        private Combo combo(Composite area, String caption, int style) {
            new Label(area, SWT.NONE).setText(caption);
            Combo combo = new Combo(area, style);
            combo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            return combo;
        }

        private Text text(Composite area, String caption) {
            new Label(area, SWT.NONE).setText(caption);
            Text text = new Text(area, SWT.BORDER);
            text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            return text;
        }

        IFile target() {
            String folder = Kind.values()[kind.getSelectionIndex()].folder;
            String extra = qualifier.getText().trim();
            String file = name.getText().trim();
            if (file.endsWith(".xml")) {
                file = file.substring(0, file.length() - 4);
            }
            return ResourcesPlugin.getWorkspace().getRoot().getProject(project.getText())
                    .getFile("res/" + folder + (extra.isEmpty() ? "" : "-" + extra) + "/" + file + ".xml");
        }

        private void validate() {
            String error = null;
            if (project.getText().isEmpty()) {
                error = "Buka atau buat project Android dulu.";
            } else if (!name.getText().trim().matches("[a-z][a-z0-9_]*(\\.xml)?")) {
                error = "Nama file: huruf kecil, angka, garis bawah; diawali huruf.";
            } else if (!qualifier.getText().trim().matches("[A-Za-z0-9+-]*")) {
                error = "Qualifier tidak valid.";
            } else if (!root.getText().trim().matches("[A-Za-z_][\\w.-]*")) {
                error = "Isi root element.";
            } else if (target().exists()) {
                error = "File sudah ada.";
            }
            setErrorMessage(error);
            setPageComplete(error == null);
        }
    }
}
