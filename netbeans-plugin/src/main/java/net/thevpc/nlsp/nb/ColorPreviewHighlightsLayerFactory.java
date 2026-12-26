package net.thevpc.nlsp.nb;

import java.awt.Color;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AttributeSet;
import javax.swing.text.Document;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import org.netbeans.modules.editor.NbEditorUtilities;
import org.netbeans.spi.editor.highlighting.HighlightsLayer;
import org.netbeans.spi.editor.highlighting.HighlightsLayerFactory;
import org.netbeans.spi.editor.highlighting.ZOrder;
import org.netbeans.spi.editor.highlighting.support.OffsetsBag;

/**
 * Draws a small color-chip background/contrast text over color literals. The
 * NetBeans LSP client does not implement LSP {@code textDocument/documentColor},
 * so this highlight layer provides the same visual hint locally.
 */
public final class ColorPreviewHighlightsLayerFactory implements HighlightsLayerFactory {

    @Override
    public HighlightsLayer[] createLayers(Context context) {
        Document document = context == null ? null : context.getDocument();
        if (document == null) {
            return new HighlightsLayer[0];
        }
        OffsetsBag bag = new OffsetsBag(document);
        refresh(bag, document);
        document.addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                schedule();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                schedule();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                schedule();
            }

            private void schedule() {
                SwingUtilities.invokeLater(() -> refresh(bag, document));
            }
        });
        return new HighlightsLayer[]{
                HighlightsLayer.create(ColorPreviewHighlightsLayerFactory.class.getName(),
                        ZOrder.SYNTAX_RACK.forPosition(2000), true, bag)
        };
    }

    private static void refresh(OffsetsBag bag, Document document) {
        try {
            String mime = NbEditorUtilities.getMimeType(document);
            if (mime == null) {
                Object prop = document.getProperty("mimeType");
                mime = prop == null ? null : String.valueOf(prop);
            }
            String text = document.getText(0, document.getLength());
            bag.clear();
            for (NbColorScanner.Hint hint : NbColorScanner.scan(text, mime)) {
                SimpleAttributeSet attrs = new SimpleAttributeSet();
                StyleConstants.setBackground(attrs, new Color(
                        hint.red, hint.green, hint.blue, hint.alpha));
                StyleConstants.setForeground(attrs, contrast(hint.red, hint.green, hint.blue));
                bag.addHighlight(hint.start, hint.end, attrs);
            }
        } catch (Throwable ignored) {
            // The editor keeps working even if a document snapshot cannot be read.
        }
    }

    private static Color contrast(int r, int g, int b) {
        double luminance = (0.299 * r + 0.587 * g + 0.114 * b);
        return luminance > 150 ? Color.BLACK : Color.WHITE;
    }
}
