package net.thevpc.nlsp.host;

import net.thevpc.nlsp.api.FormatSupport;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Child-first plugin classloader. The shared NLSP API and the JDK/LSP4J types
 * are always delegated to the host so that plugin interfaces keep one identity.
 */
final class PluginClassLoader extends URLClassLoader {

    private static final String API_PACKAGE = "net.thevpc.nlsp.api.";

    private static final String[] PARENT_FIRST_PREFIXES = {
            "java.", "javax.", "jdk.", "sun.", "com.sun.", "org.w3c.", "org.xml.",
            "net.thevpc.nuts.", "org.eclipse.lsp4j.", "com.google.gson."
    };

    /**
     * When the host is launched through Nuts, host classes and their API
     * dependencies may be loaded by different Nuts leaf/composite loaders.
     * The loader that defined the API itself is the authoritative one for
     * every shared plugin API type.
     */
    private static final ClassLoader API_LOADER = FormatSupport.class.getClassLoader();

    private final String pluginId;

    PluginClassLoader(String pluginId, URL[] urls, ClassLoader parent) {
        super(urls, parent);
        this.pluginId = pluginId;
    }

    String pluginId() {
        return pluginId;
    }

    private static boolean isParentFirst(String name) {
        for (String prefix : PARENT_FIRST_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (name.startsWith(API_PACKAGE)) {
            ClassLoader apiLoader = API_LOADER != null ? API_LOADER : getParent();
            Class<?> loaded = apiLoader.loadClass(name);
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
        if (isParentFirst(name)) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                try {
                    loaded = findClass(name);
                } catch (ClassNotFoundException ignored) {
                    // fall back to the parent loader
                }
            }
            if (loaded == null) {
                try {
                    loaded = getParent().loadClass(name);
                } catch (ClassNotFoundException notFound) {
                    if (API_LOADER != null && API_LOADER != getParent()) {
                        loaded = API_LOADER.loadClass(name);
                    } else {
                        throw notFound;
                    }
                }
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        if (name != null && name.startsWith("META-INF/services/")) {
            List<URL> own = Collections.list(findResources(name));
            if (!own.isEmpty()) {
                return Collections.enumeration(own);
            }
            ClassLoader parent = getParent();
            return parent == null ? Collections.emptyEnumeration() : parent.getResources(name);
        }
        return super.getResources(name);
    }
}
