package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.ColorInformation;
import net.thevpc.nlsp.api.ColorPresentation;
import net.thevpc.nlsp.api.ColorPresentationSupport;
import net.thevpc.nlsp.api.ColorValue;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DiagnosticSeverity;
import net.thevpc.nlsp.api.DocumentColorSupport;
import net.thevpc.nlsp.api.DocumentSymbol;
import net.thevpc.nlsp.api.FormatSupport;
import net.thevpc.nlsp.api.FormattingOptions;
import net.thevpc.nlsp.api.FormattingSupport;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.HoverSupport;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SemanticToken;
import net.thevpc.nlsp.api.SemanticTokensSupport;
import net.thevpc.nlsp.api.SymbolSupport;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nlsp.api.TextEdit;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementDiagnostic;
import net.thevpc.nuts.elem.NElementFormatter;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.elem.NElementToken;
import net.thevpc.nuts.text.NContentType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class TsonFormatSupport implements FormatSupport, SymbolSupport, FormattingSupport, SemanticTokensSupport,
        DocumentColorSupport, ColorPresentationSupport, HoverSupport {

    @Override
    public List<String> languageIds() {
        return List.of("tson", "nuts", "noapi");
    }

    @Override
    public List<String> filePatterns() {
        return List.of("*.tson", "*.nuts");
    }

    @Override
    public String displayName() {
        return "TSON";
    }

    @Override
    public List<Diagnostic> diagnose(TextDocument document) {
        String text = document.text();
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        try {
            NElement root = NElementReader.ofTson().read(text);
            if (root == null) {
                return Collections.emptyList();
            }
            List<Diagnostic> diagnostics = new ArrayList<>();
            for (NElementDiagnostic diagnostic : root.treeDiagnostics()) {
                diagnostics.add(toDiagnostic(document, diagnostic));
            }
            return diagnostics;
        } catch (Throwable error) {
            Range range = document.range(0, Math.min(1, document.length()));
            String message = error.getMessage();
            if (message == null || message.isBlank()) {
                message = String.valueOf(error);
            }
            return List.of(new Diagnostic(range, DiagnosticSeverity.ERROR, "tson.parse", "nlsp-tson", message));
        }
    }

    private static Diagnostic toDiagnostic(TextDocument document, NElementDiagnostic diagnostic) {
        NElementToken token = diagnostic.token();
        Range range;
        if (token != null && token.startOffset() >= 0 && token.endOffset() >= token.startOffset()) {
            int start = Math.max(0, Math.min(token.startOffset(), document.length()));
            int end = Math.max(start, Math.min(token.endOffset(), document.length()));
            range = document.range(start, end);
        } else {
            range = document.range(0, Math.min(1, document.length()));
        }
        String message = String.valueOf(diagnostic.message());
        return new Diagnostic(range, DiagnosticSeverity.ERROR, "tson.syntax", "nlsp-tson", message);
    }

    @Override
    public List<SemanticToken> semanticTokens(TextDocument document) {
        if (document == null || document.text() == null || document.text().isBlank()) {
            return Collections.emptyList();
        }
        try {
            return TsonSemanticTokens.extract(document);
        } catch (Throwable error) {
            return Collections.emptyList();
        }
    }

    protected boolean allowStandaloneHexColors() {
        return false;
    }

    @Override
    public List<ColorInformation> documentColors(TextDocument document) {
        if (document == null || document.text() == null || document.text().isBlank()) {
            return Collections.emptyList();
        }
        try {
            return TsonColorSupport.colors(document, allowStandaloneHexColors());
        } catch (Throwable error) {
            return Collections.emptyList();
        }
    }

    @Override
    public Hover hover(TextDocument document, Position position) {
        List<ColorInformation> colors = documentColors(document);
        Hover hover = ColorSupportUtil.hover(colors, position);
        if (hover == null) {
            return null;
        }
        return hover;
    }

    @Override
    public List<ColorPresentation> colorPresentations(TextDocument document, Range range, ColorValue color) {
        return ColorSupportUtil.tsonPresentations(document, range, color);
    }

    @Override
    public List<DocumentSymbol> documentSymbols(TextDocument document) {
        String text = document.text();
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return TsonSymbols.extract(document);
        } catch (Throwable error) {
            return Collections.emptyList();
        }
    }

    @Override
    public List<TextEdit> format(TextDocument document, FormattingOptions options) {
        String text = document.text();
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        try {
            NElement root = NElementReader.ofTson().read(text);
            if (root == null || root.isErrorTree()) {
                return Collections.emptyList();
            }
            String formatted = root.format(NContentType.TSON, NElementFormatter.ofPretty()).toString();
            String newline = text.contains("\r\n") ? "\r\n" : "\n";
            if (text.endsWith("\n") && !formatted.endsWith("\n")) {
                formatted = formatted + newline;
            }
            if (formatted.equals(text)) {
                return Collections.emptyList();
            }
            return List.of(new TextEdit(document.range(0, document.length()), formatted));
        } catch (Throwable error) {
            return Collections.emptyList();
        }
    }
}
