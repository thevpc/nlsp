package net.thevpc.nlsp.api;

import java.util.List;

/**
 * Base service interface implemented by every NLSP language plugin.
 * Optional capabilities are separate interfaces discovered with {@code instanceof}.
 */
public interface FormatSupport {

    /**
     * Language identifiers handled by this plugin (for example {@code "tson"}).
     */
    List<String> languageIds();

    /**
     * File name patterns handled by this plugin (for example {@code "*.tson"}).
     */
    List<String> filePatterns();

    /**
     * Human-readable plugin name.
     */
    default String displayName() {
        return getClass().getSimpleName();
    }

    /**
     * Computes diagnostics for the current document snapshot.
     */
    List<Diagnostic> diagnose(TextDocument document);
}
