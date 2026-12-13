package com.adtnext.eclipse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.WorkspaceJob;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import com.adtnext.engine.Module;
import org.eclipse.debug.ui.ILaunchShortcut;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;
import org.eclipse.ui.dialogs.ElementListSelectionDialog;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.ide.IDE;
import org.eclipse.jface.viewers.LabelProvider;

public final class Actions {
    private Actions() {
    }

    public static class Run extends Handler {
        public Run() {
            super("run");
        }
    }

    public static class Build extends Handler {
        public Build() {
            super("debug");
        }
    }

    public static class Clean extends Handler {
        public Clean() {
            super("clean");
        }
    }

    public static class Convert extends Handler {
        public Convert() {
            super("convert");
        }
    }

    /** Run As > Android Application. */
    public static class Shortcut implements ILaunchShortcut {
        @Override
        public void launch(ISelection selection, String mode) {
            start(project(selection), "run");
        }

        @Override
        public void launch(IEditorPart editor, String mode) {
            start(project(editor), "run");
        }
    }

    private static class Handler extends AbstractHandler {
        private final String target;

        Handler(String target) {
            this.target = target;
        }

        @Override
        public Object execute(ExecutionEvent event) {
            IProject project = project(HandlerUtil.getCurrentSelection(event));
            if (project == null) {
                project = project(HandlerUtil.getActiveEditor(event));
            }
            start(project, target);
            return null;
        }
    }

    private static IProject project(ISelection selection) {
        if (selection instanceof IStructuredSelection items && !items.isEmpty()) {
            IResource resource = Adapters.adapt(items.getFirstElement(), IResource.class);
            return resource == null ? null : resource.getProject();
        }
        return null;
    }

    private static IProject project(IEditorPart editor) {
        IResource resource = editor == null ? null
                : Adapters.adapt(editor.getEditorInput(), IResource.class);
        return resource == null ? null : resource.getProject();
    }

    private static void start(IProject project, String target) {
        if (project == null || !project.isOpen()) {
            MessageDialog.openInformation(null, "ADT Next", "Pilih dulu sebuah project.");
            return;
        }
        try {
            // Project lama tidak perlu di-convert: cukup ada manifest.
            if (!project.getFile("AndroidManifest.xml").exists()) {
                MessageDialog.openInformation(null, "ADT Next",
                        "AndroidManifest.xml tidak ada di root project " + project.getName() + ".");
                return;
            }
        } catch (RuntimeException e) {
            return;
        }
        if (!IDE.saveAllEditors(new IResource[] { project }, false)) {
            return;
        }
        MessageConsoleStream stream = target.equals("convert") ? null : console().newMessageStream();
        WorkspaceJob job = new WorkspaceJob("ADT Next: " + target + " " + project.getName()) {
            @Override
            public IStatus runInWorkspace(IProgressMonitor monitor) throws CoreException {
                try (MessageConsoleStream out = stream) {
                    if (target.equals("convert")) {
                        ProjectSetup.convert(project, Map.of(), monitor);
                        return Status.OK_STATUS;
                    }
                    List<String> extra = new ArrayList<>();
                    if (target.equals("run") || target.equals("logcat")) {
                        try {
                            // HP Wi-Fi yang sudah dikenal disambungkan sendiri.
                            new Wireless(Engine.adb()).autoConnect(WifiDialog.saved());
                        } catch (IOException e) {
                            out.println("Wi-Fi: " + e.getMessage());
                        }
                        String serial = chooseDevice(Engine.devices(monitor));
                        if (serial == null) {
                            return Status.CANCEL_STATUS;
                        }
                        if (target.equals("logcat")) {
                            startLogcat(project, serial);
                            return Status.OK_STATUS;
                        }
                        extra.add("-Dadb.device=" + serial);
                    }
                    Engine.ant(project, target, extra, out::println, monitor);
                    project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
                    // Library project ikut disegarkan karena R.java-nya baru ditulis.
                    for (IProject other : project.getWorkspace().getRoot().getProjects()) {
                        if (other.isOpen()) {
                            other.refreshLocal(IResource.DEPTH_INFINITE, monitor);
                        }
                    }
                    AndroidClasspath.refresh(project);
                    return Status.OK_STATUS;
                } catch (IOException e) {
                    throw Activator.error(e.getMessage(), e);
                }
            }
        };
        job.setRule(project.getWorkspace().getRoot());
        job.setUser(true);
        job.schedule();
    }

    /** Job terpisah tanpa kunci workspace; hentikan lewat tombol stop di Progress view. */
    private static void startLogcat(IProject project, String serial) {
        MessageConsoleStream stream = console().newMessageStream();
        Job job = new Job("ADT Next: Logcat " + project.getName()) {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try (MessageConsoleStream out = stream) {
                    String pkg = Module.graph(project.getLocation().toFile()).stream()
                            .reduce((a, b) -> b).orElseThrow().packageName();
                    Engine.logcat(serial, pkg, out::println, monitor);
                } catch (CoreException e) {
                    return e.getStatus();
                } catch (IOException e) {
                    return Status.error(e.getMessage());
                }
                return Status.OK_STATUS;
            }
        };
        job.setUser(true);
        job.schedule();
    }

    public static class Sync extends Handler {
        public Sync() {
            super("resources");
        }
    }

    public static class Logcat extends Handler {
        public Logcat() {
            super("logcat");
        }
    }

    static MessageConsole console() {
        IConsoleManager manager = ConsolePlugin.getDefault().getConsoleManager();
        for (IConsole console : manager.getConsoles()) {
            if (console.getName().equals("ADT Next")) {
                manager.showConsoleView(console);
                return (MessageConsole) console;
            }
        }
        MessageConsole console = new MessageConsole("ADT Next", null);
        manager.addConsoles(new IConsole[] { console });
        manager.showConsoleView(console);
        return console;
    }

    private static String chooseDevice(List<String> serials) throws CoreException {
        if (serials.isEmpty()) {
            throw Activator.error("HP tidak terdeteksi. USB: cek kabel data, USB debugging, "
                    + "driver, dan setujui dialog di HP. Wi-Fi: buka ADT Next > Perangkat Wi-Fi.", null);
        }
        if (serials.size() == 1) {
            return serials.get(0);
        }
        AtomicReference<String> chosen = new AtomicReference<>();
        PlatformUI.getWorkbench().getDisplay().syncExec(() -> {
            ElementListSelectionDialog dialog = new ElementListSelectionDialog(null, new LabelProvider());
            dialog.setTitle("Pilih perangkat");
            dialog.setElements(serials.toArray());
            if (dialog.open() == Window.OK) {
                chosen.set((String) dialog.getFirstResult());
            }
        });
        return chosen.get();
    }
}
