package com.simlect.entity.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.util.Date;

/**
 * RAG 知识库文档分片。
 */
@Getter
@Setter
public class RagDocumentChunk implements Serializable {

    private static final long serialVersionUID = 1L;

    private String chunkId;

    private String docId;

    private Integer chunkIndex;

    private String headingPath;

    private String content;

    private Integer tokenCount;

    private Integer pageFrom;

    private Integer pageTo;

    /**
     * 0 待向量化、1 向量化中、2 完成、3 失败
     */
    private Integer vectorStatus;

    private String errorMessage;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updateTime;
}
