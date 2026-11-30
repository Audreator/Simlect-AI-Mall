package com.simlect.controller;

import com.simlect.component.EsSearchComponent;
import com.simlect.entity.vo.ResponseVO;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * 商品关键词搜索兼容入口：承接原 /api/product/search 调用（Web 端与缓存前端）。
 * 实际检索走 Search 模块的 ES 索引。
 */
@RestController
@RequestMapping("/product")
public class ProductSearchController extends ABaseController {

    @Resource
    private EsSearchComponent esSearchComponent;

    @PostMapping("/search")
    public ResponseVO search(String keyWords,
                             BigDecimal priceFrom,
                             BigDecimal priceTo,
                             String sortType,
                             String sortField,
                             Integer pageNo,
                             String categoryId) {
        return getSuccessResponseVO(esSearchComponent.searchProducts(
                keyWords == null ? "" : keyWords,
                priceFrom,
                priceTo,
                sortType,
                sortField,
                pageNo,
                categoryId));
    }
}
