package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.ColorInformation;
import net.thevpc.nlsp.api.ColorPresentation;
import net.thevpc.nlsp.api.ColorValue;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nlsp.api.TextEdit;
import net.thevpc.nuts.util.NColor;
import net.thevpc.nuts.util.NOptional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared color literal parsing, hover text and presentation helpers for TSON,
 * NTX, NTF and MTF documents.
 */
final class ColorSupportUtil {

    private static final int[] DEFAULT_PALETTE = {
            0x26355D, 0xAF47D2, 0xFF8F00, 0xFFDB00
    };

    private ColorSupportUtil() {
    }

    static Hover hover(List<ColorInformation> colors, Position position) {
        if (colors == null || position == null) {
            return null;
        }
        for (ColorInformation info : colors) {
            Range range = info.range();
            if (range.start().compareTo(position) <= 0 && position.compareTo(range.end()) <= 0) {
                return new Hover(hoverMarkdown(info.color()), range);
            }
        }
        return null;
    }

    static String hoverMarkdown(ColorValue color) {
        StringBuilder sb = new StringBuilder();
        sb.append("**Color** `").append(color.hex()).append("`");
        sb.append("\n\n- RGB: `").append(color.rgbText()).append("`");
        sb.append("\n- RGBA: `").append(color.rgbaText()).append("`");
        return sb.toString();
    }

    static List<ColorPresentation> tsonPresentations(TextDocument document, Range range, ColorValue color) {
        if (document == null || range == null || color == null) {
            return List.of();
        }
        String replacement = color.hex();
        int start = document.offsetAt(range.start());
        int end = document.offsetAt(range.end());
        String text = document.text();
        boolean quoted = start > 0 && end < text.length()
                && isQuote(text.charAt(start - 1))
                && text.charAt(start - 1) == text.charAt(end);
        String newText = quoted ? replacement : "\"" + replacement + "\"";
        return List.of(new ColorPresentation(replacement, new TextEdit(range, newText)));
    }

    static List<ColorPresentation> ntfPresentations(TextDocument document, Range range, ColorValue color) {
        if (document == null || range == null || color == null) {
            return List.of();
        }
        int start = document.offsetAt(range.start());
        int end = document.offsetAt(range.end());
        String original = document.text().substring(
                Math.max(0, Math.min(start, document.length())),
                Math.max(0, Math.min(end, document.length())));
        String lower = original.toLowerCase(Locale.ROOT);
        boolean background = isBackgroundStyle(lower);
        String hex = String.format("%02X%02X%02X", color.red8(), color.green8(), color.blue8());
        String replacement = (background ? "bx" : "fx") + hex;
        return List.of(new ColorPresentation("#" + hex, new TextEdit(range, replacement)));
    }

    private static boolean isBackgroundStyle(String lower) {
        if (lower.startsWith("background")) {
            return true;
        }
        if (lower.startsWith("bx")) {
            return true;
        }
        return lower.length() > 1 && lower.charAt(0) == 'b' && Character.isDigit(lower.charAt(1));
    }

    static ColorInformation colorAt(List<ColorInformation> colors, Position position) {
        if (colors == null || position == null) {
            return null;
        }
        for (ColorInformation info : colors) {
            Range range = info.range();
            if (range.start().compareTo(position) <= 0 && position.compareTo(range.end()) <= 0) {
                return info;
            }
        }
        return null;
    }

    static boolean isQuote(char c) {
        return c == '"' || c == '\'' || c == '`';
    }

    /**
     * Parses a color literal as accepted by NTexup/TSON: CSS-style hex strings,
     * comma separated RGB(A), palette references ({@code c1}) and named Nuts
     * colors.
     */
    static ColorValue parseLiteral(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        ColorValue hex = parseHex(s);
        if (hex != null) {
            return hex;
        }
        if (s.indexOf(',') >= 0) {
            ColorValue csv = parseCsvRgb(s);
            if (csv != null) {
                return csv;
            }
        }
        ColorValue palette = parsePalette(s);
        if (palette != null) {
            return palette;
        }
        ColorValue named = parseNamed(s);
        if (named != null) {
            return named;
        }
        return null;
    }

    static ColorValue parseHex(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (!s.startsWith("#")) {
            return null;
        }
        String h = s.substring(1);
        if (h.length() == 3 || h.length() == 4) {
            StringBuilder expanded = new StringBuilder(h.length() * 2);
            for (int i = 0; i < h.length(); i++) {
                expanded.append(h.charAt(i)).append(h.charAt(i));
            }
            h = expanded.toString();
        }
        if (h.length() != 6 && h.length() != 8) {
            return null;
        }
        for (int i = 0; i < h.length(); i++) {
            if (Character.digit(h.charAt(i), 16) < 0) {
                return null;
            }
        }
        int r = Integer.parseInt(h.substring(0, 2), 16);
        int g = Integer.parseInt(h.substring(2, 4), 16);
        int b = Integer.parseInt(h.substring(4, 6), 16);
        int a = h.length() == 8 ? Integer.parseInt(h.substring(6, 8), 16) : 255;
        return ColorValue.of(r, g, b, a);
    }

    private static ColorValue parseCsvRgb(String s) {
        String[] parts = s.split(",", -1);
        if (parts.length != 3 && parts.length != 4) {
            return null;
        }
        try {
            int[] ints = new int[parts.length];
            boolean allInts = true;
            for (int i = 0; i < parts.length; i++) {
                String p = parts[i].trim();
                if (p.isEmpty()) {
                    return null;
                }
                try {
                    ints[i] = Integer.parseInt(p);
                } catch (NumberFormatException ex) {
                    allInts = false;
                    break;
                }
            }
            if (allInts) {
                int r = ints[0];
                int g = ints[1];
                int b = ints[2];
                int a = parts.length == 4 ? ints[3] : 255;
                if (outOfByte(r) || outOfByte(g) || outOfByte(b) || outOfByte(a)) {
                    return null;
                }
                return ColorValue.of(r, g, b, a);
            }
            double[] floats = new double[parts.length];
            for (int i = 0; i < parts.length; i++) {
                double value = Double.parseDouble(parts[i].trim());
                if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
                    return null;
                }
                floats[i] = value;
            }
            double a = parts.length == 4 ? floats[3] : 1.0;
            return new ColorValue(floats[0], floats[1], floats[2], a);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean outOfByte(int value) {
        return value < 0 || value > 255;
    }

    private static ColorValue parsePalette(String s) {
        if (s.length() < 2 || (s.charAt(0) != 'c' && s.charAt(0) != 'C')) {
            return null;
        }
        try {
            int index = Integer.parseInt(s.substring(1).trim());
            int slot;
            if (index <= 1) {
                slot = 0;
            } else {
                slot = (index - 1) % DEFAULT_PALETTE.length;
            }
            int rgb = DEFAULT_PALETTE[slot];
            return ColorValue.of((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static ColorValue parseNamed(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty() || !Character.isLetter(s.charAt(0))) {
            return null;
        }
        ColorValue value = fromNColor(s);
        if (value != null) {
            return value;
        }
        String alternate = s.replace('-', '_').replace(' ', '_');
        if (!alternate.equals(s)) {
            value = fromNColor(alternate);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static ColorValue fromNColor(String name) {
        try {
            NOptional<NColor> found = NColor.ofName(name);
            if (found != null && found.isPresent()) {
                NColor color = found.get();
                // Nuts named colors/resolve through rgb() as 24-bit values; treat
                // them as opaque unless an explicit alpha carries value.
                int alpha = color.alpha() == 0 ? 255 : color.alpha();
                return ColorValue.of(color.red(), color.green(), color.blue(), alpha);
            }
        } catch (Throwable ignored) {
            // Not a color name.
        }
        return null;
    }

    /**
     * Parses a single NTF/MTF style component that carries a color. The style
     * grammar is {@code fxRRGGBB}, {@code bxRRGGBB}, {@code fNNN}/{@code bNNN}
     * (foreground/background ANSI 256 color index) or a named Nuts color.
     */
    static ColorValue parseNtfStyleColor(String component) {
        if (component == null) {
            return null;
        }
        String s = component.trim();
        if (s.isEmpty()) {
            return null;
        }
        String lower = s.toLowerCase(Locale.ROOT);
        ColorValue hex = parseTrueColorPrefix(lower, s, "fx");
        if (hex == null) {
            hex = parseTrueColorPrefix(lower, s, "foregroundx");
        }
        if (hex == null) {
            hex = parseTrueColorPrefix(lower, s, "bx");
        }
        if (hex == null) {
            hex = parseTrueColorPrefix(lower, s, "backgroundx");
        }
        if (hex != null) {
            return hex;
        }
        Integer ansi = parseAnsiPrefix(lower, "foreground");
        if (ansi == null) {
            ansi = parseAnsiPrefix(lower, "f");
        }
        if (ansi == null) {
            ansi = parseAnsiPrefix(lower, "background");
        }
        if (ansi == null) {
            ansi = parseAnsiPrefix(lower, "b");
        }
        if (ansi != null) {
            try {
                NColor nc = NColor.ansiToColor(ansi);
                return ColorValue.of(nc.red(), nc.green(), nc.blue(), 255);
            } catch (Throwable ignored) {
                return null;
            }
        }
        return parseNamed(s);
    }

    private static ColorValue parseTrueColorPrefix(String lower, String original, String prefix) {
        if (!lower.startsWith(prefix) || original.length() != prefix.length() + 6) {
            return null;
        }
        String hex = original.substring(prefix.length());
        for (int i = 0; i < hex.length(); i++) {
            if (Character.digit(hex.charAt(i), 16) < 0) {
                return null;
            }
        }
        int rgb = Integer.parseInt(hex, 16);
        return ColorValue.of((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255);
    }

    private static Integer parseAnsiPrefix(String lower, String prefix) {
        if (!lower.startsWith(prefix)) {
            return null;
        }
        String digits = lower.substring(prefix.length());
        if (digits.isEmpty() || digits.length() > 3) {
            return null;
        }
        for (int i = 0; i < digits.length(); i++) {
            if (!Character.isDigit(digits.charAt(i))) {
                return null;
            }
        }
        int value = Integer.parseInt(digits);
        if (value < 0 || value > 255) {
            return null;
        }
        return value;
    }

    static List<ColorInformation> sorted(List<ColorInformation> colors) {
        List<ColorInformation> copy = new ArrayList<>(colors);
        copy.sort((a, b) -> {
            int c = Integer.compare(a.range().start().line(), b.range().start().line());
            if (c != 0) {
                return c;
            }
            c = Integer.compare(a.range().start().character(), b.range().start().character());
            if (c != 0) {
                return c;
            }
            return Integer.compare(a.range().end().character(), b.range().end().character());
        });
        return copy;
    }
}
