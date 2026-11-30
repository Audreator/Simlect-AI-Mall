package com.simlect.entity.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.util.Date;

/**
 * RAG 文档导入批次。
 */
@Getter
@Setter
public class RagImportBatch implements Serializable {

    private static final long serialVersionUID = 1L;

    private String batchId;

    private Integer totalFiles;

    private Integer successFiles;

    private Integer failedFiles;

    /**
     * 0 处理中、1 完成、2 部分失败、3 失败
     */
    private Integer status;

    private String createdBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updateTime;
}
