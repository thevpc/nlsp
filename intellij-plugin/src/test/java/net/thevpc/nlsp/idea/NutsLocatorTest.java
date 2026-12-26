package net.thevpc.nlsp.idea;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NutsLocatorTest {

    @TempDir
    Path tempDir;

    @Test
    void launcherPropertyIsHonoredAndCommandIsQuiet() throws Exception {
        Path nuts = tempDir.resolve("nuts");
        Files.writeString(nuts, "#!/bin/sh\n");
        Files.setPosixFilePermissions(nuts, PosixFilePermissions.fromString("rwxr-xr-x"));
        String oldNuts = System.getProperty("nlsp.nuts");
        String oldOffline = System.getProperty("nlsp.offline");
        String oldConfig = System.getProperty("nlsp.config");
        try {
            System.setProperty("nlsp.nuts", nuts.toString());
            System.setProperty("nlsp.offline", "true");
            System.setProperty("nlsp.config", tempDir.resolve("plugins.tson").toString());
            String found = NutsLocator.findNutsExecutable();
            assertEquals(nuts.toAbsolutePath().toString(), found);

            List<String> command = NutsLocator.buildCommand(found);
            assertEquals(found, command.get(0));
            assertTrue(command.contains("-B"));
            assertTrue(command.contains("-y"));
            assertTrue(command.contains("--offline"));
            assertTrue(command.contains(NutsLocator.HOST_ID));
            assertTrue(command.contains("--stdio"));
            assertTrue(command.contains("--config=" + tempDir.resolve("plugins.tson")));
        } finally {
            restore("nlsp.nuts", oldNuts);
            restore("nlsp.offline", oldOffline);
            restore("nlsp.config", oldConfig);
        }
    }

    @Test
    void defaultCommandHasNoOptionalFlags() {
        List<String> command = NutsLocator.buildCommand("/opt/nuts");
        assertEquals(List.of("/opt/nuts", "-B", "-y", NutsLocator.HOST_ID, "--stdio"), command);
    }

    @Test
    void installHelpExplainsHowToInstallNuts() {
        String help = NutsLocator.installHelp();
        assertTrue(help.contains("Nuts"), help);
        assertTrue(help.contains("https://github.com/thevpc/nuts"), help);
        assertTrue(help.contains("-Dnlsp.nuts"), help);
        assertFalse(help.isBlank());
    }

    private static void restore(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}
