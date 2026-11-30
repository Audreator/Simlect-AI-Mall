package com.simlect.controller.admin;

import com.simlect.biz.ProductInfoService;
import com.simlect.controller.admin.ABaseController;
import com.simlect.entity.po.ProductInfo;
import com.simlect.entity.query.ProductInfoQuery;
import com.simlect.entity.vo.ResponseVO;
import com.simlect.exception.BusinessException;
import com.simlect.utils.StringTools;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 商品品牌复核后台接口。
 * <p>只处理 brand_status=1（待复核）的商品：通过置 2，驳回置 3。
 * 品牌处于待复核/已驳回时不会写入 ES/RAG 筛选 metadata。</p>
 */
@RestController
@RequestMapping("/admin/productInfo/brand")
public class ProductBrandController extends ABaseController {

    private static final int STATUS_PENDING = 1;
    private static final int STATUS_APPROVED = 2;
    private static final int STATUS_REJECTED = 3;

    @Resource
    private ProductInfoService productInfoService;

    /**
     * 待复核品牌分页列表。
     */
    @PostMapping("/loadReviewList")
    public ResponseVO loadReviewList(ProductInfoQuery query) {
        if (query == null) {
            query = new ProductInfoQuery();
        }
        query.setBrandStatus(STATUS_PENDING);
        query.setBrandMissing(null);
        query.setOrderBy("create_time asc");
        return getSuccessResponseVO(productInfoService.findListByPage(query));
    }

    /**
     * 通过复核；brand 非空时使用管理员修改后的品牌。
     */
    @PostMapping("/approve")
    public ResponseVO approve(@NotEmpty String productId, String brand) {
        ProductInfo existing = requirePending(productId);
        String finalBrand = StringTools.isEmpty(brand) ? existing.getBrand() : brand.trim();
        if (StringTools.isEmpty(finalBrand)) {
            throw new BusinessException("品牌不能为空，请使用「修改后通过」填写品牌");
        }
        productInfoService.updateProductBrand(productId, finalBrand, STATUS_APPROVED);
        return getSuccessResponseVO(null);
    }

    /**
     * 驳回品牌。
     */
    @PostMapping("/reject")
    public ResponseVO reject(@NotEmpty String productId) {
        ProductInfo existing = requirePending(productId);
        productInfoService.updateProductBrand(productId, existing.getBrand(), STATUS_REJECTED);
        return getSuccessResponseVO(null);
    }

    /**
     * 批量通过（逐条保留原品牌）。
     */
    @PostMapping("/batchApprove")
    public ResponseVO batchApprove(@RequestBody Map<String, Object> body) {
        Object raw = body == null ? null : body.get("productIds");
        List<String> productIds = new ArrayList<>();
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item != null) {
                    productIds.add(String.valueOf(item));
                }
            }
        }
        for (String productId : productIds) {
            ProductInfo existing = productInfoService.getProductInfoByProductId(productId);
            if (existing != null && Integer.valueOf(STATUS_PENDING).equals(existing.getBrandStatus())) {
                productInfoService.updateProductBrand(productId, existing.getBrand(), STATUS_APPROVED);
            }
        }
        return getSuccessResponseVO(null);
    }

    private ProductInfo requirePending(String productId) {
        ProductInfo existing = productInfoService.getProductInfoByProductId(productId);
        if (existing == null) {
            throw new BusinessException("商品不存在");
        }
        if (!Integer.valueOf(STATUS_PENDING).equals(existing.getBrandStatus())) {
            throw new BusinessException("该商品品牌不在待复核状态");
        }
        return existing;
    }
}
