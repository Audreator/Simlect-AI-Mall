package com.simlect.biz.impl;

import com.simlect.constants.RabbitMQConfig;
import com.simlect.constants.ReliableMessageSender;
import com.simlect.constants.TransactionalMqSender;
import com.simlect.document.ChunkDraft;
import com.simlect.document.DocumentParser;
import com.simlect.document.DocumentParserRegistry;
import com.simlect.document.DocumentSection;
import com.simlect.document.StructureChunker;
import com.simlect.entity.dto.RagDocumentMqDTO;
import com.simlect.entity.po.RagDocument;
import com.simlect.entity.po.RagDocumentChunk;
import com.simlect.entity.vo.RagDocumentUploadVO;
import com.simlect.exception.BusinessException;
import com.simlect.mappers.RagDocumentChunkMapper;
import com.simlect.mappers.RagDocumentMapper;
import com.simlect.mappers.RagImportBatchMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagDocumentServiceImplTest {

    @Mock
    private RagImportBatchMapper ragImportBatchMapper;
    @Mock
    private RagDocumentMapper ragDocumentMapper;
    @Mock
    private RagDocumentChunkMapper ragDocumentChunkMapper;
    @Mock
    private DocumentParserRegistry documentParserRegistry;
    @Mock
    private StructureChunker structureChunker;
    @Mock
    private VectorStore vectorStore;
    @Mock
    private ReliableMessageSender reliableMessageSender;
    @Mock
    private TransactionalMqSender transactionalMqSender;

    @InjectMocks
    private RagDocumentServiceImpl service;

    @BeforeEach
    void setUp() {
        lenient().doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(transactionalMqSender).sendAfterCommit(any(Runnable.class));
    }

    private void useTempFolder(Path tempDir) {
        ReflectionTestUtils.setField(service, "projectFolder", tempDir.toString());
    }

    private MockMultipartFile mdFile(String name) {
        return new MockMultipartFile("files", name, "text/markdown",
                "# 标题\n\n正文内容".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void uploadRejectsUnsupportedExtension(@TempDir Path tempDir) {
        useTempFolder(tempDir);
        MultipartFile file = new MockMultipartFile("files", "a.exe", "application/octet-stream", new byte[]{1});

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.upload(new MultipartFile[]{file}, "admin"));
        assertTrue(error.getMessage().contains("类型不支持"));
    }

    @Test
    void uploadRejectsTooManyFiles(@TempDir Path tempDir) {
        useTempFolder(tempDir);
        MultipartFile[] files = new MultipartFile[21];
        for (int i = 0; i < files.length; i++) {
            files[i] = mdFile("f" + i + ".md");
        }

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.upload(files, "admin"));
        assertTrue(error.getMessage().contains("最多"));
    }

    @Test
    void uploadSuccessInsertsBatchDocAndSendsParse(@TempDir Path tempDir) {
        useTempFolder(tempDir);
        when(ragDocumentMapper.selectByChecksum(anyString())).thenReturn(null);
        when(ragImportBatchMapper.insert(any())).thenReturn(1);
        when(ragDocumentMapper.insert(any())).thenReturn(1);

        RagDocumentUploadVO result = service.upload(new MultipartFile[]{mdFile("note.md")}, "admin-1");

        assertNotNull(result.getBatchId());
        assertEquals(1, result.getDocs().size());
        verify(ragImportBatchMapper).insert(argThat(batch -> batch.getTotalFiles() == 1 && batch.getStatus() == 0));
        verify(ragDocumentMapper).insert(argThat(doc -> "note.md".equals(doc.getFileName())
                && ".md".equals(doc.getFileType()) && doc.getChecksum() != null));
        verify(reliableMessageSender).sendMessage(eq(RabbitMQConfig.RAG_EXCHANGE),
                eq(RabbitMQConfig.RAG_DOC_PARSE_KEY), any(RagDocumentMqDTO.class), anyString(), any());

        Path stored = tempDir.resolve("rag").resolve(result.getBatchId());
        assertTrue(Files.exists(stored));
    }

    @Test
    void uploadDuplicateChecksumReplacesOldDocument(@TempDir Path tempDir) throws Exception {
        useTempFolder(tempDir);
        RagDocument old = new RagDocument();
        old.setDocId("old");
        old.setFilePath("rag/old/old.md");
        when(ragDocumentMapper.selectByChecksum(anyString())).thenReturn(old);
        RagDocumentChunk oldChunk = new RagDocumentChunk();
        oldChunk.setChunkId("oldChunk");
        when(ragDocumentChunkMapper.selectByDocId("old")).thenReturn(List.of(oldChunk));
        when(ragImportBatchMapper.insert(any())).thenReturn(1);
        when(ragDocumentMapper.insert(any())).thenReturn(1);

        service.upload(new MultipartFile[]{mdFile("note.md")}, "admin");

        verify(vectorStore).delete(List.of("knowledge_chunkoldChunk"));
        verify(ragDocumentChunkMapper).deleteByDocId("old");
        verify(ragDocumentMapper).deleteByDocId("old");
        verify(ragDocumentMapper).insert(any());
    }

    @Test
    void parseDocumentSavesChunksAndQueuesVectorMessages(@TempDir Path tempDir) throws Exception {
        useTempFolder(tempDir);
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        doc.setFileType(".md");
        doc.setFilePath("rag/b1/d1.md");
        Path file = tempDir.resolve("rag/b1/d1.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "# 标题\n\n正文");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);
        DocumentParser parser = org.mockito.Mockito.mock(DocumentParser.class);
        when(documentParserRegistry.getParser(".md")).thenReturn(parser);
        when(parser.parse(any())).thenReturn(List.of(new DocumentSection("标题", "正文", null, null)));
        when(structureChunker.chunk(any())).thenReturn(
                List.of(new ChunkDraft("标题", "标题\n\n正文", 4, null, null)));
        when(ragDocumentChunkMapper.selectByDocId("d1")).thenReturn(List.of());

        service.parseDocument("d1");

        verify(ragDocumentChunkMapper).insertBatch(argThat(list -> list.size() == 1
                && list.get(0).getChunkIndex() == 0
                && list.get(0).getContent().startsWith("标题")));
        verify(ragDocumentMapper).updateParsedResult(eq("d1"), eq(2), eq(1), isNull(), any());
        verify(reliableMessageSender).sendMessage(eq(RabbitMQConfig.RAG_EXCHANGE),
                eq(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_KEY), any(RagDocumentMqDTO.class), anyString(), any());
    }

    @Test
    void parseDocumentEmptyContentThrows(@TempDir Path tempDir) throws Exception {
        useTempFolder(tempDir);
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        doc.setFileType(".txt");
        doc.setFilePath("rag/b1/d1.txt");
        Path file = tempDir.resolve("rag/b1/d1.txt");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "x");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);
        DocumentParser parser = org.mockito.Mockito.mock(DocumentParser.class);
        when(documentParserRegistry.getParser(".txt")).thenReturn(parser);
        when(parser.parse(any())).thenReturn(List.<DocumentSection>of());
        when(structureChunker.chunk(any())).thenReturn(List.<ChunkDraft>of());

        assertThrows(BusinessException.class, () -> service.parseDocument("d1"));
        verify(ragDocumentMapper, never()).updateParsedResult(anyString(), anyInt(), anyInt(), any(), any());
    }

    @Test
    void vectorizeChunkWritesMetadataAndCompletesDocument() {
        RagDocumentChunk chunk = new RagDocumentChunk();
        chunk.setChunkId("c1");
        chunk.setDocId("d1");
        chunk.setContent("标题\n\n正文");
        chunk.setHeadingPath("标题");
        chunk.setTokenCount(4);
        chunk.setPageFrom(1);
        chunk.setPageTo(1);
        chunk.setVectorStatus(0);
        when(ragDocumentChunkMapper.selectByChunkId("c1")).thenReturn(chunk);
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        doc.setFileName("手册.md");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);
        when(ragDocumentChunkMapper.countByDocId("d1")).thenReturn(1);
        when(ragDocumentChunkMapper.countByDocIdAndVectorStatus("d1", 2)).thenReturn(1);

        service.vectorizeChunk("d1", "c1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Document>> captor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).add(captor.capture());
        Document document = captor.getValue().get(0);
        assertEquals("knowledge_chunkc1", document.getId());
        assertEquals("knowledge_chunk", document.getMetadata().get("dataType"));
        assertEquals("d1", document.getMetadata().get("docId"));
        assertEquals("c1", document.getMetadata().get("chunkId"));
        assertEquals("标题", document.getMetadata().get("headingPath"));
        assertEquals("手册.md", document.getMetadata().get("sourceName"));
        assertEquals(1, document.getMetadata().get("pageFrom"));
        verify(ragDocumentChunkMapper).updateVectorStatus(eq("c1"), eq(2), isNull(), any());
        verify(ragDocumentMapper).updateStatus(eq("d1"), eq(4), isNull(), any());
    }

    @Test
    void vectorizeChunkFailureMarksFailedAndThrows() {
        RagDocumentChunk chunk = new RagDocumentChunk();
        chunk.setChunkId("c1");
        chunk.setDocId("d1");
        chunk.setContent("正文");
        chunk.setVectorStatus(0);
        when(ragDocumentChunkMapper.selectByChunkId("c1")).thenReturn(chunk);
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);
        org.mockito.Mockito.doThrow(new IllegalStateException("embedding down"))
                .when(vectorStore).add(anyList());
        when(ragDocumentChunkMapper.countByDocId("d1")).thenReturn(1);
        when(ragDocumentChunkMapper.countByDocIdAndVectorStatus("d1", 2)).thenReturn(0);
        when(ragDocumentChunkMapper.countByDocIdAndVectorStatus("d1", 3)).thenReturn(1);

        assertThrows(IllegalStateException.class, () -> service.vectorizeChunk("d1", "c1"));

        verify(ragDocumentChunkMapper).updateVectorStatus(eq("c1"), eq(3), anyString(), any());
        verify(ragDocumentMapper).updateStatus(eq("d1"), eq(5), anyString(), any());
    }

    @Test
    void deleteRemovesChunksAndVectors() {
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        doc.setBatchId("b1");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);
        RagDocumentChunk chunk = new RagDocumentChunk();
        chunk.setChunkId("c1");
        when(ragDocumentChunkMapper.selectByDocId("d1")).thenReturn(List.of(chunk));
        when(ragDocumentMapper.countByBatchId("b1")).thenReturn(1);
        when(ragDocumentMapper.countByBatchIdAndStatus("b1", 4)).thenReturn(0);
        when(ragDocumentMapper.countByBatchIdAndStatus("b1", 5)).thenReturn(1);

        service.delete("d1");

        verify(vectorStore).delete(List.of("knowledge_chunkc1"));
        verify(ragDocumentChunkMapper).deleteByDocId("d1");
        verify(ragDocumentMapper).deleteByDocId("d1");
    }

    @Test
    void deleteVectorFailureAborts() {
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);
        RagDocumentChunk chunk = new RagDocumentChunk();
        chunk.setChunkId("c1");
        when(ragDocumentChunkMapper.selectByDocId("d1")).thenReturn(List.of(chunk));
        org.mockito.Mockito.doThrow(new RuntimeException("es down")).when(vectorStore).delete(anyList());

        assertThrows(BusinessException.class, () -> service.delete("d1"));
        verify(ragDocumentMapper, never()).deleteByDocId(anyString());
    }

    @Test
    void retryParseResetsStatusAndSendsParse() {
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);

        service.retry("d1", null);

        verify(ragDocumentMapper).updateStatus(eq("d1"), eq(0), isNull(), any());
        verify(reliableMessageSender).sendMessage(eq(RabbitMQConfig.RAG_EXCHANGE),
                eq(RabbitMQConfig.RAG_DOC_PARSE_KEY), any(RagDocumentMqDTO.class), anyString(), any());
    }

    @Test
    void retryVectorOnlyReprocessesUnfinishedChunks() {
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);
        RagDocumentChunk pending = new RagDocumentChunk();
        pending.setChunkId("c1");
        pending.setVectorStatus(3);
        RagDocumentChunk done = new RagDocumentChunk();
        done.setChunkId("c2");
        done.setVectorStatus(2);
        when(ragDocumentChunkMapper.selectByDocId("d1")).thenReturn(List.of(pending, done));

        service.retry("d1", "vector");

        verify(ragDocumentChunkMapper).updateVectorStatus(eq("c1"), eq(0), isNull(), any());
        verify(ragDocumentChunkMapper, never()).updateVectorStatus(eq("c2"), anyInt(), any(), any());
        verify(reliableMessageSender).sendMessage(eq(RabbitMQConfig.RAG_EXCHANGE),
                eq(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_KEY), any(RagDocumentMqDTO.class), anyString(), any());
    }

    @Test
    void markParseFailedUpdatesStatusAndTruncatesMessage() {
        RagDocument doc = new RagDocument();
        doc.setDocId("d1");
        doc.setBatchId("b1");
        when(ragDocumentMapper.selectByDocId("d1")).thenReturn(doc);
        when(ragDocumentMapper.countByBatchId("b1")).thenReturn(0);
        StringBuilder message = new StringBuilder();
        for (int i = 0; i < 1500; i++) {
            message.append('x');
        }

        service.markParseFailed("d1", message.toString());

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(ragDocumentMapper).updateStatus(eq("d1"), eq(5), captor.capture(), any());
        assertEquals(1000, captor.getValue().length());
    }

    @Test
    void loadBatchesUsesDefaultOrderAndPageSize() {
        when(ragImportBatchMapper.selectCount(any())).thenReturn(3);
        when(ragImportBatchMapper.selectList(any())).thenReturn(new ArrayList<>());
        com.simlect.entity.query.RagImportBatchQuery query = new com.simlect.entity.query.RagImportBatchQuery();

        var result = service.loadBatches(query);

        assertEquals(3, result.getTotalCount());
        assertEquals(15, result.getPageSize());
        verify(ragImportBatchMapper).selectList(argThat(q -> "create_time desc".equals(q.getOrderBy())));
    }

    @Test
    void getChunksRequiresDocId() {
        com.simlect.entity.query.RagDocumentChunkQuery query = new com.simlect.entity.query.RagDocumentChunkQuery();
        assertThrows(BusinessException.class, () -> service.getChunks(query));
    }
}
