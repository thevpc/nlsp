package net.thevpc.nlsp.nb;

import org.netbeans.modules.editor.NbEditorKit;

public class MtfEditorKit extends NbEditorKit {

    @Override
    public String getContentType() {
        return NutsLocator.MIME_MTF;
    }
}
