package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.ColorInformation;
import net.thevpc.nlsp.api.ColorValue;
import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DocumentSymbol;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.Location;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NtexupFormatSupportTest {

    private static final NtexupFormatSupport SUPPORT = new NtexupFormatSupport();

    @TempDir
    Path tempDir;

    @BeforeAll
    static void initNuts() {
        Nuts.require("--offline", "--skip-welcome", "--!progress", "--color=never", "--yes",
                "--!init-platforms", "--!init-scripts", "--!init-launchers", "--!switch",
                "--desktop-launcher=unsupported", "--menu-launcher=unsupported", "--user-launcher=unsupported");
    }

    @Test
    void recognizesNtxFilesAndLanguageIds() {
        assertEquals(List.of("ntx", "ntexup"), SUPPORT.languageIds());
        assertEquals(List.of("*.ntx"), SUPPORT.filePatterns());
    }

    @Test
    void reportsHexAndNamedColorsWithHover() {
        String text = """
                accent := "#123456"
                styles {
                    @item { color: red, background-color: "#abc" }
                }
                text("Hello", color: "#ff000080")
                """;
        TextDocument doc = new TextDocument("file:///tmp/sample.ntx", "ntx", 1, text);
        List<ColorInformation> colors = SUPPORT.documentColors(doc);
        assertTrue(colors.stream().anyMatch(c -> c.color().equals(ColorValue.of(0x12, 0x34, 0x56))), colors.toString());
        assertTrue(colors.stream().anyMatch(c -> c.color().equals(ColorValue.of(255, 0, 0))), colors.toString());
        assertTrue(colors.stream().anyMatch(c -> c.color().equals(ColorValue.of(0xAA, 0xBB, 0xCC))), colors.toString());
        assertTrue(colors.stream().anyMatch(c -> c.color().equals(ColorValue.of(255, 0, 0, 0x80))), colors.toString());

        Hover hover = SUPPORT.hover(doc, Position.of(0, 13));
        assertNotNull(hover);
        assertTrue(hover.contents().contains("#123456"), hover.contents());
    }

    @Test
    void definesResolveAcrossIncludeAndParameters() throws Exception {
        String lib = """
                libAccent = "#abcdef"
                @define greeting(name, color: "red") {
                    group(color: color) {
                        text("Hello ${name}", color: "green")
                    }
                }
                """;
        String main = """
                title = "Demo"
                accent = "#123456"
                include("lib.ntx")
                @define localCard(heading) {
                    rectangle(background-color: accent)
                    rectangle(background-color: libAccent)
                    text(heading)
                }
                localCard(heading: title)
                greeting("World", color: accent)
                """;
        Path libFile = tempDir.resolve("lib.ntx");
        Path mainFile = tempDir.resolve("main.ntx");
        Files.writeString(libFile, lib, StandardCharsets.UTF_8);
        Files.writeString(mainFile, main, StandardCharsets.UTF_8);
        TextDocument doc = new TextDocument(mainFile.toUri().toString(), "ntx", 1, main);

        // local variable declaration
        Location accentDef = one(SUPPORT.definition(doc, positionOf(main, "rectangle(background-color: accent)", "accent")));
        assertEquals(1, accentDef.range().start().line());

        // variable declared in an included file
        Location libAccentDef = one(SUPPORT.definition(doc, positionOf(main, "rectangle(background-color: libAccent)", "libAccent")));
        assertEquals(libFile.toUri().toString(), libAccentDef.uri());
        assertEquals(0, libAccentDef.range().start().line());

        // local @define call
        Location localDef = one(SUPPORT.definition(doc, positionOf(main, "localCard(heading: title)", "localCard")));
        assertEquals(3, localDef.range().start().line());
        assertEquals(8, localDef.range().start().character());

        // parameter of local define
        Location headingDef = one(SUPPORT.definition(doc, positionOf(main, "text(heading)", "heading")));
        assertEquals(3, headingDef.range().start().line());

        // component defined in an included file
        Location greetingDef = one(SUPPORT.definition(doc, positionOf(main, "greeting(\"World\", color: accent)", "greeting")));
        assertEquals(libFile.toUri().toString(), greetingDef.uri());
        assertEquals(1, greetingDef.range().start().line());
        assertEquals(8, greetingDef.range().start().character());

        // include path navigates to the included file
        Location includeLoc = one(SUPPORT.definition(doc, positionOf(main, "include(\"lib.ntx\")", "lib.ntx")));
        assertEquals(libFile.toUri().toString(), includeLoc.uri());

        assertFalse(SUPPORT.documentColors(doc).isEmpty());
    }


    @Test
    void resolvesThemeComponentAndThemePath() throws Exception {
        Path repo = tempDir.resolve("theme-repo");
        Path themeDir = repo.resolve("mytheme").resolve("v1.0").resolve("theme");
        Files.createDirectories(themeDir);
        Path themeFile = themeDir.resolve("mytheme.ntx");
        String theme = """
                accent := "#123456"
                @define cover-slide() {
                    page { text("Cover", color: accent) }
                }
                """;
        Files.writeString(themeFile, theme, StandardCharsets.UTF_8);
        Path mainFile = tempDir.resolve("main.ntx");
        String main = """
                theme-repositories("%s")
                theme("mytheme#1.0")
                cover-slide()
                """.formatted(repo.toString().replace("\\", "/"));
        Files.writeString(mainFile, main, StandardCharsets.UTF_8);
        TextDocument doc = new TextDocument(mainFile.toUri().toString(), "ntx", 1, main);

        Location coverDef = one(SUPPORT.definition(doc, positionOf(main, "cover-slide()", "cover-slide")));
        assertEquals(themeFile.toUri().toString(), coverDef.uri());
        assertEquals(1, coverDef.range().start().line());

        Location themeLoc = one(SUPPORT.definition(doc, positionOf(main, "theme(\"mytheme#1.0\")", "mytheme#1.0")));
        assertEquals(themeFile.toUri().toString(), themeLoc.uri());

        TextDocument themeDoc = new TextDocument(themeFile.toUri().toString(), "ntx", 1, theme);
        Location accentDef = one(SUPPORT.definition(themeDoc, positionOf(theme, "color: accent", "accent")));
        assertEquals(themeFile.toUri().toString(), accentDef.uri());
        assertEquals(0, accentDef.range().start().line());
    }


    @Test
    void resolvesDirectoryAndGlobIncludeTargets() throws Exception {
        Path pages = tempDir.resolve("pages").resolve("sub");
        Files.createDirectories(pages);
        Path first = pages.resolve("a.ntx");
        Files.writeString(first, "page { text(\"A\") }\n");
        Path mainFile = tempDir.resolve("main.ntx");
        String main = """
                include("pages/**/*.ntx")
                include("pages")
                """;
        Files.writeString(mainFile, main);
        TextDocument doc = new TextDocument(mainFile.toUri().toString(), "ntx", 1, main);
        Location globLoc = one(SUPPORT.definition(doc, Position.of(0, 12)));
        assertEquals(first.toUri().toString(), globLoc.uri());
        Location dirLoc = one(SUPPORT.definition(doc, Position.of(1, 11)));
        assertEquals(first.toUri().toString(), dirLoc.uri());
    }


    @Test
    void completionHoverReferencesRenameSymbolsAndDiagnosticsWork() throws Exception {
        String lib = """
                @define greeting(name) {
                    text("Hello ${name}")
                }
                """;
        String main = """
                accent = "#123456"
                include("lib.ntx")
                @define localCard(heading) {
                    text(heading, color: accent)
                }
                localCard(heading: "Hi")
                greeting("World")
                loc
                """;
        Path libFile = tempDir.resolve("lib.ntx");
        Path mainFile = tempDir.resolve("main.ntx");
        Files.writeString(libFile, lib, StandardCharsets.UTF_8);
        Files.writeString(mainFile, main, StandardCharsets.UTF_8);
        TextDocument doc = new TextDocument(mainFile.toUri().toString(), "ntx", 1, main);

        List<CompletionItem> completions = SUPPORT.complete(doc, Position.of(7, 3));
        assertTrue(completions.stream().anyMatch(i -> i.label().equals("localCard")), completions.toString());

        Hover hover = SUPPORT.hover(doc, positionOf(main, "localCard(heading: \"Hi\")", "localCard"));
        assertNotNull(hover);
        assertTrue(hover.contents().contains("component"), hover.contents());
        assertTrue(hover.contents().contains("main.ntx"), hover.contents());

        List<Location> refs = SUPPORT.references(doc, positionOf(main, "color: accent", "accent"), false);
        assertFalse(refs.isEmpty(), refs.toString());
        assertTrue(refs.stream().allMatch(l -> l.uri().equals(mainFile.toUri().toString())), refs.toString());
        assertTrue(refs.stream().anyMatch(l -> l.range().start().line() == 3), refs.toString());

        List<Location> greetingRefs = SUPPORT.references(
                doc, positionOf(main, "greeting(\"World\")", "greeting"), true);
        assertEquals(2, greetingRefs.size(), greetingRefs.toString());
        assertTrue(greetingRefs.stream().anyMatch(l -> l.uri().equals(libFile.toUri().toString())), greetingRefs.toString());

        net.thevpc.nlsp.api.WorkspaceEdit rename = SUPPORT.rename(
                doc, positionOf(main, "color: accent", "accent"), "primary");
        assertNotNull(rename);
        assertEquals(1, rename.changes().size(), rename.changes().toString());
        assertTrue(rename.changes().get(mainFile.toUri().toString()).size() >= 2, rename.changes().toString());

        List<DocumentSymbol> symbols = SUPPORT.documentSymbols(doc);
        assertTrue(symbols.stream().anyMatch(s -> s.name().equals("localCard")), symbols.toString());
        assertTrue(symbols.stream().anyMatch(s -> s.name().equals("accent")), symbols.toString());

        String broken = """
                include("missing-file.ntx")
                """;
        Path brokenFile = tempDir.resolve("broken.ntx");
        Files.writeString(brokenFile, broken, StandardCharsets.UTF_8);
        TextDocument brokenDoc = new TextDocument(brokenFile.toUri().toString(), "ntx", 1, broken);
        List<Diagnostic> diagnostics = SUPPORT.diagnose(brokenDoc);
        assertTrue(diagnostics.stream().anyMatch(d -> "ntx.include".equals(d.code())), diagnostics.toString());
    }

    private static Position positionOf(String text, String lineFragment, String needle) {
        int line = 0;
        int offset = 0;
        for (String lineText : text.split("\n", -1)) {
            if (lineText.contains(lineFragment)) {
                int col = lineText.indexOf(lineFragment) + lineFragment.indexOf(needle);
                return Position.of(line, col);
            }
            offset += lineText.length() + 1;
            line++;
        }
        throw new AssertionError("missing line fragment: " + lineFragment);
    }

    private static Location one(List<Location> locations) {
        assertNotNull(locations);
        assertEquals(1, locations.size(), "expected one location, got " + locations);
        return locations.get(0);
    }
}
