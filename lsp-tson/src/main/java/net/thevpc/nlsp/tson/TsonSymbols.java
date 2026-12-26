package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.DocumentSymbol;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SymbolKind;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenType;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.custom.TsonCustomLexer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Builds document symbols from the TSON token stream. Keys of pairs are
 * reported as properties; named objects/arrays are reported as containers.
 */
final class TsonSymbols {

    private TsonSymbols() {
    }

    static List<DocumentSymbol> extract(TextDocument document) {
        List<NElementTokenImpl> all = new TsonCustomLexer(document.text()).all();
        List<NElementTokenImpl> tokens = new ArrayList<>();
        for (NElementTokenImpl token : all) {
            if (token == null) {
                continue;
            }
            switch (token.type()) {
                case SPACE:
                case NEWLINE:
                case LINE_COMMENT:
                case BLOCK_COMMENT:
                    break;
                default:
                    tokens.add(token);
            }
        }
        List<DocumentSymbol> symbols = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            NElementTokenImpl token = tokens.get(i);
            if (i + 1 < tokens.size() && tokens.get(i + 1).type() == NElementTokenType.COLON
                    && isKey(token)) {
                String name = keyName(token);
                int end = valueEnd(document, tokens, i + 2, token.endOffset());
                symbols.add(new DocumentSymbol(
                        name,
                        null,
                        SymbolKind.PROPERTY,
                        document.range(token.startOffset(), end),
                        document.range(token.startOffset(), token.endOffset())
                ));
            } else if (token.type() == NElementTokenType.NAME
                    && (i == 0 || tokens.get(i - 1).type() != NElementTokenType.COLON)
                    && i + 1 < tokens.size()
                    && (tokens.get(i + 1).type() == NElementTokenType.LBRACE
                    || tokens.get(i + 1).type() == NElementTokenType.LBRACK)) {
                NElementTokenType opener = tokens.get(i + 1).type();
                int close = matchingClose(tokens, i + 1);
                int end = close >= 0 ? tokens.get(close).endOffset() : lastEnd(tokens);
                symbols.add(new DocumentSymbol(
                        token.image(),
                        null,
                        opener == NElementTokenType.LBRACE ? SymbolKind.OBJECT : SymbolKind.ARRAY,
                        document.range(token.startOffset(), end),
                        document.range(token.startOffset(), token.endOffset())
                ));
            }
        }
        symbols.sort(Comparator.comparingInt(s -> s.range().start().line() * 1_000_000
                + s.range().start().character()));
        return symbols;
    }

    private static boolean isKey(NElementTokenImpl token) {
        return switch (token.type()) {
            case NAME,
                 DOUBLE_QUOTED_STRING,
                 SINGLE_QUOTED_STRING,
                 BACKTICK_STRING,
                 TRIPLE_DOUBLE_QUOTED_STRING,
                 TRIPLE_SINGLE_QUOTED_STRING,
                 TRIPLE_BACKTICK_STRING -> true;
            default -> false;
        };
    }

    private static String keyName(NElementTokenImpl token) {
        if (token.type() == NElementTokenType.NAME) {
            return token.image();
        }
        Object value = token.value();
        if (value instanceof String) {
            return (String) value;
        }
        return token.image();
    }

    private static int valueEnd(TextDocument document, List<NElementTokenImpl> tokens, int valueIndex, int fallback) {
        if (valueIndex >= tokens.size()) {
            return Math.min(fallback, document.length());
        }
        NElementTokenImpl value = tokens.get(valueIndex);
        if (isOpen(value.type())) {
            int close = matchingClose(tokens, valueIndex);
            return Math.min(close >= 0 ? tokens.get(close).endOffset() : lastEnd(tokens), document.length());
        }
        if (value.type() == NElementTokenType.NAME && valueIndex + 1 < tokens.size()
                && isOpen(tokens.get(valueIndex + 1).type())) {
            int close = matchingClose(tokens, valueIndex + 1);
            return Math.min(close >= 0 ? tokens.get(close).endOffset() : lastEnd(tokens), document.length());
        }
        return Math.min(value.endOffset(), document.length());
    }

    private static boolean isOpen(NElementTokenType type) {
        return type == NElementTokenType.LBRACE
                || type == NElementTokenType.LBRACK
                || type == NElementTokenType.LPAREN;
    }

    private static NElementTokenType closeFor(NElementTokenType type) {
        return switch (type) {
            case LBRACE -> NElementTokenType.RBRACE;
            case LBRACK -> NElementTokenType.RBRACK;
            case LPAREN -> NElementTokenType.RPAREN;
            default -> null;
        };
    }

    private static int matchingClose(List<NElementTokenImpl> tokens, int openIndex) {
        NElementTokenType open = tokens.get(openIndex).type();
        NElementTokenType close = closeFor(open);
        int depth = 0;
        for (int i = openIndex; i < tokens.size(); i++) {
            NElementTokenType type = tokens.get(i).type();
            if (type == open) {
                depth++;
            } else if (type == close) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int lastEnd(List<NElementTokenImpl> tokens) {
        return tokens.isEmpty() ? 0 : tokens.get(tokens.size() - 1).endOffset();
    }
}
