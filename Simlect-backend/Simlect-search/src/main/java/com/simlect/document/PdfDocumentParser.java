package com.simlect.document;

import com.simlect.exception.BusinessException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 文本型 PDF 解析：优先书签/outline，其次字号/加粗启发式，最后退化为按页输出。
 * 扫描版 PDF（无可提取文本）直接返回明确错误。
 */
@Component
public class PdfDocumentParser implements DocumentParser {

    public static final String SCANNED_PDF_ERROR = "暂不支持扫描版 PDF";

    @Override
    public boolean supports(String ext) {
        return ".pdf".equals(ext);
    }

    @Override
    public List<DocumentSection> parse(Path file) {
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            int pageCount = document.getNumberOfPages();
            LineCollector collector = new LineCollector();
            collector.setSortByPosition(true);
            collector.getText(document);
            List<PdfLine> lines = collector.getLines();
            int totalChars = lines.stream().mapToInt(line -> line.text().length()).sum();
            if (lines.isEmpty() || totalChars < Math.max(10, pageCount * 10)) {
                throw new BusinessException(SCANNED_PDF_ERROR);
            }
            List<Bookmark> bookmarks = readBookmarks(document);
            if (!bookmarks.isEmpty()) {
                return buildByBookmarks(lines, bookmarks, pageCount);
            }
            return buildByHeuristic(lines, pageCount);
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            throw new BusinessException("解析 PDF 文件失败", e);
        }
    }

    private List<DocumentSection> buildByBookmarks(List<PdfLine> lines, List<Bookmark> bookmarks, int pageCount) {
        SectionCollector collector = new SectionCollector();
        String currentPath = "";
        for (int page = 1; page <= pageCount; page++) {
            String path = pathForPage(bookmarks, page);
            if (!path.equals(currentPath)) {
                collector.newHeading(1, path);
                currentPath = path;
            }
            for (PdfLine line : lines) {
                if (line.page() == page) {
                    collector.append(line.text(), page);
                }
            }
        }
        collector.flush();
        return collector.getSections();
    }

    private String pathForPage(List<Bookmark> bookmarks, int page) {
        String path = "";
        for (Bookmark bookmark : bookmarks) {
            if (bookmark.page() <= page) {
                path = bookmark.path();
            } else {
                break;
            }
        }
        return path;
    }

    private List<DocumentSection> buildByHeuristic(List<PdfLine> lines, int pageCount) {
        float bodySize = dominantFontSize(lines);
        SectionCollector collector = new SectionCollector();
        boolean hasHeading = false;
        for (PdfLine line : lines) {
            if (isHeading(line, bodySize)) {
                hasHeading = true;
                int level = line.size() >= bodySize * 1.5f ? 1 : (line.size() >= bodySize * 1.2f ? 2 : 3);
                collector.newHeading(level, line.text());
            } else {
                collector.append(line.text(), line.page());
            }
        }
        collector.flush();
        List<DocumentSection> sections = collector.getSections();
        if (!hasHeading || sections.isEmpty()) {
            return buildByPage(lines, pageCount);
        }
        return sections;
    }

    private List<DocumentSection> buildByPage(List<PdfLine> lines, int pageCount) {
        List<DocumentSection> sections = new ArrayList<>();
        for (int page = 1; page <= pageCount; page++) {
            StringBuilder text = new StringBuilder();
            for (PdfLine line : lines) {
                if (line.page() == page) {
                    if (text.length() > 0) {
                        text.append('\n');
                    }
                    text.append(line.text());
                }
            }
            if (text.length() > 0) {
                sections.add(new DocumentSection("", text.toString(), page, page));
            }
        }
        return sections;
    }

    private boolean isHeading(PdfLine line, float bodySize) {
        if (line.size() >= bodySize * 1.15f) {
            return true;
        }
        return line.bold() && line.size() >= bodySize * 0.98f
                && line.text().length() <= 60 && !endsWithPunctuation(line.text());
    }

    private boolean endsWithPunctuation(String text) {
        if (text.isEmpty()) {
            return false;
        }
        char last = text.charAt(text.length() - 1);
        return "。.!?！？;；,，".indexOf(last) >= 0;
    }

    private float dominantFontSize(List<PdfLine> lines) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (PdfLine line : lines) {
            int key = Math.round(line.size() * 2);
            counts.merge(key, 1, Integer::sum);
        }
        int bestKey = 20;
        int bestCount = 0;
        for (Map.Entry<Integer, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > bestCount) {
                bestCount = entry.getValue();
                bestKey = entry.getKey();
            }
        }
        float size = bestKey / 2.0f;
        return size <= 0 ? 10f : size;
    }

    private List<Bookmark> readBookmarks(PDDocument document) throws IOException {
        PDDocumentOutline outline = document.getDocumentCatalog().getDocumentOutline();
        if (outline == null) {
            return List.of();
        }
        List<Bookmark> result = new ArrayList<>();
        collectOutline(document, outline, "", result);
        result.sort(Comparator.comparingInt(Bookmark::page));
        return result;
    }

    private void collectOutline(PDDocument document, PDOutlineNode node, String parentPath, List<Bookmark> result)
            throws IOException {
        for (PDOutlineItem item = node.getFirstChild(); item != null; item = item.getNextSibling()) {
            String title = item.getTitle() == null ? "" : item.getTitle().trim();
            String path = parentPath.isEmpty() ? title : parentPath + " > " + title;
            int page = resolvePage(document, item.getDestination());
            if (page > 0 && !title.isEmpty()) {
                result.add(new Bookmark(path, page));
            }
            collectOutline(document, item, path, result);
        }
    }

    private int resolvePage(PDDocument document, PDDestination destination) {
        if (!(destination instanceof PDPageDestination pageDestination)) {
            return -1;
        }
        PDPage page = pageDestination.getPage();
        if (page != null) {
            int index = document.getPages().indexOf(page);
            if (index >= 0) {
                return index + 1;
            }
        }
        int number = pageDestination.getPageNumber();
        return number >= 0 ? number + 1 : -1;
    }

    private record PdfLine(int page, String text, float size, boolean bold) {
    }

    private record Bookmark(String path, int page) {
    }

    private static final class LineCollector extends PDFTextStripper {

        private final List<PdfLine> lines = new ArrayList<>();

        LineCollector() throws IOException {
            super();
        }

        @Override
        protected void writeString(String text, List<TextPosition> textPositions) {
            String trimmed = text == null ? "" : text.trim();
            if (trimmed.isEmpty()) {
                return;
            }
            float size = 0f;
            boolean bold = false;
            for (TextPosition position : textPositions) {
                size = Math.max(size, position.getFontSizeInPt());
                PDFont font = position.getFont();
                if (font == null) {
                    continue;
                }
                PDFontDescriptor descriptor = font.getFontDescriptor();
                if (descriptor == null) {
                    continue;
                }
                String fontName = descriptor.getFontName();
                if (descriptor.isForceBold() || (fontName != null
                        && fontName.toLowerCase(Locale.ROOT).contains("bold"))) {
                    bold = true;
                }
            }
            lines.add(new PdfLine(getCurrentPageNo(), trimmed, size <= 0 ? 10f : size, bold));
        }

        List<PdfLine> getLines() {
            return lines;
        }
    }
}
