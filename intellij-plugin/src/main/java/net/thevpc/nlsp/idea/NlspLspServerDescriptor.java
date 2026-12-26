package net.thevpc.nlsp.idea;

import java.util.List;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.platform.lsp.api.LspServerDescriptor;
import com.intellij.platform.lsp.api.customization.LspDocumentColorSupport;
import com.intellij.platform.lsp.api.customization.LspSemanticTokensSupport;

/**
 * IntelliJ built-in LSP descriptor that launches the NLSP host over stdio.
 */
public class NlspLspServerDescriptor extends LspServerDescriptor {

    public static final String PRESENTABLE_NAME = "NLSP";
    private final LspSemanticTokensSupport semanticTokensSupport = new NlspSemanticTokensSupport();
    private final LspDocumentColorSupport documentColorSupport = new LspDocumentColorSupport();

    public NlspLspServerDescriptor(Project project, VirtualFile root) {
        super(project, PRESENTABLE_NAME, root == null ? new VirtualFile[0] : new VirtualFile[]{root});
    }

    @Override
    public boolean isSupportedFile(VirtualFile file) {
        return file != null && !file.isDirectory()
                && NlspFiles.isSupportedFileName(file.getName());
    }

    @Override
    public LspSemanticTokensSupport getLspSemanticTokensSupport() {
        return semanticTokensSupport;
    }

    @Override
    public LspDocumentColorSupport getLspDocumentColorSupport() {
        return documentColorSupport;
    }

    @Override
    public String getLanguageId(VirtualFile file) {
        return NlspFiles.languageIdForFileName(file == null ? null : file.getName());
    }

    @Override
    public GeneralCommandLine createCommandLine() throws ExecutionException {
        String nuts = NutsLocator.findNutsExecutable();
        if (nuts == null) {
            throw new ExecutionException(NutsLocator.installHelp());
        }
        List<String> command = NutsLocator.buildCommand(nuts);
        GeneralCommandLine commandLine = new GeneralCommandLine(command);
        String basePath = getProject().getBasePath();
        if (basePath != null && !basePath.isBlank()) {
            commandLine.withWorkDirectory(basePath);
        }
        return commandLine;
    }
}
