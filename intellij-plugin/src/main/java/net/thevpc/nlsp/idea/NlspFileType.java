package net.thevpc.nlsp.idea;

import javax.swing.Icon;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.fileTypes.LanguageFileType;
import com.intellij.openapi.fileTypes.PlainTextLanguage;

/**
 * Plain-text file type for NLSP languages. There is no native IntelliJ PSI
 * parser; all syntax awareness comes from the language server.
 */
public final class NlspFileType extends LanguageFileType {

    public static final NlspFileType INSTANCE = new NlspFileType();

    private NlspFileType() {
        super(PlainTextLanguage.INSTANCE);
    }

    @Override
    public String getName() {
        return "NLSP";
    }

    @Override
    public String getDescription() {
        return "NLSP text file (TSON, Nuts descriptor, NoAPI, NTF, MTF, NTexup, Hadra)";
    }

    @Override
    public String getDefaultExtension() {
        return "tson";
    }

    @Override
    public Icon getIcon() {
        return AllIcons.FileTypes.Text;
    }
}
