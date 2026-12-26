package net.thevpc.nlsp.tson;

import java.util.List;

/**
 * NTexup ({@code *.ntx}) support. NTexup documents are TSON documents whose
 * node names are page/slide elements and whose properties carry colors,
 * typography and geometry, so TSON parsing, diagnostics and semantic
 * highlighting are reused with standalone hex color hints enabled.
 */
public class NtexupFormatSupport extends TsonFormatSupport {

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
}
