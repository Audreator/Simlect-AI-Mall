package com.simlect.entity.query;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RagImportBatchQuery extends BaseParam {

    private String batchId;

    private Integer status;
}
