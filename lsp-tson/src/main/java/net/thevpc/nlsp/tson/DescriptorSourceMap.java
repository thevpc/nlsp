package net.thevpc.nlsp.tson;

import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenType;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.custom.TsonCustomLexer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Lightweight source map for a TSON document: nodes carry token offsets and key ranges so
 * validation diagnostics and hovers can point at the exact member in a {@code .nuts} file.
 */
final class DescriptorSourceMap {

    static final class Node {
        String key;
        int keyStart = -1;
        int keyEnd = -1;
        int start = -1;
        int end = -1;
        int index = -1;
        boolean object;
        boolean array;
        String text = "";
        final List<Node> children = new ArrayList<>();

        Node childByKey(String name, int occurrence) {
            int seen = 0;
            for (Node child : children) {
                if (Objects.equals(name, child.key)) {
                    if (seen == occurrence) {
                        return child;
                    }
                    seen++;
                }
            }
            return null;
        }

        Node childByIndex(int idx) {
            int i = 0;
            for (Node child : children) {
                if (child.index == idx) {
                    return child;
                }
                if (child.index < 0 && i == idx) {
                    return child;
                }
                i++;
            }
            return null;
        }

        Node childAt(int memberIndex) {
            return memberIndex >= 0 && memberIndex < children.size() ? children.get(memberIndex) : null;
        }
    }

    private DescriptorSourceMap() {
    }

    static Node parse(String text) {
        List<NElementTokenImpl> tokens = tokens(text);
        if (tokens.isEmpty()) {
            return null;
        }
        try {
            Parser parser = new Parser(tokens);
            return parser.parseValue();
        } catch (RuntimeException ex) {
            return null;
        }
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
                String image = token.image() == null ? "" : token.image().trim();
                if (image.length() >= 2) {
                    char a = image.charAt(0);
                    char b = image.charAt(image.length() - 1);
                    if ((a == '"' && b == '"') || (a == '\'' && b == '\'') || (a == '`' && b == '`')) {
                        return image.substring(1, image.length() - 1);
                    }
                }
                return image;
            }
            default:
                return token.image() == null ? "" : token.image();
        }
    }

    private static boolean isNameLike(NElementTokenType type) {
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

    private static final class Parser {
        private final List<NElementTokenImpl> tokens;
        private int pos;

        Parser(List<NElementTokenImpl> tokens) {
            this.tokens = tokens;
        }

        Node parseValue() {
            skipCommas();
            if (pos >= tokens.size()) {
                return null;
            }
            NElementTokenImpl token = tokens.get(pos);
            return switch (token.type()) {
                case LBRACE -> parseObject();
                case LBRACK -> parseArray();
                case LPAREN -> parseTuple();
                default -> parseScalar();
            };
        }

        private Node parseObject() {
            NElementTokenImpl open = tokens.get(pos++);
            Node node = new Node();
            node.object = true;
            node.start = open.startOffset();
            node.end = open.endOffset();
            while (pos < tokens.size()) {
                skipCommas();
                if (pos >= tokens.size()) {
                    break;
                }
                NElementTokenImpl token = tokens.get(pos);
                if (token.type() == NElementTokenType.RBRACE) {
                    node.end = token.endOffset();
                    pos++;
                    break;
                }
                if (token.type() == NElementTokenType.AT) {
                    skipAnnotation();
                    continue;
                }
                if (!isNameLike(token.type())) {
                    pos++;
                    continue;
                }
                String key = tokenText(token);
                int keyStart = token.startOffset();
                int keyEnd = token.endOffset();
                pos++;
                Node value = null;
                if (pos < tokens.size()) {
                    NElementTokenType next = tokens.get(pos).type();
                    if (next == NElementTokenType.COLON) {
                        pos++;
                        value = parseValue();
                    } else if (next == NElementTokenType.LBRACE
                            || next == NElementTokenType.LBRACK
                            || next == NElementTokenType.LPAREN) {
                        value = parseValue();
                    } else if (next == NElementTokenType.COMMA || next == NElementTokenType.RBRACE) {
                        value = new Node();
                        value.start = keyStart;
                        value.end = keyEnd;
                        value.text = key;
                    } else {
                        value = parseValue();
                    }
                }
                if (value != null) {
                    value.key = key;
                    value.keyStart = keyStart;
                    value.keyEnd = keyEnd;
                    node.children.add(value);
                }
            }
            return node;
        }

        private Node parseArray() {
            NElementTokenImpl open = tokens.get(pos++);
            Node node = new Node();
            node.array = true;
            node.start = open.startOffset();
            node.end = open.endOffset();
            int index = 0;
            while (pos < tokens.size()) {
                skipCommas();
                if (pos >= tokens.size()) {
                    break;
                }
                NElementTokenImpl token = tokens.get(pos);
                if (token.type() == NElementTokenType.RBRACK) {
                    node.end = token.endOffset();
                    pos++;
                    break;
                }
                if (token.type() == NElementTokenType.AT) {
                    skipAnnotation();
                    continue;
                }
                Node child = parseValue();
                if (child == null) {
                    pos++;
                    continue;
                }
                child.index = index++;
                node.children.add(child);
            }
            return node;
        }

        private Node parseTuple() {
            NElementTokenImpl open = tokens.get(pos++);
            Node node = new Node();
            node.start = open.startOffset();
            node.end = open.endOffset();
            int depth = 1;
            while (pos < tokens.size() && depth > 0) {
                NElementTokenImpl token = tokens.get(pos++);
                if (token.type() == NElementTokenType.LPAREN) {
                    depth++;
                } else if (token.type() == NElementTokenType.RPAREN) {
                    depth--;
                    node.end = token.endOffset();
                }
            }
            return node;
        }

        private Node parseScalar() {
            NElementTokenImpl token = tokens.get(pos++);
            Node node = new Node();
            node.start = token.startOffset();
            node.end = token.endOffset();
            node.text = tokenText(token);
            return node;
        }

        private void skipCommas() {
            while (pos < tokens.size()) {
                NElementTokenType type = tokens.get(pos).type();
                if (type == NElementTokenType.COMMA
                        || type == NElementTokenType.SEMICOLON
                        || type == NElementTokenType.SEMICOLON2) {
                    pos++;
                } else {
                    break;
                }
            }
        }

        private void skipAnnotation() {
            if (pos < tokens.size() && tokens.get(pos).type() == NElementTokenType.AT) {
                pos++;
            }
            if (pos < tokens.size() && isNameLike(tokens.get(pos).type())) {
                pos++;
            }
            if (pos < tokens.size() && tokens.get(pos).type() == NElementTokenType.LPAREN) {
                int depth = 0;
                while (pos < tokens.size()) {
                    NElementTokenType type = tokens.get(pos++).type();
                    if (type == NElementTokenType.LPAREN) {
                        depth++;
                    } else if (type == NElementTokenType.RPAREN) {
                        depth--;
                        if (depth <= 0) {
                            break;
                        }
                    }
                }
            }
        }
    }
}
