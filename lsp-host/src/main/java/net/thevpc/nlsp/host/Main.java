package net.thevpc.nlsp.host;

import net.thevpc.nuts.Nuts;
import org.eclipse.lsp4j.jsonrpc.Launcher;
import org.eclipse.lsp4j.launch.LSPLauncher;
import org.eclipse.lsp4j.services.LanguageClient;

import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * NLSP host entry point. stdout is reserved for the protocol; all diagnostic
 * output, including Nuts boot messages, is redirected to stderr.
 */
public final class Main {

    public static final String VERSION = "1.0.0";

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        String configPath = null;
        boolean offline = false;
        boolean printHelp = false;
        boolean printVersion = false;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--help".equals(arg) || "-h".equals(arg)) {
                printHelp = true;
            } else if ("--version".equals(arg) || "-v".equals(arg)) {
                printVersion = true;
            } else if ("--offline".equals(arg)) {
                offline = true;
            } else if ("--stdio".equals(arg)) {
                // stdio is the only supported transport
            } else if ("--config".equals(arg) && i + 1 < args.length) {
                configPath = args[++i];
            } else if (arg.startsWith("--config=")) {
                configPath = arg.substring("--config=".length());
            } else {
                NLspLog.warn("ignoring unknown argument: " + arg);
            }
        }
        if (printHelp) {
            System.out.println("nlsp " + VERSION);
            System.out.println("Usage: nlsp [--stdio] [--config=<plugins.tson>] [--offline] [--version] [--help]");
            return;
        }
        if (printVersion) {
            System.out.println("nlsp " + VERSION);
            return;
        }

        InputStream protocolInput = System.in;
        PrintStream protocolOutput = System.out;
        // Everything printed by Nuts or a plugin after this point goes to stderr.
        System.setOut(System.err);

        if (configPath == null) {
            String env = System.getenv("NLSP_CONFIG");
            if (env != null && !env.isBlank()) {
                configPath = env;
            } else {
                configPath = Paths.get(System.getProperty("user.home"), PluginConfig.DEFAULT_RELATIVE_PATH).toString();
            }
        }

        try {
            initNuts(offline);
        } catch (Throwable error) {
            NLspLog.error("unable to initialize Nuts; language plugins cannot be resolved", error);
        }

        PluginConfig config;
        try {
            config = PluginConfig.load(Path.of(configPath));
        } catch (Throwable error) {
            NLspLog.error("unable to read plugin config " + configPath + "; using built-in defaults", error);
            config = PluginConfig.defaults();
        }

        PluginManager pluginManager = new PluginManager();
        pluginManager.load(config);

        NLspLanguageServer server = new NLspLanguageServer(pluginManager, VERSION);
        server.setExitHandler(() -> System.exit(server.isShutdownRequested() ? 0 : 1));

        Launcher<LanguageClient> launcher = LSPLauncher.createServerLauncher(
                server, protocolInput, protocolOutput);
        server.connect(launcher.getRemoteProxy());
        launcher.startListening().get();
    }

    private static void initNuts(boolean offline) {
        List<String> arguments = new ArrayList<>();
        if (offline) {
            arguments.add("--offline");
        }
        arguments.add("--skip-welcome");
        arguments.add("--!progress");
        arguments.add("--color=never");
        arguments.add("--yes");
        arguments.add("--!init-platforms");
        arguments.add("--!init-scripts");
        arguments.add("--!init-launchers");
        arguments.add("--!switch");
        arguments.add("--desktop-launcher=unsupported");
        arguments.add("--menu-launcher=unsupported");
        arguments.add("--user-launcher=unsupported");
        Nuts.require(arguments.toArray(new String[0]));
    }
}
