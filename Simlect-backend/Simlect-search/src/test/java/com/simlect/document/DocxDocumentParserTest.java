package com.simlect.document;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocxDocumentParserTest {

    private final DocxDocumentParser parser = new DocxDocumentParser();

    @Test
    void supportsOnlyDocx() {
        assertTrue(parser.supports(".docx"));
        assertTrue(!parser.supports(".doc"));
    }

    @Test
    void parseHeadingParagraphAndTable(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("doc.docx");
        try (XWPFDocument document = new XWPFDocument();
             OutputStream output = Files.newOutputStream(file)) {
            XWPFParagraph heading = document.createParagraph();
            heading.setStyle("Heading1");
            heading.createRun().setText("第一章");
            document.createParagraph().createRun().setText("正文第一段。");
            XWPFTable table = document.createTable(1, 2);
            table.getRow(0).getCell(0).setText("列A");
            table.getRow(0).getCell(1).setText("列B");
            document.write(output);
        }

        List<DocumentSection> sections = parser.parse(file);

        assertEquals(1, sections.size());
        assertEquals("第一章", sections.get(0).headingPath());
        assertTrue(sections.get(0).text().contains("正文第一段。"));
        assertTrue(sections.get(0).text().contains("列A | 列B"));
    }

    @Test
    void parseNestedHeadings(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("nested.docx");
        try (XWPFDocument document = new XWPFDocument();
             OutputStream output = Files.newOutputStream(file)) {
            XWPFParagraph first = document.createParagraph();
            first.setStyle("Heading1");
            first.createRun().setText("总览");
            XWPFParagraph second = document.createParagraph();
            second.setStyle("Heading2");
            second.createRun().setText("细则");
            document.createParagraph().createRun().setText("细则正文。");
            document.write(output);
        }

        List<DocumentSection> sections = parser.parse(file);

        assertEquals(1, sections.size());
        assertEquals("总览 > 细则", sections.get(0).headingPath());
    }
}
