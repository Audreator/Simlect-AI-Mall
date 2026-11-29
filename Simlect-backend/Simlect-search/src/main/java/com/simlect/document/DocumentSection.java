package com.simlect.document;

/**
 * 解析得到的结构段：标题路径 + 正文 + 页码范围。
 */
public record DocumentSection(String headingPath, String text, Integer pageFrom, Integer pageTo) {
}
