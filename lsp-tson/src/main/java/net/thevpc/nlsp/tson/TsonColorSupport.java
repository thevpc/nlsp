package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.ColorInformation;
import net.thevpc.nlsp.api.ColorValue;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenType;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.custom.TsonCustomLexer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Extracts color literals from TSON/NTX text using the TSON compiler lexer.
 * Literal hex strings are recognized anywhere in NTX documents; other values
 * (named colors, palette references, comma-separated RGB) are recognized in
 * color-like property values and arrays.
 */
final class TsonColorSupport {

    private TsonColorSupport() {
    }

    private static final class Literal {
        final int start;
        final int end;
        final String text;
        final boolean quoted;

        Literal(int start, int end, String text, boolean quoted) {
            this.start = start;
            this.end = end;
            this.text = text;
            this.quoted = quoted;
        }
    }

    static List<ColorInformation> colors(TextDocument document, boolean allowStandaloneHexStrings) {
        if (document == null || document.text() == null || document.text().isEmpty()) {
            return Collections.emptyList();
        }
        String source = document.text();
        List<NElementTokenImpl> significant = new ArrayList<>();
        for (NElementTokenImpl token : new TsonCustomLexer(source).all()) {
            if (token == null || isTrivia(token.type())) {
                continue;
            }
            if (token.startOffset() < 0 || token.endOffset() <= token.startOffset()) {
                continue;
            }
            significant.add(token);
        }
        List<ColorInformation> result = new ArrayList<>();
        Deque<Boolean> bracketStack = new ArrayDeque<>();
        for (int i = 0; i < significant.size(); i++) {
            NElementTokenImpl token = significant.get(i);
            NElementTokenType type = token.type();
            if (type == NElementTokenType.LBRACK) {
                boolean isColorArray = isColorContainerOpen(significant, i)
                        || (!bracketStack.isEmpty() && bracketStack.peek());
                bracketStack.push(isColorArray);
                continue;
            }
            if (type == NElementTokenType.RBRACK) {
                if (!bracketStack.isEmpty()) {
                    bracketStack.pop();
                }
                continue;
            }
            if (isKeyToken(significant, i)) {
                continue;
            }
            boolean inColorArray = !bracketStack.isEmpty() && bracketStack.peek();
            boolean afterColorKey = isDirectColorValue(significant, i);
            if (!inColorArray && !afterColorKey && !allowStandaloneHexStrings) {
                continue;
            }
            Literal literal = literal(source, token);
            if (literal == null) {
                continue;
            }
            boolean allow = inColorArray || afterColorKey
                    || (allowStandaloneHexStrings && literal.quoted && startsWithHexPrefix(literal.text));
            if (!allow) {
                continue;
            }
            ColorValue color = ColorSupportUtil.parseLiteral(literal.text);
            if (color != null && literal.end > literal.start) {
                result.add(new ColorInformation(document.range(literal.start, literal.end), color));
            }
        }
        return ColorSupportUtil.sorted(result);
    }

    private static boolean isTrivia(NElementTokenType type) {
        return type == NElementTokenType.SPACE
                || type == NElementTokenType.NEWLINE
                || type == NElementTokenType.LINE_COMMENT
                || type == NElementTokenType.BLOCK_COMMENT;
    }

    private static boolean isKeyToken(List<NElementTokenImpl> tokens, int index) {
        if (index + 1 >= tokens.size()) {
            return false;
        }
        NElementTokenImpl token = tokens.get(index);
        if (!isNameLike(token.type())) {
            return false;
        }
        return isKeySeparator(tokens.get(index + 1));
    }

    private static boolean isDirectColorValue(List<NElementTokenImpl> tokens, int index) {
        if (index < 2) {
            return false;
        }
        if (!isKeySeparator(tokens.get(index - 1))) {
            return false;
        }
        return isColorPropertyName(tokenText(tokens.get(index - 2)));
    }

    private static boolean isColorContainerOpen(List<NElementTokenImpl> tokens, int index) {
        if (index < 2) {
            return false;
        }
        if (!isKeySeparator(tokens.get(index - 1))) {
            return false;
        }
        return isColorPropertyName(tokenText(tokens.get(index - 2)));
    }

    private static boolean isKeySeparator(NElementTokenImpl token) {
        if (token == null) {
            return false;
        }
        if (token.type() == NElementTokenType.COLON) {
            return true;
        }
        if (token.type() == NElementTokenType.OPERATOR_SYMBOL) {
            String image = token.image();
            return ":=".equals(image) || "=".equals(image);
        }
        return false;
    }

    private static boolean isNameLike(NElementTokenType type) {
        switch (type) {
            case NAME:
            case DOUBLE_QUOTED_STRING:
            case SINGLE_QUOTED_STRING:
            case BACKTICK_STRING:
            case TRIPLE_DOUBLE_QUOTED_STRING:
            case TRIPLE_SINGLE_QUOTED_STRING:
            case TRIPLE_BACKTICK_STRING:
            case LINE_STRING:
            case BLOCK_STRING:
                return true;
            default:
                return false;
        }
    }

    static boolean isColorPropertyName(String raw) {
        if (raw == null) {
            return false;
        }
        String key = raw.trim();
        if (key.length() >= 2 && ColorSupportUtil.isQuote(key.charAt(0))
                && key.charAt(key.length() - 1) == key.charAt(0)) {
            key = key.substring(1, key.length() - 1);
        }
        StringBuilder normalized = new StringBuilder(key.length());
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c == '-' || c == '_' || Character.isWhitespace(c)) {
                continue;
            }
            normalized.append(Character.toLowerCase(c));
        }
        String name = normalized.toString();
        if (name.isEmpty()) {
            return false;
        }
        return name.endsWith("color")
                || name.endsWith("colors")
                || name.equals("fg")
                || name.equals("bg")
                || name.equals("fill")
                || name.equals("paint");
    }

    private static boolean startsWithHexPrefix(String text) {
        return text.startsWith("#") || text.startsWith("#");
    }

    private static Literal literal(String source, NElementTokenImpl token) {
        int rawStart = token.startOffset();
        int rawEnd = Math.min(token.endOffset(), source.length());
        if (rawStart < 0 || rawEnd <= rawStart) {
            return null;
        }
        switch (token.type()) {
            case NAME:
                return new Literal(rawStart, rawEnd, source.substring(rawStart, rawEnd), false);
            case DOUBLE_QUOTED_STRING:
            case SINGLE_QUOTED_STRING:
            case BACKTICK_STRING:
                return quotedLiteral(source, rawStart, rawEnd, 1);
            case TRIPLE_DOUBLE_QUOTED_STRING:
            case TRIPLE_SINGLE_QUOTED_STRING:
            case TRIPLE_BACKTICK_STRING:
                return quotedLiteral(source, rawStart, rawEnd, 3);
            case LINE_STRING: {
                if (rawEnd > rawStart && source.charAt(rawStart) == '\u00B6') {
                    int start = rawStart + 1;
                    return start < rawEnd
                            ? new Literal(start, rawEnd, source.substring(start, rawEnd), true)
                            : null;
                }
                return null;
            }
            case BLOCK_STRING: {
                if (rawEnd >= rawStart + 2 && source.startsWith("\u00B6\u00B6", rawStart)) {
                    int start = rawStart + 2;
                    int end = rawEnd;
                    if (end >= start + 2 && source.startsWith("\u00B6\u00B6", end - 2)) {
                        end -= 2;
                    }
                    return start < end
                            ? new Literal(start, end, source.substring(start, end), true)
                            : null;
                }
                return null;
            }
            default:
                return null;
        }
    }

    private static Literal quotedLiteral(String source, int rawStart, int rawEnd, int fence) {
        char quote = source.charAt(rawStart);
        int start = rawStart + fence;
        int end = rawEnd;
        if (end >= start + fence && source.charAt(end - 1) == quote) {
            end -= fence;
        }
        if (start >= end) {
            return null;
        }
        return new Literal(start, end, source.substring(start, end), true);
    }

    private static String tokenText(NElementTokenImpl token) {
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
            char first = s.charAt(0);
            char last = s.charAt(s.length() - 1);
            if (ColorSupportUtil.isQuote(first) && first == last) {
                return s.substring(1, s.length() - 1);
            }
        }
        return s;
    }
}
