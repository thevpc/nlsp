package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SemanticToken;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenType;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.custom.TsonCustomLexer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Semantic categories for TSON tokens. General TSON values (numbers, booleans,
 * strings, comments, separators) come straight from the compiler lexer; names
 * are classified by the following token:
 *
 * <ul>
 *   <li>name before {@code :} → attribute/property key</li>
 *   <li>name followed by a block/array {@code name { } / name [ ]} → named object</li>
 *   <li>name with parameters and a body {@code name(...) { } → full object</li>
 *   <li>name with parameters and no body {@code name(...)} → function/call</li>
 *   <li>other bare names → variable/value symbol</li>
 * </ul>
 */
final class TsonSemanticTokens {

    private TsonSemanticTokens() {
    }

    static List<SemanticToken> extract(TextDocument document) {
        String text = document.text();
        if (text == null || text.isEmpty()) {
            return Collections.emptyList();
        }
        List<NElementTokenImpl> all = new TsonCustomLexer(text).all();
        List<NElementTokenImpl> significant = new ArrayList<>();
        Map<NElementTokenImpl, Integer> indexByToken = new IdentityHashMap<>();
        for (NElementTokenImpl token : all) {
            if (token == null) {
                continue;
            }
            if (isTrivia(token.type())) {
                continue;
            }
            indexByToken.put(token, significant.size());
            significant.add(token);
        }
        List<SemanticToken> result = new ArrayList<>();
        for (NElementTokenImpl token : all) {
            if (token == null) {
                continue;
            }
            String type = semanticType(token, significant, indexByToken);
            if (type == null) {
                continue;
            }
            int start = Math.max(0, Math.min(token.startOffset(), text.length()));
            int end = Math.max(start, Math.min(token.endOffset(), text.length()));
            if (end <= start) {
                continue;
            }
            Range range = document.range(start, end);
            result.add(new SemanticToken(range, type));
        }
        return result;
    }

    private static boolean isTrivia(NElementTokenType type) {
        return type == NElementTokenType.SPACE
                || type == NElementTokenType.NEWLINE
                || type == NElementTokenType.LINE_COMMENT
                || type == NElementTokenType.BLOCK_COMMENT;
    }

    private static String semanticType(NElementTokenImpl token,
                                       List<NElementTokenImpl> significant,
                                       Map<NElementTokenImpl, Integer> indexByToken) {
        NElementTokenType type = token.type();
        switch (type) {
            case LINE_COMMENT:
            case BLOCK_COMMENT:
                return "comment";
            case NUMBER:
                return "number";
            case TRUE:
            case FALSE:
                return "boolean";
            case NULL:
                return "null";
            case DOUBLE_QUOTED_STRING:
            case SINGLE_QUOTED_STRING:
            case BACKTICK_STRING:
            case TRIPLE_DOUBLE_QUOTED_STRING:
            case TRIPLE_SINGLE_QUOTED_STRING:
            case TRIPLE_BACKTICK_STRING:
            case LINE_STRING:
            case BLOCK_STRING:
            case CHAR_STREAM:
            case BINARY_STREAM:
            case INSTANT:
            case LOCAL_DATE:
            case LOCAL_DATETIME:
            case LOCAL_TIME:
                return "string";
            case AT:
                return "decorator";
            case NAME:
                return classifyName(token, significant, indexByToken);
            case LPAREN:
            case RPAREN:
            case LBRACK:
            case RBRACK:
            case LBRACE:
            case RBRACE:
            case COMMA:
            case SEMICOLON:
            case SEMICOLON2:
            case COLON:
                return "separator";
            case OPERATOR_SYMBOL:
                return "operator";
            default:
                return null;
        }
    }

    private static String classifyName(NElementTokenImpl token,
                                       List<NElementTokenImpl> significant,
                                       Map<NElementTokenImpl, Integer> indexByToken) {
        Integer idx = indexByToken.get(token);
        if (idx == null) {
            return "variable";
        }
        int i = idx;
        if (i > 0 && significant.get(i - 1).type() == NElementTokenType.AT) {
            return "decorator";
        }
        if (i + 1 >= significant.size()) {
            return "variable";
        }
        NElementTokenType next = significant.get(i + 1).type();
        if (next == NElementTokenType.COLON) {
            return "property";
        }
        if (next == NElementTokenType.LBRACE || next == NElementTokenType.LBRACK) {
            // named object / named collection: name { ... } or name [ ... ]
            return "class";
        }
        if (next == NElementTokenType.LPAREN) {
            int close = matching(significant, i + 1,
                    NElementTokenType.LPAREN, NElementTokenType.RPAREN);
            if (close >= 0 && close + 1 < significant.size()) {
                NElementTokenType after = significant.get(close + 1).type();
                if (after == NElementTokenType.LBRACE || after == NElementTokenType.LBRACK) {
                    // full object / full collection: name(params) { ... }
                    return "struct";
                }
            }
            // parameters with no following body: function / parameterized value
            return "function";
        }
        return "variable";
    }

    private static int matching(List<NElementTokenImpl> tokens, int open,
                                NElementTokenType openType, NElementTokenType closeType) {
        int depth = 0;
        for (int i = open; i < tokens.size(); i++) {
            NElementTokenType type = tokens.get(i).type();
            if (type == openType) {
                depth++;
            } else if (type == closeType) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }
}
