package com.simlect.entity.query;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RagDocumentChunkQuery extends BaseParam {

    private String docId;

    private Integer vectorStatus;
}
