USE simlect_product;

ALTER TABLE product_info
  ADD COLUMN brand VARCHAR(64) NULL COMMENT '品牌',
  ADD COLUMN brand_status TINYINT NOT NULL DEFAULT 0
    COMMENT '0未设置 1待复核 2已通过 3已驳回';

CREATE INDEX idx_product_brand_status ON product_info (brand_status);
CREATE INDEX idx_product_brand ON product_info (brand);
