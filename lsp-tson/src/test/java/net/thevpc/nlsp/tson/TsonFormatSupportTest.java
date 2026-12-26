package net.thevpc.nlsp.tson;

import net.thevpc.nuts.Nuts;
import net.thevpc.nlsp.api.ColorInformation;
import net.thevpc.nlsp.api.ColorValue;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DocumentSymbol;
import net.thevpc.nlsp.api.FormattingOptions;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SemanticToken;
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
    void semanticTokensDistinguishValuesObjectsAndAttributeNames() {
        String text = """
                @openapi("3.0.0")
                info {
                  id: demo
                  count: 3
                  enabled: true
                  username: string(format: uuid)
                  User(description: "User object") {
                    id: string
                  }
                }
                """;
        List<SemanticToken> tokens = SUPPORT.semanticTokens(doc(text));
        assertSemantic(tokens, "decorator", Range.of(0, 1, 0, 8));
        assertSemantic(tokens, "class", Range.of(1, 0, 1, 4));
        assertSemantic(tokens, "property", Range.of(2, 2, 2, 4));
        assertSemantic(tokens, "variable", Range.of(2, 6, 2, 10));
        assertSemantic(tokens, "number", Range.of(3, 9, 3, 10));
        assertSemantic(tokens, "boolean", Range.of(4, 11, 4, 15));
        assertSemantic(tokens, "function", Range.of(5, 12, 5, 18));
        assertSemantic(tokens, "property", Range.of(5, 19, 5, 25));
        assertSemantic(tokens, "struct", Range.of(6, 2, 6, 6));
        assertSemantic(tokens, "property", Range.of(6, 7, 6, 18));
        assertSemantic(tokens, "property", Range.of(7, 4, 7, 6));
    }

    @Test
    void semanticTokensCoverNamedAndFullArrays() {
        String text = """
                tags [ "a" "b" ]
                array(description: "items")[Item]
                """;
        List<SemanticToken> tokens = SUPPORT.semanticTokens(doc(text));
        assertSemantic(tokens, "class", Range.of(0, 0, 0, 4));
        assertSemantic(tokens, "struct", Range.of(1, 0, 1, 5));
    }


    @Test
    void colorValuesExposeColorsAndHover() {
        TextDocument document = doc("""
                {
                  color: "#ff8040"
                  background-color: red
                  label: "not a color"
                }
                """);
        List<ColorInformation> colors = SUPPORT.documentColors(document);
        assertEquals(2, colors.size(), colors.toString());
        assertEquals(ColorValue.of(0xFF, 0x80, 0x40), colors.get(0).color());
        assertEquals(ColorValue.of(255, 0, 0), colors.get(1).color());
        assertTrue(SUPPORT.hover(document, Position.of(1, 12)).contents().contains("#FF8040"));
    }

    private static void assertSemantic(List<SemanticToken> tokens, String type, Range range) {
        assertTrue(tokens.stream().anyMatch(t -> t.type().equals(type) && t.range().equals(range)),
                "missing " + type + " at " + range + " in " + tokens);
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
