package net.thevpc.nlsp.api;

import java.util.Objects;

/**
 * Candidate textual representation for a color edit.
 */
public record ColorPresentation(String label, TextEdit textEdit) {

    public ColorPresentation {
        Objects.requireNonNull(label, "label");
    }
}
