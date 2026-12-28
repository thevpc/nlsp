package net.thevpc.nlsp.nb;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Locates the Nuts launcher used to start the NLSP language server.
 */
public final class NutsLocator {

    public static final String MIME_TSON = "text/x-tson";
    public static final String MIME_NTF = "text/x-ntf";
    public static final String MIME_MTF = "text/x-mtf";
    public static final String MIME_NTX = "text/x-ntx";
    public static final String HOST_ID = "net.thevpc.nlsp:lsp-host#1.0.0.0";

    private NutsLocator() {
    }

    public static String findNutsExecutable() {
        String property = System.getProperty("nlsp.nuts");
        if (isExecutableFile(property)) {
            return Path.of(property).toAbsolutePath().normalize().toString();
        }
        String env = System.getenv("NLSP_NUTS");
        if (isExecutableFile(env)) {
            return Path.of(env).toAbsolutePath().normalize().toString();
        }
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String dir : pathEnv.split(File.pathSeparator)) {
                if (dir.isBlank()) {
                    continue;
                }
                String found = findInDirectory(Path.of(dir));
                if (found != null) {
                    return found;
                }
            }
        }
        String workspaceBin = System.getenv("NUTS_WORKSPACE_BINDIR");
        if (workspaceBin != null) {
            String found = findInDirectory(Path.of(workspaceBin));
            if (found != null) {
                return found;
            }
        }
        String userHome = System.getProperty("user.home");
        if (userHome != null) {
            String[] roots = {
                    ".local/share/nuts/bin/ws",
                    ".nuts/bin/ws",
                    ".config/nuts/bin/ws"
            };
            for (String root : roots) {
                String found = searchWorkspaceLaunchers(Path.of(userHome, root));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String findInDirectory(Path directory) {
        for (String name : executableNames()) {
            Path candidate = directory.resolve(name);
            if (Files.isRegularFile(candidate) && (isWindows() || Files.isExecutable(candidate))) {
                return candidate.toAbsolutePath().normalize().toString();
            }
        }
        return null;
    }

    private static String searchWorkspaceLaunchers(Path root) {
        if (!Files.isDirectory(root)) {
            return null;
        }
        try (Stream<Path> stream = Files.walk(root, 16)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> executableNames().contains(p.getFileName().toString()))
                    .filter(p -> p.toString().replace('\\', '/').contains("/id/net/thevpc/nuts/nuts/"))
                    .map(p -> p.toAbsolutePath().normalize().toString())
                    .sorted(java.util.Comparator
                            .comparing((String s) -> !s.contains("/default-workspace/"))
                            .thenComparing(java.util.Comparator.naturalOrder()))
                    .findFirst()
                    .orElse(null);
        } catch (IOException ex) {
            return null;
        }
    }

    private static List<String> executableNames() {
        if (isWindows()) {
            return List.of("nuts.cmd", "nuts.bat", "nuts.exe", "nuts");
        }
        return List.of("nuts");
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static boolean isExecutableFile(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        Path path = Path.of(value);
        return Files.isRegularFile(path) && (isWindows() || Files.isExecutable(path));
    }

    public static List<String> buildCommand(String nutsExecutable) {
        List<String> command = new ArrayList<>();
        command.add(nutsExecutable);
        command.add("-B");
        command.add("-y");
        if (isOffline()) {
            command.add("--offline");
        }
        command.add(HOST_ID);
        command.add("--stdio");
        String config = configuredPropertyOrEnv("nlsp.config", "NLSP_CONFIG");
        if (config != null && !config.isBlank()) {
            command.add("--config=" + config);
        }
        return command;
    }

    private static boolean isOffline() {
        String value = configuredPropertyOrEnv("nlsp.offline", "NLSP_OFFLINE");
        return value != null && Boolean.parseBoolean(value.trim());
    }

    private static String configuredPropertyOrEnv(String property, String env) {
        String value = System.getProperty(property);
        if (value != null && !value.isBlank()) {
            return value;
        }
        return System.getenv(env);
    }

    public static String installHelp() {
        return "NLSP needs the Nuts package manager to launch its language server, "
                + "but no 'nuts' launcher was found.\n\n"
                + "Install Nuts from https://github.com/thevpc/nuts, make sure the 'nuts' command is on PATH, "
                + "or point the NetBeans option -J-Dnlsp.nuts=/path/to/nuts (or NLSP_NUTS) at the launcher.";
    }
}
