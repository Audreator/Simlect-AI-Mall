package com.simlect.mappers;

import com.simlect.entity.po.RagDocument;
import com.simlect.entity.query.RagDocumentQuery;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface RagDocumentMapper {

    Integer insert(@Param("bean") RagDocument bean);

    RagDocument selectByDocId(@Param("docId") String docId);

    RagDocument selectByChecksum(@Param("checksum") String checksum);

    List<RagDocument> selectList(@Param("query") RagDocumentQuery query);

    Integer selectCount(@Param("query") RagDocumentQuery query);

    Integer updateStatus(@Param("docId") String docId,
                         @Param("status") Integer status,
                         @Param("errorMessage") String errorMessage,
                         @Param("updateTime") Date updateTime);

    Integer updateParsedResult(@Param("docId") String docId,
                               @Param("status") Integer status,
                               @Param("chunkCount") Integer chunkCount,
                               @Param("pageCount") Integer pageCount,
                               @Param("updateTime") Date updateTime);

    Integer deleteByDocId(@Param("docId") String docId);

    Integer countByBatchId(@Param("batchId") String batchId);

    Integer countByBatchIdAndStatus(@Param("batchId") String batchId, @Param("status") Integer status);
}
