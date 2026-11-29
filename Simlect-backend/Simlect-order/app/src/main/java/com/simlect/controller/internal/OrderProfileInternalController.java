package com.simlect.controller.internal;

import com.simlect.api.enums.OrderStatusEnum;
import com.simlect.biz.OrderInfoService;
import com.simlect.controller.ABaseController;
import com.simlect.entity.po.OrderInfo;
import com.simlect.entity.po.OrderItem;
import com.simlect.entity.query.OrderInfoQuery;
import com.simlect.entity.vo.ResponseVO;
import com.simlect.utils.StringTools;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 订单画像统计内部接口。
 * <p>只读聚合当前用户订单，不改变订单状态机、支付、退款逻辑。</p>
 */
@RestController
@RequestMapping("/internal/order/agent")
public class OrderProfileInternalController extends ABaseController {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int DEFAULT_DAYS = 180;
    private static final int RECENT_ITEM_DAYS = 90;
    private static final int RECENT_ITEM_LIMIT = 100;

    /** 计入消费/已支付订单的状态。 */
    private static final Set<Integer> PAID_STATUS = Set.of(
            OrderStatusEnum.PAID.getStatus(),
            OrderStatusEnum.SHIPPED.getStatus(),
            OrderStatusEnum.COMPLETED.getStatus(),
            OrderStatusEnum.PARTIALLY_REFUNDED.getStatus(),
            OrderStatusEnum.WAIT_COMMENT.getStatus()
    );

    private static final Integer[] VISIBLE_STATUS = new Integer[]{
            OrderStatusEnum.WAIT_PAYMENT.getStatus(),
            OrderStatusEnum.PAID.getStatus(),
            OrderStatusEnum.SHIPPED.getStatus(),
            OrderStatusEnum.COMPLETED.getStatus(),
            OrderStatusEnum.CANCELLED.getStatus(),
            OrderStatusEnum.CLOSED.getStatus(),
            OrderStatusEnum.REFUNDED.getStatus(),
            OrderStatusEnum.PARTIALLY_REFUNDED.getStatus(),
            OrderStatusEnum.WAIT_COMMENT.getStatus()
    };

    @Resource
    private OrderInfoService orderInfoService;

    /**
     * 订单聚合统计：订单数、已支付订单数、消费总额、客单价、最近下单距今天数、最近 90 天商品快照。
     */
    @PostMapping("/profileStats")
    public ResponseVO<Map<String, Object>> profileStats(@RequestBody Map<String, Object> body) {
        String userId = str(body, "userId");
        if (StringTools.isEmpty(userId)) {
            return getSuccessResponseVO(null);
        }
        int days = clamp(intVal(body.get("days"), DEFAULT_DAYS), 1, 730);
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        OrderInfoQuery query = new OrderInfoQuery();
        query.setUserId(userId);
        query.setQueryItems(true);
        query.setOrderStatusList(VISIBLE_STATUS);
        query.setOrderTimeStart(now.minusDays(days).format(DT));
        query.setOrderBy("o.order_time desc");
        List<OrderInfo> orders = orderInfoService.findListByParam(query);
        if (orders == null) {
            orders = new ArrayList<>();
        }

        int orderCount = orders.size();
        int paidOrderCount = 0;
        BigDecimal totalSpend = BigDecimal.ZERO;
        List<Map<String, Object>> recentItems = new ArrayList<>();
        LocalDate today = now.toLocalDate();
        LocalDateTime recentFrom = now.minusDays(RECENT_ITEM_DAYS);
        Integer lastOrderDaysAgo = null;

        for (OrderInfo order : orders) {
            if (lastOrderDaysAgo == null && order.getOrderTime() != null) {
                LocalDate orderDate = LocalDateTime.ofInstant(order.getOrderTime().toInstant(), BUSINESS_ZONE)
                        .toLocalDate();
                long gap = ChronoUnit.DAYS.between(orderDate, today);
                lastOrderDaysAgo = gap < 0 ? 0 : (int) gap;
            }
            boolean paid = PAID_STATUS.contains(order.getOrderStatus());
            if (paid) {
                paidOrderCount++;
                if (order.getAmount() != null) {
                    totalSpend = totalSpend.add(order.getAmount());
                }
            }
            LocalDateTime orderTime = order.getOrderTime() == null ? null
                    : LocalDateTime.ofInstant(order.getOrderTime().toInstant(), BUSINESS_ZONE);
            if (orderTime == null || orderTime.isBefore(recentFrom) || recentItems.size() >= RECENT_ITEM_LIMIT) {
                continue;
            }
            if (order.getOrderItemList() != null) {
                for (OrderItem item : order.getOrderItemList()) {
                    if (recentItems.size() >= RECENT_ITEM_LIMIT) {
                        break;
                    }
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("productId", item.getProductId());
                    row.put("productName", item.getProductName());
                    row.put("buyCount", item.getBuyCount());
                    row.put("itemAmount", item.getItemAmount());
                    row.put("orderTime", orderTime.format(DT));
                    recentItems.add(row);
                }
            }
        }

        BigDecimal avgOrderAmount = paidOrderCount == 0
                ? BigDecimal.ZERO
                : totalSpend.divide(BigDecimal.valueOf(paidOrderCount), 2, RoundingMode.HALF_UP);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderCount", orderCount);
        result.put("paidOrderCount", paidOrderCount);
        result.put("totalSpend", totalSpend);
        result.put("avgOrderAmount", avgOrderAmount);
        result.put("lastOrderDaysAgo", lastOrderDaysAgo);
        result.put("recentItems", recentItems);
        return getSuccessResponseVO(result);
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
}
