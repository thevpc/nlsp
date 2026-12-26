package net.thevpc.nlsp.api;

import java.util.Objects;

public record CompletionItem(String label, String detail, String insertText, CompletionItemKind kind,
                             String documentation) {

    public CompletionItem {
        Objects.requireNonNull(label, "label");
    }

    public static CompletionItem of(String label, CompletionItemKind kind) {
        return new CompletionItem(label, null, label, kind, null);
    }
}
