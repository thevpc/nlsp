package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DiagnosticSeverity;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SemanticToken;
import net.thevpc.nlsp.api.TextDocument;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NtfFormatSupportTest {

    private static final NtfFormatSupport SUPPORT = new NtfFormatSupport();

    private static TextDocument doc(String text) {
        return new TextDocument("file:///sample.ntf", "ntf", 1, text);
    }

    private static String resource(String name) throws Exception {
        try (InputStream in = NtfFormatSupportTest.class.getResourceAsStream("/" + name)) {
            assertNotNull(in, "missing test resource " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Diagnostic diagnosticWithCode(List<Diagnostic> diagnostics, String code) {
        for (Diagnostic d : diagnostics) {
            if (code.equals(d.code())) {
                return d;
            }
        }
        throw new AssertionError("no diagnostic with code [" + code + "] in " + diagnostics);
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
    void realNtfFilesHaveNoDiagnostics() throws Exception {
        for (String name : List.of("test.ntf", "settings.ntf", "welcome.ntf")) {
            List<Diagnostic> diagnostics = SUPPORT.diagnose(doc(resource(name)));
            assertTrue(diagnostics.isEmpty(), name + " diagnostics: " + diagnostics);
        }
    }

    @Test
    void validConstructsHaveNoDiagnostics() {
        String text = """
                ##) Title
                #) Sub title
                \\# not a title
                ##:success:ok##
                ##{error:bad ##:warn:w##}##
                ```sh echo hi```
                ##Text##
                """;
        assertTrue(SUPPORT.diagnose(doc(text)).isEmpty(),
                "unexpected diagnostics: " + SUPPORT.diagnose(doc(text)));
    }

    @Test
    void invalidStyleIsReportedAtTheStyleName() {
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc("##:bogus:oops##"));
        Diagnostic d = diagnosticWithCode(diagnostics, "ntf.invalid_style");
        assertEquals(DiagnosticSeverity.ERROR, d.severity());
        assertEquals("nlsp-ntf", d.source());
        assertEquals(Range.of(0, 3, 0, 8), d.range());
        assertTrue(d.message().contains("bogus"), d.message());
    }

    @Test
    void unclosedStyleAndCodeBlockAreReportedAtTheirOpeners() {
        String text = """
                ##:success:unclosed
                ```sh
                echo hi
                """;
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc(text));
        Diagnostic style = diagnosticWithCode(diagnostics, "ntf.unclosed_style");
        assertEquals(DiagnosticSeverity.ERROR, style.severity());
        assertEquals(Range.of(0, 0, 0, 11), style.range());
        assertTrue(style.message().contains("success"), style.message());

        Diagnostic code = diagnosticWithCode(diagnostics, "ntf.unclosed_code");
        assertEquals(DiagnosticSeverity.ERROR, code.severity());
        assertEquals(Range.of(1, 0, 1, 3), code.range());
        assertTrue(code.message().contains("```"), code.message());
    }

    @Test
    void unclosedCompositeStyleIsReported() {
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc("##{success:ok"));
        Diagnostic d = diagnosticWithCode(diagnostics, "ntf.unclosed_style");
        assertEquals(Range.of(0, 0, 0, 11), d.range());
        assertTrue(d.message().contains("composite"), d.message());
        assertTrue(d.message().contains("success"), d.message());
    }

    @Test
    void semanticTokensCoverTitlesStylesAndCodeFences() {
        TextDocument document = doc("""
                ##) Title
                ##:keyword:if## text
                ```sh echo hi```
                """);
        List<SemanticToken> tokens = SUPPORT.semanticTokens(document);
        token(tokens, "keyword", Range.of(0, 0, 0, 3));
        token(tokens, "heading", Range.of(0, 4, 0, 9));

        token(tokens, "operator", Range.of(1, 0, 1, 3));
        token(tokens, "keyword", Range.of(1, 3, 1, 10));
        token(tokens, "operator", Range.of(1, 10, 1, 11));
        token(tokens, "keyword", Range.of(1, 11, 1, 13));
        token(tokens, "operator", Range.of(1, 13, 1, 15));

        token(tokens, "operator", Range.of(2, 0, 2, 3));
        token(tokens, "type", Range.of(2, 3, 2, 5));
        token(tokens, "string", Range.of(2, 5, 2, 13));
        token(tokens, "operator", Range.of(2, 13, 2, 16));
    }

    @Test
    void escapesAndPrimaryStylesAreTokenized() {
        TextDocument document = doc("\\##T#\n##bold##");
        List<SemanticToken> tokens = SUPPORT.semanticTokens(document);
        token(tokens, "operator", Range.of(0, 0, 0, 2));
        token(tokens, "operator", Range.of(1, 0, 1, 2));
        token(tokens, "heading", Range.of(1, 2, 1, 6));
        token(tokens, "operator", Range.of(1, 6, 1, 8));
        assertFalse(tokens.isEmpty());
    }
}
