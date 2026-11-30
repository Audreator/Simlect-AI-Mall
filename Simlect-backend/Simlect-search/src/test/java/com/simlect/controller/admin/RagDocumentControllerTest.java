package com.simlect.controller.admin;

import com.simlect.biz.RagDocumentService;
import com.simlect.controller.AGlobalExceptionHandlerController;
import com.simlect.entity.vo.PaginationResultVO;
import com.simlect.entity.vo.RagDocumentUploadVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RagDocumentControllerTest {

    @Mock
    private RagDocumentService ragDocumentService;

    @InjectMocks
    private RagDocumentController ragDocumentController;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(ragDocumentController)
                .setControllerAdvice(new AGlobalExceptionHandlerController())
                .build();
    }

    @Test
    void upload_ok() throws Exception {
        when(ragDocumentService.upload(any(), anyString())).thenReturn(new RagDocumentUploadVO());
        MockMultipartFile file = new MockMultipartFile("files", "a.md", "text/markdown",
                "# 标题".getBytes());

        mockMvc.perform(multipart("/admin/rag/document/upload").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));

        verify(ragDocumentService).upload(any(), eq("admin"));
    }

    @Test
    void loadBatches_ok() throws Exception {
        when(ragDocumentService.loadBatches(any())).thenReturn(new PaginationResultVO<>());

        mockMvc.perform(post("/admin/rag/document/loadBatches").param("pageNo", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    void loadDocs_ok() throws Exception {
        when(ragDocumentService.loadDocs(any())).thenReturn(new PaginationResultVO<>());

        mockMvc.perform(post("/admin/rag/document/loadDocs").param("batchId", "b1"))
                .andExpect(status().isOk());
    }

    @Test
    void getChunks_ok() throws Exception {
        when(ragDocumentService.getChunks(any())).thenReturn(new PaginationResultVO<>());

        mockMvc.perform(post("/admin/rag/document/getChunks").param("docId", "d1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    void retry_ok() throws Exception {
        mockMvc.perform(post("/admin/rag/document/retry")
                        .param("docId", "d1").param("mode", "parse"))
                .andExpect(status().isOk());

        verify(ragDocumentService).retry("d1", "parse");
    }

    @Test
    void delete_ok() throws Exception {
        mockMvc.perform(post("/admin/rag/document/delete").param("docId", "d1"))
                .andExpect(status().isOk());

        verify(ragDocumentService).delete("d1");
    }
}
