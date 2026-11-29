package com.simlect.document;

import com.simlect.exception.BusinessException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfDocumentParserTest {

    private final PdfDocumentParser parser = new PdfDocumentParser();

    @Test
    void supportsOnlyPdf() {
        assertTrue(parser.supports(".pdf"));
        assertTrue(!parser.supports(".docx"));
    }

    @Test
    void parseTextPdfByPage(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("text.pdf");
        try (PDDocument document = new PDDocument();
             OutputStream output = Files.newOutputStream(file)) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 700);
                stream.showText("This is a searchable knowledge base document.");
                stream.endText();
            }
            document.save(output);
        }

        List<DocumentSection> sections = parser.parse(file);

        assertEquals(1, sections.size());
        assertEquals(1, sections.get(0).pageFrom());
        assertEquals(1, sections.get(0).pageTo());
        assertTrue(sections.get(0).text().contains("searchable knowledge base"));
    }

    @Test
    void parseScannedPdfThrows(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("scanned.pdf");
        try (PDDocument document = new PDDocument();
             OutputStream output = Files.newOutputStream(file)) {
            document.addPage(new PDPage());
            document.save(output);
        }

        BusinessException error = assertThrows(BusinessException.class, () -> parser.parse(file));
        assertTrue(error.getMessage().contains("扫描版 PDF"));
    }
}
