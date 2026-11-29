package com.simlect.document;

import com.simlect.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * 根据扩展名选择解析器。
 */
@Component
public class DocumentParserRegistry {

    private final List<DocumentParser> parsers;

    public DocumentParserRegistry(List<DocumentParser> parsers) {
        this.parsers = parsers;
    }

    public DocumentParser getParser(String ext) {
        String normalized = normalize(ext);
        for (DocumentParser parser : parsers) {
            if (parser.supports(normalized)) {
                return parser;
            }
        }
        throw new BusinessException("不支持的文件类型: " + ext);
    }

    public static String normalize(String ext) {
        if (ext == null || ext.isBlank()) {
            return "";
        }
        String lower = ext.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith(".") ? lower : "." + lower;
    }
}
