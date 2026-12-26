package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.FormatSupport;
import net.thevpc.nlsp.api.SemanticToken;
import net.thevpc.nlsp.api.SemanticTokensSupport;
import net.thevpc.nlsp.api.TextDocument;

import java.util.List;

/**
 * MTF (Nuts Markdown/Text Format, {@code *.mtf}) support: NTF syntax plus the
 * Markdown subset accepted by Nuts (emphasis, inline code and {@code [[lang: ...]]}
 * embedded sources).
 */
public class MtfFormatSupport implements FormatSupport, SemanticTokensSupport {

    @Override
    public List<String> languageIds() {
        return List.of("mtf", "nuts-markdown-text-format", "markdown-text-format");
    }

    @Override
    public List<String> filePatterns() {
        return List.of("*.mtf");
    }

    @Override
    public String displayName() {
        return "MTF (Nuts Markdown/Text Format)";
    }

    @Override
    public List<Diagnostic> diagnose(TextDocument document) {
        return NtfTextAnalyzer.analyze(document, true).diagnostics;
    }

    @Override
    public List<SemanticToken> semanticTokens(TextDocument document) {
        return NtfTextAnalyzer.analyze(document, true).tokens;
    }
}
