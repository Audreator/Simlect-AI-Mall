package com.simlect.biz;

import com.simlect.entity.po.RagDocument;
import com.simlect.entity.po.RagDocumentChunk;
import com.simlect.entity.po.RagImportBatch;
import com.simlect.entity.query.RagDocumentChunkQuery;
import com.simlect.entity.query.RagDocumentQuery;
import com.simlect.entity.query.RagImportBatchQuery;
import com.simlect.entity.vo.PaginationResultVO;
import com.simlect.entity.vo.RagDocumentUploadVO;
import org.springframework.web.multipart.MultipartFile;

public interface RagDocumentService {

    RagDocumentUploadVO upload(MultipartFile[] files, String createdBy);

    PaginationResultVO<RagImportBatch> loadBatches(RagImportBatchQuery query);

    PaginationResultVO<RagDocument> loadDocs(RagDocumentQuery query);

    PaginationResultVO<RagDocumentChunk> getChunks(RagDocumentChunkQuery query);

    void retry(String docId, String mode);

    void delete(String docId);

    /**
     * 解析并分片，事务提交后投递向量化消息。
     */
    void parseDocument(String docId);

    /**
     * 单个分片向量化，并刷新文档完成状态。
     */
    void vectorizeChunk(String docId, String chunkId);

    void markParseFailed(String docId, String errorMessage);

    void markVectorFailed(String docId, String chunkId, String errorMessage);
}
