package net.thevpc.nlsp.noapi;

import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenType;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.custom.TsonCustomLexer;
import net.thevpc.nuts.toolbox.noapi.convert.NoApiDiagnostics;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small text/token helpers shared by NoAPI diagnostics, completion and hover.
 */
final class TsonTextSupport {

    private static final Pattern QUOTED_WORD = Pattern.compile("'([^']+)'");
    private static final Pattern REF_SCHEMA = Pattern.compile("#/components/schemas/([A-Za-z_$][A-Za-z0-9_.$-]*)");

    private TsonTextSupport() {
    }

    static List<NElementTokenImpl> tokens(String text) {
        List<NElementTokenImpl> result = new ArrayList<>();
        for (NElementTokenImpl token : new TsonCustomLexer(text == null ? "" : text).all()) {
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
                    result.add(token);
            }
        }
        return result;
    }

    static String tokenText(NElementTokenImpl token) {
        if (token == null) {
            return "";
        }
        switch (token.type()) {
            case DOUBLE_QUOTED_STRING:
            case SINGLE_QUOTED_STRING:
            case BACKTICK_STRING:
            case TRIPLE_DOUBLE_QUOTED_STRING:
            case TRIPLE_SINGLE_QUOTED_STRING:
            case TRIPLE_BACKTICK_STRING:
            case LINE_STRING:
            case BLOCK_STRING: {
                Object value = token.value();
                if (value instanceof String) {
                    return (String) value;
                }
                return stripQuotes(token.image());
            }
            default:
                return token.image() == null ? "" : token.image();
        }
    }

    private static String stripQuotes(String image) {
        if (image == null) {
            return "";
        }
        String s = image.trim();
        if (s.length() >= 2) {
            char a = s.charAt(0);
            char b = s.charAt(s.length() - 1);
            if ((a == '"' && b == '"') || (a == '\'' && b == '\'') || (a == '`' && b == '`')) {
                return s.substring(1, s.length() - 1);
            }
        }
        return s;
    }

    static String wordAt(String text, int offset) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int at = Math.max(0, Math.min(offset, text.length()));
        int start = at;
        while (start > 0 && isWordChar(text.charAt(start - 1))) {
            start--;
        }
        int end = at;
        while (end < text.length() && isWordChar(text.charAt(end))) {
            end++;
        }
        return text.substring(start, end);
    }

    static Range wordRange(TextDocument document, int offset) {
        String text = document.text();
        int at = Math.max(0, Math.min(offset, text.length()));
        int start = at;
        while (start > 0 && isWordChar(text.charAt(start - 1))) {
            start--;
        }
        int end = at;
        while (end < text.length() && isWordChar(text.charAt(end))) {
            end++;
        }
        return document.range(start, end);
    }

    static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || c == '@' || c == '$';
    }

    /**
     * Returns the names of the containers enclosing the given offset, from outermost to
     * innermost. Pairs such as {@code paths: { ... }} yield {@code paths}; heads such as
     * {@code GET("/x") { ... }} yield {@code GET}.
     */
    static List<String> enclosingKeys(String text, int offset) {
        List<NElementTokenImpl> tokens = tokens(text);
        Deque<Frame> stack = new ArrayDeque<>();
        for (int i = 0; i < tokens.size(); i++) {
            NElementTokenImpl token = tokens.get(i);
            if (token.startOffset() >= offset) {
                break;
            }
            NElementTokenType type = token.type();
            if (isOpen(type)) {
                stack.addLast(new Frame(type, type == NElementTokenType.LPAREN ? "" : keyForOpen(tokens, i)));
            } else if (isClose(type)) {
                NElementTokenType open = matchingOpen(type);
                while (!stack.isEmpty()) {
                    Frame top = stack.removeLast();
                    if (top.type == open) {
                        break;
                    }
                }
            }
        }
        List<String> result = new ArrayList<>();
        for (Frame frame : stack) {
            result.add(frame.key);
        }
        return result;
    }

    private static String keyForOpen(List<NElementTokenImpl> tokens, int openIndex) {
        int p = openIndex - 1;
        if (p < 0) {
            return "";
        }
        NElementTokenType pt = tokens.get(p).type();
        if (pt == NElementTokenType.RPAREN) {
            int depth = 0;
            for (int i = p; i >= 0; i--) {
                NElementTokenType t = tokens.get(i).type();
                if (t == NElementTokenType.RPAREN) {
                    depth++;
                } else if (t == NElementTokenType.LPAREN) {
                    depth--;
                    if (depth == 0) {
                        if (i > 0 && isNameLike(tokens.get(i - 1).type())) {
                            return tokenText(tokens.get(i - 1));
                        }
                        break;
                    }
                }
            }
            return "";
        }
        if (pt == NElementTokenType.COLON) {
            if (p - 1 >= 0 && isNameLike(tokens.get(p - 1).type())) {
                return tokenText(tokens.get(p - 1));
            }
            return "";
        }
        if (isNameLike(pt)) {
            return tokenText(tokens.get(p));
        }
        return "";
    }

    private static boolean isOpen(NElementTokenType type) {
        return type == NElementTokenType.LBRACE
                || type == NElementTokenType.LBRACK
                || type == NElementTokenType.LPAREN;
    }

    private static boolean isClose(NElementTokenType type) {
        return type == NElementTokenType.RBRACE
                || type == NElementTokenType.RBRACK
                || type == NElementTokenType.RPAREN;
    }

    private static NElementTokenType matchingOpen(NElementTokenType close) {
        return switch (close) {
            case RBRACE -> NElementTokenType.LBRACE;
            case RBRACK -> NElementTokenType.LBRACK;
            case RPAREN -> NElementTokenType.LPAREN;
            default -> null;
        };
    }

    static boolean isNameLike(NElementTokenType type) {
        return switch (type) {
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

    private static final class Frame {
        final NElementTokenType type;
        final String key;

        Frame(NElementTokenType type, String key) {
            this.type = type;
            this.key = key;
        }
    }

    static Range locateDiagnostic(TextDocument document, NoApiDiagnostics.Diagnostic diagnostic) {
        String text = document.text();
        List<NElementTokenImpl> tokens = tokens(text);
        String message = diagnostic.message == null ? "" : diagnostic.message;
        List<String> quoted = new ArrayList<>();
        Matcher qm = QUOTED_WORD.matcher(message);
        while (qm.find()) {
            quoted.add(qm.group(1));
        }
        for (String candidate : quoted) {
            NElementTokenImpl key = findKeyToken(tokens, candidate);
            if (key == null) {
                key = findToken(tokens, candidate, true, false);
            }
            if (key != null) {
                return clampRange(document, key.startOffset(), key.endOffset());
            }
        }
        String path = diagnostic.path == null ? "" : diagnostic.path.trim();
        while (path.endsWith("]")) {
            int open = path.lastIndexOf('[');
            if (open < 0) {
                break;
            }
            path = path.substring(0, open);
        }
        if (path.startsWith("$.")) {
            path = path.substring(2);
        } else if (path.startsWith("$")) {
            path = path.substring(1);
        }
        int dot = path.lastIndexOf('.');
        String leaf = dot >= 0 ? path.substring(dot + 1) : path;
        int paren = leaf.indexOf('(');
        if (paren >= 0) {
            leaf = leaf.substring(0, paren);
        }
        if (!leaf.isEmpty()) {
            String parent = null;
            String[] segments = path.split("\\.");
            if (segments.length >= 2) {
                parent = segments[segments.length - 2];
                int paren2 = parent.indexOf('(');
                if (paren2 >= 0) {
                    parent = parent.substring(0, paren2);
                }
            }
            if (parent != null && !parent.isEmpty()) {
                NElementTokenImpl parentToken = findKeyToken(tokens, parent);
                if (parentToken != null) {
                    for (NElementTokenImpl token : tokens) {
                        if (token.startOffset() >= parentToken.endOffset()
                                && tokenText(token).equals(leaf)) {
                            return clampRange(document, token.startOffset(), token.endOffset());
                        }
                    }
                }
            }
            NElementTokenImpl token = findToken(tokens, leaf, true, false);
            if (token == null) {
                token = findToken(tokens, leaf, false, false);
            }
            if (token != null) {
                return clampRange(document, token.startOffset(), token.endOffset());
            }
        }
        return fallbackRange(document);
    }

    private static NElementTokenImpl findKeyToken(List<NElementTokenImpl> tokens, String text) {
        for (int i = 0; i < tokens.size(); i++) {
            NElementTokenImpl token = tokens.get(i);
            if (!tokenText(token).equals(text)) {
                continue;
            }
            if (i + 1 < tokens.size()) {
                NElementTokenType next = tokens.get(i + 1).type();
                if (next == NElementTokenType.COLON || next == NElementTokenType.LBRACE
                        || next == NElementTokenType.LBRACK || next == NElementTokenType.LPAREN) {
                    return token;
                }
            }
        }
        return null;
    }

    private static NElementTokenImpl findToken(List<NElementTokenImpl> tokens, String text,
                                                boolean exact, boolean last) {
        NElementTokenImpl found = null;
        for (NElementTokenImpl token : tokens) {
            String value = tokenText(token);
            boolean match = exact ? value.equals(text) : value.equalsIgnoreCase(text);
            if (match) {
                found = token;
                if (!last) {
                    return token;
                }
            }
        }
        return found;
    }

    /**
     * Finds a schema declaration name inside {@code components.schemas} (or a
     * root {@code schemas} block): {@code Name: type}, {@code Name { ... }} or
     * {@code Name(...) { ... }}. Returns the range of the declaration name token.
     */
    static Range schemaDeclarationRange(TextDocument document, String name) {
        if (document == null || name == null || name.isBlank()) {
            return null;
        }
        List<NElementTokenImpl> tokens = tokens(document.text());
        Deque<String> scopes = new ArrayDeque<>();
        for (int i = 0; i < tokens.size(); i++) {
            NElementTokenImpl token = tokens.get(i);
            NElementTokenType type = token.type();
            if (type == NElementTokenType.LBRACE) {
                scopes.addLast(keyForOpen(tokens, i));
                continue;
            }
            if (type == NElementTokenType.RBRACE) {
                if (!scopes.isEmpty()) {
                    scopes.removeLast();
                }
                continue;
            }
            if (type != NElementTokenType.NAME || !name.equals(tokenText(token))) {
                continue;
            }
            if (!"schemas".equals(scopes.peekLast())) {
                continue;
            }
            if (!isSchemaDeclarationAt(tokens, i)) {
                continue;
            }
            return schemaDefinitionRange(document, token.startOffset(), token.endOffset());
        }
        return null;
    }

    private static boolean isSchemaDeclarationAt(List<NElementTokenImpl> tokens, int index) {
        if (index + 1 >= tokens.size()) {
            return false;
        }
        NElementTokenType next = tokens.get(index + 1).type();
        if (next == NElementTokenType.COLON || next == NElementTokenType.LBRACE) {
            return true;
        }
        if (next == NElementTokenType.LPAREN) {
            int close = matchingToken(tokens, index + 1,
                    NElementTokenType.LPAREN, NElementTokenType.RPAREN);
            return close > index && close + 1 < tokens.size()
                    && tokens.get(close + 1).type() == NElementTokenType.LBRACE;
        }
        return false;
    }

    private static int matchingToken(List<NElementTokenImpl> tokens, int open,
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

    static Range schemaDefinitionRange(TextDocument document, int startOffset, int endOffset) {
        return clampRange(document, startOffset, endOffset);
    }

    static Range clampRange(TextDocument document, int start, int end) {
        int len = document.length();
        int s = Math.max(0, Math.min(start, len));
        int e = Math.max(s, Math.min(end, len));
        if (e <= s) {
            e = Math.min(len, s + 1);
            if (e <= s) {
                return Range.of(0, 0, 0, 0);
            }
        }
        return document.range(s, e);
    }

    static Range fallbackRange(TextDocument document) {
        return clampRange(document, 0, Math.min(1, document.length()));
    }

    static boolean insideReferenceSchema(String text, int offset) {
        Matcher m = REF_SCHEMA.matcher(text);
        while (m.find()) {
            if (offset >= m.start() && offset <= m.end()) {
                return true;
            }
        }
        return false;
    }

    static String referenceSchemaNameAt(String text, int offset) {
        Matcher m = REF_SCHEMA.matcher(text);
        while (m.find()) {
            if (offset >= m.start() && offset <= m.end()) {
                return m.group(1);
            }
        }
        return null;
    }

    static String schemaDescription(String text, String name) {
        if (text == null || name == null || name.isBlank()) {
            return null;
        }
        Pattern declaration = Pattern.compile(
                "(?m)(?:^|\\n)[^\\S\\n]*(?:@[A-Za-z_][A-Za-z0-9_]*(?:\\([^\\n]*\\))?[^\\S\\n]*\\n[^\\S\\n]*)*"
                        + Pattern.quote(name)
                        + "(?:\\s*:\\s*[A-Za-z_$][A-Za-z0-9_$-]*)?(?:\\s*\\([^\\n{}]*\\))?\\s*\\{");
        Matcher m = declaration.matcher(text);
        while (m.find()) {
            String head = text.substring(m.start(), Math.min(text.length(), m.end() + 400));
            Matcher desc = Pattern.compile("description\\s*:\\s*\\\"((?:\\\\.|[^\\\"])*)\\\"").matcher(head);
            if (desc.find()) {
                return desc.group(1);
            }
            Matcher annotationDesc = Pattern.compile("@description\\s*\\(\\s*\\\"((?:\\\\.|[^\\\"])*)\\\"").matcher(head);
            if (annotationDesc.find()) {
                return annotationDesc.group(1);
            }
            Matcher lineDesc = Pattern.compile("description\\s*:\\s*\\u00b6(?:\\u00b6)?\\s*([^\\n\\u00b6]+)").matcher(head);
            if (lineDesc.find()) {
                return lineDesc.group(1).trim();
            }
            return "";
        }
        return null;
    }

    static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }
}
