package net.thevpc.nlsp.api;

import java.util.List;

public interface FormattingSupport {
    List<TextEdit> format(TextDocument document, FormattingOptions options);
}
