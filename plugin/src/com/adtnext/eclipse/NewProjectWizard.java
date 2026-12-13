package com.adtnext.eclipse;

import java.lang.reflect.InvocationTargetException;

import java.io.File;

import com.adtnext.engine.Sdk;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.INewWizard;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.actions.WorkspaceModifyOperation;

public class NewProjectWizard extends Wizard implements INewWizard {
    private final Page page = new Page();

    @Override
    public void init(IWorkbench workbench, IStructuredSelection selection) {
        setWindowTitle("Android Project Baru");
        setNeedsProgressMonitor(true);
    }

    @Override
    public void addPages() {
        addPage(page);
    }

    @Override
    public boolean performFinish() {
        String name = page.name.getText().trim();
        String pkg = page.pkg.getText().trim();
        String label = page.label.getText().trim();
        int minSdk = Integer.parseInt(page.minSdk.getText().trim());
        boolean appCompat = page.appCompat.getSelection();
        String platform = page.platform.getText();
        String target = page.target.getText().trim();
        IProject project = ResourcesPlugin.getWorkspace().getRoot().getProject(name);
        try {
            getContainer().run(true, false, new WorkspaceModifyOperation() {
                @Override
                protected void execute(org.eclipse.core.runtime.IProgressMonitor monitor)
                        throws CoreException {
                    ProjectSetup.create(project, pkg, label, minSdk, platform, appCompat, monitor);
                    ProjectSetup.setTarget(project, target, monitor);
                }
            });
            return true;
        } catch (InvocationTargetException e) {
            MessageDialog.openError(getShell(), "ADT Next", String.valueOf(e.getCause().getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    private static final class Page extends WizardPage {
        Text name;
        Text pkg;
        Text label;
        Combo minSdk;
        Combo platform;
        Combo target;
        Button appCompat;

        Page() {
            super("main");
            setTitle("Android Project");
            setDescription("Java + XML, dibangun dengan Apache Ant.");
        }

        @Override
        public void createControl(Composite parent) {
            Composite area = new Composite(parent, SWT.NONE);
            area.setLayout(new GridLayout(2, false));
            name = field(area, "Nama project:", "MyApp");
            pkg = field(area, "Package:", "com.example.myapp");
            label = field(area, "Nama aplikasi:", "My App");
            new Label(area, SWT.NONE).setText("Compile SDK (build target):");
            platform = new Combo(area, SWT.READ_ONLY);
            Sdk.platforms(new File(Activator.get().getPreferenceStore().getString(PrefPage.SDK)))
                    .forEach(f -> platform.add(f.getName()));
            platform.select(platform.getItemCount() - 1);
            platform.addModifyListener(e -> {
                if (target != null) {
                    target.setText(String.valueOf(Sdk.api(platform.getText())));
                }
                validate();
            });
            new Label(area, SWT.NONE);
            Button manager = new Button(area, SWT.PUSH);
            manager.setText("SDK Manager...");
            manager.addListener(SWT.Selection, e -> {
                new SdkDialog(getShell()).open();
                platform.removeAll();
                Sdk.platforms(new File(Activator.get().getPreferenceStore().getString(PrefPage.SDK)))
                        .forEach(f -> platform.add(f.getName()));
                platform.select(platform.getItemCount() - 1);
                validate();
            });
            new Label(area, SWT.NONE).setText("Minimum SDK:");
            minSdk = new Combo(area, SWT.DROP_DOWN);
            minSdk.setItems("16", "19", "21", "23", "24", "26", "28", "29", "30", "31", "33", "34", "35", "36", "37");
            minSdk.setText("23");
            minSdk.addModifyListener(e -> validate());
            new Label(area, SWT.NONE).setText("Target SDK:");
            target = new Combo(area, SWT.DROP_DOWN);
            target.setItems("28", "29", "30", "31", "33", "34", "35", "36", "37");
            target.setText(String.valueOf(Sdk.api(platform.getText())));
            target.addModifyListener(e -> validate());
            appCompat = new Button(area, SWT.CHECK);
            appCompat.setText("Pakai AndroidX AppCompat (diunduh lewat Ivy)");
            appCompat.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
            appCompat.addListener(SWT.Selection, e -> validate());
            setControl(area);
            validate();
        }

        private Text field(Composite area, String caption, String value) {
            new Label(area, SWT.NONE).setText(caption);
            Text text = new Text(area, SWT.BORDER);
            text.setText(value);
            text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            text.addModifyListener(e -> {
                if (minSdk != null) {
                    validate();
                }
            });
            return text;
        }

        private void validate() {
            if (appCompat == null || target == null) {
                return;
            }
            String error = null;
            if (!name.getText().trim().matches("[A-Za-z][A-Za-z0-9_-]*")) {
                error = "Nama project: huruf, angka, - atau _.";
            } else if (ResourcesPlugin.getWorkspace().getRoot().getProject(name.getText().trim()).exists()) {
                error = "Project dengan nama itu sudah ada.";
            } else if (!pkg.getText().trim().matches("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+")) {
                error = "Package contoh: com.example.app";
            } else if (label.getText().isBlank()) {
                error = "Nama aplikasi kosong.";
            } else if (platform.getItemCount() == 0) {
                error = "Belum ada platform. Buka ADT Next > SDK Manager dulu.";
            } else if (!minSdk.getText().trim().matches("[1-9]\\d?")) {
                error = "Minimum SDK: angka level API.";
            } else if (!target.getText().trim().matches("[1-9]\\d?")) {
                error = "Target SDK: angka level API.";
            } else if (appCompat.getSelection() && Integer.parseInt(minSdk.getText().trim()) < 21) {
                error = "AppCompat 1.7 butuh Minimum SDK 21 ke atas.";
            } else if (appCompat.getSelection() && Sdk.api(platform.getText()) < 34) {
                error = "AppCompat 1.7 butuh compile dengan API 34 ke atas.";
            }
            setErrorMessage(error);
            setPageComplete(error == null);
        }
    }
}
