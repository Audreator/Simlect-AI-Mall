package com.simlect.document;

import java.nio.file.Path;
import java.util.List;

/**
 * 文档解析器：按扩展名选择实现，输出结构段。
 */
public interface DocumentParser {

    /**
     * @param ext 小写扩展名，含点，如 ".pdf"
     */
    boolean supports(String ext);

    List<DocumentSection> parse(Path file);
}
