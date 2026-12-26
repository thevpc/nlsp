package net.thevpc.nlsp.nb;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.modules.lsp.client.spi.LanguageServerProvider;
import org.netbeans.modules.lsp.client.spi.MultiMimeLanguageServerProvider;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;

public class TsonLanguageServerProvider implements MultiMimeLanguageServerProvider {

    private static final Logger LOG = Logger.getLogger(TsonLanguageServerProvider.class.getName());
    private static final Set<String> REPORTED_PROBLEMS = ConcurrentHashMap.newKeySet();

    @Override
    public Set<String> getMimeTypes() {
        return Set.of(NutsLocator.MIME_TSON, NutsLocator.MIME_NTF, NutsLocator.MIME_MTF, NutsLocator.MIME_NTX);
    }

    @Override
    public LanguageServerDescription startServer(Lookup lookup) {
        String nuts = NutsLocator.findNutsExecutable();
        if (nuts == null) {
            String message = "NLSP language server cannot start.\n\n" + NutsLocator.installHelp();
            reportProblem("missing-nuts", message, null);
            return null;
        }
        List<String> command = NutsLocator.buildCommand(nuts);
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectError(ProcessBuilder.Redirect.INHERIT);
            Process process = builder.start();
            return LanguageServerDescription.create(
                    process.getInputStream(),
                    process.getOutputStream(),
                    process
            );
        } catch (IOException ex) {
            String message = "Unable to start the NLSP language server with " + nuts + ".\n"
                    + ex.getMessage() + "\n\n" + NutsLocator.installHelp();
            reportProblem("start-failed:" + nuts + ":" + ex.getMessage(), message, ex);
            return null;
        }
    }

    private static void reportProblem(String key, String message, Throwable error) {
        if (!REPORTED_PROBLEMS.add(key)) {
            return;
        }
        if (error == null) {
            LOG.log(Level.WARNING, message);
        } else {
            LOG.log(Level.WARNING, message, error);
        }
        notifyProblem(message);
    }

    private static void notifyProblem(String message) {
        try {
            DialogDisplayer.getDefault().notifyLater(
                    new NotifyDescriptor.Message(message, NotifyDescriptor.ERROR_MESSAGE));
        } catch (Throwable ex) {
            LOG.log(Level.FINE, "Unable to display NLSP notification", ex);
        }
    }
}
