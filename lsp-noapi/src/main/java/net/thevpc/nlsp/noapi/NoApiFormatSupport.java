package net.thevpc.nlsp.noapi;

import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.CompletionSupport;
import net.thevpc.nlsp.api.DefinitionSupport;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DiagnosticSeverity;
import net.thevpc.nlsp.api.FormatSupport;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.HoverSupport;
import net.thevpc.nlsp.api.Location;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nlsp.api.TextEdit;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.toolbox.noapi.convert.CondensedTsonDesugarer;
import net.thevpc.nuts.toolbox.noapi.convert.NoApiCanonicalizer;
import net.thevpc.nuts.toolbox.noapi.convert.NoApiDesugarException;
import net.thevpc.nuts.toolbox.noapi.convert.NoApiDiagnostics;
import net.thevpc.nuts.toolbox.noapi.convert.NoApiFileKind;
import net.thevpc.nuts.toolbox.noapi.convert.NoApiFormat;
import net.thevpc.nuts.toolbox.noapi.convert.NoApiFormats;
import net.thevpc.nuts.toolbox.noapi.convert.SchemaExampleValidator;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * NoAPI condensed TSON support: schema validation, completion and hover on top of
 * plain TSON. NoAPI documents are recognized by the {@code *.noapi.tson} suffix.
 */
public class NoApiFormatSupport implements FormatSupport, CompletionSupport, HoverSupport,
        DefinitionSupport {

    public static final String MIME_OR_LANGUAGE = "noapi";
    public static final String FILE_PATTERN = "*.noapi.tson";

    @Override
    public List<String> languageIds() {
        return List.of(MIME_OR_LANGUAGE);
    }

    @Override
    public List<String> filePatterns() {
        return List.of(FILE_PATTERN, "*.tson");
    }

    @Override
    public String displayName() {
        return "NoAPI (condensed TSON)";
    }

    @Override
    public List<Diagnostic> diagnose(TextDocument document) {
        String text = document.text();
        if (text == null || text.isBlank() || !isNoApiDocument(document)) {
            return Collections.emptyList();
        }
        NElement parsed;
        try {
            parsed = NElementReader.ofTson().read(text);
        } catch (Throwable error) {
            return List.of(parseError(document, error));
        }
        if (parsed == null) {
            return Collections.emptyList();
        }
        // Syntax diagnostics are owned by the TSON plugin.
        if (parsed.isErrorTree() || !parsed.treeDiagnostics().isEmpty()) {
            return Collections.emptyList();
        }
        NElement root = NoApiFormats.normalize(parsed);
        String fileName = fileName(document.uri());
        NoApiFileKind kind = NoApiFileKind.detect(fileName, root);
        if (kind == NoApiFileKind.AUTO) {
            kind = NoApiFileKind.API;
        }
        NoApiDiagnostics diagnostics = new NoApiDiagnostics(fileName);
        NElement model = null;
        try {
            model = kind == NoApiFileKind.CONFIG
                    ? new CondensedTsonDesugarer(diagnostics).desugarConfig(root)
                    : new CondensedTsonDesugarer(diagnostics).desugar(root);
        } catch (NoApiDesugarException ex) {
            model = null;
        } catch (Throwable error) {
            return List.of(parseError(document, error));
        }
        if (model != null) {
            model = NoApiCanonicalizer.canonicalize(model);
            SchemaExampleValidator.validateDocument(model, diagnostics);
        }
        List<Diagnostic> result = new ArrayList<>();
        for (NoApiDiagnostics.Diagnostic d : diagnostics.all()) {
            result.add(toDiagnostic(document, d));
        }
        return result;
    }

    private static Diagnostic parseError(TextDocument document, Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) {
            message = String.valueOf(error);
        }
        return new Diagnostic(TsonTextSupport.fallbackRange(document),
                DiagnosticSeverity.ERROR, "noapi.parse", "nlsp-noapi", message);
    }

    private static Diagnostic toDiagnostic(TextDocument document, NoApiDiagnostics.Diagnostic d) {
        Range range = TsonTextSupport.locateDiagnostic(document, d);
        String message = d.message == null ? "" : d.message;
        String code = d.code == null ? "noapi" : d.code;
        return new Diagnostic(range, d.error ? DiagnosticSeverity.ERROR : DiagnosticSeverity.WARNING,
                code, "nlsp-noapi", message);
    }

    @Override
    public List<CompletionItem> complete(TextDocument document, Position position) {
        if (!isNoApiDocument(document)) {
            return Collections.emptyList();
        }
        String text = document.text();
        int offset = document.offsetAt(position);
        String prefix = wordPrefix(text, offset);
        int lineStart = document.lineStartOffset(position.line());
        String linePrefix = text.substring(lineStart, Math.min(offset, text.length()));
        String context = NoApiVocabulary.contextAt(text, offset);
        if (looksLikeMediaPosition(linePrefix)) {
            context = NoApiVocabulary.CONTEXT_MEDIA;
        } else if (looksLikeTypePosition(linePrefix)) {
            context = NoApiVocabulary.CONTEXT_SCHEMA;
        }
        List<CompletionItem> items = NoApiVocabulary.complete(context, prefix);
        if (prefix.startsWith("@") && !items.isEmpty()) {
            Range replaceRange = document.range(Math.max(0, offset - prefix.length()), offset);
            List<CompletionItem> adjusted = new ArrayList<>(items.size());
            for (CompletionItem item : items) {
                if (item.label().startsWith("@")) {
                    // NetBeans' identifier prefix does not include '@', so use the
                    // bare name for completion filtering/prefix matching while a
                    // full-range TextEdit still inserts the complete annotation.
                    adjusted.add(new CompletionItem(
                            item.label(),
                            item.detail(),
                            item.label().substring(1),
                            item.kind(),
                            item.documentation(),
                            new TextEdit(replaceRange, item.label())
                    ));
                } else {
                    adjusted.add(item);
                }
            }
            return adjusted;
        }
        return items;
    }

    private static boolean looksLikeMediaPosition(String linePrefix) {
        String s = linePrefix == null ? "" : linePrefix;
        int open = s.lastIndexOf('(');
        if (open < 0) {
            return false;
        }
        int close = s.lastIndexOf(')', open);
        String head = s.substring(0, open);
        if (head.matches(".*\\bin\\s*:\\s*(?:@[A-Za-z_][A-Za-z0-9_-]*\\s+)?[A-Za-z_$][A-Za-z0-9_.$-]*\\s*")) {
            return true;
        }
        if (head.matches(".*\\brequestBody\\s*:\\s*(?:@[A-Za-z_][A-Za-z0-9_-]*\\s+)?[A-Za-z_$][A-Za-z0-9_.$-]*\\s*")) {
            return true;
        }
        if (head.matches(".*\\bout\\s*\\([^)]*\\)\\s*:\\s*(?:@[A-Za-z_][A-Za-z0-9_-]*\\s+)?[A-Za-z_$][A-Za-z0-9_.$-]*\\s*")) {
            return true;
        }
        return head.matches(".*\\b[A-Za-z_$][A-Za-z0-9_.$-]*\\s*:\\s*[A-Za-z_$][A-Za-z0-9_.$-]*\\s*")
                && close < open;
    }

    private static boolean looksLikeTypePosition(String linePrefix) {
        String s = linePrefix == null ? "" : linePrefix;
        int colon = s.lastIndexOf(':');
        if (colon < 0) {
            return false;
        }
        String before = s.substring(0, colon);
        String after = s.substring(colon + 1).trim();
        if (!after.matches("[A-Za-z0-9_.$-]*")) {
            return false;
        }
        return before.contains("out(") || before.matches(".*\\bin\\s*") || before.matches(".*\\brequestBody\\s*")
                || before.matches(".*\\bschema\\s*") || before.matches(".*\\btype\\s*");
    }

    private static String wordPrefix(String text, int offset) {
        int at = Math.max(0, Math.min(offset, text.length()));
        int start = at;
        while (start > 0) {
            char c = text.charAt(start - 1);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '@' || c == '-' || c == '.' || c == '$') {
                start--;
            } else {
                break;
            }
        }
        return text.substring(start, at);
    }

    @Override
    public Hover hover(TextDocument document, Position position) {
        if (!isNoApiDocument(document)) {
            return null;
        }
        String text = document.text();
        int offset = document.offsetAt(position);
        String refSchema = TsonTextSupport.referenceSchemaNameAt(text, offset);
        if (refSchema != null) {
            String description = TsonTextSupport.schemaDescription(text, refSchema);
            StringBuilder md = new StringBuilder();
            md.append("**Schema reference** `#/components/schemas/").append(refSchema).append("`");
            if (description != null && !description.isBlank()) {
                md.append("\n\n").append(description);
            }
            return new Hover(md.toString(), TsonTextSupport.wordRange(document, offset));
        }
        String word = TsonTextSupport.wordAt(text, offset);
        if (word.isEmpty()) {
            return null;
        }
        NoApiVocabulary.Entry entry = NoApiVocabulary.lookup(word);
        if (entry != null) {
            String markdown = "**" + entry.label + "** — " + entry.detail + "\n\n" + entry.documentation;
            return new Hover(markdown, TsonTextSupport.wordRange(document, offset));
        }
        if (word.matches("[A-Za-z_$][A-Za-z0-9_.$-]*")) {
            String description = TsonTextSupport.schemaDescription(text, word);
            if (description != null) {
                String markdown = "**Schema** `" + word + "` declared in this document."
                        + (description.isBlank() ? "" : "\n\n" + description);
                return new Hover(markdown, TsonTextSupport.wordRange(document, offset));
            }
        }
        return null;
    }

    @Override
    public List<Location> definition(TextDocument document, Position position) {
        if (!isNoApiDocument(document) || position == null) {
            return Collections.emptyList();
        }
        String text = document.text();
        int offset = document.offsetAt(position);
        String target = TsonTextSupport.referenceSchemaNameAt(text, offset);
        if (target == null) {
            String word = TsonTextSupport.wordAt(text, offset);
            if (word.isEmpty() || !word.matches("[A-Za-z_$][A-Za-z0-9_.$-]*")) {
                return Collections.emptyList();
            }
            target = word;
        }
        Range range = TsonTextSupport.schemaDeclarationRange(document, target);
        if (range == null) {
            return Collections.emptyList();
        }
        return List.of(new Location(document.uri(), range));
    }

    /**
     * A `.noapi.tson` file is always NoAPI; a plain `.tson` file is treated as
     * OpenAPI/NoAPI when its root shape or annotations declare it
     * (`@openapi`, `openapi`, `info`, `paths`, `components`, ...).
     */
    static boolean isNoApiDocument(TextDocument document) {
        if (document == null) {
            return false;
        }
        if ("noapi".equals(document.languageId())) {
            return true;
        }
        String fileName = fileName(document.uri());
        if (fileName.endsWith(".noapi.tson") || fileName.endsWith(".config.tson")) {
            return true;
        }
        if (!fileName.endsWith(".tson")) {
            return false;
        }
        return looksLikeOpenApiTson(document.text());
    }

    private static boolean looksLikeOpenApiTson(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        try {
            List<net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl> tokens
                    = TsonTextSupport.tokens(text);
            int depth = 0;
            for (int i = 0; i < tokens.size(); i++) {
                net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl token = tokens.get(i);
                switch (token.type()) {
                    case LBRACE:
                    case LBRACK:
                    case LPAREN:
                        depth++;
                        break;
                    case RBRACE:
                    case RBRACK:
                    case RPAREN:
                        depth = Math.max(0, depth - 1);
                        break;
                    case NAME:
                        if (depth == 0) {
                            String name = TsonTextSupport.tokenText(token);
                            if ("openapi".equals(name) || "openapi-config".equals(name)
                                    || "info".equals(name) || "paths".equals(name)
                                    || "components".equals(name) || "servers".equals(name)
                                    || "tags".equals(name) || "security".equals(name)) {
                                return true;
                            }
                        }
                        break;
                    default:
                        break;
                }
            }
        } catch (Throwable ignored) {
            return false;
        }
        return false;
    }

    private static String fileName(String uri) {
        if (uri == null) {
            return "";
        }
        try {
            URI parsed = URI.create(uri);
            String path = parsed.getPath();
            if (path != null) {
                int slash = path.lastIndexOf('/');
                return slash >= 0 ? path.substring(slash + 1) : path;
            }
        } catch (IllegalArgumentException ignored) {
            // not a URI
        }
        int slash = uri.lastIndexOf('/');
        return slash >= 0 ? uri.substring(slash + 1) : uri;
    }
}
