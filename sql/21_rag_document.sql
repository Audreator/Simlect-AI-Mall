-- 文档知识库：批量导入批次 / 文档 / 分片。
-- 数据流：上传 -> rag.document.parse.queue -> 解析分片 -> rag.knowledge.vector.queue -> 向量化。

USE simlect_search;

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
