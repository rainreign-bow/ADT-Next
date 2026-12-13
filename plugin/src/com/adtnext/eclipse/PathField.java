package com.adtnext.eclipse;

import java.io.File;

import org.eclipse.jface.preference.DirectoryFieldEditor;
import org.eclipse.swt.widgets.Composite;

/** Kolom folder: membuang tanda kutip dan memeriksa isi folder. */
class PathField extends DirectoryFieldEditor {
    private final String problem;
    private final String[] required;

    /** @param required salah satu file ini harus ada di folder; kosong = folder apa pun. */
    PathField(String key, String label, Composite parent, String problem, String... required) {
        super(key, label, parent);
        this.problem = problem;
        this.required = required;
        // Bawaan Eclipse baru memeriksa saat fokus pindah.
        getTextControl().addModifyListener(e -> valueChanged());
    }

    static String clean(String value) {
        return value.replace("\"", "").trim().replaceAll(";+$", "");
    }

    String problem() {
        return problem;
    }

    @Override
    protected boolean doCheckState() {
        String value = clean(getStringValue());
        if (value.isEmpty()) {
            return true;
        }
        File folder = new File(value);
        boolean ok = folder.isDirectory() && required.length == 0;
        for (String name : required) {
            ok |= new File(folder, name).isFile();
        }
        setErrorMessage(problem);
        return ok;
    }

    @Override
    protected void doStore() {
        getTextControl().setText(clean(getStringValue()));
        super.doStore();
    }
}
