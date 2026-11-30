package com.simlect.api.dto;

import java.io.Serializable;
import java.util.List;

/**
 * 批量查询商品可用库存请求。
 * <p>支持 {@code productIds} 直接按商品聚合，或 {@code items} 按 SKU 反推商品。</p>
 */
public class StockBatchGetDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private List<String> productIds;

    private List<SkuStockQueryDTO> items;

    public List<String> getProductIds() {
        return productIds;
    }

    public void setProductIds(List<String> productIds) {
        this.productIds = productIds;
    }

    public List<SkuStockQueryDTO> getItems() {
        return items;
    }

    public void setItems(List<SkuStockQueryDTO> items) {
        this.items = items;
    }
}
