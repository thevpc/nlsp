package net.thevpc.nlsp.api;

import java.util.List;

public interface DefinitionSupport {
    List<Location> definition(TextDocument document, Position position);
}
