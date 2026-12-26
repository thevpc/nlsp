package net.thevpc.nlsp.dummy;

import net.thevpc.nlsp.api.ColorInformation;
import net.thevpc.nlsp.api.ColorPresentation;
import net.thevpc.nlsp.api.ColorPresentationSupport;
import net.thevpc.nlsp.api.ColorValue;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DocumentColorSupport;
import net.thevpc.nlsp.api.FormatSupport;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.HoverSupport;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nlsp.api.TextEdit;

import java.util.Collections;
import java.util.List;

/**
 * Minimal plugin used by the host integration test.
 */
public class DummyFormatSupport implements FormatSupport, HoverSupport,
        DocumentColorSupport, ColorPresentationSupport {

    @Override
    public List<String> languageIds() {
        return List.of("dummy");
    }

    @Override
    public List<String> filePatterns() {
        return List.of("*.dummy");
    }

    @Override
    public String displayName() {
        return "Dummy Format Support";
    }

    @Override
    public List<Diagnostic> diagnose(TextDocument document) {
        return Collections.emptyList();
    }

    @Override
    public Hover hover(TextDocument document, Position position) {
        return new Hover("Dummy hover response");
    }

    @Override
    public List<ColorInformation> documentColors(TextDocument document) {
        int end = Math.min(1, document.length());
        if (end <= 0) {
            return Collections.emptyList();
        }
        return List.of(new ColorInformation(document.range(0, end), ColorValue.of(255, 0, 0)));
    }

    @Override
    public List<ColorPresentation> colorPresentations(TextDocument document, Range range, ColorValue color) {
        return List.of(new ColorPresentation("dummy-red", new TextEdit(range, "r")));
    }
}
