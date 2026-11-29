package com.simlect.entity.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 文档知识库 MQ 消息：解析只带 docId；向量化带 docId + chunkId。
 */
@Getter
@Setter
@NoArgsConstructor
public class RagDocumentMqDTO {

    private String docId;

    private String chunkId;

    public RagDocumentMqDTO(String docId, String chunkId) {
        this.docId = docId;
        this.chunkId = chunkId;
    }
}
