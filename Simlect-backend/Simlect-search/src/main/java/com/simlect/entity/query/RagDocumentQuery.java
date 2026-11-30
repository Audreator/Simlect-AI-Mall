package com.simlect.entity.query;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RagDocumentQuery extends BaseParam {

    private String docId;

    private String batchId;

    private String checksum;

    private Integer status;

    private String fileNameFuzzy;
}
