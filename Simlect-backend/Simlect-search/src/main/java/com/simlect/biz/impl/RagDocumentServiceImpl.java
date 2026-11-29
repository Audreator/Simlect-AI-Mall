package com.simlect.biz.impl;

import com.simlect.biz.RagDocumentService;
import com.simlect.constants.RabbitMQConfig;
import com.simlect.constants.ReliableMessageSender;
import com.simlect.constants.TransactionalMqSender;
import com.simlect.document.ChunkDraft;
import com.simlect.document.DocumentParserRegistry;
import com.simlect.document.DocumentSection;
import com.simlect.document.StructureChunker;
import com.simlect.entity.dto.RagDocumentMqDTO;
import com.simlect.entity.enums.MessageReliabilityLevelEnum;
import com.simlect.entity.enums.PageSize;
import com.simlect.entity.enums.RagDataTypeEnum;
import com.simlect.entity.po.RagDocument;
import com.simlect.entity.po.RagDocumentChunk;
import com.simlect.entity.po.RagImportBatch;
import com.simlect.entity.query.RagDocumentChunkQuery;
import com.simlect.entity.query.RagDocumentQuery;
import com.simlect.entity.query.RagImportBatchQuery;
import com.simlect.entity.query.SimplePage;
import com.simlect.entity.vo.PaginationResultVO;
import com.simlect.entity.vo.RagDocumentUploadVO;
import com.simlect.exception.BusinessException;
import com.simlect.mappers.RagDocumentChunkMapper;
import com.simlect.mappers.RagDocumentMapper;
import com.simlect.mappers.RagImportBatchMapper;
import com.simlect.utils.StringTools;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service("ragDocumentService")
@Slf4j
public class RagDocumentServiceImpl implements RagDocumentService {

    private static final int DOC_STATUS_PENDING = 0;

    private static final int DOC_STATUS_PARSING = 1;

    private static final int DOC_STATUS_CHUNKED = 2;

    private static final int DOC_STATUS_VECTORIZING = 3;

    private static final int DOC_STATUS_DONE = 4;

    private static final int DOC_STATUS_FAILED = 5;

    private static final int VECTOR_STATUS_PENDING = 0;

    private static final int VECTOR_STATUS_PROCESSING = 1;

    private static final int VECTOR_STATUS_DONE = 2;

    private static final int VECTOR_STATUS_FAILED = 3;

    private static final int PREVIEW_LENGTH = 500;

    private static final long MAX_FILE_SIZE_BYTES = 20L * 1024 * 1024;

    private static final int MAX_FILES_PER_BATCH = 20;

    private static final int MAX_PDF_PAGES = 300;

    private static final List<String> ALLOWED_EXTENSIONS = List.of(".pdf", ".docx", ".md", ".txt");

    @Value("${project.folder}")
    private String projectFolder;

    @Resource
    private RagImportBatchMapper ragImportBatchMapper;
    @Resource
    private RagDocumentMapper ragDocumentMapper;
    @Resource
    private RagDocumentChunkMapper ragDocumentChunkMapper;
    @Resource
    private DocumentParserRegistry documentParserRegistry;
    @Resource
    private StructureChunker structureChunker;
    @Resource
    private VectorStore vectorStore;
    @Resource
    private ReliableMessageSender reliableMessageSender;
    @Resource
    private TransactionalMqSender transactionalMqSender;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RagDocumentUploadVO upload(MultipartFile[] files, String createdBy) {
        if (files == null || files.length == 0) {
            throw new BusinessException("请选择要上传的文件");
        }
        if (files.length > MAX_FILES_PER_BATCH) {
            throw new BusinessException("单次最多上传 " + MAX_FILES_PER_BATCH + " 个文件");
        }
        for (MultipartFile file : files) {
            validateFile(file);
        }
        String batchId = newId();
        Path batchDir = resolveStorageRoot().resolve("rag").resolve(batchId).normalize();
        RagDocumentUploadVO result = new RagDocumentUploadVO();
        result.setBatchId(batchId);
        Date now = new Date();
        try {
            Files.createDirectories(batchDir);
            RagImportBatch batch = new RagImportBatch();
            batch.setBatchId(batchId);
            batch.setTotalFiles(files.length);
            batch.setSuccessFiles(0);
            batch.setFailedFiles(0);
            batch.setStatus(0);
            batch.setCreatedBy(createdBy);
            batch.setCreateTime(now);
            batch.setUpdateTime(now);
            ragImportBatchMapper.insert(batch);

            for (MultipartFile file : files) {
                result.getDocs().add(saveDocument(file, batchId, createdBy, now));
            }
        } catch (IOException e) {
            deleteDirectoryQuietly(batchDir);
            throw new BusinessException("保存上传文件失败", e);
        } catch (RuntimeException e) {
            deleteDirectoryQuietly(batchDir);
            throw e;
        }
        List<RagDocument> docs = result.getDocs();
        for (RagDocument doc : docs) {
            transactionalMqSender.sendAfterCommit(() -> sendParseMessage(doc.getDocId(), false));
        }
        return result;
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("上传文件为空");
        }
        String displayName = sanitizeFileName(file.getOriginalFilename());
        String ext = extensionOf(displayName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BusinessException("文件 " + displayName + " 类型不支持，仅支持 .pdf / .docx / .md / .txt");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BusinessException("文件 " + displayName + " 超过 20MB 限制");
        }
    }

    private RagDocument saveDocument(MultipartFile file, String batchId, String createdBy, Date now) throws IOException {
        String displayName = sanitizeFileName(file.getOriginalFilename());
        String ext = extensionOf(displayName);
        byte[] bytes = file.getBytes();
        String checksum = sha256(bytes);
        RagDocument existing = ragDocumentMapper.selectByChecksum(checksum);
        if (existing != null) {
            deleteDocumentInternal(existing);
        }
        String storedName = newId() + ext;
        String relativePath = "rag/" + batchId + "/" + storedName;
        Path target = resolveStorageRoot().resolve(relativePath).normalize();
        Files.write(target, bytes);
        Integer pageCount = ".pdf".equals(ext) ? pdfPageCount(target, displayName) : null;

        RagDocument doc = new RagDocument();
        doc.setDocId(newId());
        doc.setBatchId(batchId);
        doc.setTitle(stripExtension(displayName));
        doc.setFileName(displayName);
        doc.setFilePath(relativePath);
        doc.setFileType(ext);
        doc.setFileSize((long) bytes.length);
        doc.setPageCount(pageCount);
        doc.setChecksum(checksum);
        doc.setStatus(DOC_STATUS_PENDING);
        doc.setChunkCount(0);
        doc.setCreatedBy(createdBy);
        doc.setCreateTime(now);
        doc.setUpdateTime(now);
        ragDocumentMapper.insert(doc);
        return doc;
    }

    private Integer pdfPageCount(Path file, String displayName) {
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            int pages = document.getNumberOfPages();
            if (pages > MAX_PDF_PAGES) {
                throw new BusinessException("文件 " + displayName + " 页数超过 " + MAX_PDF_PAGES + " 页");
            }
            return pages;
        } catch (IOException e) {
            throw new BusinessException("读取 PDF 文件失败: " + displayName, e);
        }
    }

    @Override
    public PaginationResultVO<RagImportBatch> loadBatches(RagImportBatchQuery query) {
        if (StringTools.isEmpty(query.getOrderBy())) {
            query.setOrderBy("create_time desc");
        }
        int count = ragImportBatchMapper.selectCount(query);
        int pageSize = query.getPageSize() == null ? PageSize.SIZE15.getSize() : query.getPageSize();
        SimplePage page = new SimplePage(query.getPageNo(), count, pageSize);
        query.setSimplePage(page);
        List<RagImportBatch> list = ragImportBatchMapper.selectList(query);
        return new PaginationResultVO<>(count, page.getPageSize(), page.getPageNo(), page.getPageTotal(), list);
    }

    @Override
    public PaginationResultVO<RagDocument> loadDocs(RagDocumentQuery query) {
        if (StringTools.isEmpty(query.getOrderBy())) {
            query.setOrderBy("create_time desc");
        }
        int count = ragDocumentMapper.selectCount(query);
        int pageSize = query.getPageSize() == null ? PageSize.SIZE15.getSize() : query.getPageSize();
        SimplePage page = new SimplePage(query.getPageNo(), count, pageSize);
        query.setSimplePage(page);
        List<RagDocument> list = ragDocumentMapper.selectList(query);
        return new PaginationResultVO<>(count, page.getPageSize(), page.getPageNo(), page.getPageTotal(), list);
    }

    @Override
    public PaginationResultVO<RagDocumentChunk> getChunks(RagDocumentChunkQuery query) {
        if (StringTools.isEmpty(query.getDocId())) {
            throw new BusinessException("docId 不能为空");
        }
        int count = ragDocumentChunkMapper.selectCount(query);
        int pageSize = query.getPageSize() == null ? PageSize.SIZE20.getSize() : query.getPageSize();
        SimplePage page = new SimplePage(query.getPageNo(), count, pageSize);
        query.setSimplePage(page);
        List<RagDocumentChunk> list = ragDocumentChunkMapper.selectList(query);
        if (list != null) {
            list.forEach(chunk -> chunk.setContent(truncate(chunk.getContent(), PREVIEW_LENGTH)));
        }
        return new PaginationResultVO<>(count, page.getPageSize(), page.getPageNo(), page.getPageTotal(), list);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String docId) {
        RagDocument doc = ragDocumentMapper.selectByDocId(docId);
        if (doc == null) {
            return;
        }
        deleteDocumentInternal(doc);
        refreshBatchStatus(doc.getBatchId());
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void retry(String docId, String mode) {
        RagDocument doc = ragDocumentMapper.selectByDocId(docId);
        if (doc == null) {
            throw new BusinessException("文档不存在");
        }
        Date now = new Date();
        if ("vector".equalsIgnoreCase(mode)) {
            ragDocumentMapper.updateStatus(docId, DOC_STATUS_VECTORIZING, null, now);
            List<RagDocumentChunk> chunks = listChunks(docId);
            for (RagDocumentChunk chunk : chunks) {
                if (Integer.valueOf(VECTOR_STATUS_DONE).equals(chunk.getVectorStatus())) {
                    continue;
                }
                ragDocumentChunkMapper.updateVectorStatus(chunk.getChunkId(), VECTOR_STATUS_PENDING, null, now);
                transactionalMqSender.sendAfterCommit(() -> sendVectorMessage(docId, chunk.getChunkId(), true));
            }
            return;
        }
        ragDocumentMapper.updateStatus(docId, DOC_STATUS_PENDING, null, now);
        transactionalMqSender.sendAfterCommit(() -> sendParseMessage(docId, true));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void parseDocument(String docId) {
        RagDocument doc = ragDocumentMapper.selectByDocId(docId);
        if (doc == null) {
            throw new BusinessException("文档不存在");
        }
        Date now = new Date();
        ragDocumentMapper.updateStatus(docId, DOC_STATUS_PARSING, null, now);
        Path file = resolveDocumentFile(doc);
        if (!Files.exists(file)) {
            throw new BusinessException("文档文件不存在，请重新上传");
        }
        List<DocumentSection> sections = documentParserRegistry.getParser(doc.getFileType()).parse(file);
        List<ChunkDraft> drafts = structureChunker.chunk(sections);
        if (drafts.isEmpty()) {
            throw new BusinessException("文档未提取到可读正文");
        }
        deleteExistingChunks(docId);
        List<RagDocumentChunk> entities = new ArrayList<>(drafts.size());
        Date chunkTime = new Date();
        for (int i = 0; i < drafts.size(); i++) {
            ChunkDraft draft = drafts.get(i);
            RagDocumentChunk chunk = new RagDocumentChunk();
            chunk.setChunkId(newId());
            chunk.setDocId(docId);
            chunk.setChunkIndex(i);
            chunk.setHeadingPath(truncate(draft.headingPath(), 500));
            chunk.setContent(draft.content());
            chunk.setTokenCount(draft.tokenCount());
            chunk.setPageFrom(draft.pageFrom());
            chunk.setPageTo(draft.pageTo());
            chunk.setVectorStatus(VECTOR_STATUS_PENDING);
            chunk.setCreateTime(chunkTime);
            chunk.setUpdateTime(chunkTime);
            entities.add(chunk);
        }
        ragDocumentChunkMapper.insertBatch(entities);
        Integer pageCount = doc.getPageCount() == null ? maxPage(sections) : doc.getPageCount();
        ragDocumentMapper.updateParsedResult(docId, DOC_STATUS_CHUNKED, entities.size(), pageCount, new Date());
        for (RagDocumentChunk chunk : entities) {
            transactionalMqSender.sendAfterCommit(() -> sendVectorMessage(docId, chunk.getChunkId(), false));
        }
    }

    @Override
    public void vectorizeChunk(String docId, String chunkId) {
        RagDocumentChunk chunk = ragDocumentChunkMapper.selectByChunkId(chunkId);
        if (chunk == null) {
            return;
        }
        if (Integer.valueOf(VECTOR_STATUS_DONE).equals(chunk.getVectorStatus())) {
            return;
        }
        Date now = new Date();
        ragDocumentChunkMapper.updateVectorStatus(chunkId, VECTOR_STATUS_PROCESSING, null, now);
        RagDocument doc = ragDocumentMapper.selectByDocId(docId);
        try {
            Document aiDocument = new Document(RagDataTypeEnum.KNOWLEDGE_CHUNK.getType() + chunkId,
                    chunk.getContent(), buildMetadata(doc, chunk));
            vectorStore.add(List.of(aiDocument));
            ragDocumentChunkMapper.updateVectorStatus(chunkId, VECTOR_STATUS_DONE, null, new Date());
            refreshDocumentStatus(docId);
        } catch (Exception e) {
            log.error("知识库分片向量化失败 docId={}, chunkId={}", docId, chunkId, e);
            ragDocumentChunkMapper.updateVectorStatus(chunkId, VECTOR_STATUS_FAILED, readableError(e), new Date());
            refreshDocumentStatus(docId);
            if (e instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new BusinessException("分片向量化失败", e);
        }
    }

    private Map<String, Object> buildMetadata(RagDocument doc, RagDocumentChunk chunk) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("dataType", RagDataTypeEnum.KNOWLEDGE_CHUNK.getType());
        metadata.put("docId", chunk.getDocId());
        metadata.put("chunkId", chunk.getChunkId());
        if (chunk.getHeadingPath() != null && !chunk.getHeadingPath().isBlank()) {
            metadata.put("headingPath", chunk.getHeadingPath());
        }
        if (doc != null && doc.getFileName() != null) {
            metadata.put("sourceName", doc.getFileName());
        }
        if (chunk.getPageFrom() != null) {
            metadata.put("pageFrom", chunk.getPageFrom());
        }
        if (chunk.getPageTo() != null) {
            metadata.put("pageTo", chunk.getPageTo());
        }
        if (chunk.getTokenCount() != null) {
            metadata.put("tokenCount", chunk.getTokenCount());
        }
        return metadata;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markParseFailed(String docId, String errorMessage) {
        RagDocument doc = ragDocumentMapper.selectByDocId(docId);
        if (doc == null) {
            return;
        }
        ragDocumentMapper.updateStatus(docId, DOC_STATUS_FAILED, readableMessage(errorMessage), new Date());
        refreshBatchStatus(doc.getBatchId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markVectorFailed(String docId, String chunkId, String errorMessage) {
        ragDocumentChunkMapper.updateVectorStatus(chunkId, VECTOR_STATUS_FAILED, readableMessage(errorMessage),
                new Date());
        refreshDocumentStatus(docId);
    }

    private void refreshDocumentStatus(String docId) {
        RagDocument doc = ragDocumentMapper.selectByDocId(docId);
        if (doc == null) {
            return;
        }
        int total = ragDocumentChunkMapper.countByDocId(docId);
        int done = ragDocumentChunkMapper.countByDocIdAndVectorStatus(docId, VECTOR_STATUS_DONE);
        int failed = ragDocumentChunkMapper.countByDocIdAndVectorStatus(docId, VECTOR_STATUS_FAILED);
        Date now = new Date();
        if (total > 0 && done == total) {
            ragDocumentMapper.updateStatus(docId, DOC_STATUS_DONE, null, now);
            refreshBatchStatus(doc.getBatchId());
        } else if (total > 0 && done + failed == total && failed > 0) {
            ragDocumentMapper.updateStatus(docId, DOC_STATUS_FAILED, "部分分片向量化失败，可重试", now);
            refreshBatchStatus(doc.getBatchId());
        } else {
            ragDocumentMapper.updateStatus(docId, DOC_STATUS_VECTORIZING, null, now);
        }
    }

    private void refreshBatchStatus(String batchId) {
        if (StringTools.isEmpty(batchId)) {
            return;
        }
        int total = ragDocumentMapper.countByBatchId(batchId);
        if (total == 0) {
            return;
        }
        int success = ragDocumentMapper.countByBatchIdAndStatus(batchId, DOC_STATUS_DONE);
        int failed = ragDocumentMapper.countByBatchIdAndStatus(batchId, DOC_STATUS_FAILED);
        if (success + failed < total) {
            return;
        }
        int status = failed == 0 ? 1 : (success == 0 ? 3 : 2);
        ragImportBatchMapper.updateProgress(batchId, status, success, failed, new Date());
    }

    private void deleteDocumentInternal(RagDocument doc) {
        List<RagDocumentChunk> chunks = listChunks(doc.getDocId());
        deleteVectors(chunks);
        ragDocumentChunkMapper.deleteByDocId(doc.getDocId());
        ragDocumentMapper.deleteByDocId(doc.getDocId());
        deleteFileQuietly(doc);
    }

    private void deleteExistingChunks(String docId) {
        List<RagDocumentChunk> chunks = listChunks(docId);
        deleteVectors(chunks);
        ragDocumentChunkMapper.deleteByDocId(docId);
    }

    private void deleteVectors(List<RagDocumentChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        List<String> ids = chunks.stream()
                .map(chunk -> RagDataTypeEnum.KNOWLEDGE_CHUNK.getType() + chunk.getChunkId())
                .collect(Collectors.toList());
        try {
            vectorStore.delete(ids);
        } catch (Exception e) {
            log.error("删除知识库分片向量失败 ids={}", ids, e);
            throw new BusinessException("删除向量失败，请重试");
        }
    }

    private List<RagDocumentChunk> listChunks(String docId) {
        List<RagDocumentChunk> chunks = ragDocumentChunkMapper.selectByDocId(docId);
        return chunks == null ? List.of() : chunks;
    }

    private void sendParseMessage(String docId, boolean retry) {
        RagDocumentMqDTO dto = new RagDocumentMqDTO(docId, null);
        String key = "rag:doc:parse:" + docId + (retry ? ":retry:" + System.currentTimeMillis() : "");
        reliableMessageSender.sendMessage(RabbitMQConfig.RAG_EXCHANGE, RabbitMQConfig.RAG_DOC_PARSE_KEY,
                dto, key, MessageReliabilityLevelEnum.STANDARD);
    }

    private void sendVectorMessage(String docId, String chunkId, boolean retry) {
        RagDocumentMqDTO dto = new RagDocumentMqDTO(docId, chunkId);
        String key = "rag:chunk:vector:" + chunkId + (retry ? ":retry:" + System.currentTimeMillis() : "");
        reliableMessageSender.sendMessage(RabbitMQConfig.RAG_EXCHANGE, RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_KEY,
                dto, key, MessageReliabilityLevelEnum.STANDARD);
    }

    private Path resolveStorageRoot() {
        return Paths.get(projectFolder).toAbsolutePath().normalize();
    }

    private Path resolveDocumentFile(RagDocument doc) {
        Path root = resolveStorageRoot().resolve("rag");
        Path file = resolveStorageRoot().resolve(doc.getFilePath()).normalize();
        if (!file.startsWith(root)) {
            throw new BusinessException("非法的文档路径");
        }
        return file;
    }

    private void deleteFileQuietly(RagDocument doc) {
        try {
            if (doc.getFilePath() != null) {
                Files.deleteIfExists(Paths.get(projectFolder).toAbsolutePath().normalize()
                        .resolve(doc.getFilePath()).normalize());
            }
        } catch (IOException e) {
            log.warn("删除文档文件失败 docId={}", doc.getDocId(), e);
        }
    }

    private void deleteDirectoryQuietly(Path directory) {
        try {
            if (directory != null && Files.exists(directory)) {
                try (var stream = Files.walk(directory)) {
                    stream.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                            .forEach(path -> {
                                try {
                                    Files.deleteIfExists(path);
                                } catch (IOException ignored) {
                                    log.debug("清理上传目录失败 path={}", path);
                                }
                            });
                }
            }
        } catch (IOException e) {
            log.debug("清理上传目录失败 dir={}", directory);
        }
    }

    private Integer maxPage(List<DocumentSection> sections) {
        return sections.stream()
                .map(DocumentSection::pageTo)
                .filter(Objects::nonNull)
                .max(Integer::compareTo)
                .orElse(null);
    }

    private String sanitizeFileName(String originalFilename) {
        String name = originalFilename == null ? "" : originalFilename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\p{Cntrl}]", "").trim();
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            name = "upload";
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    private String extensionOf(String fileName) {
        return StringTools.getFileSuffix(fileName).toLowerCase();
    }

    private String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new BusinessException("计算文件校验和失败", e);
        }
    }

    private String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private String readableError(Exception error) {
        return readableMessage(error.getMessage());
    }

    private String readableMessage(String message) {
        if (message == null || message.isBlank()) {
            return "处理失败，请重试";
        }
        String singleLine = message.replaceAll("\\s+", " ").trim();
        return truncate(singleLine, 1000);
    }
}
