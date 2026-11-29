package com.simlect.document;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownDocumentParserTest {

    private final MarkdownDocumentParser parser = new MarkdownDocumentParser();

    @Test
    void supportsOnlyMarkdown() {
        assertTrue(parser.supports(".md"));
        assertTrue(parser.supports(".markdown"));
        assertTrue(!parser.supports(".txt"));
    }

    @Test
    void parseBuildsHeadingPath() {
        List<DocumentSection> sections = parser.parseText("""
                # 标题一

                第一段内容。

                ## 子标题

                第二段内容。
                """);

        assertEquals(2, sections.size());
        assertEquals("标题一", sections.get(0).headingPath());
        assertEquals("第一段内容。", sections.get(0).text());
        assertEquals("标题一 > 子标题", sections.get(1).headingPath());
        assertEquals("第二段内容。", sections.get(1).text());
    }

    @Test
    void parseFileReadsUtf8(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("doc.md");
        Files.writeString(file, "# 指南\n\n正文", StandardCharsets.UTF_8);

        List<DocumentSection> sections = parser.parse(file);

        assertEquals(1, sections.size());
        assertEquals("指南", sections.get(0).headingPath());
    }

    @Test
    void parseListKeepsItems() {
        List<DocumentSection> sections = parser.parseText("""
                # 清单

                - 第一项
                - 第二项
                """);

        assertEquals(1, sections.size());
        assertTrue(sections.get(0).text().contains("第一项"));
        assertTrue(sections.get(0).text().contains("第二项"));
    }
}
