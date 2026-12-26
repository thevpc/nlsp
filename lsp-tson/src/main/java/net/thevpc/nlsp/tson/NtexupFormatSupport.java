package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.CompletionSupport;
import net.thevpc.nlsp.api.DefinitionSupport;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DocumentSymbol;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.Location;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.ReferenceSupport;
import net.thevpc.nlsp.api.RenameSupport;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nlsp.api.WorkspaceEdit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * NTexup ({@code *.ntx}) support. NTexup documents are TSON documents whose
 * node names are page/slide elements and whose properties carry colors,
 * typography and geometry, so TSON parsing, diagnostics, formatting and
 * semantic highlighting are reused with NTexup-specific color hints,
 * compiler-backed navigation, completion, references and rename.
 */
public class NtexupFormatSupport extends TsonFormatSupport
        implements DefinitionSupport, CompletionSupport, ReferenceSupport, RenameSupport {

    @Override
    public List<String> languageIds() {
        return List.of("ntx", "ntexup");
    }

    @Override
    public List<String> filePatterns() {
        return List.of("*.ntx");
    }

    @Override
    public String displayName() {
        return "NTexup (NTX)";
    }

    @Override
    protected boolean allowStandaloneHexColors() {
        return true;
    }

    @Override
    public List<Diagnostic> diagnose(TextDocument document) {
        List<Diagnostic> base = super.diagnose(document);
        if (!base.isEmpty()) {
            return base;
        }
        try {
            List<Diagnostic> extra = NtexupNavigation.diagnostics(document);
            if (extra.isEmpty()) {
                return base;
            }
            List<Diagnostic> all = new ArrayList<>(base);
            all.addAll(extra);
            return all;
        } catch (Throwable error) {
            return base;
        }
    }

    @Override
    public List<Location> definition(TextDocument document, Position position) {
        if (document == null || position == null) {
            return Collections.emptyList();
        }
        try {
            return NtexupNavigation.definition(document, position);
        } catch (Throwable error) {
            // Keep TSON/NTX basics working even when the optional NTexup
            // compiler runtime is unavailable on an older JVM.
            return Collections.emptyList();
        }
    }

    @Override
    public List<CompletionItem> complete(TextDocument document, Position position) {
        if (document == null || position == null) {
            return Collections.emptyList();
        }
        try {
            return NtexupNavigation.completions(document, position);
        } catch (Throwable error) {
            return Collections.emptyList();
        }
    }

    @Override
    public List<Location> references(TextDocument document, Position position, boolean includeDeclaration) {
        if (document == null || position == null) {
            return Collections.emptyList();
        }
        try {
            return NtexupNavigation.references(document, position, includeDeclaration);
        } catch (Throwable error) {
            return Collections.emptyList();
        }
    }

    @Override
    public WorkspaceEdit rename(TextDocument document, Position position, String newName) {
        if (document == null || position == null) {
            return null;
        }
        try {
            return NtexupNavigation.rename(document, position, newName);
        } catch (Throwable error) {
            return null;
        }
    }

    @Override
    public Hover hover(TextDocument document, Position position) {
        if (document == null || position == null) {
            return null;
        }
        Hover colorHover = super.hover(document, position);
        if (colorHover != null) {
            return colorHover;
        }
        try {
            return NtexupNavigation.hover(document, position);
        } catch (Throwable error) {
            return null;
        }
    }

    @Override
    public List<DocumentSymbol> documentSymbols(TextDocument document) {
        try {
            List<DocumentSymbol> symbols = NtexupNavigation.symbols(document);
            if (!symbols.isEmpty()) {
                return symbols;
            }
        } catch (Throwable error) {
            // fall through to TSON symbols
        }
        return super.documentSymbols(document);
    }
}
