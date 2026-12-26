package net.thevpc.nlsp.api;

import java.util.List;

/**
 * Optional capability: propose textual representations when a client edits a
 * color reported by {@link DocumentColorSupport}.
 */
public interface ColorPresentationSupport {
    List<ColorPresentation> colorPresentations(TextDocument document, Range range, ColorValue color);
}
