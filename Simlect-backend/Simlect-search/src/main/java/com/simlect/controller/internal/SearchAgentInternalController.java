package com.simlect.controller.internal;

import com.simlect.controller.ABaseController;
import com.simlect.entity.po.UserSearchKeyword;
import com.simlect.entity.query.SimplePage;
import com.simlect.entity.query.UserSearchKeywordQuery;
import com.simlect.entity.vo.ResponseVO;
import com.simlect.mappers.UserSearchKeywordMapper;
import com.simlect.utils.StringTools;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 搜索服务内部 Agent 接口。
 * <p>仅供用户画像聚合最近搜索词，按关键词聚合并只返回当前 userId 数据。</p>
 */
@RestController
@RequestMapping("/internal/search/agent")
public class SearchAgentInternalController extends ABaseController {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int SCAN_LIMIT = 500;
    private static final int DEFAULT_LIMIT = 10;

    @Resource
    private UserSearchKeywordMapper<UserSearchKeyword, UserSearchKeywordQuery> userSearchKeywordMapper;

    /**
     * 最近搜索词 Top N：按 keyword 聚合出现次数与最近搜索时间。
     */
    @PostMapping("/recentKeywords")
    public ResponseVO<List<Map<String, Object>>> recentKeywords(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        if (StringTools.isEmpty(userId)) {
            return getSuccessResponseVO(Collections.emptyList());
        }
        int limit = clamp(intVal(body.get("limit"), DEFAULT_LIMIT), 1, 50);
        UserSearchKeywordQuery query = new UserSearchKeywordQuery();
        query.setUserId(userId);
        query.setOrderBy("search_time desc");
        query.setSimplePage(new SimplePage(0, SCAN_LIMIT));
        List<UserSearchKeyword> list = userSearchKeywordMapper.selectList(query);

        Map<String, KeywordStat> stats = new LinkedHashMap<>();
        if (list != null) {
            for (UserSearchKeyword row : list) {
                if (row.getKeyword() == null || row.getKeyword().trim().isEmpty()) {
                    continue;
                }
                String keyword = row.getKeyword().trim();
                KeywordStat stat = stats.computeIfAbsent(keyword, key -> new KeywordStat());
                stat.count++;
                if (row.getSearchTime() != null && (stat.lastTime == null || row.getSearchTime().after(stat.lastTime))) {
                    stat.lastTime = row.getSearchTime();
                }
            }
        }

        List<Map.Entry<String, KeywordStat>> entries = new ArrayList<>(stats.entrySet());
        entries.sort(Comparator.<Map.Entry<String, KeywordStat>>comparingInt(e -> e.getValue().count).reversed()
                .thenComparing(e -> e.getValue().lastTime, Comparator.nullsLast(Comparator.reverseOrder())));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<String, KeywordStat> entry : entries) {
            if (result.size() >= limit) {
                break;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("keyword", entry.getKey());
            item.put("count", entry.getValue().count);
            item.put("lastTime", formatDate(entry.getValue().lastTime));
            result.add(item);
        }
        return getSuccessResponseVO(result);
    }

    private static String formatDate(Date date) {
        if (date == null) {
            return null;
        }
        return DT.format(LocalDateTime.ofInstant(date.toInstant(), BUSINESS_ZONE));
    }

    private static String str(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        return String.valueOf(body.get(key));
    }

    private static int intVal(Object value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class KeywordStat {
        private int count;
        private Date lastTime;
    }
}
