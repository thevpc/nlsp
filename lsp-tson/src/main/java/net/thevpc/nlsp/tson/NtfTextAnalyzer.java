package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.ColorInformation;
import net.thevpc.nlsp.api.ColorValue;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DiagnosticSeverity;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SemanticToken;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.text.NTextStyles;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Scanner used for NTF ({@code *.ntf}) and MTF ({@code *.mtf}) diagnostics and
 * semantic highlighting.
 *
 * <p>It follows the constructs accepted by the Nuts {@code NTFParser2} and
 * {@code MTFParser} so that valid documents never produce diagnostics. In addition to
 * markup tokens it highlights plain content nested in styles, titles and markdown
 * emphasis spans.</p>
 */
final class NtfTextAnalyzer {

    static final class Result {
        final List<Diagnostic> diagnostics;
        final List<SemanticToken> tokens;
        final List<ColorInformation> colors;

        Result(List<Diagnostic> diagnostics, List<SemanticToken> tokens, List<ColorInformation> colors) {
            this.diagnostics = diagnostics;
            this.tokens = tokens;
            this.colors = colors;
        }
    }

    private static final char SILENT = '\u001E';
    private static final String SOURCE_LANG_CHARS = "!#+-_.@";
    private static final String STYLE_NAME_CHARS = "!_,(')/%+-";
    private static final String MARKDOWN_ESCAPES = "\\#`*[]";

    private enum Kind {
        CODE,
        TITLE,
        STYLE,
        EMPHASIS
    }

    private static final class Frame {
        final Kind kind;
        final int openStart;
        final int openEnd;
        final boolean composite;
        final boolean primary;
        final int closeCount;
        final String styleName;
        final int closeOffset;

        Frame(Kind kind, int openStart, int openEnd) {
            this(kind, openStart, openEnd, false, false, 0, null, -1);
        }

        Frame(Kind kind, int openStart, int openEnd, boolean composite, boolean primary,
              int closeCount, String styleName, int closeOffset) {
            this.kind = kind;
            this.openStart = openStart;
            this.openEnd = openEnd;
            this.composite = composite;
            this.primary = primary;
            this.closeCount = closeCount;
            this.styleName = styleName;
            this.closeOffset = closeOffset;
        }
    }

    private static final class Embedded {
        int langStart;
        int langEnd;
        int colon;
        int contentStart;
        int contentEnd;
        int endExclusive;
    }

    private final TextDocument document;
    private final String text;
    private final int len;
    private final boolean markdown;
    private final String codePrefix;
    private final String source;
    private final Deque<Frame> stack = new ArrayDeque<>();
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private final List<SemanticToken> tokens = new ArrayList<>();
    private final List<ColorInformation> colors = new ArrayList<>();
    private int i;
    private boolean wasNewLine = true;

    private NtfTextAnalyzer(TextDocument document, boolean markdown) {
        this.document = document;
        this.text = document.text() == null ? "" : document.text();
        this.len = text.length();
        this.markdown = markdown;
        this.codePrefix = markdown ? "mtf" : "ntf";
        this.source = markdown ? "nlsp-mtf" : "nlsp-ntf";
    }

    static Result analyze(TextDocument document, boolean markdown) {
        if (document == null || document.text() == null || document.text().isEmpty()) {
            return new Result(List.of(), List.of(), List.of());
        }
        NtfTextAnalyzer analyzer = new NtfTextAnalyzer(document, markdown);
        analyzer.run();
        analyzer.diagnostics.sort(Comparator
                .comparingInt((Diagnostic d) -> d.range().start().line())
                .thenComparingInt(d -> d.range().start().character())
                .thenComparing(Diagnostic::code));
        analyzer.tokens.sort(Comparator
                .comparingInt((SemanticToken t) -> t.range().start().line())
                .thenComparingInt(t -> t.range().start().character()));
        return new Result(List.copyOf(analyzer.diagnostics), List.copyOf(analyzer.tokens),
                ColorSupportUtil.sorted(analyzer.colors));
    }

    private void run() {
        while (i < len) {
            Frame emphasis = nearestEmphasis();
            if (emphasis != null && i >= emphasis.closeOffset) {
                closeEmphasisBoundary(emphasis);
                continue;
            }
            Frame top = stack.peek();
            if (top != null && top.kind == Kind.CODE) {
                scanCode();
                continue;
            }
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                scanNewLine();
                continue;
            }
            if (wasNewLine && c == '#' && canOpenTitle() && isTitleMarker(i)) {
                openTitle();
                continue;
            }
            if (c == '`') {
                scanBacktick();
                continue;
            }
            if (c == '#') {
                scanSharp();
                continue;
            }
            if (c == '}') {
                scanBrace();
                continue;
            }
            if (c == '\\') {
                scanEscape();
                continue;
            }
            if (c == SILENT) {
                addToken(i, i + 1, "operator");
                i++;
                wasNewLine = false;
                continue;
            }
            if (markdown && c == '*') {
                scanStar();
                continue;
            }
            if (markdown && c == '[') {
                scanBracket();
                continue;
            }
            scanPlain();
        }
        while (!stack.isEmpty()) {
            reportUnclosed(stack.pop());
        }
    }

    private void scanNewLine() {
        int start = i;
        if (text.charAt(i) == '\r' && i + 1 < len && text.charAt(i + 1) == '\n') {
            i += 2;
        } else {
            i++;
        }
        Frame top = stack.peek();
        if (top != null && top.kind == Kind.TITLE) {
            stack.pop();
        }
        wasNewLine = true;
    }

    private boolean canOpenTitle() {
        if (stack.isEmpty()) {
            return true;
        }
        Frame top = stack.peek();
        return top.kind == Kind.STYLE && top.composite;
    }

    private boolean isTitleMarker(int at) {
        int j = at;
        while (j < len && text.charAt(j) == '#') {
            j++;
        }
        return j > at && j < len && text.charAt(j) == ')';
    }

    private void openTitle() {
        int start = i;
        while (i < len && text.charAt(i) == '#') {
            i++;
        }
        i++; // ')'
        int markerEnd = i;
        addToken(start, markerEnd, "keyword");
        if (i < len && text.charAt(i) == ' ') {
            i++;
        }
        wasNewLine = false;
        stack.push(new Frame(Kind.TITLE, start, markerEnd));
    }

    private void scanPlain() {
        int start = i;
        while (i < len) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r' || c == '#' || c == '}' || c == '\\' || c == '`'
                    || c == SILENT) {
                break;
            }
            if (markdown && (c == '*' || c == '[')) {
                break;
            }
            i++;
        }
        if (i > start) {
            emitContent(start, i);
            wasNewLine = false;
        } else {
            // Safety progress: should not happen because every special char is handled.
            i++;
            wasNewLine = false;
        }
    }

    private void emitContent(int start, int end) {
        if (end <= start) {
            return;
        }
        String type = contentTokenType();
        if (type != null) {
            addToken(start, end, type);
        }
    }

    private String contentTokenType() {
        for (Frame frame : stack) {
            switch (frame.kind) {
                case CODE:
                    return "string";
                case TITLE:
                    return "heading";
                case EMPHASIS:
                    return frame.closeCount == 1 ? "emphasis" : "strong";
                case STYLE:
                    if (frame.primary) {
                        return "heading";
                    }
                    String mapped = mapStyle(frame.styleName);
                    if (mapped != null) {
                        return mapped;
                    }
                    break;
            }
        }
        return null;
    }

    private static String mapStyle(String styleName) {
        if (styleName == null || styleName.isEmpty()) {
            return null;
        }
        for (String part : styleName.split(",")) {
            String key = part.trim().toLowerCase(Locale.ROOT);
            while (!key.isEmpty() && Character.isDigit(key.charAt(key.length() - 1))) {
                key = key.substring(0, key.length() - 1);
            }
            switch (key) {
                case "keyword":
                case "option":
                    return "keyword";
                case "entity":
                case "type":
                case "class":
                case "struct":
                    return "type";
                case "action":
                case "function":
                case "method":
                    return "function";
                case "annotation":
                case "attribute":
                case "decorator":
                    return "decorator";
                case "var":
                case "variable":
                case "placeholder":
                    return "variable";
                case "operator":
                    return "operator";
                case "separator":
                    return "separator";
                case "comment":
                case "comments":
                    return "comment";
                case "string":
                case "input":
                case "path":
                case "version":
                case "date":
                    return "string";
                case "number":
                    return "number";
                case "boolean":
                case "bool":
                    return "boolean";
                case "title":
                case "heading":
                    return "heading";
                default:
                    // State styles (error, warn, success, ...) and color styles have no
                    // equivalent semantic token type in the shared legend.
                    break;
            }
        }
        return null;
    }

    private void scanBacktick() {
        if (text.startsWith("```", i)) {
            openCode();
            return;
        }
        if (!markdown) {
            emitContent(i, i + 1);
            i++;
            wasNewLine = false;
            return;
        }
        int lineEnd = lineEnd(i);
        if (i + 1 >= lineEnd) {
            emitContent(i, i + 1);
            i++;
            wasNewLine = false;
            return;
        }
        int close = -1;
        for (int j = i + 1; j < lineEnd; j++) {
            if (text.charAt(j) == '`') {
                close = j;
                break;
            }
        }
        if (close >= 0) {
            addToken(i, i + 1, "operator");
            if (close > i + 1) {
                addToken(i + 1, close, "string");
            }
            addToken(close, close + 1, "operator");
            i = close + 1;
            wasNewLine = false;
            return;
        }
        if (!Character.isWhitespace(text.charAt(i + 1))) {
            reportDiagnostic("mtf.unclosed_inline_code", DiagnosticSeverity.WARNING, i, lineEnd,
                    "unterminated inline code span; missing closing '`'");
        }
        emitContent(i, i + 1);
        i++;
        wasNewLine = false;
    }

    private void openCode() {
        int fenceStart = i;
        addToken(i, i + 3, "operator");
        i += 3;
        int qualifierStart = i;
        int qualifierEnd = i;
        while (qualifierEnd < len) {
            char c = text.charAt(qualifierEnd);
            if (c == '\n' || c == '\r' || c == '`') {
                break;
            }
            if (!(Character.isLetterOrDigit(c) || c == '_' || c == '+' || c == '-'
                    || c == '.' || c == '#' || c == '@' || c == '!')) {
                break;
            }
            qualifierEnd++;
        }
        if (qualifierEnd > qualifierStart) {
            addToken(qualifierStart, qualifierEnd, "type");
            i = qualifierEnd;
        }
        wasNewLine = false;
        stack.push(new Frame(Kind.CODE, fenceStart, fenceStart + 3));
    }

    private void scanCode() {
        if (text.startsWith("```", i)) {
            addToken(i, i + 3, "operator");
            i += 3;
            stack.pop();
            wasNewLine = false;
            return;
        }
        if (text.charAt(i) == '\\' && i + 1 < len) {
            int end = text.startsWith("\\```", i) ? i + 4 : i + 2;
            addToken(i, end, "string");
            i = end;
            wasNewLine = false;
            return;
        }
        int start = i;
        int j = i;
        while (j < len && !text.startsWith("```", j) && text.charAt(j) != '\\') {
            j++;
        }
        if (j == start) {
            j++;
        }
        addToken(start, j, "string");
        i = j;
        wasNewLine = false;
    }

    private void scanSharp() {
        int start = i;
        int run = runLength(i, '#');
        if (run == 2 && text.startsWith("##:", i)) {
            int nameStart = i + 3;
            int nameEnd = scanStyleName(nameStart);
            if (nameEnd > nameStart && nameEnd < len
                    && (text.charAt(nameEnd) == ':' || text.charAt(nameEnd) == ' ')) {
                openStyleHeader(start, start + 3, nameStart, nameEnd, nameEnd + 1,
                        false, 2);
                return;
            }
        }
        if (run == 2 && text.startsWith("##{", i)) {
            int nameStart = i + 3;
            int nameEnd = scanStyleName(nameStart);
            if (nameEnd > nameStart && nameEnd < len
                    && (text.charAt(nameEnd) == ':' || text.charAt(nameEnd) == ' ')) {
                openStyleHeader(start, start + 3, nameStart, nameEnd, nameEnd + 1,
                        true, 0);
                return;
            }
        }
        Frame top = stack.peek();
        if (run >= 2 && top != null && top.kind == Kind.STYLE && !top.composite) {
            if (run == top.closeCount && (i + run >= len || text.charAt(i + run) != '#')) {
                addToken(i, i + run, "operator");
                i += run;
                stack.pop();
                wasNewLine = false;
                return;
            }
            emitContent(i, i + run);
            i += run;
            wasNewLine = false;
            return;
        }
        if (run >= 2) {
            boolean canOpenPrimary = top == null
                    || top.kind == Kind.TITLE
                    || top.kind == Kind.EMPHASIS
                    || (top.kind == Kind.STYLE && top.composite);
            if (canOpenPrimary && run < 16) {
                addToken(i, i + run, "operator");
                Frame frame = new Frame(Kind.STYLE, i, i + run, false, true, run,
                        null, -1);
                stack.push(frame);
                i += run;
                wasNewLine = false;
                return;
            }
            emitContent(i, i + run);
            i += run;
            wasNewLine = false;
            return;
        }
        emitContent(i, i + 1);
        i++;
        wasNewLine = false;
    }

    private void openStyleHeader(int markerStart, int markerEnd, int nameStart, int nameEnd,
                                 int headerEnd, boolean composite, int closeCount) {
        String styleName = text.substring(nameStart, nameEnd);
        extractStyleColors(nameStart, nameEnd);
        addToken(markerStart, markerEnd, "operator");
        addToken(nameStart, nameEnd, "keyword");
        if (nameEnd < headerEnd && !Character.isWhitespace(text.charAt(nameEnd))) {
            addToken(nameEnd, headerEnd, "operator");
        }
        if (!isValidStyle(styleName)) {
            reportDiagnostic(codePrefix + ".invalid_style", DiagnosticSeverity.ERROR,
                    nameStart, nameEnd, "unknown " + (markdown ? "MTF" : "NTF")
                            + " style '" + styleName + "'");
        }
        wasNewLine = false;
        stack.push(new Frame(Kind.STYLE, markerStart, headerEnd, composite,
                false, closeCount, styleName, -1));
        i = headerEnd;
    }

    private void extractStyleColors(int nameStart, int nameEnd) {
        int partStart = nameStart;
        for (int p = nameStart; p <= nameEnd; p++) {
            if (p == nameEnd || text.charAt(p) == ',') {
                int start = partStart;
                int end = p;
                while (start < end && Character.isWhitespace(text.charAt(start))) {
                    start++;
                }
                while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
                    end--;
                }
                if (end > start) {
                    String component = text.substring(start, end);
                    ColorValue color = ColorSupportUtil.parseNtfStyleColor(component);
                    if (color != null) {
                        colors.add(new ColorInformation(document.range(start, end), color));
                    }
                }
                partStart = p + 1;
            }
        }
    }

    private static boolean isValidStyle(String name) {
        try {
            return NTextStyles.parse(name).orNull() != null;
        } catch (Throwable error) {
            // If Nuts style parsing itself is unavailable, avoid false diagnostics.
            return true;
        }
    }

    private int scanStyleName(int from) {
        int j = from;
        while (j < len) {
            char c = text.charAt(j);
            if (Character.isLetterOrDigit(c) || STYLE_NAME_CHARS.indexOf(c) >= 0) {
                j++;
            } else {
                break;
            }
        }
        return j;
    }

    private void scanBrace() {
        Frame top = stack.peek();
        if (top != null && top.kind == Kind.STYLE && top.composite
                && text.startsWith("}##", i)) {
            addToken(i, i + 3, "operator");
            i += 3;
            stack.pop();
            wasNewLine = false;
            return;
        }
        emitContent(i, i + 1);
        i++;
        wasNewLine = false;
    }

    private void scanEscape() {
        if (i + 1 >= len) {
            emitContent(i, i + 1);
            i++;
            wasNewLine = false;
            return;
        }
        char next = text.charAt(i + 1);
        if (markdown) {
            if (next == '`') {
                int ticks = runLength(i + 1, '`');
                if (ticks >= 3) {
                    addToken(i, i + 1 + ticks, "operator");
                    i += 1 + ticks;
                    wasNewLine = false;
                    return;
                }
            }
            if (MARKDOWN_ESCAPES.indexOf(next) >= 0 || next == SILENT) {
                addToken(i, i + 2, "operator");
                i += 2;
                wasNewLine = false;
                return;
            }
        } else {
            if (text.startsWith("\\```", i)) {
                addToken(i, i + 4, "operator");
                i += 4;
                wasNewLine = false;
                return;
            }
            if (next == '\\' || next == '#' || next == SILENT) {
                addToken(i, i + 2, "operator");
                i += 2;
                wasNewLine = false;
                return;
            }
        }
        if (next != '\n' && next != '\r') {
            emitContent(i, i + 2);
            i += 2;
        } else {
            emitContent(i, i + 1);
            i++;
        }
        wasNewLine = false;
    }

    private void scanStar() {
        int start = i;
        int run = runLength(i, '*');
        int next = i + run;
        if (next >= len || Character.isWhitespace(text.charAt(next))) {
            emitContent(start, next);
            i = next;
            wasNewLine = false;
            return;
        }
        int delimiterCount = Math.min(run, 3);
        int limit = lineEnd(i);
        Frame nearest = nearestEmphasis();
        if (nearest != null) {
            limit = Math.min(limit, nearest.closeOffset);
        }
        int contentStart = i + delimiterCount;
        int close = findEmphasisClose(contentStart, delimiterCount, limit);
        if (close >= 0) {
            addToken(start, contentStart, "operator");
            Frame frame = new Frame(Kind.EMPHASIS, start, contentStart, false, false,
                    delimiterCount, null, close);
            stack.push(frame);
            i = contentStart;
            wasNewLine = false;
            return;
        }
        if (shouldWarnUnclosedEmphasis(delimiterCount, contentStart, limit)) {
            String label = delimiterCount == 1 ? "italic"
                    : delimiterCount == 2 ? "bold" : "bold italic";
            reportDiagnostic("mtf.unclosed_emphasis", DiagnosticSeverity.WARNING,
                    start, start + delimiterCount,
                    "unterminated " + label + " span; missing closing '"
                            + "*".repeat(delimiterCount) + "'");
        }
        emitContent(start, start + run);
        i += run;
        wasNewLine = false;
    }

    private boolean shouldWarnUnclosedEmphasis(int delimiterCount, int contentStart, int limit) {
        if (contentStart >= limit) {
            return false;
        }
        if (delimiterCount >= 2) {
            return true;
        }
        char first = text.charAt(contentStart);
        if (Character.isWhitespace(first)) {
            return false;
        }
        return Character.isLetterOrDigit(first) || first == '_' || first == '#'
                || first == '(' || first == '"' || first == '\''
                || first == '`' || first == '[';
    }

    private int findEmphasisClose(int from, int expected, int limit) {
        int j = from;
        while (j < limit) {
            char c = text.charAt(j);
            if (c == '\n' || c == '\r') {
                return -1;
            }
            if (c == '\\') {
                if (j + 1 < limit) {
                    j += 2;
                } else {
                    j++;
                }
                continue;
            }
            if (c == '`') {
                int ticks = runLength(j, '`');
                int end = findBacktick(j + ticks, limit);
                j = end < 0 ? j + ticks : end + 1;
                continue;
            }
            if (c == '[') {
                if (j + 1 < limit && text.charAt(j + 1) == '[') {
                    Embedded embedded = parseEmbedded(j, limit, false);
                    if (embedded != null) {
                        j = embedded.endExclusive;
                        continue;
                    }
                }
                j++;
                continue;
            }
            if (c == '*') {
                int stars = runLength(j, '*');
                if (stars == expected && j > 0
                        && !Character.isWhitespace(text.charAt(j - 1))) {
                    return j;
                }
                j += stars;
                continue;
            }
            j++;
        }
        return -1;
    }

    private int findBacktick(int from, int limit) {
        for (int j = from; j < limit; j++) {
            if (text.charAt(j) == '`') {
                return j;
            }
        }
        return -1;
    }

    private void closeEmphasisBoundary(Frame target) {
        while (stack.peek() != target && !stack.isEmpty()) {
            Frame popped = stack.pop();
            if (popped.kind == Kind.STYLE || popped.kind == Kind.CODE) {
                reportUnclosed(popped);
            }
        }
        if (!stack.isEmpty() && stack.peek() == target) {
            stack.pop();
        }
        int closeStart = i;
        int closeEnd = Math.min(len, i + target.closeCount);
        addToken(closeStart, closeEnd, "operator");
        i = closeEnd;
        wasNewLine = false;
    }

    private Frame nearestEmphasis() {
        for (Frame frame : stack) {
            if (frame.kind == Kind.EMPHASIS) {
                return frame;
            }
        }
        return null;
    }

    private void scanBracket() {
        int start = i;
        if (i + 1 >= len || text.charAt(i + 1) != '[') {
            emitContent(start, start + 1);
            i++;
            wasNewLine = false;
            return;
        }
        int langStart = i + 2;
        int langEnd = scanSourceLang(langStart);
        if (langEnd <= langStart || langEnd >= len || text.charAt(langEnd) != ':') {
            emitContent(start, start + 1);
            i++;
            wasNewLine = false;
            return;
        }
        boolean sameLine = !stack.isEmpty() && stack.peek().kind == Kind.TITLE;
        Embedded embedded = parseEmbedded(start, len, sameLine);
        if (embedded != null) {
            addToken(start, start + 2, "operator");
            addToken(embedded.langStart, embedded.langEnd, "type");
            addToken(embedded.colon, embedded.colon + 1, "operator");
            if (embedded.contentEnd > embedded.contentStart) {
                addToken(embedded.contentStart, embedded.contentEnd, "string");
            }
            addToken(embedded.contentEnd, embedded.contentEnd + 2, "operator");
            i = embedded.endExclusive;
            wasNewLine = false;
            return;
        }
        reportDiagnostic("mtf.unclosed_source", DiagnosticSeverity.WARNING,
                start, lineEnd(start),
                "unterminated embedded source; missing closing ']]'");
        emitContent(start, start + 1);
        i++;
        wasNewLine = false;
    }

    private int scanSourceLang(int from) {
        int j = from;
        while (j < len) {
            char c = text.charAt(j);
            if (Character.isLetterOrDigit(c) || SOURCE_LANG_CHARS.indexOf(c) >= 0) {
                j++;
            } else {
                break;
            }
        }
        return j;
    }

    private Embedded parseEmbedded(int start, int limit, boolean sameLine) {
        if (start + 2 >= limit || text.charAt(start) != '['
                || text.charAt(start + 1) != '[') {
            return null;
        }
        int langStart = start + 2;
        int langEnd = scanSourceLang(langStart);
        if (langEnd <= langStart || langEnd >= limit || text.charAt(langEnd) != ':') {
            return null;
        }
        int colon = langEnd;
        int contentStart = colon + 1;
        if (contentStart < limit) {
            char c = text.charAt(contentStart);
            if (c == ' ' || c == '\t') {
                contentStart++;
            }
        }
        int j = contentStart;
        while (j < limit) {
            char c = text.charAt(j);
            if (c == '\n' || c == '\r') {
                if (sameLine) {
                    return null;
                }
                j++;
            } else if (c == '\\') {
                if (j + 1 >= limit) {
                    return null;
                }
                j += 2;
            } else if (c == ']') {
                if (j + 1 >= limit) {
                    return null;
                }
                if (text.charAt(j + 1) == ']') {
                    Embedded embedded = new Embedded();
                    embedded.langStart = langStart;
                    embedded.langEnd = langEnd;
                    embedded.colon = colon;
                    embedded.contentStart = contentStart;
                    embedded.contentEnd = j;
                    embedded.endExclusive = j + 2;
                    return embedded;
                }
                j++;
            } else {
                j++;
            }
        }
        return null;
    }

    private void reportUnclosed(Frame frame) {
        switch (frame.kind) {
            case CODE:
                reportDiagnostic(codePrefix + ".unclosed_code", DiagnosticSeverity.ERROR,
                        frame.openStart, frame.openEnd,
                        "unterminated code block; missing closing '```'");
                break;
            case STYLE:
                String detail;
                if (frame.composite) {
                    detail = "unterminated composite style"
                            + (frame.styleName == null ? "" : " '" + frame.styleName + "'");
                } else if (frame.primary) {
                    detail = "unterminated primary style; missing closing '"
                            + "#".repeat(frame.closeCount) + "'";
                } else {
                    detail = "unterminated style '"
                            + (frame.styleName == null ? "" : frame.styleName)
                            + "'; missing closing '##'";
                }
                reportDiagnostic(codePrefix + ".unclosed_style", DiagnosticSeverity.ERROR,
                        frame.openStart, frame.openEnd, detail);
                break;
            default:
                break;
        }
    }

    private int lineEnd(int offset) {
        int j = Math.max(0, Math.min(offset, len));
        while (j < len) {
            char c = text.charAt(j);
            if (c == '\n' || c == '\r') {
                return j;
            }
            j++;
        }
        return len;
    }

    private int runLength(int from, char c) {
        int j = from;
        while (j < len && text.charAt(j) == c) {
            j++;
        }
        return j - from;
    }

    private void addToken(int start, int end, String type) {
        if (end <= start || start < 0 || end > len) {
            return;
        }
        if (isBlank(start, end)) {
            return;
        }
        Range range = document.range(start, end);
        tokens.add(new SemanticToken(range, type));
    }

    private boolean isBlank(int start, int end) {
        for (int j = start; j < end; j++) {
            if (!Character.isWhitespace(text.charAt(j))) {
                return false;
            }
        }
        return true;
    }

    private void reportDiagnostic(String code, DiagnosticSeverity severity,
                                  int start, int end, String message) {
        Range range;
        if (end <= start) {
            int at = Math.max(0, Math.min(start, len));
            range = document.range(at, Math.min(len, at + 1));
        } else {
            range = document.range(start, end);
        }
        diagnostics.add(new Diagnostic(range, severity, code, source, message));
    }
}
