package net.thevpc.nlsp.nb;

import org.netbeans.modules.editor.NbEditorKit;

public class NtxEditorKit extends NbEditorKit {

    @Override
    public String getContentType() {
        return NutsLocator.MIME_NTX;
    }
}
