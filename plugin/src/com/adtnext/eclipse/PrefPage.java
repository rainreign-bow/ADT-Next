package com.adtnext.eclipse;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.preferences.AbstractPreferenceInitializer;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

public class PrefPage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {
    public static final String SDK = "sdk.dir";
    public static final String ANT = "ant.home";
    public static final String JDK = "jdk.home";
    public static final String OFFLINE = "offline";

    public PrefPage() {
        super(GRID);
    }

    @Override
    public void init(IWorkbench workbench) {
        setPreferenceStore(Activator.get().getPreferenceStore());
        setDescription("Lokasi alat yang dipakai ADT Next.");
    }

    private final List<PathField> fields = new ArrayList<>();

    @Override
    protected void createFieldEditors() {
        fields.clear();
        add(new PathField(SDK, "Android SDK:", getFieldEditorParent(),
                "Android SDK: folder tidak ditemukan."));
        add(new PathField(ANT, "Apache Ant:", getFieldEditorParent(),
                "Apache Ant: pilih folder utama Ant (yang berisi lib\\ant-launcher.jar).",
                "lib/ant-launcher.jar"));
        add(new PathField(JDK, "JDK 17:", getFieldEditorParent(),
                "JDK 17: pilih folder utama JDK (yang berisi bin\\javac.exe), bukan folder bin.",
                "bin/javac.exe", "bin/javac"));
        addField(new BooleanFieldEditor(OFFLINE, "Mode offline (Ivy tidak mengunduh)", getFieldEditorParent()));
    }

    private void add(PathField field) {
        fields.add(field);
        addField(field);
    }

    @Override
    protected void checkState() {
        super.checkState();
        setErrorMessage(null);
    }

    @Override
    public void propertyChange(PropertyChangeEvent event) {
        super.propertyChange(event);
        if (FieldEditor.VALUE.equals(event.getProperty()) || FieldEditor.IS_VALID.equals(event.getProperty())) {
            checkState();
        }
    }

    /** Pesan untuk kolom yang salah tidak boleh hilang saat pindah kolom. */
    @Override
    public void setErrorMessage(String message) {
        if (message == null && fields != null) {
            for (PathField field : fields) {
                if (!field.isValid()) {
                    message = field.problem();
                    break;
                }
            }
        }
        super.setErrorMessage(message);
    }

    @Override
    public boolean performOk() {
        boolean saved = super.performOk();
        AndroidClasspath.refreshAll();
        return saved;
    }

    /** Nilai awal diambil dari environment variable. */
    public static class Defaults extends AbstractPreferenceInitializer {
        @Override
        public void initializeDefaultPreferences() {
            IPreferenceStore store = Activator.get().getPreferenceStore();
            store.setDefault(SDK, env("ANDROID_HOME"));
            store.setDefault(ANT, env("ANT_HOME"));
            store.setDefault(JDK, env("JAVA_HOME"));
        }

        private static String env(String name) {
            String value = System.getenv(name);
            return value == null ? "" : PathField.clean(value);
        }
    }
}
