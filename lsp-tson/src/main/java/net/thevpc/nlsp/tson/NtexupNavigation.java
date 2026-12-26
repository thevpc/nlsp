package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.CompletionItemKind;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DiagnosticSeverity;
import net.thevpc.nlsp.api.DocumentSymbol;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.Location;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.SymbolKind;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nlsp.api.TextEdit;
import net.thevpc.nlsp.api.WorkspaceEdit;
import net.thevpc.ntexup.api.document.NTxDocument;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.parser.NTxNodeParser;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.impl.NTxCompiledDocumentImpl;
import net.thevpc.ntexup.engine.log.SilentNTxLogger;
import net.thevpc.nuts.artifact.NDefinition;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenType;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.custom.TsonCustomLexer;
import net.thevpc.nuts.text.NMsg;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * NTX definition navigation backed by the NTexup compiler. The compiled
 * document provides the authoritative set of definitions (including theme and
 * included files); source tokens map those definitions and usages to exact
 * editor ranges.
 */
final class NtexupNavigation {

    private static final int CACHE_SIZE = 8;
    private static final DefaultNTxEngine ENGINE = new DefaultNTxEngine(
            NtexupNavigation.class.getClassLoader(), new SilentNTxLogger());
    private static final Map<String, Analysis> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Analysis> eldest) {
                    return size() > CACHE_SIZE;
                }
            });

    private NtexupNavigation() {
    }
    private static final Pattern QUOTED_VALUE = Pattern.compile("[\"'`]([^\"'`]+)[\"'`]");
    private static final Pattern MESSAGE_WORD = Pattern.compile(
            "(?i)(?:node|variable|component|function|file|path|theme|style|include|import)\\s+([A-Za-z0-9_.$@/:-]+)");
    private static final List<String> DIRECTIVE_KEYWORDS = List.of(
            "@define", "@default-body", "include", "import", "theme",
            "theme-repositories", "extension-repositories", "page", "page-group",
            "group", "fragment", "block", "styles", "if", "else", "for", "return",
            "true", "false", "null");
    private static final List<String> COMMON_PROPERTIES = List.of(
            "color", "background-color", "foreground-color", "line-color", "grid-color",
            "contour-color", "bullet-color", "source-primary-color", "source-keyword-color",
            "source-string-color", "source-number-color", "font-size", "font-family",
            "font-bold", "font-italic", "font-underline", "size", "position", "origin",
            "at", "margin", "padding", "rotate", "stroke", "fill", "background", "name");

    static List<Location> definition(TextDocument document, Position position) {
        if (document == null || position == null) {
            return Collections.emptyList();
        }
        Path currentPath = pathOf(document.uri());
        if (currentPath == null) {
            return Collections.emptyList();
        }
        SourceIndex current = SourceIndex.of(document.text());
        int offset = document.offsetAt(position);
        Tok tok = current.tokenAt(offset);
        if (tok == null) {
            return Collections.emptyList();
        }
        int index = current.indexOf(tok);
        String directive = current.enclosingCallName(index);
        if (directive != null && (directive.equals("include")
                || directive.equals("theme") || directive.equals("import"))) {
            List<Location> resolved = resolveDirective(document, currentPath, directive, tok, current);
            if (!resolved.isEmpty()) {
                return resolved;
            }
        }
        if (tok.type != NElementTokenType.NAME) {
            return Collections.emptyList();
        }
        if (current.isPropertyKey(index)) {
            return Collections.emptyList();
        }
        String name = tok.raw;
        boolean componentCall = current.isFollowedByAny(index,
                NElementTokenType.LPAREN, NElementTokenType.LBRACE, NElementTokenType.LBRACK);

        // Local declarations (parameters, @define, assignments in the same file).
        Decl local = current.resolveLocal(name, tok.start, componentCall);
        if (local != null) {
            return List.of(location(document.uri(), document.range(local.start, local.end)));
        }

        Analysis analysis = analysisFor(document, currentPath);
        if (analysis == null) {
            return Collections.emptyList();
        }
        Target target = componentCall ? analysis.last(analysis.components, name) : null;
        if (target == null) {
            target = analysis.last(analysis.variables, name);
        }
        if (target == null) {
            target = analysis.last(analysis.components, name);
        }
        if (target == null) {
            return Collections.emptyList();
        }
        Location location = targetLocation(target);
        return location == null ? Collections.emptyList() : List.of(location);
    }

    static List<CompletionItem> completions(TextDocument document, Position position) {
        if (document == null || position == null || document.text() == null) {
            return Collections.emptyList();
        }
        String text = document.text();
        int offset = Math.max(0, Math.min(document.offsetAt(position), text.length()));
        int prefixStart = offset;
        while (prefixStart > 0) {
            char c = text.charAt(prefixStart - 1);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '@' || c == '.') {
                prefixStart--;
            } else {
                break;
            }
        }
        String prefix = text.substring(prefixStart, offset);
        String lowerPrefix = prefix.toLowerCase(java.util.Locale.ROOT);
        Path currentPath = pathOf(document.uri());
        SourceIndex current = SourceIndex.of(text);
        Tok at = current.tokenAt(offset);
        if (at != null && (at.type == NElementTokenType.DOUBLE_QUOTED_STRING
                || at.type == NElementTokenType.SINGLE_QUOTED_STRING
                || at.type == NElementTokenType.BACKTICK_STRING
                || at.type == NElementTokenType.TRIPLE_DOUBLE_QUOTED_STRING
                || at.type == NElementTokenType.TRIPLE_SINGLE_QUOTED_STRING
                || at.type == NElementTokenType.TRIPLE_BACKTICK_STRING
                || at.type == NElementTokenType.LINE_COMMENT
                || at.type == NElementTokenType.BLOCK_COMMENT)) {
            return Collections.emptyList();
        }
        Map<String, CompletionItem> items = new LinkedHashMap<>();
        for (String keyword : DIRECTIVE_KEYWORDS) {
            addCompletion(items, keyword, null, CompletionItemKind.KEYWORD);
        }
        for (String property : COMMON_PROPERTIES) {
            addCompletion(items, property, null, CompletionItemKind.PROPERTY);
        }
        if (currentPath != null) {
            Analysis analysis = analysisFor(document, currentPath);
            if (analysis != null) {
                for (String name : analysis.components.keySet()) {
                    addCompletion(items, name, "NTexup @define", CompletionItemKind.FUNCTION);
                }
                for (String name : analysis.variables.keySet()) {
                    addCompletion(items, name, "NTexup variable", CompletionItemKind.VARIABLE);
                }
            }
        }
        for (Decl component : current.components) {
            addCompletion(items, component.name, "NTexup @define", CompletionItemKind.FUNCTION);
        }
        for (Decl variable : current.variables) {
            addCompletion(items, variable.name, variable.parameter ? "NTexup parameter" : "NTexup variable",
                    variable.parameter ? CompletionItemKind.PROPERTY : CompletionItemKind.VARIABLE);
        }
        try {
            synchronized (ENGINE) {
                for (NTxNodeParser parser : ENGINE.nodeTypeFactories()) {
                    if (parser == null || parser.id() == null || parser.id().isBlank()) {
                        continue;
                    }
                    addCompletion(items, parser.id(), "NTexup node type", CompletionItemKind.CLASS);
                    if (parser.aliases() != null) {
                        for (String alias : parser.aliases()) {
                            if (alias != null && !alias.isBlank()) {
                                addCompletion(items, alias, "NTexup node type alias", CompletionItemKind.CLASS);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        List<CompletionItem> result = new ArrayList<>();
        for (CompletionItem item : items.values()) {
            String label = item.label();
            if (lowerPrefix.isEmpty() || label.toLowerCase(java.util.Locale.ROOT).startsWith(lowerPrefix)) {
                result.add(item);
            }
        }
        result.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
        return result;
    }

    private static void addCompletion(Map<String, CompletionItem> items, String label, String detail,
                                      CompletionItemKind kind) {
        if (label == null || label.isBlank() || items.containsKey(label)) {
            return;
        }
        items.put(label, new CompletionItem(label, detail, label, kind, null));
    }

    static Hover hover(TextDocument document, Position position) {
        if (document == null || position == null || document.text() == null) {
            return null;
        }
        Path currentPath = pathOf(document.uri());
        if (currentPath == null) {
            return null;
        }
        SourceIndex current = SourceIndex.of(document.text());
        int offset = document.offsetAt(position);
        Tok tok = current.tokenAt(offset);
        if (tok == null) {
            return null;
        }
        int index = current.indexOf(tok);
        String directive = current.enclosingCallName(index);
        if (directive != null && !directive.isEmpty() && tok.type != NElementTokenType.NAME) {
            String value = tok.content == null ? null : tok.content.trim();
            if (value != null && !value.isEmpty() && !value.contains("${")) {
                String target = null;
                if ("include".equals(directive)) {
                    Path p = resolveIncludePath(currentPath, value);
                    Path first = firstNtxFile(p);
                    target = first == null ? null : first.toString();
                } else {
                    Analysis analysis = analysisFor(document, currentPath);
                    if (analysis != null) {
                        if ("theme".equals(directive)) {
                            Path p = analysis.resolveTheme(currentPath.toString(), value);
                            if (p == null) {
                                p = resolveIncludePath(currentPath, value);
                            }
                            Path first = firstNtxFile(p);
                            target = first == null ? null : first.toString();
                        } else if ("import".equals(directive)) {
                            Path p = analysis.resolveImport(currentPath.toString(), value);
                            target = p == null ? null : p.toString();
                        }
                    }
                }
                if (target != null) {
                    String md = "**NTexup " + directive + "** `" + value + "`\n\nResolved to `" + target + "`";
                    return new Hover(md, document.range(tok.start, tok.end));
                }
            }
            return null;
        }
        if (tok.type != NElementTokenType.NAME || current.isPropertyKey(index)) {
            return null;
        }
        Analysis analysis = analysisFor(document, currentPath);
        ResolvedSymbol symbol = resolveSymbolAt(document, currentPath, current, tok, index, analysis);
        if (symbol == null) {
            return null;
        }
        StringBuilder md = new StringBuilder();
        md.append("**NTexup ")
                .append(symbol.kind == TargetKind.COMPONENT ? "component" : "variable")
                .append("** `").append(symbol.name).append("`");
        if (symbol.parameter) {
            md.append(" (parameter)");
        }
        md.append("\n\nDefined in `").append(symbol.path.getFileName()).append("`");
        SourceIndex targetIndex = symbol.path.equals(currentPath) ? current : SourceIndex.forPath(symbol.path);
        if (targetIndex != null && symbol.start >= 0) {
            TextDocument targetDoc = symbol.path.equals(currentPath)
                    ? document : TextDocument.of(symbol.path.toUri().toString(), "ntx", targetIndex.text);
            int line = targetDoc.positionAt(symbol.start).line() + 1;
            md.append(" line ").append(line);
        }
        if (symbol.kind == TargetKind.COMPONENT) {
            md.append("\n\nCall as `").append(symbol.name).append("(...)`.");
        }
        return new Hover(md.toString(), document.range(tok.start, tok.end));
    }

    static List<Location> references(TextDocument document, Position position, boolean includeDeclaration) {
        ResolvedSymbol symbol = symbolAt(document, position);
        if (symbol == null) {
            return Collections.emptyList();
        }
        Path currentPath = pathOf(document.uri());
        if (currentPath == null) {
            return Collections.emptyList();
        }
        Analysis analysis = analysisFor(document, currentPath);
        if (analysis == null) {
            return Collections.emptyList();
        }
        return findOccurrences(document, currentPath, analysis, symbol, includeDeclaration);
    }

    static WorkspaceEdit rename(TextDocument document, Position position, String newName) {
        if (newName == null || newName.isBlank()
                || !newName.matches("[A-Za-z_][A-Za-z0-9_-]*")) {
            return null;
        }
        ResolvedSymbol symbol = symbolAt(document, position);
        Path currentPath = pathOf(document.uri());
        if (symbol == null || currentPath == null) {
            return null;
        }
        Analysis analysis = analysisFor(document, currentPath);
        if (analysis == null) {
            return null;
        }
        List<Location> locations = findOccurrences(document, currentPath, analysis, symbol, true);
        if (locations.isEmpty()) {
            return null;
        }
        Map<String, List<TextEdit>> changes = new LinkedHashMap<>();
        for (Location location : locations) {
            changes.computeIfAbsent(location.uri(), k -> new ArrayList<>())
                    .add(new TextEdit(location.range(), newName));
        }
        return new WorkspaceEdit(changes);
    }

    static List<DocumentSymbol> symbols(TextDocument document) {
        if (document == null || document.text() == null || document.text().isBlank()) {
            return Collections.emptyList();
        }
        SourceIndex current = SourceIndex.of(document.text());
        List<Decl> all = new ArrayList<>();
        all.addAll(current.components);
        for (Decl d : current.variables) {
            if (!d.parameter) {
                all.add(d);
            }
        }
        all.sort((a, b) -> Integer.compare(a.start, b.start));
        List<DocumentSymbol> result = new ArrayList<>();
        for (Decl d : all) {
            int line = document.positionAt(d.start).line();
            Range selection = document.range(d.start, d.end);
            Range range = new Range(Position.of(line, 0), Position.of(line, document.lineText(line).length()));
            result.add(new DocumentSymbol(d.name, d.component ? "@define" : "variable",
                    d.component ? SymbolKind.FUNCTION : SymbolKind.VARIABLE,
                    range, selection));
        }
        return result;
    }

    static List<Diagnostic> diagnostics(TextDocument document) {
        if (document == null || document.text() == null || document.text().isBlank()) {
            return Collections.emptyList();
        }
        Path currentPath = pathOf(document.uri());
        if (currentPath == null) {
            return Collections.emptyList();
        }
        Analysis analysis = analysisFor(document, currentPath);
        if (analysis == null || analysis.diagnostics.isEmpty()) {
            return Collections.emptyList();
        }
        SourceIndex current = SourceIndex.of(document.text());
        List<Diagnostic> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (CompileDiag diag : analysis.diagnostics) {
            if (diag.source != null && !diag.source.equals(currentPath)) {
                continue;
            }
            Range range = locateDiagnosticRange(document, current, diag.message);
            String key = diag.severity + "\u0000" + diag.message + "\u0000" + range;
            if (!seen.add(key)) {
                continue;
            }
            result.add(new Diagnostic(range, diag.severity, diag.code, "nlsp-ntx", diag.message));
        }
        return result;
    }

    private static Range locateDiagnosticRange(TextDocument document, SourceIndex current, String message) {
        Matcher quoted = QUOTED_VALUE.matcher(message);
        while (quoted.find()) {
            Tok tok = current.findTokenByText(quoted.group(1).trim());
            if (tok != null) {
                return document.range(tok.start, tok.end);
            }
        }
        Matcher word = MESSAGE_WORD.matcher(message);
        while (word.find()) {
            String candidate = word.group(1);
            while (!candidate.isEmpty() && ".,:;)".indexOf(candidate.charAt(candidate.length() - 1)) >= 0) {
                candidate = candidate.substring(0, candidate.length() - 1);
            }
            Tok tok = current.findTokenByText(candidate);
            if (tok != null) {
                return document.range(tok.start, tok.end);
            }
        }
        int end = Math.min(1, document.length());
        return document.range(0, end);
    }

    private static ResolvedSymbol symbolAt(TextDocument document, Position position) {
        if (document == null || position == null || document.text() == null) {
            return null;
        }
        Path currentPath = pathOf(document.uri());
        if (currentPath == null) {
            return null;
        }
        SourceIndex current = SourceIndex.of(document.text());
        Tok tok = current.tokenAt(document.offsetAt(position));
        if (tok == null || tok.type != NElementTokenType.NAME) {
            return null;
        }
        int index = current.indexOf(tok);
        if (current.isPropertyKey(index)) {
            return null;
        }
        Analysis analysis = analysisFor(document, currentPath);
        return resolveSymbolAt(document, currentPath, current, tok, index, analysis);
    }

    private static ResolvedSymbol resolveSymbolAt(TextDocument document, Path currentPath,
                                                  SourceIndex current, Tok tok, int index, Analysis analysis) {
        if (tok.type != NElementTokenType.NAME || current.isPropertyKey(index)) {
            return null;
        }
        boolean componentCall = current.isFollowedByAny(index,
                NElementTokenType.LPAREN, NElementTokenType.LBRACE, NElementTokenType.LBRACK);
        String name = tok.raw;
        Decl local = current.resolveLocal(name, tok.start, componentCall);
        if (local != null) {
            TargetKind kind = local.component ? TargetKind.COMPONENT : TargetKind.VARIABLE;
            return new ResolvedSymbol(name, kind, currentPath, local.start, local.end, local.parameter);
        }
        if (analysis == null) {
            return null;
        }
        Target target = componentCall ? analysis.last(analysis.components, name) : null;
        if (target == null) {
            target = analysis.last(analysis.variables, name);
        }
        if (target == null) {
            target = analysis.last(analysis.components, name);
        }
        if (target == null) {
            return null;
        }
        SourceIndex targetIndex = target.path.equals(currentPath) ? current : SourceIndex.forPath(target.path);
        Decl decl = targetIndex == null ? null : targetIndex.findTarget(target);
        return new ResolvedSymbol(name, target.kind, target.path,
                decl == null ? 0 : decl.start,
                decl == null ? 0 : decl.end,
                decl != null && decl.parameter);
    }

    private static List<Location> findOccurrences(TextDocument document, Path currentPath, Analysis analysis,
                                                  ResolvedSymbol symbol, boolean includeDeclaration) {
        Set<String> keys = new LinkedHashSet<>();
        List<Location> result = new ArrayList<>();
        Set<Path> paths = new LinkedHashSet<>();
        paths.add(currentPath);
        paths.addAll(analysis.sourcePaths);
        for (Path path : paths) {
            String text;
            if (path.equals(currentPath)) {
                text = document.text();
            } else {
                try {
                    if (!Files.isRegularFile(path)) {
                        continue;
                    }
                    text = Files.readString(path, StandardCharsets.UTF_8);
                } catch (IOException | RuntimeException ex) {
                    continue;
                }
            }
            SourceIndex index = SourceIndex.of(text);
            TextDocument fileDoc = path.equals(currentPath)
                    ? document : TextDocument.of(path.toUri().toString(), "ntx", text);
            String uri = path.equals(currentPath) ? document.uri() : path.toUri().toString();
            for (int i = 0; i < index.tokens.size(); i++) {
                Tok t = index.tokens.get(i);
                if (t.type != NElementTokenType.NAME || !t.raw.equals(symbol.name)) {
                    continue;
                }
                boolean declaration = path.equals(symbol.path)
                        && t.start == symbol.start && t.end == symbol.end;
                boolean relevant;
                if (symbol.kind == TargetKind.COMPONENT) {
                    relevant = declaration || isDefinitionToken(index, i) || index.isFollowedByAny(i,
                            NElementTokenType.LPAREN, NElementTokenType.LBRACE, NElementTokenType.LBRACK);
                    if (relevant && !declaration && index.isPropertyKey(i)) {
                        relevant = false;
                    }
                } else {
                    relevant = declaration || isDefinitionToken(index, i)
                            || (!index.isPropertyKey(i) && !index.isFollowedByAny(i,
                            NElementTokenType.COLON));
                    if (relevant && !declaration && i > 0 && index.tokens.get(i - 1).type == NElementTokenType.AT) {
                        relevant = false;
                    }
                }
                if (!relevant) {
                    continue;
                }
                if (declaration && !includeDeclaration) {
                    continue;
                }
                Range range = fileDoc.range(t.start, t.end);
                String key = uri + "\u0000" + range;
                if (keys.add(key)) {
                    result.add(new Location(uri, range));
                }
            }
        }
        result.sort((a, b) -> {
            int c = a.uri().compareTo(b.uri());
            return c != 0 ? c : a.range().start().compareTo(b.range().start());
        });
        return result;
    }

    private static boolean isDefinitionToken(SourceIndex index, int i) {
        Tok t = index.tokens.get(i);
        if (i + 1 < index.tokens.size()) {
            Tok next = index.tokens.get(i + 1);
            if (next.type == NElementTokenType.OPERATOR_SYMBOL
                    && ("=".equals(next.raw) || ":=".equals(next.raw))) {
                return true;
            }
        }
        for (Decl c : index.components) {
            if (c.start == t.start && c.end == t.end) {
                return true;
            }
        }
        for (Decl v : index.variables) {
            if (v.start == t.start && v.end == t.end) {
                return true;
            }
        }
        return false;
    }

    private static List<Location> resolveDirective(TextDocument document, Path currentPath,
                                                   String directive, Tok tok, SourceIndex current) {
        if (tok.type == NElementTokenType.NAME) {
            return Collections.emptyList();
        }
        String value = tok.content;
        if (value == null || value.isBlank() || value.contains("${")) {
            return Collections.emptyList();
        }
        value = value.trim();
        if (directive.equals("include")) {
            Path target = resolveIncludePath(currentPath, value);
            Path first = firstNtxFile(target);
            return first == null ? Collections.emptyList() : List.of(locationAtStart(first));
        }
        Analysis analysis = analysisFor(document, currentPath);
        if (analysis == null) {
            return Collections.emptyList();
        }
        String sourcePath = currentPath.toAbsolutePath().normalize().toString();
        if (directive.equals("theme")) {
            Path target = analysis.resolveTheme(sourcePath, value);
            if (target == null) {
                target = resolveIncludePath(currentPath, value);
            }
            Path first = firstNtxFile(target);
            return first == null ? Collections.emptyList() : List.of(locationAtStart(first));
        }
        if (directive.equals("import")) {
            Path target = analysis.resolveImport(sourcePath, value);
            if (target == null) {
                return Collections.emptyList();
            }
            return List.of(locationAtStart(target));
        }
        return Collections.emptyList();
    }

    private static Path resolveIncludePath(Path currentFile, String value) {
        String raw = value.trim();
        if (raw.startsWith("github://") || raw.startsWith("git@")
                || raw.startsWith("http://") || raw.startsWith("https://")) {
            return null;
        }
        if (raw.startsWith("~/") || raw.equals("~")) {
            raw = System.getProperty("user.home") + raw.substring(1);
        }
        try {
            Path p = Paths.get(raw);
            Path resolved = p.isAbsolute() ? p : currentFile.getParent().resolve(p);
            resolved = resolved.normalize();
            if (raw.contains("*") || raw.contains("?")) {
                List<Path> matches = glob(resolved);
                return matches.stream().filter(Files::isRegularFile)
                        .sorted()
                        .findFirst().orElse(null);
            }
            if (Files.isDirectory(resolved)) {
                return resolved;
            }
            if (Files.isRegularFile(resolved)) {
                return resolved;
            }
            if (!raw.contains(".")) {
                Path withExt = Paths.get(resolved + ".ntx");
                if (Files.isRegularFile(withExt)) {
                    return withExt;
                }
            }
            Path parent = resolved.getParent();
            if (parent != null) {
                Path withExt = resolved.resolveSibling(resolved.getFileName() + ".ntx");
                if (Files.isRegularFile(withExt)) {
                    return withExt;
                }
            }
        } catch (RuntimeException ignored) {
            // invalid path expression
        }
        return null;
    }

    private static List<Path> glob(Path pattern) {
        Path abs = pattern.toAbsolutePath().normalize();
        String patternText = abs.toString().replace('\\', '/');
        int wild = patternText.length();
        for (int i = 0; i < patternText.length(); i++) {
            char c = patternText.charAt(i);
            if (c == '*' || c == '?' || c == '[' || c == '{') {
                wild = i;
                break;
            }
        }
        String prefix = patternText.substring(0, wild);
        int slash = prefix.lastIndexOf('/');
        Path base = Paths.get(slash <= 0 ? "/" : prefix.substring(0, slash));
        if (!Files.isDirectory(base)) {
            return List.of();
        }
        String regex = globToRegex(patternText);
        List<Path> result = new ArrayList<>();
        try {
            var stream = Files.walk(base);
            try {
                stream.filter(Files::isRegularFile).forEach(p -> {
                    String text = p.toAbsolutePath().normalize().toString().replace('\\', '/');
                    if (text.matches(regex)) {
                        result.add(p.normalize());
                    }
                });
            } finally {
                stream.close();
            }
        } catch (IOException ignored) {
            return result;
        }
        result.sort((a, b) -> a.toString().compareTo(b.toString()));
        return result;
    }

    private static String globToRegex(String glob) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            switch (c) {
                case '*':
                    if (i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
                        i++;
                        if (i + 1 < glob.length() && glob.charAt(i + 1) == '/') {
                            i++;
                            regex.append("(?:.*/)?");
                        } else {
                            regex.append(".*");
                        }
                    } else {
                        regex.append("[^/]*");
                    }
                    break;
                case '?':
                    regex.append("[^/]");
                    break;
                case '.': case '(': case ')': case '+': case '|': case '^': case '$':
                case '\\': case '{': case '}': case '[': case ']':
                    regex.append('\\').append(c);
                    break;
                default:
                    regex.append(c);
            }
        }
        return regex.toString();
    }

    private static List<Path> ntxFiles(Path target) {
        if (target == null) {
            return List.of();
        }
        if (Files.isRegularFile(target)) {
            return List.of(target);
        }
        if (!Files.isDirectory(target)) {
            return List.of();
        }
        List<Path> result = new ArrayList<>();
        try {
            var stream = Files.walk(target);
            try {
                stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".ntx"))
                        .forEach(p -> result.add(p.normalize()));
            } finally {
                stream.close();
            }
        } catch (IOException ignored) {
            return List.of();
        }
        result.sort((a, b) -> a.toString().compareTo(b.toString()));
        return result;
    }

    private static Path firstNtxFile(Path target) {
        if (target == null) {
            return null;
        }
        if (Files.isRegularFile(target)) {
            return target;
        }
        if (!Files.isDirectory(target)) {
            return null;
        }
        try {
            var stream = Files.walk(target);
            try {
                return stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".ntx"))
                        .sorted()
                        .findFirst().orElse(null);
            } finally {
                stream.close();
            }
        } catch (IOException ignored) {
            return null;
        }
    }

    private static Location locationAtStart(Path path) {
        String uri = path.toAbsolutePath().normalize().toUri().toString();
        return new Location(uri, Range.of(0, 0, 0, 0));
    }

    private static Location location(String uri, Range range) {
        return new Location(uri, range);
    }

    private static Location targetLocation(Target target) {
        Path path = target.path;
        SourceIndex index = SourceIndex.forPath(path);
        if (index == null) {
            return locationAtStart(path);
        }
        Decl decl = index.findTarget(target);
        if (decl == null) {
            return locationAtStart(path);
        }
        TextDocument doc = TextDocument.of(path.toUri().toString(), "ntx", index.text);
        return new Location(path.toAbsolutePath().normalize().toUri().toString(),
                doc.range(decl.start, decl.end));
    }

    private static Analysis analysisFor(TextDocument document, Path currentPath) {
        String key = document.uri() + "\u0000" + document.text().hashCode() + "\u0000" + document.text().length();
        Analysis cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            synchronized (ENGINE) {
                Analysis analysis = new Analysis();
                analysis.sourcePaths.add(currentPath);
                CollectorLogger collector = new CollectorLogger(currentPath);
                ENGINE.addLog(collector);
                try {
                    NPath npath = NPath.of(currentPath.toAbsolutePath().normalize().toString());
                    NTxCompiledDocument compiled = ENGINE.loadDocument(npath, document.text());
                    NTxDocument ast = compiled.document();
                    if (ast != null && ast.root() != null) {
                        collectDefinitions(ast.root(), analysis,
                                Collections.newSetFromMap(new IdentityHashMap<>()));
                    }
                    if (compiled instanceof NTxCompiledDocumentImpl impl) {
                        for (NTxCompiledDocumentImpl.ThemeUse use : impl.getUsedThemes()) {
                            Path src = pathOf(use.source());
                            Path theme = pathOf(use.themePath());
                            if (use.declaredId() != null) {
                                analysis.themes.add(new ThemeUse(src == null ? "" : src.toString(),
                                        use.declaredId(), theme));
                            }
                            if (theme != null) {
                                analysis.sourcePaths.addAll(ntxFiles(theme));
                            }
                        }
                        Map<String, NDefinition> deps = impl.getFingerPrintBuilder().getEffectiveDependencies();
                        for (NTxCompiledDocumentImpl.ImportUse use : impl.getUsedImports()) {
                            Path src = pathOf(use.source());
                            Path jar = resolveImportJar(use, deps);
                            analysis.imports.add(new ImportUse(
                                    src == null ? "" : src.toString(),
                                    use.declaredId(), use.resolvedId(), jar));
                        }
                    }
                } finally {
                    ENGINE.removeLog(collector);
                }
                analysis.diagnostics.addAll(collector.messages);
                CACHE.put(key, analysis);
                return analysis;
            }
        } catch (Throwable error) {
            return null;
        }
    }

    private static Path resolveImportJar(NTxCompiledDocumentImpl.ImportUse use, Map<String, NDefinition> deps) {
        if (deps == null || deps.isEmpty()) {
            return null;
        }
        String declared = use.declaredId();
        String resolved = use.resolvedId();
        for (NDefinition def : deps.values()) {
            if (def == null) {
                continue;
            }
            String shortName = def.id().shortName();
            String longName = def.id().longName();
            String artifactId = def.id().artifactId();
            if ((resolved != null && (resolved.equals(longName) || resolved.equals(shortName)))
                    || (declared != null && (declared.equals(shortName) || declared.equals(artifactId)
                    || ("ntexup-extension-" + declared).equals(artifactId)))) {
                NPath content = def.content().orNull();
                if (content != null) {
                    Path path = content.toPath().orNull();
                    if (path != null) {
                        return path.toAbsolutePath().normalize();
                    }
                    try {
                        return Path.of(content.toString()).toAbsolutePath().normalize();
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        }
        return null;
    }

    private static void collectDefinitions(NTxNode node, Analysis analysis, Set<NTxNode> visited) {
        if (node == null || !visited.add(node)) {
            return;
        }
        String type = node.type();
        Path src = pathOf(node.source());
        if (src != null) {
            analysis.sourcePaths.add(src);
            if (NTxNodeType.CTRL_DEFINE.equals(type)) {
                String name = node.name();
                if (name != null && !name.isBlank()) {
                    analysis.components.computeIfAbsent(name, k -> new ArrayList<>())
                            .add(new Target(src, name, TargetKind.COMPONENT));
                }
            } else if (NTxNodeType.CTRL_ASSIGN.equals(type)
                    || NTxNodeType.CTRL_ASSIGN_DEFAULT.equals(type)) {
                String name = node.name();
                if (name != null && !name.isBlank()) {
                    analysis.variables.computeIfAbsent(name, k -> new ArrayList<>())
                            .add(new Target(src, name, TargetKind.VARIABLE));
                }
            }
        }
        for (NTxNode child : node.children()) {
            collectDefinitions(child, analysis, visited);
        }
    }

    private static Path pathOf(NTxSource source) {
        return source == null ? null : pathOf(source.path().orNull());
    }

    private static Path pathOf(NPath p) {
        if (p == null) {
            return null;
        }
        Path path = p.toPath().orNull();
        if (path == null) {
            try {
                path = Path.of(p.toString());
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        return path.toAbsolutePath().normalize();
    }

    private static Path pathOf(String uri) {
        if (uri == null || uri.isBlank()) {
            return null;
        }
        try {
            URI u = URI.create(uri);
            if ("file".equalsIgnoreCase(u.getScheme())) {
                return Paths.get(u).toAbsolutePath().normalize();
            }
            if (u.getScheme() != null) {
                return null;
            }
        } catch (RuntimeException ignored) {
        }
        try {
            return Path.of(uri).toAbsolutePath().normalize();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private enum TargetKind {
        COMPONENT,
        VARIABLE
    }

    private record Target(Path path, String name, TargetKind kind) {
    }

    private record CompileDiag(Path source, String message, DiagnosticSeverity severity, String code) {
    }

    private record ResolvedSymbol(String name, TargetKind kind, Path path,
                                  int start, int end, boolean parameter) {
    }

    private record ThemeUse(String sourcePath, String declaredId, Path targetPath) {
    }

    private record ImportUse(String sourcePath, String declaredId, String resolvedId, Path targetPath) {
    }

    private static final class Analysis {
        final Map<String, List<Target>> components = new LinkedHashMap<>();
        final Map<String, List<Target>> variables = new LinkedHashMap<>();
        final List<ThemeUse> themes = new ArrayList<>();
        final List<ImportUse> imports = new ArrayList<>();
        final Set<Path> sourcePaths = new LinkedHashSet<>();
        final List<CompileDiag> diagnostics = new ArrayList<>();

        Target last(Map<String, List<Target>> map, String name) {
            List<Target> list = map.get(name);
            return list == null || list.isEmpty() ? null : list.get(list.size() - 1);
        }

        Path resolveTheme(String sourcePath, String value) {
            Path source = pathOf(sourcePath);
            String sourceKey = source == null ? sourcePath : source.toString();
            for (ThemeUse use : themes) {
                if (use.declaredId == null) {
                    continue;
                }
                if (use.declaredId.equals(value)
                        && (use.sourcePath.equals(sourceKey) || themes.size() == 1)) {
                    return use.targetPath;
                }
            }
            for (ThemeUse use : themes) {
                if (use.declaredId != null && use.declaredId.equals(value)) {
                    return use.targetPath;
                }
            }
            return null;
        }

        Path resolveImport(String sourcePath, String value) {
            Path source = pathOf(sourcePath);
            String sourceKey = source == null ? sourcePath : source.toString();
            for (ImportUse use : imports) {
                if (value.equals(use.declaredId)
                        && (use.sourcePath.equals(sourceKey) || imports.size() == 1)
                        && use.targetPath != null) {
                    return use.targetPath;
                }
            }
            for (ImportUse use : imports) {
                if ((value.equals(use.declaredId)
                        || (use.resolvedId != null && use.resolvedId.contains(value)))
                        && use.targetPath != null) {
                    return use.targetPath;
                }
            }
            return null;
        }
    }

    private static final class Decl {
        final String name;
        final int start;
        final int end;
        final boolean component;
        final boolean parameter;

        Decl(String name, int start, int end, boolean component, boolean parameter) {
            this.name = name;
            this.start = start;
            this.end = end;
            this.component = component;
            this.parameter = parameter;
        }
    }

    private static final class DefineBlock {
        final String name;
        int bodyStart;
        int bodyEnd;
        final List<Decl> params = new ArrayList<>();

        DefineBlock(String name, int bodyStart, int bodyEnd) {
            this.name = name;
            this.bodyStart = bodyStart;
            this.bodyEnd = bodyEnd;
        }
    }

    private static final class Tok {
        final NElementTokenType type;
        final int start;
        final int end;
        final String raw;
        final String content;

        Tok(NElementTokenType type, int start, int end, String raw, String content) {
            this.type = type;
            this.start = start;
            this.end = end;
            this.raw = raw;
            this.content = content;
        }
    }

    private static final class CollectorLogger implements NTxLogger {
        final Path currentPath;
        final List<CompileDiag> messages = new ArrayList<>();
        final Set<String> keys = new LinkedHashSet<>();

        CollectorLogger(Path currentPath) {
            this.currentPath = currentPath;
        }

        @Override
        public void log(NTxMsg msg) {
            if (msg != null) {
                collect(msg.message(), msg.source());
            }
        }

        @Override
        public void log(NMsg message) {
            collect(message, null);
        }

        @Override
        public void log(NMsg message, NTxSource source) {
            collect(message, source);
        }

        private void collect(NMsg message, NTxSource source) {
            if (message == null) {
                return;
            }
            Level level = message.level();
            if (level == null || level.intValue() < Level.WARNING.intValue()) {
                return;
            }
            String text = String.valueOf(message);
            if (text == null || text.isBlank()) {
                return;
            }
            if (text.startsWith("syntax error :")) {
                return;
            }
            Path src = pathOf(source);
            if (src == null) {
                src = currentPath;
            }
            DiagnosticSeverity severity = level.intValue() >= Level.SEVERE.intValue()
                    ? DiagnosticSeverity.ERROR : DiagnosticSeverity.WARNING;
            String code = "ntx.compile";
            if (text.contains("include") || text.contains("path not found")) {
                code = "ntx.include";
            } else if (text.contains("variable")) {
                code = "ntx.variable";
            } else if (text.contains("node")) {
                code = "ntx.node";
            }
            String key = src + "\u0000" + severity + "\u0000" + text;
            if (keys.add(key)) {
                messages.add(new CompileDiag(src, text, severity, code));
            }
        }
    }

    /**
     * Token-level view of one NTX source file. It is only used for range
     * mapping; semantic ownership comes from the compiler's definitions.
     */
    private static final class SourceIndex {
        final String text;
        final List<Tok> tokens = new ArrayList<>();
        final List<Decl> components = new ArrayList<>();
        final List<Decl> variables = new ArrayList<>();
        final List<DefineBlock> defines = new ArrayList<>();
        private final Map<Tok, Integer> tokenIndex = new IdentityHashMap<>();

        private SourceIndex(String text) {
            this.text = text == null ? "" : text;
            List<NElementTokenImpl> all = new TsonCustomLexer(this.text).all();
            for (NElementTokenImpl token : all) {
                if (token == null || isTrivia(token.type()) || token.startOffset() < 0) {
                    continue;
                }
                int start = token.startOffset();
                int end = Math.min(token.endOffset(), this.text.length());
                if (end <= start) {
                    continue;
                }
                String raw = this.text.substring(start, end);
                Tok t = new Tok(token.type(), start, end, raw, content(token, raw));
                tokenIndex.put(t, tokens.size());
                tokens.add(t);
            }
            indexDeclarations();
        }

        static SourceIndex forPath(Path path) {
            try {
                if (!Files.isRegularFile(path)) {
                    return null;
                }
                return of(Files.readString(path, StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException ex) {
                return null;
            }
        }

        static SourceIndex of(String text) {
            return new SourceIndex(text == null ? "" : text);
        }

        private static boolean isTrivia(NElementTokenType type) {
            return type == NElementTokenType.SPACE
                    || type == NElementTokenType.NEWLINE
                    || type == NElementTokenType.LINE_COMMENT
                    || type == NElementTokenType.BLOCK_COMMENT;
        }

        private static String content(NElementTokenImpl token, String raw) {
            if (isString(token.type())) {
                Object value = token.value();
                if (value instanceof String s) {
                    return s;
                }
                return stripQuotes(raw);
            }
            return raw;
        }

        private static boolean isString(NElementTokenType type) {
            switch (type) {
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

        private static String stripQuotes(String raw) {
            String s = raw.trim();
            if (s.length() >= 2) {
                char a = s.charAt(0);
                char b = s.charAt(s.length() - 1);
                if ((a == '"' || a == '\'' || a == '`') && a == b) {
                    return s.substring(1, s.length() - 1);
                }
            }
            return s;
        }

        private void indexDeclarations() {
            for (int i = 0; i < tokens.size(); i++) {
                Tok t = tokens.get(i);
                if (t.type == NElementTokenType.AT) {
                    Tok kw = tokenAt(i + 1, NElementTokenType.NAME);
                    if (kw != null && "define".equals(kw.raw)) {
                        Tok name = tokenAt(i + 2, NElementTokenType.NAME);
                        if (name == null) {
                            name = tokenAt(i + 2, null);
                        }
                        if (name != null) {
                            components.add(new Decl(name.raw, name.start, name.end, true, false));
                            int p = i + 3;
                            DefineBlock block = new DefineBlock(name.raw, -1, -1);
                            if (p < tokens.size() && tokens.get(p).type == NElementTokenType.LPAREN) {
                                p = parseDefineParams(block, p + 1);
                            }
                            if (p < tokens.size() && tokens.get(p).type == NElementTokenType.LBRACE) {
                                int close = matching(tokens, p, NElementTokenType.LBRACE, NElementTokenType.RBRACE);
                                if (close >= 0) {
                                    block.bodyStart = tokens.get(p).end;
                                    block.bodyEnd = tokens.get(close).start;
                                }
                            }
                            if (!block.params.isEmpty() || block.bodyStart >= 0) {
                                defines.add(block);
                                variables.addAll(block.params);
                            }
                        }
                    }
                }
                if (t.type == NElementTokenType.NAME && i + 1 < tokens.size()) {
                    Tok op = tokens.get(i + 1);
                    if (op.type == NElementTokenType.OPERATOR_SYMBOL
                            && ("=".equals(op.raw) || ":=".equals(op.raw))) {
                        variables.add(new Decl(t.raw, t.start, t.end, false, false));
                    }
                }
            }
        }

        private int parseDefineParams(DefineBlock block, int from) {
            int inner = 0;
            boolean expectParam = true;
            int j = from;
            while (j < tokens.size()) {
                Tok t = tokens.get(j);
                if (expectParam) {
                    if (t.type == NElementTokenType.RPAREN) {
                        return j + 1;
                    }
                    if (t.type == NElementTokenType.NAME) {
                        Decl param = new Decl(t.raw, t.start, t.end, false, true);
                        block.params.add(param);
                        expectParam = false;
                    } else if (t.type == NElementTokenType.COMMA) {
                        // missing param, ignore
                    }
                } else {
                    if (t.type == NElementTokenType.LPAREN
                            || t.type == NElementTokenType.LBRACK
                            || t.type == NElementTokenType.LBRACE) {
                        inner++;
                    } else if (t.type == NElementTokenType.RPAREN) {
                        if (inner > 0) {
                            inner--;
                        } else {
                            return j + 1;
                        }
                    } else if (t.type == NElementTokenType.RBRACK
                            || t.type == NElementTokenType.RBRACE) {
                        if (inner > 0) {
                            inner--;
                        }
                    } else if (t.type == NElementTokenType.COMMA && inner == 0) {
                        expectParam = true;
                    }
                }
                j++;
            }
            return j;
        }

        private static int matching(List<Tok> tokens, int open, NElementTokenType openType,
                                    NElementTokenType closeType) {
            int depth = 0;
            for (int i = open; i < tokens.size(); i++) {
                NElementTokenType type = tokens.get(i).type;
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

        Tok tokenAt(int index, NElementTokenType type) {
            if (index < 0 || index >= tokens.size()) {
                return null;
            }
            Tok t = tokens.get(index);
            if (type != null && t.type != type) {
                return null;
            }
            return t;
        }

        Tok tokenAt(int offset) {
            for (Tok t : tokens) {
                if (offset >= t.start && offset < t.end) {
                    return t;
                }
            }
            for (Tok t : tokens) {
                if (offset == t.end) {
                    return t;
                }
            }
            return null;
        }

        int indexOf(Tok tok) {
            Integer index = tokenIndex.get(tok);
            return index == null ? -1 : index;
        }

        boolean isFollowedByAny(int index, NElementTokenType... types) {
            if (index < 0 || index + 1 >= tokens.size()) {
                return false;
            }
            NElementTokenType next = tokens.get(index + 1).type;
            for (NElementTokenType type : types) {
                if (next == type) {
                    return true;
                }
            }
            return false;
        }

        boolean isPropertyKey(int index) {
            return index >= 0 && index + 1 < tokens.size()
                    && tokens.get(index + 1).type == NElementTokenType.COLON;
        }

        Tok findTokenByText(String candidate) {
            if (candidate == null || candidate.isEmpty()) {
                return null;
            }
            for (Tok t : tokens) {
                if (t.raw.equals(candidate) || (t.content != null && t.content.equals(candidate))) {
                    return t;
                }
            }
            String base = candidate.replace('\\', '/');
            int slash = base.lastIndexOf('/');
            if (slash >= 0) {
                String name = base.substring(slash + 1);
                for (Tok t : tokens) {
                    if (t.content != null && (t.content.equals(name) || t.content.endsWith("/" + name))) {
                        return t;
                    }
                }
            }
            return null;
        }

        String enclosingCallName(int tokenIndex) {
            if (tokenIndex < 0) {
                return null;
            }
            int depth = 0;
            for (int i = tokenIndex - 1; i >= 0; i--) {
                NElementTokenType type = tokens.get(i).type;
                if (type == NElementTokenType.RPAREN) {
                    depth++;
                } else if (type == NElementTokenType.LPAREN) {
                    if (depth == 0) {
                        if (i > 0 && tokens.get(i - 1).type == NElementTokenType.NAME) {
                            return tokens.get(i - 1).raw;
                        }
                        return null;
                    }
                    depth--;
                } else if (type == NElementTokenType.COMMA && depth == 0) {
                    // still inside same call, keep scanning back
                }
            }
            return null;
        }

        Decl resolveLocal(String name, int usageStart, boolean componentCall) {
            // Parameters of the enclosing @define first.
            for (DefineBlock block : defines) {
                if (usageStart >= block.bodyStart && usageStart <= block.bodyEnd) {
                    for (Decl param : block.params) {
                        if (param.name.equals(name)) {
                            return param;
                        }
                    }
                }
            }
            if (componentCall) {
                for (int i = components.size() - 1; i >= 0; i--) {
                    Decl d = components.get(i);
                    if (d.name.equals(name)) {
                        return d;
                    }
                }
            }
            Decl best = null;
            for (Decl d : variables) {
                if (!d.name.equals(name) || d.parameter) {
                    continue;
                }
                if (d.start <= usageStart) {
                    if (best == null || d.start >= best.start) {
                        best = d;
                    }
                }
            }
            if (best != null) {
                return best;
            }
            for (int i = components.size() - 1; i >= 0; i--) {
                Decl d = components.get(i);
                if (d.name.equals(name)) {
                    return d;
                }
            }
            return null;
        }

        Decl findTarget(Target target) {
            List<Decl> list = target.kind == TargetKind.COMPONENT ? components : variables;
            Decl found = null;
            for (Decl d : list) {
                if (d.name.equals(target.name)) {
                    found = d;
                    if (target.kind == TargetKind.COMPONENT) {
                        break;
                    }
                }
            }
            if (found == null && target.kind == TargetKind.VARIABLE) {
                // Variables bound from a component call argument (e.g. title: ...)
                // are declared as named-pair keys in the caller file.
                for (int i = 0; i + 1 < tokens.size(); i++) {
                    Tok t = tokens.get(i);
                    if (t.type == NElementTokenType.NAME && t.raw.equals(target.name)
                            && tokens.get(i + 1).type == NElementTokenType.COLON) {
                        found = new Decl(t.raw, t.start, t.end, false, false);
                        break;
                    }
                }
            }
            if (found == null) {
                for (Decl d : components) {
                    if (d.name.equals(target.name)) {
                        return d;
                    }
                }
            }
            return found;
        }
    }
}
