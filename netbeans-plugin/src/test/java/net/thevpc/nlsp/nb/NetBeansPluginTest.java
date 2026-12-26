package net.thevpc.nlsp.nb;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetBeansPluginTest {

    @TempDir
    Path tempDir;

    @Test
    void providerDeclaresAllSupportedMimeTypes() {
        assertEquals(Set.of("text/x-tson", "text/x-ntf", "text/x-mtf"),
                new TsonLanguageServerProvider().getMimeTypes());
    }

    @Test
    void nutsLauncherPropertyIsHonoredAndCommandIsBotQuiet() throws Exception {
        Path nuts = tempDir.resolve("nuts");
        Files.writeString(nuts, "#!/bin/sh\n");
        Files.setPosixFilePermissions(nuts, PosixFilePermissions.fromString("rwxr-xr-x"));
        String old = System.getProperty("nlsp.nuts");
        String oldOffline = System.getProperty("nlsp.offline");
        try {
            System.setProperty("nlsp.nuts", nuts.toString());
            System.setProperty("nlsp.offline", "true");
            String found = NutsLocator.findNutsExecutable();
            assertEquals(nuts.toAbsolutePath().toString(), found);

            List<String> command = NutsLocator.buildCommand(found);
            assertEquals(found, command.get(0));
            assertTrue(command.contains("-B"));
            assertTrue(command.contains("-y"));
            assertTrue(command.contains("--offline"));
            assertTrue(command.contains(NutsLocator.HOST_ID));
            assertTrue(command.contains("--stdio"));
        } finally {
            restore("nlsp.nuts", old);
            restore("nlsp.offline", oldOffline);
        }
    }

    @Test
    void installHelpExplainsHowToInstallNuts() {
        String help = NutsLocator.installHelp();
        assertTrue(help.contains("Nuts"), help);
        assertTrue(help.contains("https://github.com/thevpc/nuts"), help);
    }

    @Test
    void textMateGrammarResourcesArePresent() throws Exception {
        assertGrammar("/net/thevpc/nlsp/nb/tson.tmLanguage.json", "source.tson",
                "comment.block.tson", "string.quoted.double.tson");
        assertGrammar("/net/thevpc/nlsp/nb/ntf.tmLanguage.json", "source.ntf",
                "markup.heading.ntf", "entity.name.function.decorator.ntf");
        assertGrammar("/net/thevpc/nlsp/nb/mtf.tmLanguage.json", "source.mtf",
                "markup.bold.mtf", "entity.name.function.decorator.mtf");
    }

    private static void assertGrammar(String resource, String scope, String... expected) throws Exception {
        try (InputStream in = NetBeansPluginTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, "grammar resource missing: " + resource);
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"scopeName\": \"" + scope + "\""), json);
            for (String token : expected) {
                assertTrue(json.contains(token), resource + " missing " + token + ": " + json);
            }
            assertFalse(json.isBlank());
        }
    }

    @Test
    void semanticTokenFontColorsAreProvided() throws Exception {
        for (String name : new String[]{"tson-fontsColors-light.xml", "tson-fontsColors-dark.xml"}) {
            try (InputStream in = getClass().getResourceAsStream("/net/thevpc/nlsp/nb/" + name)) {
                assertNotNull(in, name + " missing");
                String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(xml.contains("name=\"mod-number\" foreColor="), xml);
                assertTrue(xml.contains("name=\"mod-boolean\" foreColor="), xml);
                assertTrue(xml.contains("name=\"mod-property\""), xml);
                assertTrue(xml.contains("name=\"mod-class\""), xml);
                assertTrue(xml.contains("name=\"mod-struct\""), xml);
                assertTrue(xml.contains("name=\"mod-function\""), xml);
            }
        }
        try (InputStream in = getClass().getResourceAsStream("/net/thevpc/nlsp/nb/layer.xml")) {
            String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(xml.contains("tson-fontsColors-light.xml"), xml);
            assertTrue(xml.contains("tson-fontsColors-dark.xml"), xml);
        }
    }

    @Test
    void mimeResolversCoverNutsNtfAndMtf() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/net/thevpc/nlsp/nb/layer.xml")) {
            assertNotNull(in, "layer.xml missing");
            String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(xml.contains("stringvalue=\"nuts\""), xml);
            assertTrue(xml.contains("text/x-ntf"), xml);
            assertTrue(xml.contains("text/x-mtf"), xml);
            assertTrue(xml.contains("NtfDataObject"), xml);
            assertTrue(xml.contains("MtfDataObject"), xml);
        }
    }

    private static void restore(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}
