package com.simlect.api.vo;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 批量查询商品可用库存响应，items 为每个商品的 sku_stock 求和。
 */
public class StockBatchGetVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private List<ProductTotalStockVO> items = new ArrayList<>();

    public List<ProductTotalStockVO> getItems() {
        return items;
    }

    public void setItems(List<ProductTotalStockVO> items) {
        this.items = items;
    }
}
