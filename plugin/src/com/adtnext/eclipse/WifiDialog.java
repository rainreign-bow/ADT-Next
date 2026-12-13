package com.adtnext.eclipse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

/** Menu "Perangkat Wi-Fi": pairing QR/kode, USB ke Wi-Fi, sambung, putuskan. */
public class WifiDialog extends TitleAreaDialog {
    static final String HOSTS = "wifi.hosts";

    public static class Open extends AbstractHandler {
        @Override
        public Object execute(ExecutionEvent event) {
            new WifiDialog(HandlerUtil.getActiveShell(event)).open();
            return null;
        }
    }

    private interface Task {
        String run(Wireless adb) throws IOException;
    }

    private org.eclipse.swt.widgets.List devices;
    private Canvas canvas;
    private Composite buttons;
    private boolean[][] qr;
    private Job job;
    private final AtomicBoolean cancel = new AtomicBoolean();

    public WifiDialog(Shell parent) {
        super(parent);
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    static Set<String> saved() {
        Set<String> hosts = new LinkedHashSet<>(
                Arrays.asList(Activator.get().getPreferenceStore().getString(HOSTS).split(",")));
        hosts.remove("");
        return hosts;
    }

    private static void remember(String address) {
        Set<String> hosts = saved();
        hosts.add(address);
        Activator.get().getPreferenceStore().setValue(HOSTS, String.join(",", hosts));
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Perangkat Wi-Fi");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = new Composite((Composite) super.createDialogArea(parent), SWT.NONE);
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        area.setLayout(new GridLayout(2, false));
        buttons = new Composite(area, SWT.NONE);
        buttons.setLayout(new GridLayout());
        buttons.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
        button("Pair dengan QR (Android 11+)", this::pairQr);
        button("Pair dengan kode...", this::pairCode);
        button("USB ke Wi-Fi (Android lama)", this::fromUsb);
        button("Cari dan sambungkan", () -> start("Mencari HP...", adb -> {
            adb.autoConnect(saved());
            return "Selesai.";
        }));
        button("Putuskan", this::disconnect);
        canvas = new Canvas(area, SWT.DOUBLE_BUFFERED);
        GridData size = new GridData(SWT.CENTER, SWT.CENTER, true, false);
        size.widthHint = 260;
        size.heightHint = 260;
        canvas.setLayoutData(size);
        canvas.addPaintListener(e -> paint(e.gc));
        Label caption = new Label(area, SWT.NONE);
        caption.setText("Tersambung:");
        caption.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        devices = new org.eclipse.swt.widgets.List(area, SWT.BORDER | SWT.V_SCROLL);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1);
        data.heightHint = 80;
        data.widthHint = 520;
        devices.setLayoutData(data);
        setTitle("Debug tanpa kabel");
        setMessage("HP dan PC harus di Wi-Fi yang sama.");
        area.addDisposeListener(e -> cancel.set(true));
        start("Memeriksa perangkat...", adb -> {
            adb.autoConnect(saved());
            return "HP dan PC harus di Wi-Fi yang sama.";
        });
        return area;
    }

    private void button(String text, Runnable action) {
        Button button = new Button(buttons, SWT.PUSH);
        button.setText(text);
        button.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        button.addListener(SWT.Selection, e -> action.run());
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.CANCEL_ID, "Tutup", true);
    }

    private void paint(GC gc) {
        if (qr == null) {
            return;
        }
        Display display = canvas.getDisplay();
        int cell = Math.max(1, Math.min(canvas.getSize().x, canvas.getSize().y) / (Qr.SIZE + 8));
        int side = cell * (Qr.SIZE + 8);
        gc.setBackground(display.getSystemColor(SWT.COLOR_WHITE));
        gc.fillRectangle(0, 0, side, side);
        gc.setBackground(display.getSystemColor(SWT.COLOR_BLACK));
        for (int y = 0; y < Qr.SIZE; y++) {
            for (int x = 0; x < Qr.SIZE; x++) {
                if (qr[y][x]) {
                    gc.fillRectangle((x + 4) * cell, (y + 4) * cell, cell, cell);
                }
            }
        }
    }

    private void pairQr() {
        if (job != null) {
            return;
        }
        String name = "adtnext-" + Wireless.random(6);
        String password = Wireless.random(10);
        qr = Qr.encode(Wireless.qrText(name, password));
        canvas.redraw();
        start("Di HP: Opsi developer > Debugging nirkabel > Sambungkan dengan kode QR, lalu pindai.", adb -> {
            adb.awaitQr(name, password, 90, cancel::get);
            adb.awaitDevice(cancel::get);
            return "Tersambung. Lain kali cukup nyalakan Debugging nirkabel.";
        });
    }

    private void pairCode() {
        if (job != null) {
            return;
        }
        String found = "";
        try {
            for (Wireless.Service s : adb().services()) {
                if (s.type().equals(Wireless.PAIRING)) {
                    found = s.address();
                }
            }
        } catch (IOException | CoreException e) {
            // Alamat bisa diketik sendiri.
        }
        String address = ask("Alamat pairing",
                "Di HP: Debugging nirkabel > Sambungkan dengan kode penyambungan.\nIP:port yang tampil:", found);
        if (address == null) {
            return;
        }
        String code = ask("Kode pairing", "Kode 6 angka:", "");
        if (code == null) {
            return;
        }
        start("Memasangkan...", adb -> {
            adb.pair(address, code);
            adb.awaitDevice(cancel::get);
            return "Tersambung.";
        });
    }

    private String ask(String title, String message, String initial) {
        InputDialog dialog = new InputDialog(getShell(), title, message, initial,
                text -> text.isBlank() ? "" : null);
        return dialog.open() == Window.OK ? dialog.getValue().trim() : null;
    }

    private void fromUsb() {
        start("Memindahkan dari USB ke Wi-Fi...", adb -> {
            adb.start();
            List<String> usb = new ArrayList<>(adb.devices());
            usb.removeIf(Wireless::isWireless);
            if (usb.size() != 1) {
                throw new IOException("Colok tepat satu HP lewat USB (USB debugging aktif).");
            }
            String address = adb.fromUsb(usb.get(0));
            Display.getDefault().syncExec(() -> remember(address));
            return "Tersambung ke " + address + ". Kabel boleh dicabut. Setelah HP restart, ulangi langkah ini.";
        });
    }

    private void disconnect() {
        String[] selected = devices.getSelection();
        if (selected.length == 1) {
            String serial = selected[0];
            start("Memutuskan...", adb -> {
                adb.disconnect(serial);
                Display.getDefault().syncExec(() -> {
                    Set<String> hosts = saved();
                    hosts.remove(serial);
                    Activator.get().getPreferenceStore().setValue(HOSTS, String.join(",", hosts));
                });
                return "Diputuskan.";
            });
        }
    }

    private static Wireless adb() throws CoreException {
        return new Wireless(Engine.adb());
    }

    private void start(String message, Task task) {
        if (job != null) {
            return;
        }
        Wireless adb;
        try {
            adb = adb();
        } catch (CoreException e) {
            setErrorMessage(e.getStatus().getMessage());
            return;
        }
        setErrorMessage(null);
        setMessage(message);
        Display display = Display.getCurrent();
        job = new Job("ADT Next: perangkat Wi-Fi") {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                String done = null;
                String problem = null;
                List<String> online = List.of();
                try {
                    done = task.run(adb);
                } catch (IOException e) {
                    problem = e.getMessage();
                }
                try {
                    online = adb.devices();
                } catch (IOException e) {
                    problem = e.getMessage();
                }
                String success = done;
                String error = problem;
                List<String> list = online;
                display.asyncExec(() -> {
                    job = null;
                    if (devices.isDisposed()) {
                        return;
                    }
                    qr = null;
                    canvas.redraw();
                    devices.setItems(list.toArray(new String[0]));
                    setMessage(success == null ? "Gagal." : success);
                    setErrorMessage(error);
                });
                return Status.OK_STATUS;
            }
        };
        job.schedule();
    }
}
