package net.thevpc.nlsp.host;

public record PluginSpec(String id, boolean enabled) {

    public PluginSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("plugin id is required");
        }
    }
}
