-- Simlect 单体：旧库 eshop -> 新库 simlect 全量迁移（幂等）
-- 前提：已创建 simlect 库并执行 00_simlect_all.sql；本脚本不修改 eshop。
SET FOREIGN_KEY_CHECKS=0;
SET NAMES utf8mb4;

INSERT IGNORE INTO simlect.`admin_audit_log` (`id`, `operator`, `action`, `target_user_id`, `detail`, `create_time`) SELECT `id`, `operator`, `action`, `target_user_id`, `detail`, `create_time` FROM eshop.`admin_audit_log`;
INSERT IGNORE INTO simlect.`agent_message` (`message_id`, `assistant_message`, `user_message`, `send_time`, `user_id`, `status`, `biz_type`, `biz_data`) SELECT `message_id`, `assistant_message`, `user_message`, `send_time`, `user_id`, `status`, `biz_type`, `biz_data` FROM eshop.`agent_message`;
INSERT IGNORE INTO simlect.`agent_session_memory` (`user_id`, `summary_json`, `state_json`, `turn_count`, `updated_at`) SELECT `user_id`, `summary_json`, `state_json`, `turn_count`, `updated_at` FROM eshop.`agent_session_memory`;
INSERT IGNORE INTO simlect.`comment_report` (`report_id`, `order_id`, `product_id`, `reporter_user_id`, `reason`, `detail`, `comment_snapshot`, `status`, `report_time`, `handle_time`, `handle_remark`) SELECT `report_id`, `order_id`, `product_id`, `reporter_user_id`, `reason`, `detail`, `comment_snapshot`, `status`, `report_time`, `handle_time`, `handle_remark` FROM eshop.`comment_report`;
INSERT IGNORE INTO simlect.`discount_coupon` (`coupon_id`, `coupon_name`, `coupon_type`, `threshold_amount`, `discount_amount`, `discount_rate`, `total_count`, `remain_count`, `valid_start_time`, `valid_end_time`, `status`, `rushingStatus`, `rushing_start_time`, `rushing_end_time`, `create_time`, `update_time`) SELECT `coupon_id`, `coupon_name`, `coupon_type`, `threshold_amount`, `discount_amount`, `discount_rate`, `total_count`, `remain_count`, `valid_start_time`, `valid_end_time`, `status`, `rushingStatus`, `rushing_start_time`, `rushing_end_time`, `create_time`, `update_time` FROM eshop.`discount_coupon`;
INSERT IGNORE INTO simlect.`image_moderation_record` (`record_id`, `user_id`, `user_ip`, `image_path`, `scene`, `order_id`, `conclusion_type`, `conclusion`, `baidu_response`, `status`, `create_time`, `handle_time`, `handle_remark`) SELECT `record_id`, `user_id`, `user_ip`, `image_path`, `scene`, `order_id`, `conclusion_type`, `conclusion`, `baidu_response`, `status`, `create_time`, `handle_time`, `handle_remark` FROM eshop.`image_moderation_record`;
INSERT IGNORE INTO simlect.`mq_compensation_log` (`log_id`, `idempotency_key`, `exchange`, `routing_key`, `biz_scene`, `payload_json`, `reliability_level`, `error_message`, `retry_count`, `status`, `create_time`, `update_time`, `handle_time`, `handle_remark`) SELECT `log_id`, `idempotency_key`, `exchange`, `routing_key`, `biz_scene`, `payload_json`, `reliability_level`, `error_message`, `retry_count`, `status`, `create_time`, `update_time`, `handle_time`, `handle_remark` FROM eshop.`mq_compensation_log`;
INSERT IGNORE INTO simlect.`order_comment` (`order_id`, `product_id`, `comment_content`, `comment_time`, `comment_images`, `star`, `comment_biz_reply`, `recomment_content`, `recomment_time`, `recomment_images`, `user_id`, `property_info`, `status`) SELECT `order_id`, `product_id`, `comment_content`, `comment_time`, `comment_images`, `star`, `comment_biz_reply`, `recomment_content`, `recomment_time`, `recomment_images`, `user_id`, `property_info`, `status` FROM eshop.`order_comment`;
INSERT IGNORE INTO simlect.`order_coupon_rel` (`id`, `order_id`, `user_coupon_id`, `coupon_id`, `discount_amount`, `create_time`) SELECT `id`, `order_id`, `user_coupon_id`, `coupon_id`, `discount_amount`, `create_time` FROM eshop.`order_coupon_rel`;
INSERT IGNORE INTO simlect.`order_info` (`order_id`, `amount`, `goods_amount`, `discount_amount`, `coupon_discount`, `user_coupon_id`, `coupon_id`, `user_id`, `order_time`, `order_status`, `pay_channel`, `pay_scene`, `pay_order_id`, `channel_order_Id`, `comment_status`, `subject`) SELECT `order_id`, `amount`, `goods_amount`, `discount_amount`, `coupon_discount`, `user_coupon_id`, `coupon_id`, `user_id`, `order_time`, `order_status`, `pay_channel`, `pay_scene`, `pay_order_id`, `channel_order_Id`, `comment_status`, `subject` FROM eshop.`order_info`;
INSERT IGNORE INTO simlect.`order_item` (`order_item_id`, `order_id`, `cover`, `product_id`, `product_name`, `property_value_id_hash`, `property_info`, `item_amount`, `buy_count`, `order_item_status`, `remark`, `refund_order_id`) SELECT `order_item_id`, `order_id`, `cover`, `product_id`, `product_name`, `property_value_id_hash`, `property_info`, `item_amount`, `buy_count`, `order_item_status`, `remark`, `refund_order_id` FROM eshop.`order_item`;
INSERT IGNORE INTO simlect.`order_logistics_info` (`order_id`, `user_id`, `logistics_no`, `logistics_company`, `sender_name`, `sender_phone`, `sender_address`, `receiver_name`, `receiver_phone`, `receiver_address`, `logistics_status`) SELECT `order_id`, `user_id`, `logistics_no`, `logistics_company`, `sender_name`, `sender_phone`, `sender_address`, `receiver_name`, `receiver_phone`, `receiver_address`, `logistics_status` FROM eshop.`order_logistics_info`;
INSERT IGNORE INTO simlect.`order_logistics_info_record` (`record_id`, `order_id`, `record_time`, `record_address`) SELECT `record_id`, `order_id`, `record_time`, `record_address` FROM eshop.`order_logistics_info_record`;
INSERT IGNORE INTO simlect.`pay_trade_record` (`trade_id`, `order_id`, `user_id`, `pay_order_id`, `channel_order_id`, `pay_channel`, `pay_amount`, `trade_status`, `pay_time`, `create_time`) SELECT `trade_id`, `order_id`, `user_id`, `pay_order_id`, `channel_order_id`, `pay_channel`, `pay_amount`, `trade_status`, `pay_time`, `create_time` FROM eshop.`pay_trade_record`;
INSERT IGNORE INTO simlect.`product_cart` (`cart_id`, `user_id`, `product_id`, `property_value_ids`, `property_value_id_hash`, `buy_count`, `last_update_time`, `create_time`) SELECT `cart_id`, `user_id`, `product_id`, `property_value_ids`, `property_value_id_hash`, `buy_count`, `last_update_time`, `create_time` FROM eshop.`product_cart`;
INSERT IGNORE INTO simlect.`product_info` (`product_id`, `product_name`, `product_desc`, `cover`, `create_time`, `category_id`, `p_category_id`, `status`, `min_price`, `max_price`, `total_sale`, `commend_type`) SELECT `product_id`, `product_name`, `product_desc`, `cover`, `create_time`, `category_id`, `p_category_id`, `status`, `min_price`, `max_price`, `total_sale`, `commend_type` FROM eshop.`product_info`;
INSERT IGNORE INTO simlect.`product_property_value` (`product_id`, `property_id`, `property_name`, `property_sort`, `cover_type`, `property_value_id`, `property_cover`, `property_value`, `property_remark`, `sort`) SELECT `product_id`, `property_id`, `property_name`, `property_sort`, `cover_type`, `property_value_id`, `property_cover`, `property_value`, `property_remark`, `sort` FROM eshop.`product_property_value`;
INSERT IGNORE INTO simlect.`product_sku` (`product_id`, `property_value_id_hash`, `property_value_ids`, `price`, `sort`) SELECT `product_id`, `property_value_id_hash`, `property_value_ids`, `price`, `sort` FROM eshop.`product_sku`;
INSERT IGNORE INTO simlect.`rag_question` (`question_id`, `question`, `similar_question`, `answer`, `create_time`) SELECT `question_id`, `question`, `similar_question`, `answer`, `create_time` FROM eshop.`rag_question`;
INSERT IGNORE INTO simlect.`search_hot_keyword` (`keyword`, `sort`, `status`, `update_time`) SELECT `keyword`, `sort`, `status`, `update_time` FROM eshop.`search_hot_keyword`;
INSERT IGNORE INTO simlect.`sensitive_word` (`id`, `word`, `replace_word`, `status`, `create_time`, `update_time`) SELECT `id`, `word`, `replace_word`, `status`, `create_time`, `update_time` FROM eshop.`sensitive_word`;
INSERT IGNORE INTO simlect.`statistics_info` (`statistics_date`, `data_type`, `data_value`) SELECT `statistics_date`, `data_type`, `data_value` FROM eshop.`statistics_info`;
INSERT IGNORE INTO simlect.`sys_category` (`category_id`, `category_name`, `p_category_id`, `sort`) SELECT `category_id`, `category_name`, `p_category_id`, `sort` FROM eshop.`sys_category`;
INSERT IGNORE INTO simlect.`sys_product_property` (`property_id`, `property_name`, `p_category_id`, `category_id`, `property_sort`, `cover_type`) SELECT `property_id`, `property_name`, `p_category_id`, `category_id`, `property_sort`, `cover_type` FROM eshop.`sys_product_property`;
INSERT IGNORE INTO simlect.`user_address` (`address_id`, `user_id`, `address`, `addressee`, `phone`, `default_type`) SELECT `address_id`, `user_id`, `address`, `addressee`, `phone`, `default_type` FROM eshop.`user_address`;
INSERT IGNORE INTO simlect.`user_browse_history` (`history_id`, `user_id`, `product_id`, `browse_time`) SELECT `history_id`, `user_id`, `product_id`, `browse_time` FROM eshop.`user_browse_history`;
INSERT IGNORE INTO simlect.`user_coupon` (`user_coupon_id`, `user_id`, `coupon_id`, `receive_time`, `use_time`, `order_id`, `status`) SELECT `user_coupon_id`, `user_id`, `coupon_id`, `receive_time`, `use_time`, `order_id`, `status` FROM eshop.`user_coupon`;
INSERT IGNORE INTO simlect.`user_info` (`user_id`, `nick_name`, `avatar`, `email`, `password`, `sex`, `join_time`, `last_login_time`, `last_login_ip`, `status`) SELECT `user_id`, `nick_name`, `avatar`, `email`, `password`, `sex`, `join_time`, `last_login_time`, `last_login_ip`, `status` FROM eshop.`user_info`;
INSERT IGNORE INTO simlect.`user_member_profile` (`user_id`, `level_code`, `growth_value`, `level_name`, `update_time`) SELECT `user_id`, `level_code`, `growth_value`, `level_name`, `update_time` FROM eshop.`user_member_profile`;
INSERT IGNORE INTO simlect.`user_notification` (`notification_id`, `user_id`, `title`, `content`, `biz_type`, `biz_id`, `read_status`, `create_time`) SELECT `notification_id`, `user_id`, `title`, `content`, `biz_type`, `biz_id`, `read_status`, `create_time` FROM eshop.`user_notification`;
INSERT IGNORE INTO simlect.`user_product_favorite` (`favorite_id`, `user_id`, `product_id`, `create_time`) SELECT `favorite_id`, `user_id`, `product_id`, `create_time` FROM eshop.`user_product_favorite`;
INSERT IGNORE INTO simlect.`user_search_keyword` (`id`, `user_id`, `keyword`, `search_time`) SELECT `id`, `user_id`, `keyword`, `search_time` FROM eshop.`user_search_keyword`;
INSERT IGNORE INTO simlect.`user_sign_record` (`user_id`, `continuous_days`, `total_sign_days`, `used_count`) SELECT `user_id`, `continuous_days`, `total_sign_days`, `used_count` FROM eshop.`user_sign_record`;
INSERT IGNORE INTO simlect.`user_sign_record_detail` (`id`, `user_id`, `sign_date`, `sign_type`, `create_time`) SELECT `id`, `user_id`, `sign_date`, `sign_type`, `create_time` FROM eshop.`user_sign_record_detail`;

-- 库存：旧 product_sku.stock -> 新 sku_stock
INSERT IGNORE INTO simlect.sku_stock (product_id, property_value_id_hash, stock)
SELECT product_id, property_value_id_hash, stock FROM eshop.product_sku;

-- 签到位图：由旧按日明细重建
INSERT IGNORE INTO simlect.sign_bitmap (user_id, `year_month`, bits, update_time)
SELECT user_id, SUBSTR(sign_date, 1, 6),
       CAST(BIT_OR(1 << (CAST(SUBSTR(sign_date, 7, 2) AS UNSIGNED) - 1)) AS UNSIGNED),
       NOW()
FROM eshop.user_sign_record_detail
GROUP BY user_id, SUBSTR(sign_date, 1, 6);

-- 签到汇总：由旧 user_sign_record + 明细最近日期生成
INSERT IGNORE INTO simlect.user_sign_summary
    (user_id, continuous_days, total_sign_days, used_count, last_sign_date, update_time)
SELECT r.user_id, r.continuous_days, r.total_sign_days, r.used_count,
       (SELECT MAX(d.sign_date) FROM eshop.user_sign_record_detail d WHERE d.user_id = r.user_id COLLATE utf8mb4_general_ci),
       NOW()
FROM eshop.user_sign_record r;

-- 补签消耗明细：旧 sign_type=1 的明细
INSERT IGNORE INTO simlect.sign_supplement_used (user_id, sign_date, create_time)
SELECT user_id, sign_date, create_time FROM eshop.user_sign_record_detail WHERE sign_type = 1;

-- 补签额度迁移审计：used_count + 切流时补签明细数
INSERT IGNORE INTO simlect.sign_supplement_legacy_used
    (user_id, used_count, detail_count_at_cutover, source, update_time)
SELECT r.user_id, r.used_count,
       (SELECT COUNT(*) FROM eshop.user_sign_record_detail d
         WHERE d.user_id = r.user_id COLLATE utf8mb4_general_ci AND d.sign_type = 1),
       'eshop', NOW()
FROM eshop.user_sign_record r;

SET FOREIGN_KEY_CHECKS=1;
