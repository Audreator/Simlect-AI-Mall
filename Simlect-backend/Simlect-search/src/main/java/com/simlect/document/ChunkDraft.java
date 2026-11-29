package com.simlect.document;

/**
 * 最终写入 rag_document_chunk 的分片草稿。
 *
 * @param headingPath 标题路径
 * @param content     已带标题路径前缀的分片内容
 * @param tokenCount  分片内容 token 数
 * @param pageFrom    起始页（可空）
 * @param pageTo      结束页（可空）
 */
public record ChunkDraft(String headingPath, String content, int tokenCount, Integer pageFrom, Integer pageTo) {
}
