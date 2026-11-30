package com.simlect.controller.admin;

import com.simlect.biz.RagDocumentService;
import com.simlect.entity.query.RagDocumentChunkQuery;
import com.simlect.entity.query.RagDocumentQuery;
import com.simlect.entity.query.RagImportBatchQuery;
import com.simlect.entity.vo.ResponseVO;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

@RequestMapping("/admin/rag/document")
@RestController
public class RagDocumentController extends com.simlect.controller.ABaseController {

    @Resource
    private RagDocumentService ragDocumentService;

    @PostMapping("/upload")
    public ResponseVO upload(@RequestParam(value = "files", required = false) MultipartFile[] files) {
        return getSuccessResponseVO(ragDocumentService.upload(files, currentOperator()));
    }

    @PostMapping("/loadBatches")
    public ResponseVO loadBatches(RagImportBatchQuery query) {
        return getSuccessResponseVO(ragDocumentService.loadBatches(query));
    }

    @PostMapping("/loadDocs")
    public ResponseVO loadDocs(RagDocumentQuery query) {
        return getSuccessResponseVO(ragDocumentService.loadDocs(query));
    }

    @PostMapping("/getChunks")
    public ResponseVO getChunks(RagDocumentChunkQuery query) {
        return getSuccessResponseVO(ragDocumentService.getChunks(query));
    }

    @PostMapping("/retry")
    public ResponseVO retry(String docId, String mode) {
        ragDocumentService.retry(docId, mode);
        return getSuccessResponseVO(null);
    }

    @PostMapping("/delete")
    public ResponseVO delete(String docId) {
        ragDocumentService.delete(docId);
        return getSuccessResponseVO(null);
    }

    private String currentOperator() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null || authCookieHelper == null || redisComponent == null) {
            return "admin";
        }
        String token = authCookieHelper.resolveAdminToken(attributes.getRequest());
        if (token == null || token.isBlank()) {
            return "admin";
        }
        Object account = redisComponent.getLoginInfo4Admin(token);
        return account == null || String.valueOf(account).isBlank() ? "admin" : String.valueOf(account);
    }
}
