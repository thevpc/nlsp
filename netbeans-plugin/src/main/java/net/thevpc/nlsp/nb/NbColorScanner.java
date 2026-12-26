package net.thevpc.nlsp.nb;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight color literal scanner used for NetBeans editor swatches. The LSP
 * host remains the source of truth for diagnostics/semantics; this scanner
 * mirrors the same color formats for visual hints in NTF, MTF, NTX and TSON.
 */
final class NbColorScanner {

    static final class Hint {
        final int start;
        final int end;
        final int red;
        final int green;
        final int blue;
        final int alpha;

        Hint(int start, int end, int red, int green, int blue, int alpha) {
            this.start = start;
            this.end = end;
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.alpha = alpha;
        }

        long key() {
            return ((long) start << 32) ^ (end & 0xFFFFFFFFL);
        }
    }

    private static final int[] ANSI_BASIC = {
            0x000000, 0x800000, 0x008000, 0x808000,
            0x000080, 0x800080, 0x008080, 0xC0C0C0,
            0x808080, 0xFF0000, 0x00FF00, 0xFFFF00,
            0x0000FF, 0xFF00FF, 0x00FFFF, 0xFFFFFF
    };

    private static final Pattern QUOTED = Pattern.compile(
            "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`");
    private static final Pattern COLOR_KEY = Pattern.compile(
            "(?i)(?<![A-Za-z0-9_$-])(?:[A-Za-z_][A-Za-z0-9_-]*(?:color|colors)|colors?|fg|bg|fill|background|foreground)\\s*[:=]\\s*");
    private static final Pattern BARE_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_-]*");
    private static final Pattern CSS_HEX = Pattern.compile("#[0-9a-fA-F]{3,8}");

    private NbColorScanner() {
    }

    static List<Hint> scan(String text, String mimeType) {
        if (text == null || text.isEmpty() || mimeType == null) {
            return List.of();
        }
        switch (mimeType) {
            case "text/x-ntf":
            case "text/x-mtf":
                return scanNtf(text);
            case "text/x-ntx":
            case "text/x-tson":
                return scanTson(text);
            default:
                return List.of();
        }
    }

    private static List<Hint> scanNtf(String text) {
        List<Hint> hints = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        boolean code = false;
        int i = 0;
        int len = text.length();
        while (i < len) {
            if (text.startsWith("```", i)) {
                code = !code;
                i += 3;
                continue;
            }
            if (code) {
                i++;
                continue;
            }
            if (text.startsWith("##:", i) || text.startsWith("##{", i)) {
                int nameStart = i + 3;
                int j = nameStart;
                while (j < len && isStyleNameChar(text.charAt(j))) {
                    j++;
                }
                if (j > nameStart && j < len && (text.charAt(j) == ':' || text.charAt(j) == ' ')) {
                    int partStart = nameStart;
                    for (int p = nameStart; p <= j; p++) {
                        if (p == j || text.charAt(p) == ',') {
                            String component = text.substring(partStart, p);
                            int[] color = parseNtfStyleColor(component);
                            if (color != null) {
                                Hint hint = new Hint(partStart, p, color[0], color[1], color[2], 255);
                                if (seen.add(hint.key())) {
                                    hints.add(hint);
                                }
                            }
                            partStart = p + 1;
                        }
                    }
                    i = j;
                    continue;
                }
            }
            i++;
        }
        return hints;
    }

    private static boolean isStyleNameChar(char c) {
        return Character.isLetterOrDigit(c) || "!_,(')/%+-".indexOf(c) >= 0;
    }

    private static List<Hint> scanTson(String text) {
        List<Hint> hints = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        // 1. Hex color strings anywhere in the document.
        Matcher quoted = QUOTED.matcher(text);
        while (quoted.find()) {
            String raw = quoted.group();
            String content = raw.substring(1, raw.length() - 1);
            String trimmed = content.trim();
            if (trimmed.startsWith("#")) {
                int[] color = parseHex(trimmed);
                if (color != null) {
                    int lead = raw.indexOf(content.charAt(0));
                    int contentStart = quoted.start() + 1;
                    int contentEnd = quoted.end() - 1;
                    Hint hint = new Hint(contentStart, contentEnd, color[0], color[1], color[2], color[3]);
                    if (seen.add(hint.key())) {
                        hints.add(hint);
                    }
                }
            }
        }
        // 2. Values of color-like properties, including bare names and palette refs.
        Matcher keys = COLOR_KEY.matcher(text);
        while (keys.find()) {
            int pos = keys.end();
            if (pos >= text.length()) {
                continue;
            }
            char c = text.charAt(pos);
            if (c == '"' || c == '\'' || c == '`') {
                int end = findQuoteEnd(text, pos);
                if (end > pos) {
                    String content = text.substring(pos + 1, end);
                    int[] color = parseLiteral(content);
                    if (color != null) {
                        Hint hint = new Hint(pos + 1, end, color[0], color[1], color[2], color[3]);
                        if (seen.add(hint.key())) {
                            hints.add(hint);
                        }
                    }
                }
            } else if (c == '[') {
                int close = findMatching(text, pos, '[', ']');
                if (close > pos) {
                    scanColorArray(text, pos + 1, close, hints, seen);
                }
            } else {
                Matcher name = BARE_NAME.matcher(text);
                name.region(pos, text.length());
                if (name.lookingAt()) {
                    String value = name.group();
                    int[] color = parseLiteral(value);
                    if (color != null) {
                        Hint hint = new Hint(pos, pos + value.length(), color[0], color[1], color[2], color[3]);
                        if (seen.add(hint.key())) {
                            hints.add(hint);
                        }
                    }
                }
            }
        }
        hints.sort((a, b) -> Integer.compare(a.start, b.start));
        return hints;
    }

    private static void scanColorArray(String text, int from, int to, List<Hint> hints, Set<Long> seen) {
        int i = from;
        while (i < to) {
            char c = text.charAt(i);
            if (c == '"' || c == '\'' || c == '`') {
                int end = findQuoteEnd(text, i);
                if (end > i && end <= to) {
                    String content = text.substring(i + 1, end);
                    int[] color = parseLiteral(content);
                    if (color != null) {
                        Hint hint = new Hint(i + 1, end, color[0], color[1], color[2], color[3]);
                        if (seen.add(hint.key())) {
                            hints.add(hint);
                        }
                    }
                    i = end + 1;
                    continue;
                }
            }
            if (Character.isLetter(c)) {
                int j = i + 1;
                while (j < to && (Character.isLetterOrDigit(text.charAt(j)) || text.charAt(j) == '-' || text.charAt(j) == '_')) {
                    j++;
                }
                String value = text.substring(i, j);
                int[] color = parseLiteral(value);
                if (color != null) {
                    Hint hint = new Hint(i, j, color[0], color[1], color[2], color[3]);
                    if (seen.add(hint.key())) {
                        hints.add(hint);
                    }
                }
                i = j;
                continue;
            }
            i++;
        }
    }

    private static int findQuoteEnd(String text, int quoteStart) {
        char quote = text.charAt(quoteStart);
        for (int i = quoteStart + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == quote) {
                return i;
            } else if (c == '\n' || c == '\r') {
                return -1;
            }
        }
        return -1;
    }

    private static int findMatching(String text, int open, char openChar, char closeChar) {
        int depth = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == openChar) {
                depth++;
            } else if (c == closeChar) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            } else if (c == '"' || c == '\'' || c == '`') {
                int end = findQuoteEnd(text, i);
                if (end > i) {
                    i = end;
                }
            }
        }
        return -1;
    }

    private static int[] parseNtfStyleColor(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        String lower = s.toLowerCase(Locale.ROOT);
        for (String prefix : new String[]{"foregroundx", "backgroundx", "fx", "bx"}) {
            if (lower.startsWith(prefix) && s.length() == prefix.length() + 6) {
                String hex = s.substring(prefix.length());
                if (isHex(hex)) {
                    int rgb = Integer.parseInt(hex, 16);
                    return new int[]{(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255};
                }
            }
        }
        for (String prefix : new String[]{"foreground", "background", "f", "b"}) {
            if (lower.startsWith(prefix) && s.length() > prefix.length() && s.length() <= prefix.length() + 3) {
                String digits = lower.substring(prefix.length());
                if (digits.chars().allMatch(Character::isDigit)) {
                    int index = Integer.parseInt(digits);
                    if (index >= 0 && index <= 255) {
                        int rgb = ansi(index);
                        return new int[]{(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255};
                    }
                }
            }
        }
        Integer rgb = NbColorNames.rgb(s);
        if (rgb != null) {
            return new int[]{(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255};
        }
        return null;
    }

    private static int[] parseLiteral(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.startsWith("#")) {
            return parseHex(s);
        }
        if (s.indexOf(',') >= 0) {
            String[] parts = s.split(",", -1);
            if (parts.length == 3 || parts.length == 4) {
                try {
                    int[] ints = new int[parts.length];
                    for (int i = 0; i < parts.length; i++) {
                        ints[i] = Integer.parseInt(parts[i].trim());
                        if (ints[i] < 0 || ints[i] > 255) {
                            return null;
                        }
                    }
                    return new int[]{ints[0], ints[1], ints[2], parts.length == 4 ? ints[3] : 255};
                } catch (NumberFormatException ex) {
                    try {
                        double[] floats = new double[parts.length];
                        for (int i = 0; i < parts.length; i++) {
                            floats[i] = Double.parseDouble(parts[i].trim());
                            if (floats[i] < 0.0 || floats[i] > 1.0) {
                                return null;
                            }
                        }
                        return new int[]{
                                (int) Math.round(floats[0] * 255),
                                (int) Math.round(floats[1] * 255),
                                (int) Math.round(floats[2] * 255),
                                parts.length == 4 ? (int) Math.round(floats[3] * 255) : 255};
                    } catch (NumberFormatException ignored) {
                        return null;
                    }
                }
            }
            return null;
        }
        if ((s.charAt(0) == 'c' || s.charAt(0) == 'C') && s.length() > 1
                && s.substring(1).chars().allMatch(Character::isDigit)) {
            int index = Integer.parseInt(s.substring(1));
            int[] palette = {0x26355D, 0xAF47D2, 0xFF8F00, 0xFFDB00};
            int slot = index <= 1 ? 0 : (index - 1) % palette.length;
            int rgb = palette[slot];
            return new int[]{(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255};
        }
        Integer rgb = NbColorNames.rgb(s);
        if (rgb != null) {
            return new int[]{(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255};
        }
        return null;
    }

    private static int[] parseHex(String s) {
        String h = s.substring(1);
        if (h.length() == 3 || h.length() == 4) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < h.length(); i++) {
                sb.append(h.charAt(i)).append(h.charAt(i));
            }
            h = sb.toString();
        }
        if ((h.length() != 6 && h.length() != 8) || !isHex(h)) {
            return null;
        }
        int r = Integer.parseInt(h.substring(0, 2), 16);
        int g = Integer.parseInt(h.substring(2, 4), 16);
        int b = Integer.parseInt(h.substring(4, 6), 16);
        int a = h.length() == 8 ? Integer.parseInt(h.substring(6, 8), 16) : 255;
        return new int[]{r, g, b, a};
    }

    private static boolean isHex(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return false;
            }
        }
        return !s.isEmpty();
    }

    private static int ansi(int index) {
        if (index < 16) {
            return ANSI_BASIC[index];
        }
        if (index < 232) {
            int level = index - 16;
            int r = (level / 36) % 6 * 51;
            int g = (level / 6) % 6 * 51;
            int b = level % 6 * 51;
            return (r << 16) | (g << 8) | b;
        }
        int gray = (index - 232) * 10 + 8;
        return (gray << 16) | (gray << 8) | gray;
    }
}
