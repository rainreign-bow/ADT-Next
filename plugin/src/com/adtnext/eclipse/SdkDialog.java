package com.adtnext.eclipse;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.adtnext.engine.Sdk;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.console.MessageConsoleStream;
import org.eclipse.ui.handlers.HandlerUtil;

/** Daftar paket SDK: pilih, pasang, perbarui, hapus. */
public class SdkDialog extends TitleAreaDialog {
    public static class Open extends AbstractHandler {
        @Override
        public Object execute(ExecutionEvent event) {
            new SdkDialog(HandlerUtil.getActiveShell(event)).open();
            return null;
        }
    }

    private final List<SdkTool.Item> items = new ArrayList<>();
    private final Set<String> checked = new HashSet<>();
    private Text filter;
    private Table table;
    private Composite buttons;
    private Job job;

    public SdkDialog(Shell parent) {
        super(parent);
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Android SDK Manager");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = new Composite((Composite) super.createDialogArea(parent), SWT.NONE);
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        area.setLayout(new GridLayout());
        filter = new Text(area, SWT.BORDER | SWT.SEARCH);
        filter.setMessage("Saring, misalnya: platforms, build-tools, 34");
        filter.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        filter.addModifyListener(e -> fill());
        table = new Table(area, SWT.CHECK | SWT.BORDER | SWT.FULL_SELECTION);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 720;
        data.heightHint = 380;
        table.setLayoutData(data);
        table.setHeaderVisible(true);
        String[] names = { "Paket", "Versi", "Status", "Keterangan" };
        int[] widths = { 280, 80, 110, 320 };
        for (int i = 0; i < names.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(names[i]);
            column.setWidth(widths[i]);
        }
        table.addListener(SWT.Selection, e -> {
            if (e.detail == SWT.CHECK) {
                TableItem row = (TableItem) e.item;
                if (row.getChecked()) {
                    checked.add(row.getText(0));
                } else {
                    checked.remove(row.getText(0));
                }
            }
        });
        buttons = new Composite(area, SWT.NONE);
        buttons.setLayout(new RowLayout());
        button("Muat daftar online", () -> start(null));
        button("Pasang / perbarui", () -> start(true));
        button("Hapus", () -> start(false));
        setTitle("Android SDK");
        setMessage("SDK: " + Activator.get().getPreferenceStore().getString(PrefPage.SDK));
        showInstalled();
        return area;
    }

    private void button(String text, Runnable action) {
        Button button = new Button(buttons, SWT.PUSH);
        button.setText(text);
        button.addListener(SWT.Selection, e -> action.run());
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.CANCEL_ID, "Tutup", true);
    }

    /** Tanpa internet: baca folder SDK. */
    private void showInstalled() {
        File sdk = new File(Activator.get().getPreferenceStore().getString(PrefPage.SDK));
        items.clear();
        for (File dir : Sdk.platforms(sdk)) {
            installed("platforms;" + dir.getName());
        }
        for (File dir : Sdk.buildTools(sdk)) {
            installed("build-tools;" + dir.getName());
        }
        if (new File(sdk, "platform-tools").isDirectory()) {
            installed("platform-tools");
        }
        fill();
    }

    private void installed(String id) {
        SdkTool.Item item = new SdkTool.Item(id);
        item.installed = true;
        items.add(item);
    }

    private void fill() {
        String wanted = filter.getText().trim().toLowerCase();
        table.setRedraw(false);
        table.removeAll();
        for (SdkTool.Item item : items) {
            if (!(item.id + " " + item.description).toLowerCase().contains(wanted)) {
                continue;
            }
            TableItem row = new TableItem(table, SWT.NONE);
            row.setText(new String[] { item.id, item.version,
                    !item.update.isEmpty() ? "Ada " + item.update : item.installed ? "Terpasang" : "",
                    item.description });
            row.setChecked(checked.contains(item.id));
        }
        table.setRedraw(true);
    }

    /** install null = muat daftar saja. */
    private void start(Boolean install) {
        if (job != null) {
            return;
        }
        List<String> chosen = new ArrayList<>(checked);
        if (install != null && chosen.isEmpty()) {
            setMessage("Centang dulu paketnya.");
            return;
        }
        if (install != null && !install && !MessageDialog.openConfirm(getShell(), "Hapus paket",
                "Hapus paket berikut?\n\n" + String.join("\n", chosen))) {
            return;
        }
        SdkTool tool;
        try {
            tool = new SdkTool(new File(Engine.pref(PrefPage.SDK)), new File(Engine.pref(PrefPage.JDK)));
        } catch (org.eclipse.core.runtime.CoreException e) {
            setErrorMessage(e.getStatus().getMessage());
            return;
        }
        if (install != null && install && Activator.get().getPreferenceStore().getBoolean(PrefPage.OFFLINE)) {
            setErrorMessage("Mode offline aktif. Matikan di Preferences > ADT Next.");
            return;
        }
        setErrorMessage(null);
        setMessage("Sedang bekerja... (detail di Console \"ADT Next\")");
        buttons.setEnabled(false);
        Display display = getShell().getDisplay();
        MessageConsoleStream stream = Actions.console().newMessageStream();
        AtomicBoolean closed = new AtomicBoolean();
        getShell().addDisposeListener(e -> closed.set(true));
        job = new Job("ADT Next: SDK Manager") {
            @Override
            protected IStatus run(org.eclipse.core.runtime.IProgressMonitor monitor) {
                java.util.function.BooleanSupplier cancel = () -> monitor.isCanceled() || closed.get();
                String problem = null;
                List<SdkTool.Item> result = null;
                try (MessageConsoleStream out = stream) {
                    if (install != null) {
                        tool.change(install, chosen, out::println, text -> accept(display, text), cancel);
                    }
                    result = tool.list(out::println, cancel);
                } catch (IOException e) {
                    problem = e.getMessage();
                }
                finish(display, result, problem, install != null);
                return Status.OK_STATUS;
            }
        };
        job.schedule();
    }

    private boolean accept(Display display, String text) {
        AtomicBoolean yes = new AtomicBoolean();
        display.syncExec(() -> {
            LicenseDialog dialog = new LicenseDialog(display.getActiveShell(), text);
            yes.set(dialog.open() == 0);
        });
        return yes.get();
    }

    private void finish(Display display, List<SdkTool.Item> result, String problem, boolean changed) {
        display.asyncExec(() -> {
            job = null;
            AndroidClasspath.refreshAll();
            if (table.isDisposed()) {
                return;
            }
            buttons.setEnabled(true);
            if (changed && problem == null) {
                checked.clear();
            }
            if (result != null) {
                items.clear();
                items.addAll(result);
            } else {
                showInstalled();
            }
            fill();
            setMessage("Selesai.");
            setErrorMessage(problem);
        });
    }

    private static class LicenseDialog extends MessageDialog {
        private final String text;

        LicenseDialog(Shell shell, String text) {
            super(shell, "Lisensi Android SDK", null, "Baca lisensi berikut. Pasang hanya kalau kamu setuju.",
                    MessageDialog.QUESTION, new String[] { "Setuju", "Tidak" }, 1);
            this.text = text;
        }

        @Override
        protected Control createCustomArea(Composite parent) {
            Text box = new Text(parent, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
            box.setText(text);
            GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
            data.widthHint = 600;
            data.heightHint = 320;
            box.setLayoutData(data);
            return box;
        }
    }
}
