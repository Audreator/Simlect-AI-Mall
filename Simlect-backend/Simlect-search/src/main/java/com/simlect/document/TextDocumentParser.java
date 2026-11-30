package com.simlect.document;

import com.simlect.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 纯文本解析：含 Markdown 标题语法时复用 Markdown 解析，否则按空行/段落聚合。
 */
@Component
public class TextDocumentParser implements DocumentParser {

    private static final Pattern MARKDOWN_HEADING = Pattern.compile("(?m)^#{1,6}\\s+\\S");

    private static final int MAX_SECTION_CHARS = 2000;

    private final MarkdownDocumentParser markdownDocumentParser;

    public TextDocumentParser(MarkdownDocumentParser markdownDocumentParser) {
        this.markdownDocumentParser = markdownDocumentParser;
    }

    @Override
    public boolean supports(String ext) {
        return ".txt".equals(ext);
    }

    @Override
    public List<DocumentSection> parse(Path file) {
        String content;
        try {
            content = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new BusinessException("读取文本文件失败", e);
        }
        return parseText(content);
    }

    public List<DocumentSection> parseText(String content) {
        String text = content == null ? "" : content.replace("\r\n", "\n").replace('\r', '\n');
        if (MARKDOWN_HEADING.matcher(text).find()) {
            return markdownDocumentParser.parseText(text);
        }
        List<DocumentSection> sections = new ArrayList<>();
        for (String block : text.split("\\n\\s*\\n")) {
            String paragraph = block.trim();
            if (paragraph.isEmpty()) {
                continue;
            }
            StringBuilder current = new StringBuilder();
            for (String line : paragraph.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (current.length() > 0) {
                    current.append('\n');
                }
                current.append(trimmed);
                if (current.length() >= MAX_SECTION_CHARS) {
                    sections.add(new DocumentSection("", current.toString(), null, null));
                    current.setLength(0);
                }
            }
            if (current.length() > 0) {
                sections.add(new DocumentSection("", current.toString(), null, null));
            }
        }
        return sections;
    }
}
