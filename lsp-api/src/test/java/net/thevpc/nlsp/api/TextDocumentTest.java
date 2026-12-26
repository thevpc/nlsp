package net.thevpc.nlsp.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextDocumentTest {

    @Test
    void lineAndOffsetConversions() {
        TextDocument doc = new TextDocument("file:///a.tson", "tson", 1, "abc\ndef\r\nghi");
        assertEquals(3, doc.lineCount());
        assertEquals("abc", doc.lineText(0));
        assertEquals("def", doc.lineText(1));
        assertEquals("ghi", doc.lineText(2));

        assertEquals(Position.of(0, 2), doc.positionAt(2));
        assertEquals(Position.of(1, 0), doc.positionAt(4));
        assertEquals(Position.of(2, 0), doc.positionAt(9));

        assertEquals(0, doc.offsetAt(Position.of(0, 0)));
        assertEquals(4, doc.offsetAt(Position.of(1, 0)));
        assertEquals(6, doc.offsetAt(Position.of(1, 2)));
        assertEquals(9, doc.offsetAt(Position.of(2, 0)));

        Range range = doc.range(4, 7);
        assertEquals(Range.of(1, 0, 1, 3), range);
    }
}
