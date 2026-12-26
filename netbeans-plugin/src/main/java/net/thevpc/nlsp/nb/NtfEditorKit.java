package net.thevpc.nlsp.nb;

import org.netbeans.modules.editor.NbEditorKit;

public class NtfEditorKit extends NbEditorKit {

    @Override
    public String getContentType() {
        return NutsLocator.MIME_NTF;
    }
}
