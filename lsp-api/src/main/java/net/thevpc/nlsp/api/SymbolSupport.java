package net.thevpc.nlsp.api;

import java.util.List;

public interface SymbolSupport {
    List<DocumentSymbol> documentSymbols(TextDocument document);
}
