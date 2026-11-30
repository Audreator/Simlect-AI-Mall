package com.simlect.document;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextDocumentParserTest {

    private final TextDocumentParser parser = new TextDocumentParser(new MarkdownDocumentParser());

    @Test
    void supportsOnlyTxt() {
        assertTrue(parser.supports(".txt"));
        assertFalse(parser.supports(".md"));
    }

    @Test
    void parsePlainTextGroupsParagraphs() {
        List<DocumentSection> sections = parser.parseText("第一段第一行\n第一段第二行\n\n第二段\n");

        assertEquals(2, sections.size());
        assertEquals("第一段第一行\n第一段第二行", sections.get(0).text());
        assertEquals("第二段", sections.get(1).text());
        assertEquals("", sections.get(0).headingPath());
    }

    @Test
    void parseMarkdownStyleTextDelegates() {
        List<DocumentSection> sections = parser.parseText("# 标题\n\n正文内容\n");

        assertEquals(1, sections.size());
        assertEquals("标题", sections.get(0).headingPath());
    }

    @Test
    void parseFile(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("a.txt");
        java.nio.file.Files.writeString(file, "纯文本段落");

        List<DocumentSection> sections = parser.parse(file);

        assertEquals(1, sections.size());
        assertEquals("纯文本段落", sections.get(0).text());
    }
}
