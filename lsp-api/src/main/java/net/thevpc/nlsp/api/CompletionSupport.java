package net.thevpc.nlsp.api;

import java.util.List;

public interface CompletionSupport {
    List<CompletionItem> complete(TextDocument document, Position position);
}
