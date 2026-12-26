package net.thevpc.nlsp.idea;

import java.util.Locale;

/**
 * File-name helpers shared by the IntelliJ LSP provider and descriptor.
 */
public final class NlspFiles {

    private NlspFiles() {
    }

    public static boolean isSupportedFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".tson")
                || lower.endsWith(".nuts")
                || lower.endsWith(".ntf")
                || lower.endsWith(".mtf")
                || lower.endsWith(".ntx")
                || lower.endsWith(".hl");
    }

    public static String languageIdForFileName(String fileName) {
        if (fileName == null) {
            return "plaintext";
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".noapi.tson")) {
            return "noapi";
        }
        if (lower.endsWith(".tson")) {
            return "tson";
        }
        if (lower.endsWith(".nuts")) {
            return "nuts";
        }
        if (lower.endsWith(".ntf")) {
            return "ntf";
        }
        if (lower.endsWith(".mtf")) {
            return "mtf";
        }
        if (lower.endsWith(".ntx")) {
            return "ntx";
        }
        if (lower.endsWith(".hl")) {
            return "hl";
        }
        return "plaintext";
    }
}
