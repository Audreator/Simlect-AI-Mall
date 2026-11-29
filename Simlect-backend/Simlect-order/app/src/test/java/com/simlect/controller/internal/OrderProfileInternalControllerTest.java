package com.simlect.controller.internal;

import com.simlect.api.enums.OrderStatusEnum;
import com.simlect.biz.OrderInfoService;
import com.simlect.entity.po.OrderInfo;
import com.simlect.entity.po.OrderItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class OrderProfileInternalControllerTest {

    @Mock
    private OrderInfoService orderInfoService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        OrderProfileInternalController controller = new OrderProfileInternalController();
        ReflectionTestUtils.setField(controller, "orderInfoService", orderInfoService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    private OrderInfo order(int status, String amount, Date time, String productId) {
        OrderInfo order = new OrderInfo();
        order.setOrderStatus(status);
        order.setAmount(new BigDecimal(amount));
        order.setOrderTime(time);
        OrderItem item = new OrderItem();
        item.setProductId(productId);
        item.setProductName("商品" + productId);
        item.setBuyCount(2);
        item.setItemAmount(new BigDecimal("10.00"));
        order.setOrderItemList(List.of(item));
        return order;
    }

    @Test
    void profileStats_aggregatesPaidOrdersOnly() throws Exception {
        Date now = new Date();
        when(orderInfoService.findListByParam(any())).thenReturn(List.of(
                order(OrderStatusEnum.PAID.getStatus(), "100.00", now, "P1"),
                order(OrderStatusEnum.CANCELLED.getStatus(), "50.00", now, "P2")
        ));

        mockMvc.perform(post("/internal/order/agent/profileStats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"U1\",\"days\":180}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderCount").value(2))
                .andExpect(jsonPath("$.data.paidOrderCount").value(1))
                .andExpect(jsonPath("$.data.totalSpend").value(100.0))
                .andExpect(jsonPath("$.data.avgOrderAmount").value(100.0))
                .andExpect(jsonPath("$.data.recentItems.length()").value(2));
    }

    @Test
    void profileStats_emptyUserId_returnsNull() throws Exception {
        mockMvc.perform(post("/internal/order/agent/profileStats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());

        verifyNoInteractions(orderInfoService);
    }
}
