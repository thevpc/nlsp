package net.thevpc.nlsp.api;

import java.util.Objects;

public record TextEdit(Range range, String newText) {

    public TextEdit {
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(newText, "newText");
    }
}
