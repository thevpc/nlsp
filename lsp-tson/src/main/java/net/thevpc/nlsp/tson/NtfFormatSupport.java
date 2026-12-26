package net.thevpc.nlsp.tson;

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
import net.thevpc.nlsp.api.SemanticToken;
import net.thevpc.nlsp.api.SemanticTokensSupport;
import net.thevpc.nlsp.api.TextDocument;

import java.util.List;

/**
 * NTF (Nuts Text Format, {@code *.ntf}) support: syntax diagnostics and semantic
 * highlighting for titles, styles, escapes and code fences.
 */
public class NtfFormatSupport implements FormatSupport, SemanticTokensSupport,
        DocumentColorSupport, ColorPresentationSupport, HoverSupport {

    @Override
    public List<String> languageIds() {
        return List.of("ntf", "nuts-text-format");
    }

    @Override
    public List<String> filePatterns() {
        return List.of("*.ntf");
    }

    @Override
    public String displayName() {
        return "NTF (Nuts Text Format)";
    }

    @Override
    public List<Diagnostic> diagnose(TextDocument document) {
        return NtfTextAnalyzer.analyze(document, false).diagnostics;
    }

    @Override
    public List<SemanticToken> semanticTokens(TextDocument document) {
        return NtfTextAnalyzer.analyze(document, false).tokens;
    }

    @Override
    public List<ColorInformation> documentColors(TextDocument document) {
        return NtfTextAnalyzer.analyze(document, false).colors;
    }

    @Override
    public Hover hover(TextDocument document, Position position) {
        NtfTextAnalyzer.Result result = NtfTextAnalyzer.analyze(document, false);
        return ColorSupportUtil.hover(result.colors, position);
    }

    @Override
    public List<ColorPresentation> colorPresentations(TextDocument document, Range range, ColorValue color) {
        return ColorSupportUtil.ntfPresentations(document, range, color);
    }
}
