package net.thevpc.nlsp.dummy;

import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.FormatSupport;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.HoverSupport;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.TextDocument;

import java.util.Collections;
import java.util.List;

/**
 * Minimal plugin used by the host integration test.
 */
public class DummyFormatSupport implements FormatSupport, HoverSupport {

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
}
