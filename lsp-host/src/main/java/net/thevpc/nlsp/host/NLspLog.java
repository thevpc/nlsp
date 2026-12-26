package net.thevpc.nlsp.host;

import java.io.PrintStream;

/**
 * All host and plugin logging goes to stderr; stdout is reserved for LSP.
 */
public final class NLspLog {

    private static final PrintStream ERR = System.err;

    private NLspLog() {
    }

    public static void info(String message) {
        ERR.println("[nlsp] " + message);
    }

    public static void warn(String message) {
        ERR.println("[nlsp] WARN: " + message);
    }

    public static void error(String message) {
        ERR.println("[nlsp] ERROR: " + message);
    }

    public static void error(String message, Throwable error) {
        ERR.println("[nlsp] ERROR: " + message + ": " + error);
        if (error != null) {
            error.printStackTrace(ERR);
        }
    }
}
