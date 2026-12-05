-- 校园闲置互助流转平台 MySQL 8.4 LTS 数据库建表脚本 (V1.5)
-- 与《需求开发概要设计说明书 V1.5》第五章及《需求详细设计文档（DDD）V1.5》第五章保持一致。
--
-- 可重入包装（公共基础模块对齐新增；下方 17 张表 DDL 未做任何增删改）：
--   1. 前置建库：字符集 utf8mb4、排序规则 utf8mb4_0900_ai_ci；
--   2. 前置 SET NAMES utf8mb4：Windows 客户端默认 gbk，缺此句会以 gbk 解析本文件导致中文写入越界；
--   3. 事务隔离级别 READ COMMITTED：会话级立即生效；需持久生效由 DBA 执行一次
--      SET PERSIST transaction_isolation = 'READ-COMMITTED';
--   4. 前置 DROP TABLE IF EXISTS：脚本可重复执行不报错（会清空演示库既有数据后重建）；
--   5. 表名、列名、索引与 CHECK 约束全部与《详细设计 DDD V1.5》第五章 attachments/schema.sql 一致。

CREATE DATABASE IF NOT EXISTS `campus_loop`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;
USE `campus_loop`;

SET NAMES utf8mb4;
SET SESSION transaction_isolation = 'READ-COMMITTED';

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS `trade_message`;
DROP TABLE IF EXISTS `trade_thread`;
DROP TABLE IF EXISTS `activity_join`;
DROP TABLE IF EXISTS `activity`;
DROP TABLE IF EXISTS `stat_daily`;
DROP TABLE IF EXISTS `oper_log`;
DROP TABLE IF EXISTS `report`;
DROP TABLE IF EXISTS `notify`;
DROP TABLE IF EXISTS `review`;
DROP TABLE IF EXISTS `credit_log`;
DROP TABLE IF EXISTS `donation`;
DROP TABLE IF EXISTS `exchange_order`;
DROP TABLE IF EXISTS `skill`;
DROP TABLE IF EXISTS `item_image`;
DROP TABLE IF EXISTS `item`;
DROP TABLE IF EXISTS `category`;
DROP TABLE IF EXISTS `user`;
SET FOREIGN_KEY_CHECKS = 1;

-- 以下 17 张表 DDL 与《详细设计 DDD V1.5》第五章 attachments/schema.sql 逐字一致

CREATE TABLE `user` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '主键自增',
  `username` varchar(30) NOT NULL COMMENT '登录账号，唯一',
  `password` varchar(100) NOT NULL COMMENT '密码散列（BCrypt），禁止明文',
  `real_name` varchar(50) DEFAULT NULL COMMENT '真实姓名',
  `role` varchar(20) NOT NULL COMMENT 'admin/club/student',
  `student_no` varchar(20) DEFAULT NULL COMMENT '学号',
  `college` varchar(50) DEFAULT NULL COMMENT '学院',
  `campus` varchar(30) DEFAULT NULL COMMENT '所在校区',
  `credit_score` int DEFAULT 100 COMMENT '诚信积分',
  `auth_status` tinyint DEFAULT 0 COMMENT '0未认证 1已认证 2驳回',
  `status` tinyint DEFAULT 1 COMMENT '1正常 0停用',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `contact` varchar(100) DEFAULT NULL COMMENT '可见范围受限的联系方式',
  `campus_email` varchar(100) DEFAULT NULL COMMENT '用于人工核对的校园邮箱',
  `auth_pending` tinyint NOT NULL DEFAULT 0 COMMENT '0未排队 1待人工复核',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`),
  UNIQUE KEY `uk_student_no` (`student_no`),
  KEY `idx_role` (`role`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

CREATE TABLE `category` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `category_name` varchar(50) NOT NULL COMMENT '分类名称',
  `parent_id` int DEFAULT 0 COMMENT '上级分类，一级为0',
  `sort_no` int DEFAULT 0 COMMENT '排序号',
  `is_show` tinyint DEFAULT 1 COMMENT '1展示 0隐藏',
  PRIMARY KEY (`id`),
  KEY `idx_parent` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='物品分类表';

CREATE TABLE `item` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `owner_id` int NOT NULL COMMENT '发布人id',
  `title` varchar(100) NOT NULL COMMENT '物品标题',
  `category_id` int NOT NULL COMMENT '分类id',
  `condition_level` varchar(20) DEFAULT NULL COMMENT '成色',
  `trade_mode` varchar(20) NOT NULL COMMENT 'exchange/consign',
  `expect_item` varchar(100) DEFAULT NULL COMMENT '期望交换的物品',
  `price` decimal(10,2) DEFAULT 0.00 COMMENT '寄售价格',
  `campus` varchar(30) DEFAULT NULL COMMENT '所在校区',
  `trade_place` varchar(50) DEFAULT NULL COMMENT '建议面交地点',
  `description` varchar(1000) DEFAULT NULL COMMENT '物品描述',
  `cover_url` varchar(255) DEFAULT NULL COMMENT '封面图路径',
  `status` tinyint DEFAULT 0 COMMENT '0待审核 1在售 2锁定 3已完成 4已下架',
  `view_count` int DEFAULT 0 COMMENT '浏览次数',
  `is_deleted` tinyint DEFAULT 0 COMMENT '0正常 1已删除',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '发布时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `listing_kind` varchar(8) NOT NULL DEFAULT 'offer' COMMENT 'offer出物/wanted加急收',
  `urgent_until` datetime DEFAULT NULL COMMENT '加急截止时刻',
  `batch_key` char(36) DEFAULT NULL COMMENT '共用交接信息的批次标识',
  `batch_pos` smallint DEFAULT NULL COMMENT '该物品在批次内的位置',
  `pickup_from` datetime DEFAULT NULL COMMENT '最早可交接时刻',
  `pickup_until` datetime DEFAULT NULL COMMENT '最晚可交接时刻',
  `allow_skill` tinyint NOT NULL DEFAULT 0 COMMENT '是否接受技能换物 0否 1是',
  `lock_kind` varchar(8) DEFAULT NULL COMMENT 'order/donation',
  `lock_ref_id` int DEFAULT NULL COMMENT '持有当前占用的业务单编号',
  PRIMARY KEY (`id`),
  KEY `idx_owner` (`owner_id`),
  KEY `idx_cate_status` (`category_id`,`status`),
  KEY `idx_campus_status` (`campus`,`status`),
  KEY `idx_urgent` (`campus`, `listing_kind`, `status`, `urgent_until`),
  KEY `idx_batch_items` (`batch_key`, `status`),
  UNIQUE KEY `uk_item_batch_pos` (`batch_key`, `batch_pos`),
  CONSTRAINT `fk_item_owner` FOREIGN KEY (`owner_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='物品表';

CREATE TABLE `item_image` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `item_id` int NOT NULL COMMENT '物品id',
  `img_url` varchar(255) NOT NULL COMMENT '图片路径',
  `sort_no` int DEFAULT 0 COMMENT '排序号，0为封面',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  PRIMARY KEY (`id`),
  KEY `idx_item` (`item_id`),
  CONSTRAINT `fk_image_item` FOREIGN KEY (`item_id`) REFERENCES `item` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='物品图片表';

CREATE TABLE `skill` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `user_id` int NOT NULL COMMENT '发布人id',
  `skill_name` varchar(50) NOT NULL COMMENT '技能名称',
  `skill_type` tinyint NOT NULL COMMENT '1我能提供 2我需要',
  `level` varchar(20) DEFAULT NULL COMMENT '入门/熟练/精通',
  `description` varchar(500) DEFAULT NULL COMMENT '技能说明',
  `expect_skill` varchar(100) DEFAULT NULL COMMENT '期望交换的技能',
  `status` tinyint DEFAULT 1 COMMENT '1有效 0已关闭',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '发布时间',
  PRIMARY KEY (`id`),
  KEY `idx_skill_user` (`user_id`),
  KEY `idx_skill_name` (`skill_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能信息表';

CREATE TABLE `exchange_order` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `order_no` varchar(32) NOT NULL COMMENT '流转单号',
  `item_id` int NOT NULL COMMENT '目标物品id',
  `from_user_id` int NOT NULL COMMENT '发起方id',
  `to_user_id` int NOT NULL COMMENT '物品所有者id',
  `trade_mode` varchar(20) NOT NULL COMMENT 'exchange/consign',
  `offer_item_id` int DEFAULT NULL COMMENT '交换模式下用于交换的物品id',
  `order_status` tinyint DEFAULT 0 COMMENT '0待确认 1已确认 2待面交 3已完成 4已取消 5已违约',
  `appoint_time` datetime DEFAULT NULL COMMENT '预约面交时间',
  `appoint_place` varchar(50) DEFAULT NULL COMMENT '预约面交地点',
  `verify_code` varchar(64) DEFAULT NULL COMMENT '当前核销令牌校验摘要',
  `finish_time` datetime DEFAULT NULL COMMENT '完成时间',
  `close_reason` varchar(255) DEFAULT NULL COMMENT '取消或违约原因',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `deal_price` decimal(10,2) DEFAULT NULL COMMENT '协商确定的成交金额',
  `settlement` varchar(8) NOT NULL DEFAULT 'goods' COMMENT 'goods/cash/skill',
  `quote_message_id` int DEFAULT NULL COMMENT '形成正式单的报价消息',
  `service_provider_id` int DEFAULT NULL COMMENT '服务交付方用户编号',
  `service_terms` varchar(500) DEFAULT NULL COMMENT '服务内容和交付约定',
  `service_due` datetime DEFAULT NULL COMMENT '约定交付期限',
  `service_delivery` varchar(100) DEFAULT NULL COMMENT '交付渠道或方式',
  `service_progress` tinyint NOT NULL DEFAULT 0 COMMENT '0待交付 1待确认 2已确认',
  `appoint_version` int NOT NULL DEFAULT 0 COMMENT '当前有效预约版本',
  `verify_expires_at` datetime DEFAULT NULL COMMENT '当前核销令牌有效期',
  `request_key` char(36) DEFAULT NULL COMMENT '直接申请去重键',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  UNIQUE KEY `uk_direct_request` (`from_user_id`, `request_key`),
  UNIQUE KEY `uk_order_quote` (`quote_message_id`),
  UNIQUE KEY `uk_order_verify` (`verify_code`),
  KEY `idx_item_status` (`item_id`,`order_status`),
  KEY `idx_from_user` (`from_user_id`),
  KEY `idx_to_user` (`to_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='流转单表';

CREATE TABLE `donation` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `item_id` int NOT NULL COMMENT '捐赠物品id',
  `donor_id` int NOT NULL COMMENT '捐赠人id',
  `club_id` int NOT NULL COMMENT '接收社团用户id',
  `audit_status` tinyint DEFAULT 0 COMMENT '0待审核 1通过 2驳回',
  `audit_user` varchar(30) DEFAULT NULL COMMENT '审核人账号',
  `audit_time` datetime DEFAULT NULL COMMENT '审核时间',
  `audit_remark` varchar(255) DEFAULT NULL COMMENT '审核意见',
  `certificate_no` varchar(32) DEFAULT NULL COMMENT '捐赠凭证编号',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '申请时间',
  `received_qty` int DEFAULT NULL COMMENT '社团现场实收量',
  `distributed_qty` int NOT NULL DEFAULT 0 COMMENT '累计已发放量',
  `distributed_at` datetime DEFAULT NULL COMMENT '最近发放时间',
  `verify_token` char(64) DEFAULT NULL COMMENT '公开验真令牌校验摘要',
  `declared_qty` int NOT NULL DEFAULT 1 COMMENT '捐赠人申报数量',
  `distribution_log` json DEFAULT NULL COMMENT '逐笔发放历史JSON',
  PRIMARY KEY (`id`),
  KEY `idx_donation_club` (`club_id`),
  KEY `idx_donation_item` (`item_id`),
  UNIQUE KEY `uk_certificate_no` (`certificate_no`),
  UNIQUE KEY `uk_certificate_token` (`verify_token`),
  CONSTRAINT `chk_donation_recv` CHECK (`declared_qty` > 0 AND (`received_qty` IS NULL OR (`received_qty` BETWEEN 1 AND `declared_qty`))),
  CONSTRAINT `chk_donation_dist` CHECK (`distributed_qty` >= 0 AND `distributed_qty` <= COALESCE(`received_qty`, 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='捐赠记录表';

CREATE TABLE `credit_log` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `user_id` int NOT NULL COMMENT '用户id',
  `change_value` int NOT NULL COMMENT '变动值，正加负减',
  `reason_type` varchar(30) DEFAULT NULL COMMENT 'publish/finish/good_review/no_show/report_valid/timeout',
  `ref_id` int DEFAULT NULL COMMENT '关联业务单号',
  `remark` varchar(255) DEFAULT NULL COMMENT '变动说明',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
  `event_key` varchar(100) NOT NULL COMMENT '可重复计算的业务事件键',
  PRIMARY KEY (`id`),
  KEY `idx_credit_user` (`user_id`),
  UNIQUE KEY `uk_credit_event` (`user_id`, `event_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='信用流水表';

CREATE TABLE `review` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `order_id` int NOT NULL COMMENT '流转单id',
  `from_user_id` int NOT NULL COMMENT '评价人id',
  `to_user_id` int NOT NULL COMMENT '被评价人id',
  `score` tinyint DEFAULT 5 COMMENT '评分1-5',
  `content` varchar(500) DEFAULT NULL COMMENT '评价内容',
  `tags` varchar(255) DEFAULT NULL COMMENT '评价标签，逗号分隔',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '评价时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_from` (`order_id`,`from_user_id`),
  KEY `idx_review_to` (`to_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='履约评价表';

CREATE TABLE `notify` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `user_id` int NOT NULL COMMENT '接收人id',
  `title` varchar(100) NOT NULL COMMENT '通知标题',
  `content` varchar(500) DEFAULT NULL COMMENT '通知正文',
  `notify_type` varchar(30) DEFAULT NULL COMMENT 'order/audit/credit/system',
  `is_read` tinyint DEFAULT 0 COMMENT '0未读 1已读',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '生成时间',
  `ref_id` int DEFAULT NULL COMMENT '对应的业务对象编号',
  `sender_id` int DEFAULT NULL COMMENT '发送者用户编号',
  `decision` varchar(8) DEFAULT NULL COMMENT '普通通知为NULL；邀约为pending/accept/decline',
  `request_key` char(36) DEFAULT NULL COMMENT '本次提交的去重键',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_invite_request` (`sender_id`, `request_key`),
  KEY `idx_notify_user` (`user_id`,`is_read`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内通知表';

CREATE TABLE `report` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `item_id` int DEFAULT NULL COMMENT '被举报物品id',
  `reporter_id` int NOT NULL COMMENT '举报人id',
  `report_type` varchar(30) DEFAULT NULL COMMENT '举报或申诉类型',
  `report_content` varchar(500) DEFAULT NULL COMMENT '举报或申诉说明',
  `handle_status` tinyint DEFAULT 0 COMMENT '0待处理 1已处置 2驳回',
  `handle_user` varchar(30) DEFAULT NULL COMMENT '处置人',
  `handle_time` datetime DEFAULT NULL COMMENT '处置时间',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '举报时间',
  `ref_id` int DEFAULT NULL COMMENT '对应业务对象编号',
  `handle_remark` varchar(255) DEFAULT NULL COMMENT '处置说明',
  PRIMARY KEY (`id`),
  KEY `idx_report_status` (`handle_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='举报与申诉表';

CREATE TABLE `oper_log` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `user_id` int DEFAULT NULL COMMENT '操作人id',
  `user_name` varchar(30) DEFAULT NULL COMMENT '操作账号',
  `role` varchar(20) DEFAULT NULL COMMENT '操作角色',
  `oper_type` varchar(50) DEFAULT NULL COMMENT '操作类型',
  `oper_desc` varchar(255) DEFAULT NULL COMMENT '操作描述',
  `oper_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  `ip_address` varchar(50) DEFAULT NULL COMMENT '客户端ip',
  `duration_ms` int DEFAULT NULL COMMENT '耗时毫秒数',
  `result_code` int DEFAULT NULL COMMENT '处理结果业务码',
  PRIMARY KEY (`id`),
  KEY `idx_log_time` (`oper_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作日志表';

CREATE TABLE `stat_daily` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `stat_date` date NOT NULL COMMENT '统计业务日期',
  `campus` varchar(30) NOT NULL COMMENT '校区',
  `item_count` int NOT NULL DEFAULT 0 COMMENT '当日新增物品数',
  `completed_order_count` int NOT NULL DEFAULT 0 COMMENT '当日完成交接数',
  `donation_count` int NOT NULL DEFAULT 0 COMMENT '当日实收申请数',
  `breach_count` int NOT NULL DEFAULT 0 COMMENT '当日认定违约单数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最近更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_date_campus` (`stat_date`, `campus`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='按日统计表';

CREATE TABLE `activity` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `owner_id` int NOT NULL COMMENT '活动发起人编号',
  `title` varchar(80) NOT NULL COMMENT '活动名称',
  `description` varchar(500) DEFAULT NULL COMMENT '内容说明',
  `campus` varchar(30) NOT NULL COMMENT '校区',
  `start_time` datetime NOT NULL COMMENT '开始时间',
  `end_time` datetime NOT NULL COMMENT '结束时间',
  `capacity` int NOT NULL COMMENT '活动名额上限',
  `joined_count` int NOT NULL DEFAULT 0 COMMENT '已成功报名人数',
  `status` tinyint NOT NULL DEFAULT 0 COMMENT '0开放 1关闭',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最近更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_activity_time` (`campus`, `start_time`, `end_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='集市活动表';

CREATE TABLE `activity_join` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `activity_id` int NOT NULL COMMENT '活动编号',
  `user_id` int NOT NULL COMMENT '报名用户编号',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_activity_user` (`activity_id`, `user_id`),
  KEY `idx_activity_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活动报名表';

CREATE TABLE `trade_thread` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `item_id` int NOT NULL COMMENT '目标物品编号',
  `initiator_id` int NOT NULL COMMENT '会话发起人编号',
  `owner_id` int NOT NULL COMMENT '物品持有人编号',
  `version` int NOT NULL DEFAULT 0 COMMENT '当前协商版本',
  `latest_quote_id` int DEFAULT NULL COMMENT '最新报价消息编号',
  `last_message_time` datetime DEFAULT NULL COMMENT '最近消息时间',
  `order_id` int DEFAULT NULL COMMENT '对应的正式单编号',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_trade_thread` (`item_id`, `initiator_id`, `owner_id`),
  KEY `idx_thread_owner` (`owner_id`, `last_message_time`),
  KEY `idx_thread_initiator` (`initiator_id`, `last_message_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交易会话表';

CREATE TABLE `trade_message` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  `thread_id` int NOT NULL COMMENT '所属会话编号',
  `sender_id` int NOT NULL COMMENT '发送者用户编号',
  `request_key` char(36) NOT NULL COMMENT '本次提交的去重键',
  `kind` varchar(8) NOT NULL COMMENT 'text/quote',
  `content` varchar(500) DEFAULT NULL COMMENT '消息正文',
  `quote_version` int DEFAULT NULL COMMENT '本条报价版本',
  `settlement` varchar(8) DEFAULT NULL COMMENT 'goods/cash/skill',
  `deal_price` decimal(10,2) DEFAULT NULL COMMENT '协商确定的成交金额',
  `offer_item_id` int DEFAULT NULL COMMENT '提供的交换物编号',
  `service_terms` varchar(500) DEFAULT NULL COMMENT '服务内容和交付约定',
  `service_due` datetime DEFAULT NULL COMMENT '约定交付期限',
  `service_delivery` varchar(100) DEFAULT NULL COMMENT '交付渠道或方式',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_message_request` (`thread_id`, `sender_id`, `request_key`),
  UNIQUE KEY `uk_thread_quote_version` (`thread_id`, `quote_version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会话消息与报价表';
