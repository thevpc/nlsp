package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.ColorInformation;
import net.thevpc.nlsp.api.ColorValue;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DiagnosticSeverity;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SemanticToken;
import net.thevpc.nlsp.api.TextDocument;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MtfFormatSupportTest {

    private static final MtfFormatSupport SUPPORT = new MtfFormatSupport();

    private static TextDocument doc(String text) {
        return new TextDocument("file:///sample.mtf", "mtf", 1, text);
    }

    private static SemanticToken token(List<SemanticToken> tokens, String type, Range range) {
        for (SemanticToken token : tokens) {
            if (type.equals(token.type()) && range.equals(token.range())) {
                return token;
            }
        }
        throw new AssertionError("no " + type + " token at " + range + " in " + tokens);
    }

    @Test
    void validMixedDocumentHasNoDiagnostics() {
        String text = """
                #) Title *em* and **bold**
                Some *italic* and **bold** and `code` and [[java:int x;]] and [[sh: ls]]
                * bullet item
                2*3*4
                \\*escaped\\*
                """;
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc(text));
        assertTrue(diagnostics.isEmpty(), "unexpected diagnostics: " + diagnostics);
    }

    @Test
    void unclosedMarkdownConstructsAreReported() {
        String text = """
                Some *italic and **bold and `code
                [[java:int x;
                ##:bogus:oops##
                ```sh
                echo hi
                """;
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc(text));
        List<String> codes = diagnostics.stream().map(Diagnostic::code).collect(Collectors.toList());
        assertEquals(List.of(
                "mtf.unclosed_emphasis",
                "mtf.unclosed_emphasis",
                "mtf.unclosed_inline_code",
                "mtf.unclosed_source",
                "mtf.invalid_style",
                "mtf.unclosed_code"), codes, "diagnostics: " + diagnostics);

        Diagnostic italic = diagnostics.get(0);
        assertEquals(DiagnosticSeverity.WARNING, italic.severity());
        assertEquals("nlsp-mtf", italic.source());
        assertEquals(Range.of(0, 5, 0, 6), italic.range());
        assertTrue(italic.message().contains("italic"), italic.message());

        Diagnostic bold = diagnostics.get(1);
        assertEquals(Range.of(0, 17, 0, 19), bold.range());
        assertTrue(bold.message().contains("bold"), bold.message());

        Diagnostic inline = diagnostics.get(2);
        assertEquals(DiagnosticSeverity.WARNING, inline.severity());
        assertTrue(inline.message().contains("inline code"), inline.message());

        Diagnostic source = diagnostics.get(3);
        assertEquals(DiagnosticSeverity.WARNING, source.severity());
        assertEquals(1, source.range().start().line());
        assertTrue(source.message().contains("]]"), source.message());

        Diagnostic style = diagnostics.get(4);
        assertEquals(DiagnosticSeverity.ERROR, style.severity());
        assertEquals(Range.of(2, 3, 2, 8), style.range());

        Diagnostic code = diagnostics.get(5);
        assertEquals(DiagnosticSeverity.ERROR, code.severity());
        assertEquals(Range.of(3, 0, 3, 3), code.range());
    }

    @Test
    void plainBracketsStarsAndUnknownEscapesAreNotDiagnosed() {
        assertTrue(SUPPORT.diagnose(doc("[[:x]] and [a] and [[unclosed")).isEmpty());
        assertTrue(SUPPORT.diagnose(doc("* item\n** not bold\n*.java\n\\a")).isEmpty());
        assertFalse(SUPPORT.diagnose(doc("[[java:x")).isEmpty());
    }

    @Test
    void semanticTokensCoverMarkdownAndNtfConstructs() {
        TextDocument document = doc("#) Title *it* **bold** `code` [[java:int x;]]");
        List<SemanticToken> tokens = SUPPORT.semanticTokens(document);
        token(tokens, "keyword", Range.of(0, 0, 0, 2));
        token(tokens, "heading", Range.of(0, 3, 0, 9));
        token(tokens, "operator", Range.of(0, 9, 0, 10));
        token(tokens, "emphasis", Range.of(0, 10, 0, 12));
        token(tokens, "operator", Range.of(0, 12, 0, 13));
        token(tokens, "operator", Range.of(0, 14, 0, 16));
        token(tokens, "strong", Range.of(0, 16, 0, 20));
        token(tokens, "operator", Range.of(0, 20, 0, 22));
        token(tokens, "operator", Range.of(0, 23, 0, 24));
        token(tokens, "string", Range.of(0, 24, 0, 28));
        token(tokens, "operator", Range.of(0, 28, 0, 29));
        token(tokens, "operator", Range.of(0, 30, 0, 32));
        token(tokens, "type", Range.of(0, 32, 0, 36));
        token(tokens, "operator", Range.of(0, 36, 0, 37));
        token(tokens, "string", Range.of(0, 37, 0, 43));
        token(tokens, "operator", Range.of(0, 43, 0, 45));
    }

    @Test
    void escapedMarkdownDelimitersAreOperatorsWithoutFormattingTokens() {
        String text = "\\*not italic\\* and \\`code\\`";
        TextDocument document = doc(text);
        assertTrue(SUPPORT.diagnose(document).isEmpty());
        List<SemanticToken> tokens = SUPPORT.semanticTokens(document);
        token(tokens, "operator", Range.of(0, 0, 0, 2));
        token(tokens, "operator", Range.of(0, 12, 0, 14));
        token(tokens, "operator", Range.of(0, 19, 0, 21));
        token(tokens, "operator", Range.of(0, 25, 0, 27));
        assertTrue(tokens.stream().noneMatch(t -> t.type().equals("emphasis")
                || t.type().equals("strong") || t.type().equals("string")));
    }


    @Test
    void colorStylesExposeColorsAndHover() {
        TextDocument document = doc("**##:fx123456:accent##** and ##:backgroundxddeeff:bg##\n");
        List<ColorInformation> colors = SUPPORT.documentColors(document);
        assertEquals(2, colors.size(), colors.toString());
        assertEquals(ColorValue.of(0x12, 0x34, 0x56), colors.get(0).color());
        assertEquals(ColorValue.of(0xDD, 0xEE, 0xFF), colors.get(1).color());
        Hover hover = SUPPORT.hover(document, Position.of(0, 9));
        assertNotNull(hover);
        assertTrue(hover.contents().contains("#123456"), hover.contents());
    }

    @Test
    void bulletMarkerHasNoTokens() {
        List<SemanticToken> tokens = SUPPORT.semanticTokens(doc("* item\n"));
        assertTrue(tokens.isEmpty(), "tokens: " + tokens);
    }
}
