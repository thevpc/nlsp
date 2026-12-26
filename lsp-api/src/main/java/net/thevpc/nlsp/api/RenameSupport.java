package net.thevpc.nlsp.api;

public interface RenameSupport {
    WorkspaceEdit rename(TextDocument document, Position position, String newName);
}
