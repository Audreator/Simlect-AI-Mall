package com.simlect.api;

import com.simlect.entity.vo.ResponseVO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

/**
 * 用户服务调用 simlect-search 内部接口的 Feign 契约。
 * <p>用于画像源数据聚合最近搜索词；只读，不修改搜索服务存储。</p>
 */
@FeignClient(name = "simlect-search", contextId = "searchProfileFeignClient", path = "/internal/search/agent")
public interface SearchProfileFeignClient {

    @PostMapping("/recentKeywords")
    ResponseVO<List<Map<String, Object>>> recentKeywords(@RequestBody Map<String, Object> body);
}
