package com.simlect.entity.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.util.Date;

/**
 * RAG 知识库文档。
 */
@Getter
@Setter
public class RagDocument implements Serializable {

    private static final long serialVersionUID = 1L;

    private String docId;

    private String batchId;

    private String title;

    private String fileName;

    private String filePath;

    private String fileType;

    private Long fileSize;

    private Integer pageCount;

    private String checksum;

    /**
     * 0 待解析、1 解析中、2 已分片、3 向量化中、4 完成、5 失败
     */
    private Integer status;

    private Integer chunkCount;

    private String errorMessage;

    private String createdBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updateTime;
}
