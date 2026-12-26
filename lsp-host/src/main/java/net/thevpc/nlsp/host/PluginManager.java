package net.thevpc.nlsp.host;

import net.thevpc.nlsp.api.FormatSupport;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.artifact.NDefinition;
import net.thevpc.nuts.artifact.NDependencies;
import net.thevpc.nuts.artifact.NDependency;
import net.thevpc.nuts.artifact.NDependencyFilter;
import net.thevpc.nuts.artifact.NId;
import net.thevpc.nuts.command.NSearch;
import net.thevpc.nuts.io.NPath;

import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.regex.Pattern;

/**
 * Resolves plugin artifacts through Nuts, creates an isolated classloader per
 * plugin and discovers {@link FormatSupport} providers with ServiceLoader.
 */
public final class PluginManager {

    private static final class LoadedSupport {
        final String pluginId;
        final FormatSupport support;
        final PluginClassLoader classLoader;

        LoadedSupport(String pluginId, FormatSupport support, PluginClassLoader classLoader) {
            this.pluginId = pluginId;
            this.support = support;
            this.classLoader = classLoader;
        }
    }

    private final List<LoadedSupport> loaded = new ArrayList<>();
    private final List<String> failedPlugins = new ArrayList<>();

    public synchronized void load(PluginConfig config) {
        for (PluginSpec spec : config.plugins()) {
            if (!spec.enabled()) {
                NLspLog.info("plugin disabled by config: " + spec.id());
                continue;
            }
            try {
                loadPlugin(spec.id());
            } catch (Throwable error) {
                failedPlugins.add(spec.id());
                NLspLog.error("failed to load plugin " + spec.id() + "; disabled", error);
            }
        }
    }

    private void loadPlugin(String pluginId) throws Exception {
        List<URL> urls = resolvePluginUrls(pluginId);
        PluginClassLoader loader = new PluginClassLoader(pluginId, urls.toArray(new URL[0]),
                PluginManager.class.getClassLoader());
        List<FormatSupport> discovered = new ArrayList<>();
        ServiceLoader<FormatSupport> serviceLoader = ServiceLoader.load(FormatSupport.class, loader);
        for (FormatSupport support : serviceLoader) {
            discovered.add(support);
        }
        if (discovered.isEmpty()) {
            throw new IllegalStateException("no " + FormatSupport.class.getName() + " service found");
        }
        synchronized (this) {
            for (FormatSupport support : discovered) {
                loaded.add(new LoadedSupport(pluginId, support, loader));
            }
        }
        NLspLog.info("loaded plugin " + pluginId + " (" + discovered.size() + " format support(s))");
    }

    private List<URL> resolvePluginUrls(String pluginId) {
        NId id = NId.get(pluginId).get();
        List<NDefinition> definitions = NSearch.of()
                .addId(id)
                .latest(false)
                .dependencyFilter(NDependencyFilter.ofRunnable())
                .getResultDefinitions()
                .toList();
        if (definitions.isEmpty()) {
            throw new IllegalArgumentException("plugin artifact not found: " + pluginId);
        }
        NDefinition main = definitions.get(0);
        LinkedHashMap<String, URL> urls = new LinkedHashMap<>();
        addDefinition(urls, main);
        NDependencies dependencies = main.dependencies().orNull();
        if (dependencies != null) {
            for (NDependency dependency : dependencies.transitiveWithSource().toList()) {
                NId depId = dependency.toId();
                if (depId == null) {
                    continue;
                }
                if (sameArtifact(main.id(), depId)) {
                    continue;
                }
                String key = depId.longName();
                if (urls.containsKey(key)) {
                    continue;
                }
                try {
                    NDefinition depDef = NSearch.of()
                            .addId(depId)
                            .latest(false)
                            .dependencyFilter(NDependencyFilter.ofRunnable())
                            .getResultDefinitions()
                            .findFirst()
                            .orNull();
                    if (depDef != null) {
                        addDefinition(urls, depDef);
                    } else {
                        NLspLog.warn("dependency not found for " + pluginId + ": " + depId);
                    }
                } catch (Throwable error) {
                    NLspLog.warn("unable to resolve dependency " + depId + " for plugin " + pluginId + ": " + error);
                }
            }
        }
        if (urls.isEmpty()) {
            throw new IllegalStateException("plugin artifact has no content: " + pluginId);
        }
        return new ArrayList<>(urls.values());
    }

    private static boolean sameArtifact(NId a, NId b) {
        return a != null && b != null && a.groupId().equals(b.groupId()) && a.artifactId().equals(b.artifactId());
    }

    private static void addDefinition(Map<String, URL> urls, NDefinition definition) {
        NPath content = definition.content().orNull();
        if (content == null) {
            return;
        }
        URL url = content.toURL().orNull();
        if (url != null) {
            urls.putIfAbsent(definition.id().longName(), url);
        }
    }

    public synchronized List<FormatSupport> activeSupports() {
        List<FormatSupport> result = new ArrayList<>(loaded.size());
        for (LoadedSupport item : loaded) {
            result.add(item.support);
        }
        return Collections.unmodifiableList(result);
    }

    public synchronized List<FormatSupport> supportsFor(TextDocument document) {
        List<FormatSupport> result = new ArrayList<>();
        for (LoadedSupport item : loaded) {
            if (matches(item.support, document)) {
                result.add(item.support);
            }
        }
        return result;
    }

    public synchronized boolean has(Class<?> capability) {
        for (LoadedSupport item : loaded) {
            if (capability.isInstance(item.support)) {
                return true;
            }
        }
        return false;
    }

    public synchronized void disable(FormatSupport support, Throwable error) {
        String pluginId = support == null ? "?" : support.getClass().getName();
        for (int i = 0; i < loaded.size(); i++) {
            if (loaded.get(i).support == support) {
                pluginId = loaded.get(i).pluginId;
                loaded.remove(i);
                break;
            }
        }
        NLspLog.error("plugin " + pluginId + " failed and was disabled", error);
    }

    public synchronized List<String> loadedPluginIds() {
        List<String> ids = new ArrayList<>();
        for (LoadedSupport item : loaded) {
            if (!ids.contains(item.pluginId)) {
                ids.add(item.pluginId);
            }
        }
        return ids;
    }

    public synchronized List<String> failedPlugins() {
        return Collections.unmodifiableList(new ArrayList<>(failedPlugins));
    }

    public static boolean matches(FormatSupport support, TextDocument document) {
        List<String> languageIds = support.languageIds();
        if (languageIds != null && languageIds.contains(document.languageId())) {
            return true;
        }
        String fileName = fileName(document.uri());
        List<String> patterns = support.filePatterns();
        if (patterns != null) {
            for (String pattern : patterns) {
                if (pattern != null && globMatches(pattern, fileName)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String fileName(String uri) {
        if (uri == null) {
            return "";
        }
        try {
            URI parsed = URI.create(uri);
            String path = parsed.getPath();
            if (path != null) {
                int slash = path.lastIndexOf('/');
                return slash >= 0 ? path.substring(slash + 1) : path;
            }
        } catch (IllegalArgumentException ignored) {
            // not a URI; use the raw string
        }
        int slash = uri.lastIndexOf('/');
        return slash >= 0 ? uri.substring(slash + 1) : uri;
    }

    private static boolean globMatches(String glob, String value) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            switch (c) {
                case '*':
                    regex.append(".*");
                    break;
                case '?':
                    regex.append('.');
                    break;
                case '.':
                case '(':
                case ')':
                case '+':
                case '|':
                case '^':
                case '$':
                case '\\':
                case '{':
                case '}':
                case '[':
                case ']':
                    regex.append('\\').append(c);
                    break;
                default:
                    regex.append(c);
            }
        }
        regex.append('$');
        return Pattern.matches(regex.toString(), value);
    }
}
