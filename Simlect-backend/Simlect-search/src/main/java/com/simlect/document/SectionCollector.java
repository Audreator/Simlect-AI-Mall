package com.simlect.document;

import java.util.ArrayList;
import java.util.List;

/**
 * 按标题层级累积正文，输出 {@link DocumentSection}。Markdown / DOCX / PDF 解析共用。
 */
final class SectionCollector {

    private final String[] headings = new String[6];

    private final StringBuilder buffer = new StringBuilder();

    private final List<DocumentSection> sections = new ArrayList<>();

    private Integer pageFrom;

    private Integer pageTo;

    void newHeading(int level, String text) {
        flush();
        int normalized = Math.min(Math.max(level, 1), 6);
        headings[normalized - 1] = text == null ? "" : text.trim();
        for (int i = normalized; i < headings.length; i++) {
            headings[i] = null;
        }
    }

    void append(String text) {
        append(text, null);
    }

    void append(String text, Integer page) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (buffer.length() > 0) {
            buffer.append('\n');
        }
        buffer.append(text.trim());
        if (page != null) {
            if (pageFrom == null || page < pageFrom) {
                pageFrom = page;
            }
            if (pageTo == null || page > pageTo) {
                pageTo = page;
            }
        }
    }

    String currentHeadingPath() {
        StringBuilder path = new StringBuilder();
        for (String heading : headings) {
            if (heading == null || heading.isBlank()) {
                continue;
            }
            if (path.length() > 0) {
                path.append(" > ");
            }
            path.append(heading.trim());
        }
        return path.toString();
    }

    void flush() {
        String text = buffer.toString().trim();
        if (!text.isEmpty()) {
            sections.add(new DocumentSection(currentHeadingPath(), text, pageFrom, pageTo));
        }
        buffer.setLength(0);
        pageFrom = null;
        pageTo = null;
    }

    List<DocumentSection> getSections() {
        return sections;
    }
}
