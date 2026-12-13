package com.adtnext.eclipse;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.part.ViewPart;
import org.eclipse.ui.texteditor.ITextEditor;
import org.w3c.dom.Document;

/** Mengikuti editor layout yang aktif dan menggambar ulang sambil diketik. */
public class PreviewView extends ViewPart implements IPartListener2, IDocumentListener {
    private Canvas canvas;
    private IDocument source;
    private PreviewRenderer renderer;
    private Document layout;
    private String message = "Buka file di res/layout untuk melihat preview.";

    @Override
    public void createPartControl(Composite parent) {
        canvas = new Canvas(parent, SWT.DOUBLE_BUFFERED);
        canvas.addPaintListener(e -> {
            if (layout == null) {
                e.gc.drawText(message, 12, 12, true);
                return;
            }
            int w = canvas.getClientArea().width - 24;
            int h = canvas.getClientArea().height - 40;
            double zoom = Math.max(0.2, Math.min((double) w / PreviewRenderer.WIDTH,
                    (double) h / PreviewRenderer.HEIGHT));
            e.gc.drawText("Perkiraan, bukan render Android asli", 12, 6, true);
            int left = Math.max(12, (canvas.getClientArea().width - (int) (PreviewRenderer.WIDTH * zoom)) / 2);
            try {
                renderer.draw(e.gc, layout, left, 28, zoom);
            } catch (RuntimeException ex) {
                e.gc.drawText("Preview gagal: " + ex.getMessage(), 12, 28, true);
            }
        });
        canvas.addListener(SWT.Resize, e -> canvas.redraw());
        getSite().getPage().addPartListener(this);
        follow(getSite().getPage().getActiveEditor());
    }

    private void follow(IEditorPart editor) {
        if (editor == null) {
            return;
        }
        IFile file = Adapters.adapt(editor.getEditorInput(), IFile.class);
        ITextEditor text = Adapters.adapt(editor, ITextEditor.class);
        if (file == null || !file.getName().endsWith(".xml") || !file.getParent().getName().startsWith("layout")) {
            return;
        }
        if (source != null) {
            source.removeDocumentListener(this);
        }
        source = text == null ? null : text.getDocumentProvider().getDocument(text.getEditorInput());
        renderer = new PreviewRenderer(file.getParent().getParent().getLocation().toFile());
        if (source != null) {
            source.addDocumentListener(this);
            show(source.get());
        } else {
            try {
                layout = PreviewRenderer.parse(file.getLocation().toFile());
            } catch (Exception e) {
                layout = null;
                message = "XML belum valid: " + e.getMessage();
            }
            canvas.redraw();
        }
    }

    /** Saat XML sedang setengah diketik, gambar terakhir dipertahankan. */
    private void show(String xml) {
        try {
            layout = PreviewRenderer.parse(xml);
        } catch (Exception e) {
            message = "XML belum valid: " + e.getMessage();
        }
        canvas.redraw();
    }

    @Override
    public void documentChanged(DocumentEvent event) {
        show(event.getDocument().get());
    }

    @Override
    public void documentAboutToBeChanged(DocumentEvent event) {
        // Tidak perlu apa-apa.
    }

    @Override
    public void partActivated(IWorkbenchPartReference reference) {
        if (reference.getPart(false) instanceof IEditorPart editor) {
            follow(editor);
        }
    }

    @Override
    public void setFocus() {
        canvas.setFocus();
    }

    @Override
    public void dispose() {
        getSite().getPage().removePartListener(this);
        if (source != null) {
            source.removeDocumentListener(this);
        }
        super.dispose();
    }
}
