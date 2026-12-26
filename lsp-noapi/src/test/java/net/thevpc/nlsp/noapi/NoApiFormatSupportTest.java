package net.thevpc.nlsp.noapi;

import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DiagnosticSeverity;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.Location;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoApiFormatSupportTest {

    private static final NoApiFormatSupport SUPPORT = new NoApiFormatSupport();

    @BeforeAll
    static void initNuts() {
        Nuts.require("--offline", "--skip-welcome", "--!progress", "--color=never", "--yes",
                "--!init-platforms", "--!init-scripts", "--!init-launchers", "--!switch",
                "--desktop-launcher=unsupported", "--menu-launcher=unsupported", "--user-launcher=unsupported");
    }

    private static TextDocument doc(String text) {
        return new TextDocument("file:///work/api.noapi.tson", "noapi", 1, text);
    }

    private static String resource(String name) throws Exception {
        try (InputStream in = NoApiFormatSupportTest.class.getResourceAsStream("/" + name)) {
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

    @Test
    void realSampleFilesValidateWithoutDiagnostics() throws Exception {
        List<Diagnostic> ftusa = SUPPORT.diagnose(doc(resource("ftusa-api.tson")));
        assertTrue(ftusa.isEmpty(), "ftusa-api.tson diagnostics: " + ftusa);
        List<Diagnostic> deprecated = SUPPORT.diagnose(doc(resource("deprecated-api.tson")));
        assertTrue(deprecated.isEmpty(), "deprecated-api.tson diagnostics: " + deprecated);
        List<Diagnostic> enums = SUPPORT.diagnose(doc(resource("enums-api.tson")));
        assertTrue(enums.isEmpty(), "enums-api.tson diagnostics: " + enums);
    }

    @Test
    void reservedSchemaNameIsReportedAtTheKey() {
        TextDocument document = doc("""
                components {
                  schemas {
                    string: object { a: string }
                  }
                }
                """);
        List<Diagnostic> diagnostics = SUPPORT.diagnose(document);
        Diagnostic d = diagnosticWithCode(diagnostics, "E_RESERVED_NAME");
        assertEquals(DiagnosticSeverity.ERROR, d.severity());
        assertEquals("nlsp-noapi", d.source());
        assertTrue(d.message().contains("string"), d.message());
        assertEquals(2, d.range().start().line(), d.toString());
        assertTrue(d.range().start().character() >= 4, d.toString());
    }

    @Test
    void duplicateOperationAndDuplicateIdMistakesAreReported() {
        String duplicateOp = """
                paths {
                  GET("/x") { out(200): void { description: "d" } }
                  GET("/x") { out(200): void { description: "d" } }
                }
                """;
        Diagnostic dupOp = diagnosticWithCode(SUPPORT.diagnose(doc(duplicateOp)), "E_DUP_OPERATION");
        assertTrue(dupOp.message().contains("GET /x"), dupOp.message());
        assertFalse(dupOp.range().end().equals(dupOp.range().start()), dupOp.toString());

        String duplicateId = """
                info { id: a title: "T" version: "1" }
                custom { openapi-document-id: b }
                """;
        Diagnostic dupId = diagnosticWithCode(SUPPORT.diagnose(doc(duplicateId)), "E_DUPLICATE_ID");
        assertTrue(dupId.message().contains("info.id"), dupId.message());
        assertEquals(1, dupId.range().start().line(), dupId.toString());
    }

    @Test
    void unresolvedSchemaReferenceIsReported() {
        String text = """
                components {
                  schemas {
                    Thing: object { a: string }
                  }
                }
                paths {
                  GET("/x") {
                    out(200): Missing(json description: "d")
                  }
                }
                """;
        Diagnostic d = diagnosticWithCode(SUPPORT.diagnose(doc(text)), "E_UNRESOLVED_REF");
        assertTrue(d.message().contains("Missing"), d.message());
        assertEquals(7, d.range().start().line(), d.toString());
        assertTrue(d.range().start().character() >= 4, d.toString());
    }

    @Test
    void badExampleIsReportedAsExampleMismatch() {
        String text = """
                paths {
                  POST("/thing") {
                    out(200): Thing(json) {
                      description: "d"
                      example: { "name": 12 }
                    }
                  }
                }
                components {
                  schemas {
                    Thing: object {
                      @required name: string
                    }
                  }
                }
                """;
        Diagnostic d = diagnosticWithCode(SUPPORT.diagnose(doc(text)), "E_EXAMPLE_MISMATCH");
        assertTrue(d.message().contains("requires a string"), d.message());
        assertEquals(4, d.range().start().line(), d.toString());
    }

    @Test
    void plainTsonOpenApiDocumentNavigatesToSchemaDeclaration() {
        String text = """
                @openapi("3.0.0")
                components {
                  schemas {
                    User(description: "User object") {
                      id: string
                    }
                  }
                }
                paths {
                  GET("/users") {
                    out(200): array(description: "list")[User]
                  }
                }
                """;
        TextDocument document = new TextDocument("file:///work/api.tson", "tson", 1, text);
        assertTrue(NoApiFormatSupport.isNoApiDocument(document));

        int usage = text.indexOf("[User]") + 1;
        Position position = positionAt(text, usage);
        List<Location> locations = SUPPORT.definition(document, position);
        assertEquals(1, locations.size(), "definition: " + locations);
        assertEquals(document.uri(), locations.get(0).uri());
        assertEquals(Range.of(3, 4, 3, 8), locations.get(0).range());

        // Plain non-OpenAPI TSON must stay owned by the TSON plugin.
        TextDocument plain = new TextDocument("file:///work/plain.tson", "tson", 1, "{ a: 1 }");
        assertFalse(NoApiFormatSupport.isNoApiDocument(plain));
    }

    private static Position positionAt(String text, int offset) {
        int line = 0;
        int column = 0;
        for (int i = 0; i < offset && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
                column = 0;
            } else {
                column++;
            }
        }
        return Position.of(line, column);
    }

    @Test
    void syntaxErrorsAreLeftToTheTsonPlugin() {
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc("paths { GET(\"/x\") { out(200): void }"));
        assertTrue(diagnostics.isEmpty(), "syntax diagnostics should be owned by TSON: " + diagnostics);
    }

    @Test
    void completionIsContextAware() {
        TextDocument root = doc("{\n  \n}");
        List<String> rootLabels = SUPPORT.complete(root, Position.of(1, 2)).stream()
                .map(CompletionItem::label).toList();
        assertTrue(rootLabels.contains("paths"), rootLabels.toString());
        assertTrue(rootLabels.contains("components"), rootLabels.toString());
        assertTrue(rootLabels.contains("@openapi"), rootLabels.toString());

        TextDocument operation = doc("""
                paths {
                  GET("/x") {
                    
                  }
                }
                """);
        List<String> opLabels = SUPPORT.complete(operation, Position.of(2, 4)).stream()
                .map(CompletionItem::label).toList();
        assertTrue(opLabels.contains("out"), opLabels.toString());
        assertTrue(opLabels.contains("in"), opLabels.toString());
        assertTrue(opLabels.contains("@summary"), opLabels.toString());

        TextDocument annotation = doc("""
                paths {
                  @
                }
                """);
        List<String> annLabels = SUPPORT.complete(annotation, Position.of(1, 3)).stream()
                .map(CompletionItem::label).toList();
        assertTrue(annLabels.contains("@summary"), annLabels.toString());
        assertTrue(annLabels.contains("@deprecated"), annLabels.toString());

        TextDocument schema = doc("""
                components {
                  schemas {
                    Thing: object {
                      
                    }
                  }
                }
                """);
        List<String> schemaLabels = SUPPORT.complete(schema, Position.of(3, 6)).stream()
                .map(CompletionItem::label).toList();
        assertTrue(schemaLabels.contains("string"), schemaLabels.toString());
        assertTrue(schemaLabels.contains("@required"), schemaLabels.toString());
    }


    @Test
    void allSpecAnnotationsAreCompletedAfterAtPrefixAndTypedLetter() {
        TextDocument document = doc("""
                paths {
                  GET("/x") {
                    @r
                  }
                }
                """);
        List<CompletionItem> items = SUPPORT.complete(document, Position.of(2, 6));
        List<String> labels = items.stream().map(CompletionItem::label).toList();
        assertTrue(labels.contains("@required"), labels.toString());
        assertTrue(labels.contains("@raw"), labels.toString());
        CompletionItem required = items.stream().filter(i -> i.label().equals("@required")).findFirst().orElseThrow();
        assertEquals("required", required.insertText());
        assertNotNull(required.textEdit());
        assertEquals("@required", required.textEdit().newText());
        assertEquals(Range.of(2, 4, 2, 6), required.textEdit().range());

        TextDocument all = doc("paths {\n  @\n}");
        List<String> allLabels = SUPPORT.complete(all, Position.of(1, 3)).stream()
                .map(CompletionItem::label).toList();
        for (String expected : List.of(
                "@openapi", "@summary", "@description", "@operationId", "@tags",
                "@deprecated", "@enabled", "@security", "@example", "@metadata",
                "@required", "@path", "@query", "@header", "@cookie", "@param",
                "@body", "@raw")) {
            assertTrue(allLabels.contains(expected), "missing " + expected + " in " + allLabels);
        }
    }

    @Test
    void specMediaShorthandsAndComponentContextsAreCompleted() {
        String mediaText = """
                paths {
                  POST("/x") {
                    out(200): Result(
                  }
                }
                """;
        TextDocument media = doc(mediaText);
        int mediaOffset = mediaText.indexOf("Result(") + "Result(".length();
        List<String> mediaLabels = SUPPORT.complete(media, positionAt(mediaText, mediaOffset)).stream()
                .map(CompletionItem::label).toList();
        for (String expected : List.of("yml", "html", "xls", "xlsx", "doc", "docx", "zip")) {
            assertTrue(mediaLabels.contains(expected), "missing media " + expected + " in " + mediaLabels);
        }

        TextDocument schemes = doc("""
                components {
                  securitySchemes {
                    
                  }
                }
                """);
        List<String> schemeLabels = SUPPORT.complete(schemes, Position.of(2, 6)).stream()
                .map(CompletionItem::label).toList();
        assertTrue(schemeLabels.contains("http"), schemeLabels.toString());
        assertTrue(schemeLabels.contains("apiKey"), schemeLabels.toString());
        assertTrue(schemeLabels.contains("oauth2"), schemeLabels.toString());
    }

    @Test
    void hoverExplainsNoApiVocabularyAndSchemaDeclarations() {
        TextDocument document = doc("""
                @openapi("3.0.0")
                info { id: demo title: "Demo" version: "1.0.0" }
                paths {
                  GET("/x") {
                    out(200): Login(json description: "d")
                  }
                }
                components {
                  schemas {
                    @description("Login input")
                    Login: object {
                      username: string
                    }
                  }
                }
                """);
        Hover openapi = SUPPORT.hover(document, Position.of(0, 3));
        assertNotNull(openapi);
        assertTrue(openapi.contents().contains("OpenAPI version"), openapi.contents());

        Hover get = SUPPORT.hover(document, Position.of(3, 5));
        assertNotNull(get);
        assertTrue(get.contents().contains("Condensed operation head"), get.contents());

        Hover string = SUPPORT.hover(document, Position.of(11, 18));
        assertNotNull(string);
        assertTrue(string.contents().contains("String schema head"), string.contents());

        Hover schema = SUPPORT.hover(document, Position.of(4, 16));
        assertNotNull(schema);
        assertTrue(schema.contents().contains("Login input"), schema.contents());
    }
}
