package net.thevpc.nlsp.idea;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NlspFilesTest {

    @Test
    void supportedFileNamesMatchAllPluginFormats() {
        assertTrue(NlspFiles.isSupportedFileName("sample.tson"));
        assertTrue(NlspFiles.isSupportedFileName("sample.noapi.tson"));
        assertTrue(NlspFiles.isSupportedFileName("sample.nuts"));
        assertTrue(NlspFiles.isSupportedFileName("sample.ntf"));
        assertTrue(NlspFiles.isSupportedFileName("sample.mtf"));
        assertTrue(NlspFiles.isSupportedFileName("sample.ntx"));
        assertFalse(NlspFiles.isSupportedFileName("sample.hl"));
        assertTrue(NlspFiles.isSupportedFileName("SAMPLE.NUTS"));
        assertFalse(NlspFiles.isSupportedFileName("sample.txt"));
        assertFalse(NlspFiles.isSupportedFileName("aonuts"));
        assertFalse(NlspFiles.isSupportedFileName(""));
        assertFalse(NlspFiles.isSupportedFileName(null));
    }

    @Test
    void languageIdsMatchHostPlugins() {
        assertEquals("noapi", NlspFiles.languageIdForFileName("api.noapi.tson"));
        assertEquals("tson", NlspFiles.languageIdForFileName("data.tson"));
        assertEquals("nuts", NlspFiles.languageIdForFileName("pkg.nuts"));
        assertEquals("ntf", NlspFiles.languageIdForFileName("help.ntf"));
        assertEquals("mtf", NlspFiles.languageIdForFileName("readme.mtf"));
        assertEquals("ntx", NlspFiles.languageIdForFileName("deck.ntx"));
        assertEquals("plaintext", NlspFiles.languageIdForFileName("main.hl"));
        assertEquals("plaintext", NlspFiles.languageIdForFileName("other.txt"));
        assertEquals("plaintext", NlspFiles.languageIdForFileName(null));
    }
}
