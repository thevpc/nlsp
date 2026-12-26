package net.thevpc.nlsp.nb;

import javax.swing.Action;
import javax.swing.text.TextAction;
import org.netbeans.modules.editor.NbEditorKit;
import org.netbeans.editor.ext.ExtKit;

public class TsonEditorKit extends NbEditorKit {

    @Override
    public String getContentType() {
        return NutsLocator.MIME_TSON;
    }

    @Override
    protected Action[] createActions() {
        Action toggleComment = new ExtKit.ToggleCommentAction("//");
        return TextAction.augmentList(super.createActions(), new Action[]{toggleComment});
    }
}
