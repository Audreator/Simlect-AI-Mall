package com.simlect.entity.vo;

import com.simlect.entity.po.RagDocument;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量上传返回：批次号 + 本次创建的文档列表。
 */
@Getter
@Setter
public class RagDocumentUploadVO {

    private String batchId;

    private List<RagDocument> docs = new ArrayList<>();
}
