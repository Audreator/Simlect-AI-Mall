// 声明当前类所在的包名，用户模块内部 Agent 接口层
package com.simlect.controller.internal;

// 导入控制器基类，提供统一成功响应封装
import com.simlect.api.CouponProfileFeignClient;
// 导入搜索服务 Feign 契约，用于最近搜索词
import com.simlect.api.SearchProfileFeignClient;
import com.simlect.api.support.ProductFeignSupport;
import com.simlect.api.vo.ProductInfoSnapshotVO;
import com.simlect.api.vo.SignDataVO;
import com.simlect.biz.SignService;
import com.simlect.biz.SignSummaryService;
import com.simlect.biz.UserAddressService;
import com.simlect.biz.UserAiProfileService;
import com.simlect.biz.UserInfoService;
import com.simlect.biz.UserMemberProfileService;
import com.simlect.controller.ABaseController;
import com.simlect.entity.dto.SignSummarySnapshot;
import com.simlect.entity.po.UserAddress;
import com.simlect.entity.po.UserAiProfile;
import com.simlect.entity.po.UserBrowseHistory;
import com.simlect.entity.po.UserInfo;
import com.simlect.entity.po.UserMemberProfile;
import com.simlect.entity.po.UserProductFavorite;
import com.simlect.entity.query.SimplePage;
import com.simlect.entity.query.UserAddressQuery;
import com.simlect.entity.query.UserBrowseHistoryQuery;
import com.simlect.entity.query.UserProductFavoriteQuery;
import com.simlect.entity.vo.ResponseVO;
import com.simlect.mappers.SignSupplementUsedMapper;
import com.simlect.mappers.UserBrowseHistoryMapper;
import com.simlect.mappers.UserProductFavoriteMapper;
import com.simlect.utils.StringTools;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户 Agent 内部接口控制器。
 * <p>
 * 供 Simlect-agent 调用：画像源数据聚合、画像读写、地址列表、签到状态与最近浏览商品。
 * 所有查询均以请求体 userId 为唯一归属，不跨用户返回数据。
 * </p>
 */
@RestController
@RequestMapping("/internal/user/agent")
public class UserAgentInternalController extends ABaseController {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int TOP_LIMIT = 20;
    private static final int KEYWORD_LIMIT = 10;

    @Resource
    private UserBrowseHistoryMapper<UserBrowseHistory, UserBrowseHistoryQuery> userBrowseHistoryMapper;
    @Resource
    private UserProductFavoriteMapper<UserProductFavorite, UserProductFavoriteQuery> userProductFavoriteMapper;
    @Resource
    private UserInfoService userInfoService;
    @Resource
    private UserMemberProfileService userMemberProfileService;
    @Resource
    private UserAddressService userAddressService;
    @Resource
    private UserAiProfileService userAiProfileService;
    @Resource
    private SignService signService;
    @Resource
    private SignSummaryService signSummaryService;
    @Resource
    private SignSupplementUsedMapper signSupplementUsedMapper;
    @Resource
    private ProductFeignSupport productFeignSupport;
    @Resource
    private SearchProfileFeignClient searchProfileFeignClient;
    @Resource
    private CouponProfileFeignClient couponProfileFeignClient;

    /**
     * 查询用户最近一次浏览的商品 ID。
     */
    @PostMapping("/latestBrowseProductId")
    public ResponseVO<Map<String, String>> latestBrowseProductId(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        if (StringTools.isEmpty(userId)) {
            return getSuccessResponseVO(null);
        }
        UserBrowseHistoryQuery q = new UserBrowseHistoryQuery();
        q.setUserId(userId);
        q.setOrderBy("u.browse_time desc");
        q.setSimplePage(new SimplePage(0, 1));
        List<UserBrowseHistory> list = userBrowseHistoryMapper.selectList(q);
        if (list == null || list.isEmpty() || StringTools.isEmpty(list.get(0).getProductId())) {
            return getSuccessResponseVO(null);
        }
        Map<String, String> data = new LinkedHashMap<>();
        data.put("productId", list.get(0).getProductId());
        return getSuccessResponseVO(data);
    }

    /**
     * 聚合画像源数据：基础资料、会员、签到、浏览 Top、收藏 Top、搜索词 Top、券统计。
     */
    @PostMapping("/profileSource")
    public ResponseVO<Map<String, Object>> profileSource(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        if (StringTools.isEmpty(userId)) {
            return getSuccessResponseVO(null);
        }
        UserInfo user = userInfoService.getUserInfoByUserId(userId);
        if (user == null) {
            return getSuccessResponseVO(null);
        }
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("user", buildUserSource(user, userId, today));
        result.put("browseTop", buildBrowseTop(userId));
        result.put("favoritesTop", buildFavoritesTop(userId));
        result.put("recentKeywords", fetchRecentKeywords(userId));
        result.put("coupons", buildCouponStats(userId));
        return getSuccessResponseVO(result);
    }

    /**
     * 读取用户画像。
     */
    @PostMapping("/profile/get")
    public ResponseVO<UserAiProfile> getProfile(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        if (StringTools.isEmpty(userId)) {
            return getSuccessResponseVO(null);
        }
        return getSuccessResponseVO(userAiProfileService.getProfile(userId));
    }

    /**
     * 保存（覆盖）用户画像；版本号由数据库自增。
     */
    @PostMapping("/profile/save")
    public ResponseVO<UserAiProfile> saveProfile(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        String profileJson = str(body, "profileJson");
        if (StringTools.isEmpty(userId) || StringTools.isEmpty(profileJson)) {
            return getSuccessResponseVO(null);
        }
        UserAiProfile profile = new UserAiProfile();
        profile.setUserId(userId);
        profile.setProfileJson(profileJson);
        profile.setProfileText(str(body, "profileText"));
        profile.setSourceHash(str(body, "sourceHash"));
        profile.setModel(str(body, "model"));
        return getSuccessResponseVO(userAiProfileService.saveProfile(profile));
    }

    /**
     * 清空用户画像（DB + Redis 缓存）。
     */
    @PostMapping("/profile/clear")
    public ResponseVO<Void> clearProfile(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        if (!StringTools.isEmpty(userId)) {
            userAiProfileService.clearProfile(userId);
        }
        return getSuccessResponseVO(null);
    }

    /**
     * 当前用户地址列表：默认地址优先，只返回归属字段。
     */
    @PostMapping("/address/list")
    public ResponseVO<List<Map<String, Object>>> listAddresses(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        if (StringTools.isEmpty(userId)) {
            return getSuccessResponseVO(Collections.emptyList());
        }
        UserAddressQuery query = new UserAddressQuery();
        query.setUserId(userId);
        query.setOrderBy("default_type desc, address_id desc");
        List<UserAddress> list = userAddressService.findListByParam(query);
        List<Map<String, Object>> result = new ArrayList<>();
        if (list != null) {
            for (UserAddress address : list) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("addressId", address.getAddressId());
                item.put("addressee", address.getAddressee());
                item.put("phone", address.getPhone());
                item.put("address", address.getAddress());
                item.put("defaultType", address.getDefaultType());
                result.add(item);
            }
        }
        return getSuccessResponseVO(result);
    }

    /**
     * 当月签到状态：日历、连续/累计天数、今日是否已签、补签已用次数。
     */
    @PostMapping("/signStatus")
    public ResponseVO<Map<String, Object>> signStatus(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        if (StringTools.isEmpty(userId)) {
            return getSuccessResponseVO(null);
        }
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        String yearMonth = str(body, "yearMonth");
        if (StringTools.isEmpty(yearMonth)) {
            yearMonth = today.format(MONTH);
        }
        SignDataVO calendar = signService.getSignCalendar(userId, yearMonth);
        String todayKey = today.format(DAY);
        boolean todaySigned = calendar.getSignDays() != null && calendar.getSignDays().contains(todayKey);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("yearMonth", yearMonth);
        result.put("signDays", calendar.getSignDays() == null ? Collections.emptyList() : calendar.getSignDays());
        result.put("continuousDays", calendar.getContinuousDays());
        result.put("totalSignDays", calendar.getTotalSignDays());
        result.put("todaySigned", todaySigned);
        result.put("supplementUsed", nullToZero(signSupplementUsedMapper.countByUserId(userId)));
        return getSuccessResponseVO(result);
    }

    private Map<String, Object> buildUserSource(UserInfo user, String userId, LocalDate today) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userId", userId);
        map.put("nickName", user.getNickName());
        map.put("sex", user.getSex());
        map.put("joinDays", joinDays(user.getJoinTime(), today));
        UserMemberProfile member = userMemberProfileService.getOrInitProfile(userId);
        map.put("levelCode", member == null ? null : member.getLevelCode());
        map.put("levelName", member == null ? null : member.getLevelName());
        map.put("growthValue", member == null ? null : member.getGrowthValue());
        SignSummarySnapshot summary = signSummaryService.load(userId, today);
        map.put("continuousSignDays", summary.continuousDays());
        map.put("totalSignDays", summary.totalSignDays());
        map.put("supplementUsed", summary.usedCount());
        return map;
    }

    private List<Map<String, Object>> buildBrowseTop(String userId) {
        List<UserBrowseHistory> list = userBrowseHistoryMapper.selectTopByUserId(userId, TOP_LIMIT);
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, ProductInfoSnapshotVO> productMap = loadProductMap(
                list.stream().map(UserBrowseHistory::getProductId).toList());
        List<Map<String, Object>> result = new ArrayList<>();
        for (UserBrowseHistory history : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("productId", history.getProductId());
            ProductInfoSnapshotVO product = productMap.get(history.getProductId());
            item.put("productName", product == null ? null : product.getProductName());
            item.put("browseCount", nullToZero(history.getBrowseCount()));
            item.put("browseTime", formatDate(history.getBrowseTime()));
            result.add(item);
        }
        return result;
    }

    private List<Map<String, Object>> buildFavoritesTop(String userId) {
        UserProductFavoriteQuery query = new UserProductFavoriteQuery();
        query.setUserId(userId);
        query.setOrderBy("create_time desc");
        query.setSimplePage(new SimplePage(0, TOP_LIMIT));
        List<UserProductFavorite> list = userProductFavoriteMapper.selectList(query);
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, ProductInfoSnapshotVO> productMap = loadProductMap(
                list.stream().map(UserProductFavorite::getProductId).toList());
        List<Map<String, Object>> result = new ArrayList<>();
        for (UserProductFavorite favorite : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("productId", favorite.getProductId());
            ProductInfoSnapshotVO product = productMap.get(favorite.getProductId());
            item.put("productName", product == null ? null : product.getProductName());
            item.put("createTime", formatDate(favorite.getCreateTime()));
            result.add(item);
        }
        return result;
    }

    private Map<String, ProductInfoSnapshotVO> loadProductMap(List<String> productIds) {
        try {
            return productFeignSupport.toProductInfoMap(productFeignSupport.snapshotBatch(productIds));
        } catch (Exception e) {
            // 商品服务不可用时降级为只有 productId，不阻断画像源聚合
            return Collections.emptyMap();
        }
    }

    private List<Map<String, Object>> fetchRecentKeywords(String userId) {
        try {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("userId", userId);
            request.put("limit", KEYWORD_LIMIT);
            ResponseVO<List<Map<String, Object>>> response = searchProfileFeignClient.recentKeywords(request);
            return response == null || response.getData() == null ? Collections.emptyList() : response.getData();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private Map<String, Object> buildCouponStats(String userId) {
        Map<String, Object> stats = new LinkedHashMap<>();
        int unused = 0;
        int expiring = 0;
        try {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("userId", userId);
            ResponseVO<List<Map<String, Object>>> response = couponProfileFeignClient.listUserCoupons(request);
            List<Map<String, Object>> list = response == null ? null : response.getData();
            if (list != null) {
                Date now = new Date();
                Date deadline = new Date(now.getTime() + 7L * 24 * 60 * 60 * 1000);
                for (Map<String, Object> coupon : list) {
                    if (!isUnusedCoupon(coupon.get("status"))) {
                        continue;
                    }
                    unused++;
                    Date end = toDate(coupon.get("validEndTime"));
                    if (end != null && !end.before(now) && !end.after(deadline)) {
                        expiring++;
                    }
                }
            }
        } catch (Exception e) {
            // 券统计为可选增强，失败不影响画像主流程
        }
        stats.put("unusedCount", unused);
        stats.put("expiringSoonCount", expiring);
        return stats;
    }

    private static boolean isUnusedCoupon(Object status) {
        return status instanceof Number && ((Number) status).intValue() == 0;
    }

    private static Date toDate(Object value) {
        if (value instanceof Date date) {
            return date;
        }
        if (value instanceof Number number) {
            return new Date(number.longValue());
        }
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Date.from(LocalDateTime.parse(text.replace('T', ' '), DT)
                    .atZone(BUSINESS_ZONE).toInstant());
        } catch (Exception e) {
            return null;
        }
    }

    private static int joinDays(Date joinTime, LocalDate today) {
        if (joinTime == null) {
            return 0;
        }
        LocalDate joinDate = LocalDateTime.ofInstant(joinTime.toInstant(), BUSINESS_ZONE).toLocalDate();
        long days = ChronoUnit.DAYS.between(joinDate, today);
        return days < 0 ? 0 : (int) days;
    }

    private static int nullToZero(Integer value) {
        return value == null ? 0 : value;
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
}
