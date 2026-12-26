package net.thevpc.nlsp.tson;

import net.thevpc.nuts.Nuts;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DocumentSymbol;
import net.thevpc.nlsp.api.FormattingOptions;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SymbolKind;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nlsp.api.TextEdit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TsonFormatSupportTest {

    private static final TsonFormatSupport SUPPORT = new TsonFormatSupport();

    @BeforeAll
    static void initNuts() {
        Nuts.require("--offline", "--skip-welcome", "--!progress", "--color=never", "--yes",
                "--!init-platforms", "--!init-scripts", "--!init-launchers", "--!switch",
                "--desktop-launcher=unsupported", "--menu-launcher=unsupported", "--user-launcher=unsupported");
    }

    private static TextDocument doc(String text) {
        return new TextDocument("file:///sample.tson", "tson", 1, text);
    }

    private static Diagnostic diagnosticWithMessage(List<Diagnostic> diagnostics, String message) {
        for (Diagnostic diagnostic : diagnostics) {
            if (diagnostic.message().contains(message)) {
                return diagnostic;
            }
        }
        throw new AssertionError("no diagnostic containing [" + message + "] in " + diagnostics);
    }

    @Test
    void validFileHasNoDiagnostics() {
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc("{ name: \"demo\", count: 2 }"));
        assertTrue(diagnostics.isEmpty(), "expected no diagnostics, got " + diagnostics);
    }

    @Test
    void brokenFileDiagnosticsHaveExactRanges() {
        assertEquals(Range.of(0, 0, 0, 1),
                diagnosticWithMessage(SUPPORT.diagnose(doc("{ a: 1")), "missing rbrace").range());
        assertEquals(Range.of(0, 0, 0, 1),
                diagnosticWithMessage(SUPPORT.diagnose(doc("[1, 2")), "missing rbrack").range());
        assertEquals(Range.of(0, 0, 0, 1),
                diagnosticWithMessage(SUPPORT.diagnose(doc("(1, 2")), "missing rparen").range());
        assertEquals(Range.of(0, 3, 0, 4),
                diagnosticWithMessage(SUPPORT.diagnose(doc("foo(1,")), "missing rparen").range());
        assertEquals(Range.of(0, 3, 0, 16),
                diagnosticWithMessage(SUPPORT.diagnose(doc("a: \"unterminated")), "EOF without closing").range());
        assertEquals(Range.of(0, 0, 0, 11),
                diagnosticWithMessage(SUPPORT.diagnose(doc("/* unclosed")), "Unclosed block comment").range());
    }

    @Test
    void halfTypedPairHasMissingValueAndMissingCloseRanges() {
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc("{ a: "));
        assertEquals(2, diagnostics.size(), "expected 2 diagnostics, got " + diagnostics);
        assertEquals(Range.of(0, 0, 0, 1),
                diagnosticWithMessage(diagnostics, "missing rbrace").range());
        assertEquals(Range.of(0, 3, 0, 4),
                diagnosticWithMessage(diagnostics, "missing value after ':'").range());
        assertEquals(1, SUPPORT.diagnose(doc("a: ")).size());
    }

    @Test
    void documentSymbolsHaveExactRanges() {
        List<DocumentSymbol> symbols = SUPPORT.documentSymbols(doc("{ name: \"demo\", count: 2 }"));
        assertEquals(2, symbols.size(), "symbols: " + symbols);

        DocumentSymbol name = symbols.get(0);
        assertEquals("name", name.name());
        assertEquals(SymbolKind.PROPERTY, name.kind());
        assertEquals(Range.of(0, 2, 0, 6), name.selectionRange());
        assertEquals(Range.of(0, 2, 0, 14), name.range());

        DocumentSymbol count = symbols.get(1);
        assertEquals("count", count.name());
        assertEquals(Range.of(0, 16, 0, 21), count.selectionRange());
        assertEquals(Range.of(0, 16, 0, 24), count.range());
    }

    @Test
    void formattingPreservesComments() {
        String input = """
                // header comment
                {
                  a: 1, // trailing comment
                  /* block comment */ b: [1,2,3],
                  // before c
                  c: "hello"
                }
                """;
        TextDocument document = doc(input);
        List<TextEdit> edits = SUPPORT.format(document, FormattingOptions.defaults());
        assertEquals(1, edits.size(), "expected one full-document edit");
        TextEdit edit = edits.get(0);
        assertEquals(document.range(0, input.length()), edit.range());
        assertNotNull(edit.newText());
        assertFalse(edit.newText().equals(input), "input should have been reformatted");
        assertTrue(edit.newText().contains("// header comment"), edit.newText());
        assertTrue(edit.newText().contains("// trailing comment"), edit.newText());
        assertTrue(edit.newText().contains("/* block comment */"), edit.newText());
        assertTrue(edit.newText().contains("// before c"), edit.newText());
    }
}
