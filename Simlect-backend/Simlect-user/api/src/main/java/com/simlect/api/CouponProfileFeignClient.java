package com.simlect.api;

import com.simlect.entity.vo.ResponseVO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

/**
 * 用户服务调用 simlect-coupon 内部接口的 Feign 契约。
 * <p>画像源数据中的券统计为可选增强，调用失败不影响主流程。</p>
 */
@FeignClient(name = "simlect-coupon", contextId = "couponProfileFeignClient", path = "/internal/coupon/agent")
public interface CouponProfileFeignClient {

    @PostMapping("/listUserCoupons")
    ResponseVO<List<Map<String, Object>>> listUserCoupons(@RequestBody Map<String, Object> body);
}
