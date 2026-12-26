package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.FormatSupport;
import net.thevpc.nlsp.api.SemanticToken;
import net.thevpc.nlsp.api.SemanticTokensSupport;
import net.thevpc.nlsp.api.TextDocument;

import java.util.List;

/**
 * NTF (Nuts Text Format, {@code *.ntf}) support: syntax diagnostics and semantic
 * highlighting for titles, styles, escapes and code fences.
 */
public class NtfFormatSupport implements FormatSupport, SemanticTokensSupport {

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
}
