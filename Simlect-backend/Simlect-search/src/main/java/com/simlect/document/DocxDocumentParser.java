package com.simlect.document;

import com.simlect.exception.BusinessException;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DOCX 解析：Apache POI XWPF，按 Heading 1-6 样式构建标题路径，普通段落与表格按可读文本输出。
 */
@Component
public class DocxDocumentParser implements DocumentParser {

    private static final Pattern HEADING_DIGIT = Pattern.compile("(\\d)");

    @Override
    public boolean supports(String ext) {
        return ".docx".equals(ext);
    }

    @Override
    public List<DocumentSection> parse(Path file) {
        try (InputStream input = Files.newInputStream(file);
             XWPFDocument document = new XWPFDocument(input)) {
            SectionCollector collector = new SectionCollector();
            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    appendParagraph(paragraph, collector);
                } else if (element instanceof XWPFTable table) {
                    collector.append(tableText(table));
                }
            }
            collector.flush();
            return collector.getSections();
        } catch (IOException e) {
            throw new BusinessException("解析 DOCX 文件失败", e);
        }
    }

    private void appendParagraph(XWPFParagraph paragraph, SectionCollector collector) {
        String text = paragraph.getText();
        int level = headingLevel(paragraph);
        if (level > 0) {
            collector.newHeading(level, text);
            return;
        }
        collector.append(text);
    }

    private int headingLevel(XWPFParagraph paragraph) {
        String style = paragraph.getStyle();
        if (style == null || style.isBlank()) {
            style = paragraph.getStyleID();
        }
        if (style == null || style.isBlank()) {
            return 0;
        }
        String normalized = style.toLowerCase(Locale.ROOT).replace(" ", "");
        if (normalized.startsWith("heading") || normalized.startsWith("标题")) {
            Matcher matcher = HEADING_DIGIT.matcher(normalized);
            if (matcher.find()) {
                return Math.min(Integer.parseInt(matcher.group(1)), 6);
            }
        }
        if (normalized.length() == 1 && Character.isDigit(normalized.charAt(0))) {
            int level = normalized.charAt(0) - '0';
            return level >= 1 && level <= 6 ? level : 0;
        }
        return 0;
    }

    private String tableText(XWPFTable table) {
        StringBuilder builder = new StringBuilder();
        for (XWPFTableRow row : table.getRows()) {
            StringBuilder line = new StringBuilder();
            for (XWPFTableCell cell : row.getTableCells()) {
                String cellText = cell.getText();
                if (cellText == null || cellText.isBlank()) {
                    continue;
                }
                if (line.length() > 0) {
                    line.append(" | ");
                }
                line.append(cellText.trim().replace('\n', ' '));
            }
            if (line.length() > 0) {
                if (builder.length() > 0) {
                    builder.append('\n');
                }
                builder.append(line);
            }
        }
        return builder.toString();
    }
}
