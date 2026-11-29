package com.simlect.document;

import com.simlect.exception.BusinessException;
import org.commonmark.node.BlockQuote;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.node.ThematicBreak;
import org.commonmark.parser.Parser;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Markdown 解析：commonmark 解析标题层级，普通段落/代码块按 section 输出。
 */
@Component
public class MarkdownDocumentParser implements DocumentParser {

    private final Parser parser = Parser.builder().build();

    @Override
    public boolean supports(String ext) {
        return ".md".equals(ext) || ".markdown".equals(ext);
    }

    @Override
    public List<DocumentSection> parse(Path file) {
        try {
            return parseText(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new BusinessException("读取 Markdown 文件失败", e);
        }
    }

    public List<DocumentSection> parseText(String content) {
        SectionCollector collector = new SectionCollector();
        Node document = parser.parse(content == null ? "" : content);
        walk(document, collector);
        collector.flush();
        return collector.getSections();
    }

    private void walk(Node node, SectionCollector collector) {
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Heading heading) {
                collector.newHeading(heading.getLevel(), literalText(heading));
            } else if (child instanceof Paragraph || child instanceof FencedCodeBlock
                    || child instanceof IndentedCodeBlock || child instanceof HtmlBlock) {
                collector.append(literalText(child));
            } else if (child instanceof ThematicBreak) {
                continue;
            } else {
                // 容器节点（Document / BlockQuote / List / ListItem / Emphasis 等）继续下钻
                walk(child, collector);
            }
        }
    }

    private String literalText(Node node) {
        StringBuilder builder = new StringBuilder();
        collectLiteral(node, builder);
        return builder.toString().trim();
    }

    private void collectLiteral(Node node, StringBuilder builder) {
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Text text) {
                builder.append(text.getLiteral());
            } else if (child instanceof Code code) {
                builder.append(code.getLiteral());
            } else if (child instanceof SoftLineBreak || child instanceof HardLineBreak) {
                builder.append('\n');
            } else {
                collectLiteral(child, builder);
            }
        }
        if (builder.length() > 0 && builder.charAt(builder.length() - 1) != '\n') {
            // 块级节点之间保留换行，避免段落粘连
            Node parent = node.getParent();
            if (node instanceof Paragraph || node instanceof BulletList || node instanceof OrderedList
                    || node instanceof ListItem || node instanceof BlockQuote) {
                if (parent != null && parent.getNext() != null) {
                    builder.append('\n');
                }
            }
        }
    }
}
