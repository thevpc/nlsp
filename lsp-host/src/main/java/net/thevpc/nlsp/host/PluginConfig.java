package net.thevpc.nlsp.host;

import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.elem.NObjectElement;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Plugin list loaded from a TSON file. Built-in defaults carry pinned versions
 * and can be disabled with {@code builtinDefaults: false}.
 */
public final class PluginConfig {

    public static final String DEFAULT_RELATIVE_PATH = ".config/nlsp/plugins.tson";

    public static final List<PluginSpec> BUILTIN_DEFAULTS = List.of(
            new PluginSpec("net.thevpc.nlsp:lsp-tson#1.0.0.0", true),
            new PluginSpec("net.thevpc.nlsp:lsp-noapi#1.0.0.0", true),
            new PluginSpec("net.thevpc.nlsp:lsp-hadra#1.0.0.0", true)
    );

    private final List<PluginSpec> plugins;

    private PluginConfig(List<PluginSpec> plugins) {
        this.plugins = Collections.unmodifiableList(new ArrayList<>(plugins));
    }

    public List<PluginSpec> plugins() {
        return plugins;
    }

    public static PluginConfig defaults() {
        return new PluginConfig(BUILTIN_DEFAULTS);
    }

    public static PluginConfig load(Path path) throws IOException {
        if (path == null || !Files.isRegularFile(path)) {
            return defaults();
        }
        String text = Files.readString(path, StandardCharsets.UTF_8);
        return parse(text);
    }

    public static PluginConfig parse(String tson) {
        NElement root = NElementReader.ofTson().read(tson == null ? "" : tson);
        boolean includeBuiltins = true;
        List<PluginSpec> explicit = new ArrayList<>();
        if (root != null) {
            if (root.isArray()) {
                for (NElement item : root.asArray().get()) {
                    addEntry(explicit, item);
                }
            } else if (root.isString()) {
                addEntry(explicit, root);
            } else if (root.isObject() || root.isFragment()) {
                NObjectElement obj = root.isObject() ? root.asObject().get() : root.toObject().orNull();
                if (obj != null) {
                    Boolean builtin = obj.getBooleanValue("builtinDefaults").orNull();
                    if (builtin == null) {
                        builtin = obj.getBooleanValue("useBuiltinDefaults").orNull();
                    }
                    if (builtin != null) {
                        includeBuiltins = builtin;
                    }
                    NElement pluginsElement = obj.get("plugins").orNull();
                    if (pluginsElement != null && pluginsElement.isArray()) {
                        for (NElement item : pluginsElement.asArray().get()) {
                            addEntry(explicit, item);
                        }
                    }
                }
            }
        }
        LinkedHashMap<String, PluginSpec> merged = new LinkedHashMap<>();
        if (includeBuiltins) {
            for (PluginSpec spec : BUILTIN_DEFAULTS) {
                merged.put(spec.id(), spec);
            }
        }
        for (PluginSpec spec : explicit) {
            merged.put(spec.id(), spec);
        }
        return new PluginConfig(new ArrayList<>(merged.values()));
    }

    private static void addEntry(List<PluginSpec> out, NElement element) {
        if (element == null) {
            return;
        }
        if (element.isString()) {
            String id = element.asStringValue().orNull();
            if (id != null && !id.isBlank()) {
                out.add(new PluginSpec(id.trim(), true));
            }
            return;
        }
        if (element.isObject()) {
            NObjectElement obj = element.asObject().get();
            String id = obj.getStringValue("id").orNull();
            if (id == null) {
                id = obj.getStringValue("artifact").orNull();
            }
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("plugin entry is missing id");
            }
            Boolean enabled = obj.getBooleanValue("enabled").orNull();
            out.add(new PluginSpec(id.trim(), enabled == null || enabled));
        }
    }
}
