-- Simlect 单体单库建表脚本（由 sql/ 下各领域脚本合并生成）
CREATE DATABASE IF NOT EXISTS simlect DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE simlect;

-- ===== 01_user.sql =====
USE simlect;

create table if not exists user_info
(
    user_id         varchar(10)          not null comment '用户id' primary key,
    nick_name       varchar(20)          not null comment '昵称',
    avatar          varchar(100)         null comment '头像',
    email           varchar(150)         not null comment '邮箱',
    password        varchar(100)         not null,
    sex             tinyint(1)           null comment '0:女 1:男 2:未知',
    join_time       datetime             not null comment '加入时间',
    last_login_time datetime             null comment '最后登录时间',
    last_login_ip   varchar(100)         null comment '最后登录IP',
    status          tinyint(1) default 1 not null comment '0:禁用 1:正常',
    constraint idx_key_email unique (email),
    constraint idx_nick_name unique (nick_name)
) comment '用户信息' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists user_address
(
    address_id   varchar(15)  not null comment '地址ID' primary key,
    user_id      varchar(15)  null comment '用户ID',
    address      varchar(300) null comment '详细地址',
    addressee    varchar(25)  null comment '收货人',
    phone        varchar(15)  null comment '手机号码',
    default_type tinyint      null comment '默认类型0:非默认  1:默认'
) collate = utf8mb4_general_ci row_format = DYNAMIC;
create index idx_user_id on user_address (user_id);

create table if not exists user_member_profile
(
    user_id      varchar(15)       not null primary key,
    level_code   tinyint default 1 not null comment '等级 1起',
    growth_value int     default 0 not null comment '成长值',
    level_name   varchar(30)       null,
    update_time  datetime          null
) comment '会员成长' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists user_sign_record
(
    user_id         varchar(15)   not null primary key,
    continuous_days int           not null comment '连续签到天数',
    total_sign_days int default 1 not null comment '总签到天数',
    used_count      int           not null comment '已使用补签次数'
) comment '签到记录' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists user_sign_record_detail
(
    id          bigint auto_increment comment '主键' primary key,
    user_id     varchar(32)       not null comment '用户ID',
    sign_date   char(8)           not null comment '签到日期 yyyyMMdd',
    sign_type   tinyint default 0 not null comment '0普通签到 1补签',
    create_time datetime          not null comment '创建时间',
    constraint uk_user_sign_date unique (user_id, sign_date)
) comment '用户签到明细' charset = utf8mb4;
create index idx_create_time on user_sign_record_detail (create_time);
create index idx_sign_date on user_sign_record_detail (sign_date);

create table if not exists sign_bitmap
(
    user_id     varchar(32)  not null comment '用户ID',
    `year_month` char(6)    not null comment '月份 yyyyMM',
    bits        int unsigned default 0 not null comment 'bit0 对应 1 日，最多使用低 31 位',
    update_time datetime     not null comment '更新时间',
    primary key (user_id, `year_month`)
) comment 'MySQL 权威签到位图' charset = utf8mb4;

create table if not exists sign_growth_record
(
    id          bigint auto_increment primary key,
    user_id     varchar(32) not null comment '用户ID',
    sign_date   char(8)     not null comment '签到日期 yyyyMMdd',
    amount      int         not null comment '本次成长值',
    create_time datetime    not null comment '创建时间',
    constraint uk_sign_growth_user_date unique (user_id, sign_date)
) comment '签到成长值幂等记录' charset = utf8mb4;

create table if not exists sign_supplement_used
(
    user_id     varchar(32) not null comment '用户ID',
    sign_date   char(8)     not null comment '补签日期 yyyyMMdd',
    create_time datetime    not null comment '创建时间',
    primary key (user_id, sign_date),
    key idx_supplement_user_time (user_id, create_time)
) comment '补签次数消耗记录' charset = utf8mb4;

create table if not exists sign_supplement_legacy_used
(
    user_id     varchar(32) not null comment '用户ID',
    used_count  int         not null comment '切换前已消耗补签总次数',
    detail_count_at_cutover int not null comment '切流时已有按日明细数',
    source      varchar(32) not null comment '迁移来源',
    update_time datetime    not null comment '迁移更新时间',
    primary key (user_id)
) comment '旧签到补签额度迁移审计' charset = utf8mb4;

create table if not exists user_sign_summary
(
    user_id         varchar(32) not null comment '用户ID',
    continuous_days int         not null default 0 comment '连续签到天数（截至 last_sign_date）',
    total_sign_days int         not null default 0 comment '累计签到天数',
    used_count      int         not null default 0 comment '已使用补签次数',
    last_sign_date  char(8)     null comment '最近一次签到/补签日期 yyyyMMdd，用于连续天数衰减判断',
    update_time     datetime    not null comment '更新时间',
    primary key (user_id)
) comment '签到汇总（派生缓存，可由位图重建）' charset = utf8mb4;

create table if not exists user_notification
(
    notification_id varchar(32)          not null primary key,
    user_id         varchar(15)          not null,
    title           varchar(100)         not null,
    content         varchar(500)         null,
    biz_type        varchar(30)          null comment 'order/coupon/system',
    biz_id          varchar(32)          null,
    read_status     tinyint(1) default 0 not null comment '0未读 1已读',
    create_time     datetime             not null
) comment '用户站内通知' collate = utf8mb4_general_ci row_format = DYNAMIC;
create index idx_notification_user_read on user_notification (user_id, read_status, create_time);

create table if not exists user_product_favorite
(
    favorite_id varchar(32) not null comment '收藏ID' primary key,
    user_id     varchar(15) not null comment '用户ID',
    product_id  varchar(15) not null comment '商品ID',
    create_time datetime    not null comment '收藏时间',
    constraint uk_favorite_user_product unique (user_id, product_id)
) comment '用户商品收藏' collate = utf8mb4_general_ci row_format = DYNAMIC;
create index idx_favorite_user_time on user_product_favorite (user_id, create_time);

create table if not exists user_browse_history
(
    history_id  bigint auto_increment comment '记录ID' primary key,
    user_id     varchar(15) not null comment '用户ID',
    product_id  varchar(15) not null comment '商品ID',
    browse_time datetime    not null comment '浏览时间',
    constraint uk_browse_user_product unique (user_id, product_id)
) comment '浏览足迹' collate = utf8mb4_general_ci row_format = DYNAMIC;
create index idx_browse_user_time on user_browse_history (user_id, browse_time);

-- 图像审核写入侧在 user 服务（见 ImageModeration*）；admin 可只读/复核
create table if not exists image_moderation_record
(
    record_id       int auto_increment comment '记录ID' primary key,
    user_id         varchar(32)   not null comment '上传用户ID',
    user_ip         varchar(64)   null comment '上传IP',
    image_path      varchar(512)  not null comment '图片相对路径',
    scene           varchar(32)   not null comment '场景：avatar/comment',
    order_id        varchar(32)   null comment '关联订单ID（评论场景）',
    conclusion_type int           null comment '百度结论类型 1合规 2不合规 3疑似 4失败',
    conclusion      varchar(128)  null comment '百度结论文案',
    baidu_response  text          null comment '百度原始响应摘要',
    status          int default 0 not null comment '0待人工复核 1已通过 2确认违规 3误报驳回',
    create_time     datetime      not null comment '创建时间',
    handle_time     datetime      null comment '处理时间',
    handle_remark   varchar(512)  null comment '处理备注'
) comment '图像内容审核记录' charset = utf8mb4;

-- ===== 02_product.sql =====
USE simlect;

create table if not exists product_info
(
    product_id    varchar(15)          not null comment '商品ID' primary key,
    product_name  varchar(200)         null comment '商品名称',
    product_desc  text                 null comment '商品描述',
    cover         varchar(500)         null comment '封面',
    create_time   datetime             null comment '创建时间',
    category_id   varchar(10)          null comment '分类ID',
    p_category_id varchar(10)          null comment '分类父ID',
    status        tinyint(1) default 0 null comment '-1:已删除 0:下架  1:上架',
    min_price     decimal(10, 2)       null comment '最低价格',
    max_price     decimal(10, 2)       null comment '最高价格',
    total_sale    int        default 0 null comment '销量',
    commend_type  tinyint(1) default 0 null comment '0:未推荐 1:已经推荐'
) comment '商品信息' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists product_property_value
(
    product_id        varchar(15)  not null comment '商品ID',
    property_id       varchar(10)  null comment '属性ID',
    property_name     varchar(30)  null comment '属性名称',
    property_sort     int          null comment '属性排序',
    cover_type        tinyint(1)   null comment '0:无需传封面 1:需传封面',
    property_value_id varchar(15)  not null,
    property_cover    varchar(60)  null comment '属性封面',
    property_value    varchar(100) null comment '属性值',
    property_remark   varchar(100) null comment '备注',
    sort              int          null comment '属性值排序',
    primary key (product_id, property_value_id)
) collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists product_sku
(
    product_id             varchar(15)    not null comment '商品ID',
    property_value_id_hash varchar(32)    not null comment '属性值id组hash',
    property_value_ids     varchar(500)   null comment '属性值id组',
    price                  decimal(10, 2) null comment '价格',
    sort                   int            null comment '排序',
    primary key (product_id, property_value_id_hash)
) comment 'SKU（库存已迁至 simlect.sku_stock）' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists sys_category
(
    category_id   varchar(5)             not null primary key,
    category_name varchar(100)           null,
    p_category_id varchar(5) default '0' null,
    sort          int        default 0   null
) collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists sys_product_property
(
    property_id   varchar(10)            not null comment '属性ID' primary key,
    property_name varchar(30)            null comment '属性名称',
    p_category_id varchar(5)             null comment '一级分类',
    category_id   varchar(5) default '0' null comment '二级分类',
    property_sort int                    null comment '排序',
    cover_type    tinyint(1)             null comment '0:无需传封面 1:需传封面'
) collate = utf8mb4_general_ci row_format = DYNAMIC;

-- ===== 03_stock.sql =====
USE simlect;
CREATE TABLE IF NOT EXISTS sku_stock (
    product_id             varchar(15)  NOT NULL COMMENT '商品ID',
    property_value_id_hash varchar(32)  NOT NULL COMMENT '属性值id组hash',
    stock                  int          NOT NULL COMMENT '库存',
    PRIMARY KEY (product_id, property_value_id_hash)
) COMMENT 'SKU库存（从 product_sku.stock 迁出）' COLLATE = utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS stock_change_operation (
    operation_id   varchar(128) NOT NULL COMMENT '业务幂等键',
    affected_rows  int          NULL COMMENT '完成时影响的SKU行数，NULL表示事务处理中，-1表示已取消墓碑',
    create_time    datetime     NOT NULL,
    update_time    datetime     NOT NULL,
    PRIMARY KEY (operation_id)
) COMMENT '库存批量变更幂等记录' COLLATE = utf8mb4_general_ci;

-- ===== 04_cart.sql =====
USE simlect;
create table if not exists product_cart
(
    cart_id                varchar(15)  not null comment '购物车ID' primary key,
    user_id                varchar(15)  null comment '用户ID',
    product_id             varchar(15)  not null comment '商品ID',
    property_value_ids     varchar(500) null comment '属性值id组',
    property_value_id_hash varchar(32)  null comment '属性值id组hash',
    buy_count              int          null comment '数量',
    add_price              decimal(10, 2) null comment '加入购物车时的单价',
    last_update_time       datetime     null comment '更新时间',
    create_time            datetime     null comment '创建时间',
    constraint idx_key unique (product_id, property_value_id_hash, user_id)
) comment '购物车' collate = utf8mb4_general_ci row_format = DYNAMIC;
create index idx_cart_user_time on product_cart (user_id, last_update_time);

-- ===== 05_order.sql =====
USE simlect;
create table if not exists order_info
(
    order_id         varchar(32)                 not null comment '订单ID' primary key,
    amount           decimal(10, 2)              null comment '金额',
    goods_amount     decimal(10, 2)              null comment '商品原价合计（未优惠）',
    discount_amount  decimal(10, 2) default 0.00 not null comment '优惠抵扣总额（券+活动等）',
    coupon_discount  decimal(10, 2) default 0.00 not null comment '优惠券抵扣金额',
    user_coupon_id   varchar(32)                 null comment '使用的用户券ID user_coupon.user_coupon_id',
    coupon_id        varchar(20)                 null comment '券模板ID discount_coupon.coupon_id',
    user_id          varchar(15)                 null comment '用户ID',
    order_time       datetime                    null comment '订单创建时间',
    order_status     tinyint(1)                  null comment '-1已删除 0:待付款 1:已付款待发货 2:已发货 3:已完成 4:已取消 5:已关闭 6:已退款 7:部分退款',
    pay_channel      varchar(10)                 null comment '支付通道',
    pay_scene        varchar(20)                 null comment '支付场景',
    pay_order_id     varchar(32)                 null comment '支付订单ID',
    channel_order_Id varchar(50)                 null comment '通道ID',
    comment_status   tinyint        default 0    null comment '评价状态 0:未评价 1:已评价 2:已追评',
    subject          varchar(200)                null comment '订单标题'
) comment '订单信息' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists order_item
(
    order_item_id          varchar(40)    not null comment '订单明细ID' primary key,
    order_id               varchar(32)    not null comment '订单ID',
    cover                  varchar(100)   null comment '封面',
    product_id             varchar(15)    not null comment '商品ID',
    product_name           varchar(200)   null comment '商品名称',
    property_value_id_hash varchar(32)    not null comment '属性值id组hash',
    property_info          varchar(150)   null comment '属性信息',
    item_amount            decimal(10, 2) null comment '价格',
    buy_count              int            null comment '数量',
    order_item_status      tinyint(1)     null comment '状态 1:正常 0:已退货',
    remark                 varchar(300)   null comment '备注',
    refund_order_id        varchar(32)    null comment '退款订单号',
    refund_amount          decimal(10, 2) null comment '实际退款金额（券后分摊，防累计超退）'
) comment '订单明细' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists order_comment
(
    order_id          varchar(32)       not null comment '订单ID' primary key,
    product_id        varchar(15)       not null comment '商品ID',
    comment_content   varchar(300)      null comment '评价内容',
    comment_time      datetime          null comment '评价时间',
    comment_images    varchar(300)      null comment '评价图片',
    star              int               null comment '评价星级',
    comment_biz_reply varchar(255)      null comment '商家回复',
    recomment_content varchar(300)      null comment '追评',
    recomment_time    datetime          null comment '追评时间',
    recomment_images  varchar(300)      null comment '追评图片',
    user_id           varchar(15)       null comment '用户ID',
    property_info     varchar(150)      null comment '属性信息',
    status            tinyint default 0 null comment '0:正常 1:已删除'
) collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists order_coupon_rel
(
    id              bigint auto_increment primary key,
    order_id        varchar(32)    not null,
    user_coupon_id  varchar(32)    not null,
    coupon_id       varchar(20)    not null,
    discount_amount decimal(10, 2) not null,
    create_time     datetime       not null,
    constraint uk_order_user_coupon unique (order_id, user_coupon_id)
) comment '订单优惠券核销明细' collate = utf8mb4_general_ci;

create table if not exists comment_report
(
    report_id        int auto_increment comment '举报ID' primary key,
    order_id         varchar(64)       not null comment '被举报评论所属订单ID',
    product_id       varchar(64)       null comment '商品ID',
    reporter_user_id varchar(64)       null comment '举报人用户ID',
    reason           varchar(50)       not null comment '举报理由',
    detail           varchar(500)      null comment '补充说明',
    comment_snapshot varchar(1000)     null comment '举报时评论内容快照',
    status           tinyint default 0 not null comment '0:待处理 1:已处理 2:已驳回',
    report_time      datetime          null comment '举报时间',
    handle_time      datetime          null comment '处理时间',
    handle_remark    varchar(500)      null comment '处理备注'
) comment '评论举报';

-- Outbox / 补偿（与业务同库，避免漏发；12_order_outbox.sql）
create table if not exists local_message_outbox
(
    id                bigint auto_increment comment '主键' primary key,
    idempotency_key   varchar(128)                   not null comment '发送幂等键',
    exchange_name     varchar(64)                    not null comment '交换机',
    routing_key       varchar(64)                    not null comment '路由键',
    payload_json      mediumtext                     not null comment '消息体JSON',
    reliability_level varchar(16) default 'STANDARD' not null comment 'HIGH/STANDARD',
    status            tinyint     default 0          not null comment '0待发送 1发送中 2已发送 3失败',
    retry_count       int         default 0          not null comment '重试次数',
    error_message     varchar(512)                   null comment '最近失败原因',
    create_time       datetime                       not null comment '创建时间',
    update_time       datetime                       null comment '更新时间',
    sent_time         datetime                       null comment '成功发送时间',
    constraint uk_outbox_idempotency unique (idempotency_key),
    key idx_outbox_status_ctime (status, create_time)
) comment '本地消息 Outbox（事务后可靠投递）' charset = utf8mb4;

create table if not exists mq_compensation_log
(
    log_id            int auto_increment comment '日志ID' primary key,
    idempotency_key   varchar(128)               not null comment '幂等键',
    exchange          varchar(64)                not null comment '交换机',
    routing_key       varchar(64)                not null comment '路由键',
    biz_scene         varchar(32)                null comment '业务场景',
    payload_json      mediumtext                 null comment '消息体JSON',
    reliability_level varchar(16) default 'HIGH' not null comment '发送级别',
    error_message     varchar(512)               null comment '失败原因',
    retry_count       int         default 0      not null comment '重放次数',
    status            int         default 0      not null comment '0待处理 1处理中 2已重放成功 3重放失败 4已忽略',
    create_time       datetime                   not null comment '创建时间',
    update_time       datetime                   null comment '更新时间',
    handle_time       datetime                   null comment '运维处理时间',
    handle_remark     varchar(512)               null comment '处理备注',
    constraint uk_idempotency_key unique (idempotency_key)
) comment 'MQ补偿审查日志（订单库）' charset = utf8mb4;

-- 物流信息（订单域，同库）
create table if not exists order_logistics_info
(
    order_id          varchar(32)       not null comment '订单编号' primary key,
    user_id           varchar(15)       null comment '用户ID',
    logistics_no      varchar(128)      null comment '物流单号',
    logistics_company varchar(100)      null comment '物流公司',
    sender_name       varchar(100)      null comment '发货人姓名',
    sender_phone      varchar(20)       null comment '发货人电话',
    sender_address    varchar(500)      null comment '发货地址',
    receiver_name     varchar(100)      null comment '收件人姓名',
    receiver_phone    varchar(20)       null comment '收件人电话',
    receiver_address  varchar(500)      null comment '收件地址',
    logistics_status  tinyint default 0 null comment '物流状态：0待发货 1运输中 2已送达 3订单取消'
) comment '物流信息' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists order_logistics_info_record
(
    record_id      int auto_increment comment '记录ID' primary key,
    order_id       varchar(32)  not null comment '订单ID',
    record_time    datetime     null comment '记录时间',
    record_address varchar(150) null comment '记录地址'
) collate = utf8mb4_general_ci row_format = DYNAMIC;

-- ===== 06_pay.sql =====
USE simlect;
create table if not exists pay_trade_record
(
    trade_id         varchar(33)          not null primary key,
    order_id         varchar(32)          not null,
    user_id          varchar(15)          not null,
    pay_order_id     varchar(32)          not null comment '与 order_info.pay_order_id 一致',
    channel_order_id varchar(50)          null comment '与 order_info.channel_order_Id 一致',
    pay_channel      varchar(10)          null,
    pay_amount       decimal(10, 2)       not null,
    trade_status     tinyint(1) default 0 not null comment '0待支付 1成功 2关闭 3退款',
    pay_time         datetime             null,
    create_time      datetime             not null
) comment '支付流水' collate = utf8mb4_general_ci row_format = DYNAMIC;

-- ===== 07_coupon.sql =====
USE simlect;
create table if not exists discount_coupon
(
    coupon_id          varchar(20)                 not null comment '优惠券ID，如CP20260527001' primary key,
    coupon_name        varchar(100)                not null comment '优惠券名称，如"618满减券"',
    coupon_type        tinyint(1)     default 1    null comment '优惠券类型 1:满减券 2:折扣券 3:无门槛券',
    threshold_amount   decimal(10, 2) default 0.00 null comment '使用门槛金额，0表示无门槛',
    discount_amount    decimal(10, 2)              null comment '优惠金额（满减/无门槛时填写）',
    discount_rate      decimal(3, 2)               null comment '折扣率（折扣券时填写，如0.85表示85折）',
    total_count        int            default 0    null comment '发放总量，0表示不限量',
    remain_count       int            default 0    null comment '剩余数量',
    valid_start_time   datetime                    null comment '有效期开始时间',
    valid_end_time     datetime                    null comment '有效期结束时间',
    status             tinyint(1)     default 1    null comment '状态 0:已停用 1:进行中 2:已过期 3:已发完',
    rushingStatus      tinyint(1)     default 0    null comment '是否秒杀优惠卷 0:否 1:是',
    rushing_start_time datetime                    null comment '秒杀开始时间',
    rushing_end_time   datetime                    null comment '秒杀结束时间',
    create_time        datetime                    null comment '创建时间',
    update_time        datetime                    null comment '更新时间'
) comment '优惠券表' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists user_coupon
(
    user_coupon_id varchar(32)          not null comment '用户优惠券记录ID' primary key,
    user_id        varchar(15)          not null comment '用户ID',
    coupon_id      varchar(20)          not null comment '优惠券ID',
    receive_time   datetime             null comment '领取/获得时间',
    use_time       datetime             null comment '使用时间',
    order_id       varchar(32)          null comment '核销订单号 order_info.order_id',
    status         tinyint(1) default 0 null comment '状态 0:未使用 1:已使用 2:已过期 3:已作废'
) comment '用户优惠券关联表' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists sign_streak_coupon_grant
(
    id                bigint auto_increment primary key,
    idempotency_key   varchar(128) not null comment '用户+优惠券+连续天数幂等键',
    user_id           varchar(32)  not null comment '用户ID',
    coupon_id         varchar(20)  not null comment '优惠券ID',
    streak_days       int          not null comment '触发时连续签到天数',
    user_coupon_id    varchar(32)  null comment '发放成功后的用户券ID',
    status            tinyint default 0 not null comment '0处理中 1已发放 2业务拒绝',
    reject_reason     varchar(255) null comment '业务拒绝原因',
    create_time       datetime     not null,
    update_time       datetime     null,
    constraint uk_sign_streak_grant_key unique (idempotency_key),
    constraint uk_sign_streak_grant_biz unique (user_id, coupon_id, streak_days)
) comment '连续签到发券幂等结果' charset = utf8mb4;

-- ===== 08_search.sql =====
USE simlect;
create table if not exists search_hot_keyword
(
    keyword     varchar(100)         not null comment '热搜词' primary key,
    sort        int        default 0 not null comment '排序',
    status      tinyint(1) default 1 not null comment '0停用 1启用',
    update_time datetime             null
) comment '运营配置热搜' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists user_search_keyword
(
    id          bigint auto_increment primary key,
    user_id     varchar(15)  null comment 'NULL=仅统计热搜',
    keyword     varchar(100) not null comment '关键词',
    search_time datetime     not null comment '搜索时间'
) comment '用户/全局搜索词' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists rag_question
(
    question_id      int auto_increment comment '自增ID' primary key,
    question         varchar(150)  null comment '问题',
    similar_question varchar(1000) null comment '相似问题',
    answer           text          null comment '答案',
    create_time      datetime      null comment '创建时间'
) comment 'rag问题' collate = utf8mb4_general_ci row_format = DYNAMIC;

-- ===== 09_agent.sql =====
USE simlect;
create table if not exists agent_message
(
    message_id        int auto_increment comment '消息ID' primary key,
    assistant_message text                 null comment 'AI消息',
    user_message      varchar(500)         null comment '用户消息',
    send_time         datetime             null comment '发送时间',
    user_id           varchar(15)          null comment '用户ID',
    status            tinyint(1) default 1 null comment '0:用户取消 1:回答中 2:完成',
    biz_type          varchar(30)          null comment '业务类型',
    biz_data          varchar(2000)        null comment '业务数据'
) collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists agent_session_memory
(
    user_id      varchar(32)                        not null primary key,
    summary_json json                               null,
    state_json   json                               null,
    turn_count   int      default 0                 not null,
    updated_at   datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP
) charset = utf8mb4;

-- ===== 10_admin.sql =====
USE simlect;
create table if not exists admin_audit_log
(
    id             bigint auto_increment comment '主键' primary key,
    operator       varchar(64)   not null comment '操作人账号',
    action         varchar(64)   not null comment '动作标识',
    target_user_id varchar(32)   null comment '目标用户ID',
    detail         varchar(2000) null comment '详情 JSON/文本',
    create_time    datetime      not null comment '创建时间'
) comment '管理端操作审计' charset = utf8mb4;

create table if not exists statistics_info
(
    statistics_date varchar(10)    not null comment '日期',
    data_type       tinyint(1)     not null comment '数据类型',
    data_value      decimal(10, 2) null comment '统计数据',
    primary key (statistics_date, data_type)
) comment '数据统计结果' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists sensitive_word
(
    id           bigint auto_increment primary key,
    word         varchar(128)                           not null comment '敏感词',
    replace_word varchar(128) default '***'             null comment '替换词',
    status       tinyint      default 1                 null comment '状态：1启用 0停用',
    create_time  datetime     default CURRENT_TIMESTAMP null,
    update_time  datetime     default CURRENT_TIMESTAMP null on update CURRENT_TIMESTAMP,
    constraint uk_word unique (word)
) comment '敏感词表' charset = utf8mb4;

create table if not exists mq_compensation_log
(
    log_id            int auto_increment comment '日志ID' primary key,
    idempotency_key   varchar(128)               not null comment '幂等键',
    exchange          varchar(64)                not null comment '交换机',
    routing_key       varchar(64)                not null comment '路由键',
    biz_scene         varchar(32)                null comment '业务场景：RAG/NOTIFY/BROWSE/SIGN/PAY/OTHER',
    payload_json      mediumtext                 null comment '消息体 JSON',
    reliability_level varchar(16) default 'HIGH' not null comment '发送级别 HIGH/STANDARD',
    error_message     varchar(512)               null comment '失败原因',
    retry_count       int         default 0      not null comment '重放次数',
    status            int         default 0      not null comment '0待处理 1处理中 2已重放成功 3重放失败 4已忽略',
    create_time       datetime                   not null comment '创建时间',
    update_time       datetime                   null comment '更新时间',
    handle_time       datetime                   null comment '运维处理时间',
    handle_remark     varchar(512)               null comment '处理备注',
    constraint uk_idempotency_key unique (idempotency_key)
) comment 'MQ补偿审查日志' charset = utf8mb4;

create table if not exists image_moderation_record
(
    record_id       int auto_increment comment '记录ID' primary key,
    user_id         varchar(32)   not null comment '上传用户ID',
    user_ip         varchar(64)   null comment '上传IP',
    image_path      varchar(512)  not null comment '图片相对路径',
    scene           varchar(32)   not null comment '场景：avatar/comment',
    order_id        varchar(32)   null comment '关联订单ID（评论场景）',
    conclusion_type int           null comment '百度结论类型 1合规 2不合规 3疑似 4失败',
    conclusion      varchar(128)  null comment '百度结论文案',
    baidu_response  text          null comment '百度原始响应摘要',
    status          int default 0 not null comment '0待人工复核 1已通过 2确认违规 3误报驳回',
    create_time     datetime      not null comment '创建时间',
    handle_time     datetime      null comment '处理时间',
    handle_remark   varchar(512)  null comment '处理备注'
) comment '图像内容审核记录' charset = utf8mb4;

create table if not exists local_message_outbox
(
    id                bigint auto_increment comment '主键' primary key,
    idempotency_key   varchar(128)                    not null comment '发送幂等键',
    exchange_name     varchar(64)                     not null comment '交换机',
    routing_key       varchar(64)                     not null comment '路由键',
    payload_json      mediumtext                      not null comment '消息体 JSON',
    reliability_level varchar(16) default 'STANDARD'  not null comment 'HIGH/STANDARD',
    status            tinyint     default 0           not null comment '0待发送 1发送中 2已发送 3失败',
    retry_count       int         default 0           not null comment '重试次数',
    error_message     varchar(512)                    null comment '最近失败原因',
    create_time       datetime                        not null comment '创建时间',
    update_time       datetime                        null comment '更新时间',
    sent_time         datetime                        null comment '成功发送时间',
    constraint uk_outbox_idempotency unique (idempotency_key),
    key idx_outbox_status_ctime (status, create_time)
) comment '本地消息 Outbox' charset = utf8mb4;

-- ===== 12_order_outbox.sql =====
-- Outbox + 补偿表（订单服务库：与业务同库同事务）
USE simlect;

create table if not exists local_message_outbox
(
    id               bigint auto_increment comment '主键' primary key,
    idempotency_key  varchar(128)               not null comment '发送幂等键',
    exchange_name    varchar(64)                not null comment '交换机',
    routing_key      varchar(64)                not null comment '路由键',
    payload_json     mediumtext                 not null comment '消息体 JSON',
    reliability_level varchar(16) default 'STANDARD' not null comment 'HIGH/STANDARD',
    status           tinyint      default 0     not null comment '0待发送 1发送中 2已发送 3失败',
    retry_count      int          default 0     not null comment '重试次数',
    error_message    varchar(512)               null comment '最近失败原因',
    create_time      datetime                   not null comment '创建时间',
    update_time      datetime                   null comment '更新时间',
    sent_time        datetime                   null comment '成功发送时间',
    constraint uk_outbox_idempotency unique (idempotency_key),
    key idx_outbox_status_ctime (status, create_time)
) comment '本地消息 Outbox（事务后可靠投递）' charset = utf8mb4;

create table if not exists mq_compensation_log
(
    log_id            int auto_increment comment '日志ID' primary key,
    idempotency_key   varchar(128)               not null comment '幂等键',
    exchange          varchar(64)                not null comment '交换机',
    routing_key       varchar(64)                not null comment '路由键',
    biz_scene         varchar(32)                null comment '业务场景',
    payload_json      mediumtext                 null comment '消息体 JSON',
    reliability_level varchar(16) default 'HIGH' not null comment '发送级别',
    error_message     varchar(512)               null comment '失败原因',
    retry_count       int         default 0      not null comment '重放次数',
    status            int         default 0      not null comment '0待处理 1处理中 2已重放成功 3重放失败 4已忽略',
    create_time       datetime                   not null comment '创建时间',
    update_time       datetime                   null comment '更新时间',
    handle_time       datetime                   null comment '运维处理时间',
    handle_remark     varchar(512)               null comment '处理备注',
    constraint uk_idempotency_key unique (idempotency_key)
) comment 'MQ补偿审查日志（订单库副本，供本服务落库）' charset = utf8mb4;

-- ===== 13_mq_infra_per_service.sql =====
-- HIGH 可靠性 MQ 写入方需要本库具备 Outbox + 补偿表（与业务同库）。
-- 订单库见 05_order.sql / 12_order_outbox.sql；管理端见 10_admin.sql。
-- 本脚本补：user / product / search / coupon。

USE simlect;

create table if not exists local_message_outbox
(
    id                bigint auto_increment comment '主键' primary key,
    idempotency_key   varchar(128)                    not null comment '发送幂等键',
    exchange_name     varchar(64)                     not null comment '交换机',
    routing_key       varchar(64)                     not null comment '路由键',
    payload_json      mediumtext                      not null comment '消息体 JSON',
    reliability_level varchar(16) default 'STANDARD'  not null comment 'HIGH/STANDARD',
    status            tinyint     default 0           not null comment '0待发送 1发送中 2已发送 3失败',
    retry_count       int         default 0           not null comment '重试次数',
    error_message     varchar(512)                    null comment '最近失败原因',
    create_time       datetime                        not null comment '创建时间',
    update_time       datetime                        null comment '更新时间',
    sent_time         datetime                        null comment '成功发送时间',
    constraint uk_outbox_idempotency unique (idempotency_key),
    key idx_outbox_status_ctime (status, create_time)
) comment '本地消息 Outbox' charset = utf8mb4;

create table if not exists mq_compensation_log
(
    log_id            int auto_increment comment '日志ID' primary key,
    idempotency_key   varchar(128)               not null comment '幂等键',
    exchange          varchar(64)                not null comment '交换机',
    routing_key       varchar(64)                not null comment '路由键',
    biz_scene         varchar(32)                null comment '业务场景',
    payload_json      mediumtext                 null comment '消息体 JSON',
    reliability_level varchar(16) default 'HIGH' not null comment '发送级别',
    error_message     varchar(512)               null comment '失败原因',
    retry_count       int         default 0      not null comment '重放次数',
    status            int         default 0      not null comment '0待处理 1处理中 2已重放成功 3重放失败 4已忽略',
    create_time       datetime                   not null comment '创建时间',
    update_time       datetime                   null comment '更新时间',
    handle_time       datetime                   null comment '运维处理时间',
    handle_remark     varchar(512)               null comment '处理备注',
    constraint uk_idempotency_key unique (idempotency_key)
) comment 'MQ补偿审查日志' charset = utf8mb4;

USE simlect;

create table if not exists local_message_outbox
(
    id                bigint auto_increment comment '主键' primary key,
    idempotency_key   varchar(128)                    not null comment '发送幂等键',
    exchange_name     varchar(64)                     not null comment '交换机',
    routing_key       varchar(64)                     not null comment '路由键',
    payload_json      mediumtext                      not null comment '消息体 JSON',
    reliability_level varchar(16) default 'STANDARD'  not null comment 'HIGH/STANDARD',
    status            tinyint     default 0           not null comment '0待发送 1发送中 2已发送 3失败',
    retry_count       int         default 0           not null comment '重试次数',
    error_message     varchar(512)                    null comment '最近失败原因',
    create_time       datetime                        not null comment '创建时间',
    update_time       datetime                        null comment '更新时间',
    sent_time         datetime                        null comment '成功发送时间',
    constraint uk_outbox_idempotency unique (idempotency_key),
    key idx_outbox_status_ctime (status, create_time)
) comment '本地消息 Outbox' charset = utf8mb4;

create table if not exists mq_compensation_log
(
    log_id            int auto_increment comment '日志ID' primary key,
    idempotency_key   varchar(128)               not null comment '幂等键',
    exchange          varchar(64)                not null comment '交换机',
    routing_key       varchar(64)                not null comment '路由键',
    biz_scene         varchar(32)                null comment '业务场景',
    payload_json      mediumtext                 null comment '消息体 JSON',
    reliability_level varchar(16) default 'HIGH' not null comment '发送级别',
    error_message     varchar(512)               null comment '失败原因',
    retry_count       int         default 0      not null comment '重放次数',
    status            int         default 0      not null comment '0待处理 1处理中 2已重放成功 3重放失败 4已忽略',
    create_time       datetime                   not null comment '创建时间',
    update_time       datetime                   null comment '更新时间',
    handle_time       datetime                   null comment '运维处理时间',
    handle_remark     varchar(512)               null comment '处理备注',
    constraint uk_idempotency_key unique (idempotency_key)
) comment 'MQ补偿审查日志' charset = utf8mb4;

USE simlect;

create table if not exists local_message_outbox
(
    id                bigint auto_increment comment '主键' primary key,
    idempotency_key   varchar(128)                    not null comment '发送幂等键',
    exchange_name     varchar(64)                     not null comment '交换机',
    routing_key       varchar(64)                     not null comment '路由键',
    payload_json      mediumtext                      not null comment '消息体 JSON',
    reliability_level varchar(16) default 'STANDARD'  not null comment 'HIGH/STANDARD',
    status            tinyint     default 0           not null comment '0待发送 1发送中 2已发送 3失败',
    retry_count       int         default 0           not null comment '重试次数',
    error_message     varchar(512)                    null comment '最近失败原因',
    create_time       datetime                        not null comment '创建时间',
    update_time       datetime                        null comment '更新时间',
    sent_time         datetime                        null comment '成功发送时间',
    constraint uk_outbox_idempotency unique (idempotency_key),
    key idx_outbox_status_ctime (status, create_time)
) comment '本地消息 Outbox' charset = utf8mb4;

create table if not exists mq_compensation_log
(
    log_id            int auto_increment comment '日志ID' primary key,
    idempotency_key   varchar(128)               not null comment '幂等键',
    exchange          varchar(64)                not null comment '交换机',
    routing_key       varchar(64)                not null comment '路由键',
    biz_scene         varchar(32)                null comment '业务场景',
    payload_json      mediumtext                 null comment '消息体 JSON',
    reliability_level varchar(16) default 'HIGH' not null comment '发送级别',
    error_message     varchar(512)               null comment '失败原因',
    retry_count       int         default 0      not null comment '重放次数',
    status            int         default 0      not null comment '0待处理 1处理中 2已重放成功 3重放失败 4已忽略',
    create_time       datetime                   not null comment '创建时间',
    update_time       datetime                   null comment '更新时间',
    handle_time       datetime                   null comment '运维处理时间',
    handle_remark     varchar(512)               null comment '处理备注',
    constraint uk_idempotency_key unique (idempotency_key)
) comment 'MQ补偿审查日志' charset = utf8mb4;

USE simlect;

create table if not exists local_message_outbox
(
    id                bigint auto_increment comment '主键' primary key,
    idempotency_key   varchar(128)                    not null comment '发送幂等键',
    exchange_name     varchar(64)                     not null comment '交换机',
    routing_key       varchar(64)                     not null comment '路由键',
    payload_json      mediumtext                      not null comment '消息体 JSON',
    reliability_level varchar(16) default 'STANDARD'  not null comment 'HIGH/STANDARD',
    status            tinyint     default 0           not null comment '0待发送 1发送中 2已发送 3失败',
    retry_count       int         default 0           not null comment '重试次数',
    error_message     varchar(512)                    null comment '最近失败原因',
    create_time       datetime                        not null comment '创建时间',
    update_time       datetime                        null comment '更新时间',
    sent_time         datetime                        null comment '成功发送时间',
    constraint uk_outbox_idempotency unique (idempotency_key),
    key idx_outbox_status_ctime (status, create_time)
) comment '本地消息 Outbox' charset = utf8mb4;

create table if not exists mq_compensation_log
(
    log_id            int auto_increment comment '日志ID' primary key,
    idempotency_key   varchar(128)               not null comment '幂等键',
    exchange          varchar(64)                not null comment '交换机',
    routing_key       varchar(64)                not null comment '路由键',
    biz_scene         varchar(32)                null comment '业务场景',
    payload_json      mediumtext                 null comment '消息体 JSON',
    reliability_level varchar(16) default 'HIGH' not null comment '发送级别',
    error_message     varchar(512)               null comment '失败原因',
    retry_count       int         default 0      not null comment '重放次数',
    status            int         default 0      not null comment '0待处理 1处理中 2已重放成功 3重放失败 4已忽略',
    create_time       datetime                   not null comment '创建时间',
    update_time       datetime                   null comment '更新时间',
    handle_time       datetime                   null comment '运维处理时间',
    handle_remark     varchar(512)               null comment '处理备注',
    constraint uk_idempotency_key unique (idempotency_key)
) comment 'MQ补偿审查日志' charset = utf8mb4;

-- ===== 17_sign_bitmap_authority.sql =====
-- 签到方案 B：MySQL 位图权威迁移（可重复执行）。
-- 应用新版本前先执行建表与回填；旧 user_sign_record 暂时保留，仅用于回滚观察。

USE simlect;

create table if not exists sign_bitmap
(
    user_id     varchar(32)  not null,
    `year_month` char(6)    not null,
    bits        int unsigned default 0 not null,
    update_time datetime     not null,
    primary key (user_id, `year_month`)
) comment 'MySQL 权威签到位图' charset = utf8mb4;

create table if not exists sign_growth_record
(
    id          bigint auto_increment primary key,
    user_id     varchar(32) not null,
    sign_date   char(8)     not null,
    amount      int         not null,
    create_time datetime    not null,
    constraint uk_sign_growth_user_date unique (user_id, sign_date)
) comment '签到成长值幂等记录' charset = utf8mb4;

create table if not exists sign_supplement_used
(
    user_id     varchar(32) not null,
    sign_date   char(8)     not null,
    create_time datetime    not null,
    primary key (user_id, sign_date),
    key idx_supplement_user_time (user_id, create_time)
) comment '补签次数消耗记录' charset = utf8mb4;

create table if not exists sign_supplement_legacy_used
(
    user_id     varchar(32) not null,
    used_count  int         not null,
    detail_count_at_cutover int not null,
    source      varchar(32) not null,
    update_time datetime    not null,
    primary key (user_id)
) comment '旧签到补签额度迁移审计' charset = utf8mb4;

SET @legacy_cutover_column_exists = (
    SELECT COUNT(1)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'simlect'
      AND TABLE_NAME = 'sign_supplement_legacy_used'
      AND COLUMN_NAME = 'detail_count_at_cutover'
);
SET @legacy_cutover_ddl = IF(
    @legacy_cutover_column_exists = 0,
    'ALTER TABLE sign_supplement_legacy_used ADD COLUMN detail_count_at_cutover int NOT NULL DEFAULT 0 AFTER used_count',
    'SELECT 1'
);
PREPARE legacy_cutover_stmt FROM @legacy_cutover_ddl;
EXECUTE legacy_cutover_stmt;
DEALLOCATE PREPARE legacy_cutover_stmt;

INSERT INTO sign_bitmap (user_id, `year_month`, bits, update_time)
SELECT user_id,
       LEFT(sign_date, 6),
       CAST(BIT_OR(CAST(1 AS UNSIGNED) << (CAST(RIGHT(sign_date, 2) AS UNSIGNED) - 1)) AS UNSIGNED),
       MAX(create_time)
FROM user_sign_record_detail
WHERE sign_date REGEXP '^[0-9]{8}$'
  AND CAST(RIGHT(sign_date, 2) AS UNSIGNED) BETWEEN 1 AND 31
GROUP BY user_id, LEFT(sign_date, 6)
ON DUPLICATE KEY UPDATE
    bits = sign_bitmap.bits | VALUES(bits),
    update_time = GREATEST(sign_bitmap.update_time, VALUES(update_time));

-- 仅建立历史幂等基线，不重复给已有签到补发成长值。
INSERT IGNORE INTO sign_growth_record (user_id, sign_date, amount, create_time)
SELECT user_id, sign_date, 5, create_time
FROM user_sign_record_detail;

INSERT IGNORE INTO sign_supplement_used (user_id, sign_date, create_time)
SELECT user_id, sign_date, create_time
FROM user_sign_record_detail
WHERE sign_type = 1;

-- 兼容汇总表可作为 Redis 快照导入前的保底审计基线。运行 sql/18 的 Redis
-- 快照导入后，同一用户会以 Redis usedCount 覆盖/抬高此总数；运行时按
-- legacy_total + (current_detail_count - detail_count_at_cutover) 递增，确保切流后的
-- 每一次新补签都会立即消耗额度。
INSERT INTO sign_supplement_legacy_used
    (user_id, used_count, detail_count_at_cutover, source, update_time)
SELECT r.user_id,
       GREATEST(r.used_count, COALESCE(d.detail_count, 0)),
       COALESCE(d.detail_count, 0),
       'user_sign_record',
       NOW()
FROM user_sign_record r
LEFT JOIN (
    SELECT user_id, COUNT(1) AS detail_count
    FROM sign_supplement_used
    GROUP BY user_id
) d ON d.user_id COLLATE utf8mb4_general_ci = r.user_id
WHERE r.used_count IS NOT NULL AND (r.used_count > 0 OR COALESCE(d.detail_count, 0) > 0)
ON DUPLICATE KEY UPDATE
    source = IF(VALUES(used_count) >= sign_supplement_legacy_used.used_count,
                VALUES(source), sign_supplement_legacy_used.source),
    -- 切流快照一经建立不可移动；否则切流后重跑脚本会吞掉新增消费。
    detail_count_at_cutover = sign_supplement_legacy_used.detail_count_at_cutover,
    used_count = GREATEST(sign_supplement_legacy_used.used_count, VALUES(used_count)),
    update_time = NOW();

USE simlect;

create table if not exists sign_streak_coupon_grant
(
    id                bigint auto_increment primary key,
    idempotency_key   varchar(128) not null,
    user_id           varchar(32)  not null,
    coupon_id         varchar(20)  not null,
    streak_days       int          not null,
    user_coupon_id    varchar(32)  null,
    status            tinyint default 0 not null,
    reject_reason     varchar(255) null,
    create_time       datetime     not null,
    update_time       datetime     null,
    constraint uk_sign_streak_grant_key unique (idempotency_key),
    constraint uk_sign_streak_grant_biz unique (user_id, coupon_id, streak_days)
) comment '连续签到发券幂等结果' charset = utf8mb4;

create table if not exists local_message_outbox
(
    id bigint auto_increment primary key,
    idempotency_key varchar(128) not null,
    exchange_name varchar(64) not null,
    routing_key varchar(64) not null,
    payload_json mediumtext not null,
    reliability_level varchar(16) default 'STANDARD' not null,
    status tinyint default 0 not null,
    retry_count int default 0 not null,
    error_message varchar(512) null,
    create_time datetime not null,
    update_time datetime null,
    sent_time datetime null,
    constraint uk_outbox_idempotency unique (idempotency_key),
    key idx_outbox_status_ctime (status, create_time)
) comment '本地消息 Outbox' charset = utf8mb4;

create table if not exists mq_compensation_log
(
    log_id int auto_increment primary key,
    idempotency_key varchar(128) not null,
    exchange varchar(64) not null,
    routing_key varchar(64) not null,
    biz_scene varchar(32) null,
    payload_json mediumtext null,
    reliability_level varchar(16) default 'HIGH' not null,
    error_message varchar(512) null,
    retry_count int default 0 not null,
    status int default 0 not null,
    create_time datetime not null,
    update_time datetime null,
    handle_time datetime null,
    handle_remark varchar(512) null,
    constraint uk_idempotency_key unique (idempotency_key)
) comment 'MQ补偿审查日志' charset = utf8mb4;

-- ===== 19_stock_change_operation.sql =====
-- Existing deployments: add persistent idempotency for retryable batch stock changes.
USE simlect;

CREATE TABLE IF NOT EXISTS stock_change_operation (
    operation_id   varchar(128) NOT NULL COMMENT '业务幂等键',
    affected_rows  int          NULL COMMENT '完成时影响的SKU行数，NULL表示事务处理中，-1表示已取消墓碑',
    create_time    datetime     NOT NULL,
    update_time    datetime     NOT NULL,
    PRIMARY KEY (operation_id)
) COMMENT '库存批量变更幂等记录' COLLATE = utf8mb4_general_ci;

-- ===== 20_sign_summary.sql =====
-- 签到汇总表：连续签到天数 / 累计签到天数 / 已使用补签次数（派生数据，可由 sign_bitmap 重建）。
-- 读路径：Redis Hash -> 本表 -> 位图重建（首次访问回填）；写入时机：签到 / 补签（同事务 upsert）。

USE simlect;

create table if not exists user_sign_summary
(
    user_id         varchar(32) not null comment '用户ID',
    continuous_days int         not null default 0 comment '连续签到天数（截至 last_sign_date）',
    total_sign_days int         not null default 0 comment '累计签到天数',
    used_count      int         not null default 0 comment '已使用补签次数',
    last_sign_date  char(8)     null comment '最近一次签到/补签日期 yyyyMMdd，用于连续天数衰减判断',
    update_time     datetime    not null comment '更新时间',
    primary key (user_id)
) comment '签到汇总（派生缓存，可由位图重建）' charset = utf8mb4;

-- 存量回填：累计天数与已用补签次数可由位图/明细直接聚合；
-- 连续天数与锚点留空，读到空锚点时由首次访问触发一次重建并写回。
insert into user_sign_summary (user_id, continuous_days, total_sign_days, used_count, last_sign_date, update_time)
select b.user_id,
       0,
       b.total_days,
       coalesce(l.used_count, 0) + greatest(coalesce(d.used_count, 0) - coalesce(l.detail_count_at_cutover, 0), 0),
       null,
       now()
from (select user_id, sum(bit_count(bits)) as total_days from sign_bitmap group by user_id) b
         left join sign_supplement_legacy_used l on l.user_id = b.user_id
         left join (select user_id, count(1) as used_count from sign_supplement_used group by user_id) d
                   on d.user_id = b.user_id
on duplicate key update
    total_sign_days = greatest(user_sign_summary.total_sign_days, values(total_sign_days)),
    used_count = greatest(user_sign_summary.used_count, values(used_count)),
    update_time = now();

-- ===== 21_rag_document.sql =====
-- 文档知识库：批量导入批次 / 文档 / 分片。
-- 数据流：上传 -> rag.document.parse.queue -> 解析分片 -> rag.knowledge.vector.queue -> 向量化。

USE simlect;

create table if not exists rag_import_batch
(
    batch_id      varchar(32)          not null comment '批次ID',
    total_files   int         default 0 not null comment '文件总数',
    success_files int         default 0 not null comment '成功文件数',
    failed_files  int         default 0 not null comment '失败文件数',
    status        tinyint     default 0 not null comment '0处理中 1完成 2部分失败 3失败',
    created_by    varchar(32)          null comment '创建人',
    create_time   datetime             null comment '创建时间',
    update_time   datetime             null comment '更新时间',
    primary key (batch_id),
    key idx_batch_status (status)
) comment 'RAG 文档导入批次' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists rag_document
(
    doc_id        varchar(32)           not null comment '文档ID',
    batch_id      varchar(32)           null comment '批次ID',
    title         varchar(255)          null comment '标题',
    file_name     varchar(255)          null comment '原始文件名',
    file_path     varchar(512)          null comment '存储相对路径',
    file_type     varchar(16)           null comment '扩展名',
    file_size     bigint      default 0 not null comment '文件字节数',
    page_count    int                   null comment '页数（PDF）',
    checksum      varchar(64)           null comment 'SHA-256 校验和',
    status        tinyint     default 0 not null comment '0待解析 1解析中 2已分片 3向量化中 4完成 5失败',
    chunk_count   int         default 0 not null comment '分片数',
    error_message varchar(1000)         null comment '错误信息',
    created_by    varchar(32)           null comment '创建人',
    create_time   datetime              null comment '创建时间',
    update_time   datetime              null comment '更新时间',
    primary key (doc_id),
    key idx_batch_status (batch_id, status),
    key idx_checksum (checksum),
    key idx_doc_status (status)
) comment 'RAG 文档' collate = utf8mb4_general_ci row_format = DYNAMIC;

create table if not exists rag_document_chunk
(
    chunk_id      varchar(32)  not null comment '分片ID',
    doc_id        varchar(32)  not null comment '文档ID',
    chunk_index   int          not null comment '分片序号（从0开始）',
    heading_path  varchar(500) null comment '标题路径',
    content       mediumtext   null comment '分片内容（含标题路径前缀）',
    token_count   int          not null default 0 comment 'token 数',
    page_from     int          null comment '起始页',
    page_to       int          null comment '结束页',
    vector_status tinyint      not null default 0 comment '0待向量化 1向量化中 2完成 3失败',
    error_message varchar(1000) null comment '错误信息',
    create_time   datetime     null comment '创建时间',
    update_time   datetime     null comment '更新时间',
    primary key (chunk_id),
    unique key uk_doc_chunk (doc_id, chunk_index),
    key idx_vector_status (vector_status)
) comment 'RAG 文档分片' collate = utf8mb4_general_ci row_format = DYNAMIC;

-- ===== 22_user_ai_profile.sql =====
-- 需求2：用户 AI 画像
-- 说明：脚本可重复执行；已存在的列/索引会被跳过。

USE simlect;

-- 1. 浏览足迹增加浏览次数（存量数据初始化为 1）
SET @col_exists = (
    SELECT COUNT(1)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user_browse_history'
      AND COLUMN_NAME = 'browse_count'
);
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE user_browse_history ADD COLUMN browse_count INT NOT NULL DEFAULT 1 COMMENT ''浏览次数''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE user_browse_history SET browse_count = 1 WHERE browse_count IS NULL OR browse_count < 1;

-- 2. 用户 AI 画像表
CREATE TABLE IF NOT EXISTS user_ai_profile
(
    user_id           VARCHAR(32) NOT NULL COMMENT '用户ID' PRIMARY KEY,
    profile_json      JSON        NULL COMMENT '画像结构化 JSON（无 PII）',
    profile_text      VARCHAR(2000) NULL COMMENT '画像摘要文本，注入 Agent 上下文',
    version           INT         NOT NULL DEFAULT 1 COMMENT '画像版本号',
    source_hash       VARCHAR(64) NULL COMMENT '画像源数据哈希',
    model             VARCHAR(64) NULL COMMENT '生成画像使用的模型',
    last_refresh_time DATETIME    NULL COMMENT '最近刷新时间',
    update_time       DATETIME    NOT NULL COMMENT '更新时间'
) COMMENT '用户 AI 画像';

-- 3. 懒刷新查询索引（可重复执行）
SET @idx_exists = (
    SELECT COUNT(1)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user_ai_profile'
      AND INDEX_NAME = 'idx_ai_profile_refresh'
);
SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_ai_profile_refresh ON user_ai_profile (last_refresh_time)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ===== 23_product_brand.sql =====
-- 需求5：商品品牌字段
-- 说明：脚本可重复执行；已存在的列/索引会被跳过。

USE simlect;

-- 1. brand
SET @col_exists = (
    SELECT COUNT(1)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'product_info'
      AND COLUMN_NAME = 'brand'
);
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE product_info ADD COLUMN brand VARCHAR(64) NULL COMMENT ''品牌''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. brand_status
SET @col_exists = (
    SELECT COUNT(1)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'product_info'
      AND COLUMN_NAME = 'brand_status'
);
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE product_info ADD COLUMN brand_status TINYINT NOT NULL DEFAULT 0 COMMENT ''0未设置 1待复核 2已通过 3已驳回''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3. indexes
SET @idx_exists = (
    SELECT COUNT(1)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'product_info'
      AND INDEX_NAME = 'idx_product_brand_status'
);
SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_product_brand_status ON product_info (brand_status)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (
    SELECT COUNT(1)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'product_info'
      AND INDEX_NAME = 'idx_product_brand'
);
SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_product_brand ON product_info (brand)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ===== order_item_refund_amount.sql =====
-- ============================================================
-- EShop(Simlect) 升级脚本：order_item 增加 refund_amount 列
-- 用途：部分退款后按已退累计计算最后一项退款金额，防累计超退
-- 说明：可在已部署库上重复执行（带 information_schema 存在性判断）
-- ============================================================

USE simlect;

SET @db := DATABASE();

SET @has_col := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @db
      AND TABLE_NAME = 'order_item'
      AND COLUMN_NAME = 'refund_amount'
);

SET @sql := IF(
    @has_col = 0,
    'ALTER TABLE order_item ADD COLUMN refund_amount decimal(10,2) NULL COMMENT ''实际退款金额（券后分摊，防累计超退）'' AFTER refund_order_id',
    'SELECT ''refund_amount already exists, skip'''
);

PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

