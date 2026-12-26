package net.thevpc.nlsp.api;

import java.util.List;

/**
 * Optional capability: report color literals in a document so clients can show
 * color hints/swatches and color pickers.
 */
public interface DocumentColorSupport {
    List<ColorInformation> documentColors(TextDocument document);
}
