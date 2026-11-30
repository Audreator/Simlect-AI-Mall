package com.simlect.mappers;

import com.simlect.entity.po.RagDocumentChunk;
import com.simlect.entity.query.RagDocumentChunkQuery;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface RagDocumentChunkMapper {

    Integer insertBatch(@Param("list") List<RagDocumentChunk> list);

    RagDocumentChunk selectByChunkId(@Param("chunkId") String chunkId);

    List<RagDocumentChunk> selectByDocId(@Param("docId") String docId);

    List<RagDocumentChunk> selectList(@Param("query") RagDocumentChunkQuery query);

    Integer selectCount(@Param("query") RagDocumentChunkQuery query);

    Integer updateVectorStatus(@Param("chunkId") String chunkId,
                               @Param("vectorStatus") Integer vectorStatus,
                               @Param("errorMessage") String errorMessage,
                               @Param("updateTime") Date updateTime);

    Integer deleteByDocId(@Param("docId") String docId);

    Integer countByDocId(@Param("docId") String docId);

    Integer countByDocIdAndVectorStatus(@Param("docId") String docId, @Param("vectorStatus") Integer vectorStatus);
}
