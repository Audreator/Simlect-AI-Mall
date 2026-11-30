package com.simlect.mappers;

import com.simlect.entity.po.RagImportBatch;
import com.simlect.entity.query.RagImportBatchQuery;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface RagImportBatchMapper {

    Integer insert(@Param("bean") RagImportBatch bean);

    RagImportBatch selectByBatchId(@Param("batchId") String batchId);

    List<RagImportBatch> selectList(@Param("query") RagImportBatchQuery query);

    Integer selectCount(@Param("query") RagImportBatchQuery query);

    Integer updateProgress(@Param("batchId") String batchId,
                           @Param("status") Integer status,
                           @Param("successFiles") Integer successFiles,
                           @Param("failedFiles") Integer failedFiles,
                           @Param("updateTime") Date updateTime);
}
