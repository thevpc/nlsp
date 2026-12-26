package net.thevpc.nlsp.idea;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginDescriptorTest {

    @Test
    void pluginDescriptorRegistersLspProviderAndFileType() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/META-INF/plugin.xml")) {
            assertNotNull(in, "META-INF/plugin.xml missing");
            String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(xml.contains("<id>net.thevpc.nlsp.idea</id>"), xml);
            assertTrue(xml.contains("<depends>com.intellij.modules.platform</depends>"), xml);
            assertTrue(xml.contains("<depends>com.intellij.modules.lsp</depends>"), xml);
            assertTrue(xml.contains("platform.lsp.serverSupportProvider"), xml);
            assertTrue(xml.contains("net.thevpc.nlsp.idea.NlspLspServerSupportProvider"), xml);
            assertTrue(xml.contains("net.thevpc.nlsp.idea.NlspFileType"), xml);
            assertTrue(xml.contains("extensions=\"tson;nuts;ntf;mtf;ntx;hl\""), xml);
        }
    }

    @Test
    void semanticTokensSupportMapsTsonAndHadraCategories() {
        NlspSemanticTokensSupport support = new NlspSemanticTokensSupport();
        assertTrue(support.getTokenTypes().contains("boolean"));
        assertTrue(support.getTokenTypes().contains("separator"));
        assertTrue(support.getTokenTypes().contains("property"));
        assertTrue(support.getTokenTypes().contains("struct"));
    }

    @Test
    void pluginClassesArePresent() {
        assertNotNull(getClass().getResource("/net/thevpc/nlsp/idea/NlspLspServerSupportProvider.class"));
        assertNotNull(getClass().getResource("/net/thevpc/nlsp/idea/NlspLspServerDescriptor.class"));
        assertNotNull(getClass().getResource("/net/thevpc/nlsp/idea/NlspFileType.class"));
    }
}
