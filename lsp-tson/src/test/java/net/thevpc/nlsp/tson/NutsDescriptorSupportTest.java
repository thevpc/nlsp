package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.Hover;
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

class NutsDescriptorSupportTest {

    private static final NutsDescriptorSupport SUPPORT = new NutsDescriptorSupport();

    @BeforeAll
    static void initNuts() {
        Nuts.require("--offline", "--skip-welcome", "--!progress", "--color=never", "--yes",
                "--!init-platforms", "--!init-scripts", "--!init-launchers", "--!switch",
                "--desktop-launcher=unsupported", "--menu-launcher=unsupported", "--user-launcher=unsupported");
    }

    private static TextDocument doc(String text) {
        return new TextDocument("file:///sample.nuts", "nuts", 1, text);
    }

    private static String resource(String name) throws Exception {
        try (InputStream in = NutsDescriptorSupportTest.class.getResourceAsStream("/" + name)) {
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
    void realDescriptorFilesValidateWithoutDiagnostics() throws Exception {
        List<Diagnostic> nsh = SUPPORT.diagnose(doc(resource("nsh-lib.nuts")));
        assertTrue(nsh.isEmpty(), "nsh-lib.nuts diagnostics: " + nsh);
        List<Diagnostic> host = SUPPORT.diagnose(doc(resource("lsp-host.nuts")));
        assertTrue(host.isEmpty(), "lsp-host.nuts diagnostics: " + host);
    }

    @Test
    void missingAndInvalidIdsAreReported() {
        Diagnostic missing = diagnosticWithCode(SUPPORT.diagnose(doc("{ name: \"X\" }")), "E_MISSING_ID");
        assertTrue(missing.message().contains("'id'"), missing.message());
        assertTrue(missing.range().start().line() == 0);

        Diagnostic bad = diagnosticWithCode(
                SUPPORT.diagnose(doc("{ id: \"not an id\" }")), "E_INVALID_ID");
        assertTrue(bad.message().contains("groupId:artifactId#version"), bad.message());
        assertEquals(0, bad.range().start().line());
    }

    @Test
    void unknownPropertyAndWrongTypesAreReported() {
        List<Diagnostic> unknown = SUPPORT.diagnose(doc("{\n  id: \"g:a#1.0\"\n  dependecies: [\"g:b#1.0\"]\n}"));
        Diagnostic unknownDiag = diagnosticWithCode(unknown, "E_UNKNOWN_PROPERTY");
        assertTrue(unknownDiag.message().contains("dependecies"), unknownDiag.message());
        assertEquals(2, unknownDiag.range().start().line());

        List<Diagnostic> wrong = SUPPORT.diagnose(doc("{\n  id: \"g:a#1.0\"\n  name: 12\n  condition: []\n}"));
        int typeErrors = 0;
        for (Diagnostic d : wrong) {
            if ("E_TYPE".equals(d.code())) {
                typeErrors++;
            }
        }
        assertEquals(2, typeErrors, "diagnostics: " + wrong);
    }

    @Test
    void invalidDependenciesFlagsAndPropertiesAreReported() {
        String text = """
                {
                  id: "g:a#1.0"
                  dependencies: ["bad dep"]
                  flags: ["exec", "bogus"]
                  properties: [
                    { value: "x" }
                  ]
                }
                """;
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc(text));
        Diagnostic dep = diagnosticWithCode(diagnostics, "E_INVALID_DEPENDENCY");
        assertEquals(2, dep.range().start().line(), dep.toString());
        assertTrue(dep.message().contains("bad dep"), dep.message());

        Diagnostic flag = diagnosticWithCode(diagnostics, "E_INVALID_FLAG");
        assertTrue(flag.message().contains("bogus"), flag.message());
        assertEquals(3, flag.range().start().line());

        Diagnostic property = diagnosticWithCode(diagnostics, "E_MISSING_PROPERTY");
        assertTrue(property.message().contains("'name'"), property.message());
        assertTrue(property.range().start().line() >= 4, property.toString());
    }

    @Test
    void duplicateDescriptorMemberIsReported() {
        String text = "{\n  id: \"g:a#1.0\"\n  name: \"A\"\n  name: \"B\"\n}";
        List<Diagnostic> diagnostics = SUPPORT.diagnose(doc(text));
        Diagnostic dup = diagnosticWithCode(diagnostics, "E_DUP_KEY");
        assertTrue(dup.message().contains("name"), dup.message());
    }

    @Test
    void completionSuggestsContextualDescriptorFields() {
        TextDocument root = doc("{\n  \n}");
        List<String> rootLabels = SUPPORT.complete(root, Position.of(1, 2)).stream()
                .map(CompletionItem::label).toList();
        assertTrue(rootLabels.contains("id"), rootLabels.toString());
        assertTrue(rootLabels.contains("dependencies"), rootLabels.toString());
        assertTrue(rootLabels.contains("condition"), rootLabels.toString());

        TextDocument property = doc("{\n  properties: [\n    {\n      \n    }\n  ]\n}");
        List<String> propertyLabels = SUPPORT.complete(property, Position.of(3, 6)).stream()
                .map(CompletionItem::label).toList();
        assertTrue(propertyLabels.contains("name"), propertyLabels.toString());
        assertTrue(propertyLabels.contains("value"), propertyLabels.toString());
        assertTrue(propertyLabels.contains("condition"), propertyLabels.toString());

        TextDocument flags = doc("{\n  flags: [\n    \n  ]\n}");
        List<String> flagLabels = SUPPORT.complete(flags, Position.of(2, 4)).stream()
                .map(CompletionItem::label).toList();
        assertTrue(flagLabels.contains("exec"), flagLabels.toString());
        assertTrue(flagLabels.contains("nuts-app"), flagLabels.toString());
        assertFalse(flagLabels.contains("dependencies"), flagLabels.toString());
    }

    @Test
    void hoverExplainsDescriptorFieldsAndFlags() {
        TextDocument document = doc("{\n  id: \"g:a#1.0\"\n  flags: [\"exec\"]\n  condition {\n    platform: [\"java\"]\n  }\n}");
        Hover idHover = SUPPORT.hover(document, Position.of(1, 3));
        assertNotNull(idHover);
        assertTrue(idHover.contents().contains("Artifact identifier"), idHover.contents());
        assertEquals(1, idHover.range().start().line());

        Hover flagHover = SUPPORT.hover(document, Position.of(2, 12));
        assertNotNull(flagHover);
        assertTrue(flagHover.contents().contains("executable"), flagHover.contents());

        Hover conditionHover = SUPPORT.hover(document, Position.of(3, 4));
        assertNotNull(conditionHover);
        assertTrue(conditionHover.contents().contains("Environment condition"), conditionHover.contents());
    }
}
