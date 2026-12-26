package net.thevpc.nlsp.idea;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.platform.lsp.api.LspServerSupportProvider;

/**
 * Starts one NLSP language server per IntelliJ project when a supported file is
 * opened.
 */
public final class NlspLspServerSupportProvider implements LspServerSupportProvider {

    @Override
    public void fileOpened(Project project, VirtualFile file, LspServerStarter serverStarter) {
        if (project == null || file == null || serverStarter == null) {
            return;
        }
        if (file.isDirectory() || !NlspFiles.isSupportedFileName(file.getName())) {
            return;
        }
        VirtualFile root = ProjectUtil.guessProjectDir(project);
        if (root == null) {
            root = file.getParent();
        }
        serverStarter.ensureServerStarted(new NlspLspServerDescriptor(project, root));
    }
}
