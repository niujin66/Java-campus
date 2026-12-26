-- 校园闲置互助流转平台（Campus Loop）演示数据增强脚本（可重入）
--
-- 使用顺序：
--   1) sql/schema.sql      建库与 17 张表
--   2) sql/data.sql        基础账号、8 大一级分类、2 条基础活动
--   3) sql/demo-data.sql   本脚本：在售物品、已完成订单、信用流水、待审申请、活动与 stat_daily 回填
--
-- 说明：
--   * 所有日期相对执行当天生成，答辩/演示期间始终处于“近 7 天 / 近 30 天”区间；
--   * 演示实体统一使用 9000+ 号段，避免与正常业务自增 ID 冲突；
--   * 全部 INSERT 均可重复执行；最后会按 App 同一口径重算最近 31 天的 stat_daily（覆盖不累加）；
--   * 本脚本不修改 sql/schema.sql，也不删除任何已有业务数据。

SET NAMES utf8mb4;
USE `campus_loop`;
SET time_zone = '+08:00';

-- ---------------------------------------------------------------------------
-- 1. 演示学生（9001~9004 已认证；9005~9006 待人工复核校园身份）
--    初始密码均为 123456（与 data.sql 相同的 BCrypt 散列）
-- ---------------------------------------------------------------------------
INSERT INTO `user`
  (`id`, `username`, `password`, `real_name`, `role`, `student_no`, `college`, `campus`,
   `credit_score`, `auth_status`, `status`, `contact`, `campus_email`, `auth_pending`)
VALUES
  (9001, 'demo_student03', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '周同学', 'student', '8204240103', '土木工程学院', '铁道', 100, 1, 1, 'QQ: 10086003', '8204240103@csu.edu.cn', 0),
  (9002, 'demo_student04', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '陈同学', 'student', '8204240104', '数学与统计学院', '本部', 100, 1, 1, 'QQ: 10086004', '8204240104@csu.edu.cn', 0),
  (9003, 'demo_student05', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '许同学', 'student', '8204240105', '外国语学院', '新校区', 100, 1, 1, 'QQ: 10086005', '8204240105@csu.edu.cn', 0),
  (9004, 'demo_student06', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '何同学', 'student', '8204240106', '商学院', '本部', 100, 1, 1, 'QQ: 10086006', '8204240106@csu.edu.cn', 0),
  (9005, 'demo_verify01', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '孟同学', 'student', '8204240107', '法学院', '本部', 100, 0, 1, 'QQ: 10086007', '8204240107@csu.edu.cn', 1),
  (9006, 'demo_verify02', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '唐同学', 'student', '8204240108', '物理学院', '新校区', 100, 0, 1, 'QQ: 10086008', '8204240108@csu.edu.cn', 1)
ON DUPLICATE KEY UPDATE
  `real_name` = VALUES(`real_name`),
  `role` = VALUES(`role`),
  `student_no` = VALUES(`student_no`),
  `college` = VALUES(`college`),
  `campus` = VALUES(`campus`),
  `credit_score` = VALUES(`credit_score`),
  `auth_status` = VALUES(`auth_status`),
  `status` = VALUES(`status`),
  `contact` = VALUES(`contact`),
  `campus_email` = VALUES(`campus_email`),
  `auth_pending` = VALUES(`auth_pending`);

-- ---------------------------------------------------------------------------
-- 2. 物品：覆盖 8 大一级分类、3 个校区、3 种流转方式；包含在售、待审、已完成、
--    锁定中、待审/驳回捐赠物品。cover_url 留空，前端展示占位图。
-- ---------------------------------------------------------------------------
INSERT INTO `item`
  (`id`, `owner_id`, `title`, `category_id`, `condition_level`, `trade_mode`, `expect_item`, `price`,
   `campus`, `trade_place`, `description`, `status`, `view_count`, `is_deleted`, `create_time`,
   `listing_kind`, `allow_skill`, `lock_kind`, `lock_ref_id`)
VALUES
  -- 2.1 在售物品（status=1，12 件，近 7 天/30 天均有新增）
  (9101, 5, 'iPad Air 5 64G 星光色', 101, '九成新', 'exchange', '降噪耳机或数码配件', 1680.00,
   '新校区', '新校区图书馆一楼', '自用 iPad Air 5，屏幕与四角保护良好，附保护壳，可当面验机。', 1, 86, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 1 DAY), '09:30:00'), 'offer', 1, NULL, NULL),
  (9102, 6, '高等数学（第七版）上下册', 201, '八成新', 'exchange', '考研数学资料', 28.00,
   '校本部', '校本部二食堂门口', '教材有少量笔记，适合大一复习使用。', 1, 64, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '10:10:00'), 'offer', 0, NULL, NULL),
  (9103, 9001, '米家护眼台灯 Pro', 301, '九成新', 'consign', NULL, 135.00,
   '铁道校区', '铁道校区图书馆门口', '宿舍自用护眼台灯，亮度三档可调，功能正常。', 1, 52, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 3 DAY), '11:20:00'), 'offer', 0, NULL, NULL),
  (9104, 9002, '尤尼克斯羽毛球拍双拍', 401, '八成新', 'consign', NULL, 160.00,
   '校本部', '校本部体育馆', '双拍含拍套，适合课程和社团活动。', 1, 71, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 5 DAY), '14:00:00'), 'offer', 0, NULL, NULL),
  (9105, 9003, '优衣库轻型羽绒服 M 码', 5, '九成新', 'consign', NULL, 120.00,
   '新校区', '新校区宿舍楼下', '仅试穿，尺码不合转出。', 1, 47, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 7 DAY), '16:30:00'), 'offer', 0, NULL, NULL),
  (9106, 9004, '捷安特校园通勤自行车', 601, '八成新', 'consign', NULL, 420.00,
   '校本部', '校本部南门', '车况良好，刹车与变速正常，送车锁。', 1, 93, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 10 DAY), '09:40:00'), 'offer', 0, NULL, NULL),
  (9107, 5, '民谣吉他 41 寸入门款', 7, '八成新', 'exchange', '摄影器材或键盘', 290.00,
   '新校区', '新校区艺术楼', '入门练习吉他，附琴包与变调夹。', 1, 59, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 14 DAY), '15:10:00'), 'offer', 1, NULL, NULL),
  (9108, 6, '宿舍收纳箱三件套', 8, '九成新', 'exchange', '宿舍小家电', 35.00,
   '校本部', '校本部宿舍区', '毕业清仓，三只不同尺寸收纳箱。', 1, 38, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 6 DAY), '12:30:00'), 'offer', 0, NULL, NULL),
  (9109, 9001, '罗技 K380 蓝牙键盘', 102, '九成新', 'consign', NULL, 99.00,
   '铁道校区', '铁道校区图书馆', '可同时连接三台设备，附充电线。', 1, 61, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 4 DAY), '13:15:00'), 'offer', 0, NULL, NULL),
  (9110, 9003, '考研英语一真题与笔记', 202, '七成新', 'consign', NULL, 45.00,
   '新校区', '新校区教学楼', '近十年真题与个人笔记，重点划线较多。', 1, 44, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 11 DAY), '17:05:00'), 'offer', 0, NULL, NULL),
  (9111, 9002, '宿舍小型饮水机', 302, '九成新', 'consign', NULL, 80.00,
   '校本部', '校本部宿舍楼下', '冷热两用，适合宿舍使用。', 1, 33, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 12 DAY), '11:45:00'), 'offer', 0, NULL, NULL),
  (9112, 9004, '迪卡侬瑜伽垫', 401, '九成新', 'exchange', '运动护具或跳绳', 39.00,
   '校本部', '校本部操场', '加厚防滑瑜伽垫，附收纳带。', 1, 29, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 20 DAY), '15:25:00'), 'offer', 0, NULL, NULL),

  -- 2.2 待审物品（status=0，管理员审核队列）
  (9113, 9004, '九成新机械键盘', 102, '九成新', 'consign', NULL, 150.00,
   '校本部', '校本部南门', '茶轴机械键盘，背光正常，键帽完整。', 0, 0, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 1 DAY), '18:10:00'), 'offer', 0, NULL, NULL),
  (9114, 9002, '毕业季落地衣架', 301, '八成新', 'exchange', '收纳用品', 50.00,
   '校本部', '校本部宿舍楼下', '可折叠落地衣架，承重稳定。', 0, 0, 0,
   TIMESTAMP(CURDATE(), '09:15:00'), 'offer', 0, NULL, NULL),
  (9115, 9003, '便携蓝牙音箱', 102, '九成新', 'consign', NULL, 88.00,
   '新校区', '新校区图书馆', '音质清晰，续航正常，附充电线。', 0, 0, 0,
   TIMESTAMP(CURDATE(), '11:40:00'), 'offer', 0, NULL, NULL),

  -- 2.3 已完成流转的目标物品（status=3，6 件）
  (9121, 6, '高数习题册与错题本', 201, '八成新', 'exchange', '英语资料', 20.00,
   '校本部', '校本部二食堂', '习题册附个人错题整理。', 3, 55, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 15 DAY), '08:50:00'), 'offer', 0, NULL, NULL),
  (9122, 9004, '宿舍护眼小台灯', 301, '九成新', 'consign', NULL, 80.00,
   '校本部', '校本部宿舍区', '三档调光，USB 供电。', 3, 40, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 18 DAY), '10:20:00'), 'offer', 0, NULL, NULL),
  (9123, 9001, '降噪蓝牙耳机', 102, '八成新', 'exchange', '键盘或鼠标', 230.00,
   '铁道校区', '铁道校区图书馆', '头戴式降噪耳机，耳罩完好。', 3, 77, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 20 DAY), '11:00:00'), 'offer', 0, NULL, NULL),
  (9124, 9003, '摄影三脚架 手机单反通用', 102, '八成新', 'exchange', '技能服务', 180.00,
   '新校区', '新校区艺术楼', '可折叠三脚架，支持手机与单反。', 3, 66, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 4 DAY), '09:20:00'), 'offer', 1, NULL, NULL),
  (9125, 9002, '英语四六级备考资料', 202, '八成新', 'exchange', '其他学习资料', 30.00,
   '校本部', '校本部图书馆', '真题、词汇书与作文模板一套。', 3, 49, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 25 DAY), '14:40:00'), 'offer', 0, NULL, NULL),
  (9126, 9004, '自行车前灯套装', 601, '九成新', 'consign', NULL, 35.00,
   '校本部', '校本部南门', '前后灯套装，USB 充电。', 3, 36, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 6 DAY), '13:35:00'), 'offer', 0, NULL, NULL),

  -- 2.4 换物订单中的“交换方物品”（status=3，3 件）
  (9127, 5, '交换用 Kindle 青春版', 101, '九成新', 'exchange', 'iPad 或等价数码', 520.00,
   '新校区', '新校区图书馆', '交换用 Kindle，已随换物订单完成交接。', 3, 58, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 16 DAY), '10:00:00'), 'offer', 0, NULL, NULL),
  (9128, 6, '交换用蓝牙麦克风', 102, '九成新', 'exchange', '耳机', 150.00,
   '校本部', '校本部图书馆', '交换用蓝牙麦克风，已随换物订单完成交接。', 3, 31, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 19 DAY), '11:00:00'), 'offer', 0, NULL, NULL),
  (9129, 9004, '交换用拍立得相机', 7, '八成新', 'exchange', '学习资料', 320.00,
   '校本部', '校本部体育馆', '交换用拍立得相机，已随换物订单完成交接。', 3, 62, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 21 DAY), '16:00:00'), 'offer', 0, NULL, NULL),

  -- 2.5 进行中流转单占用的物品（status=2，2 件）
  (9131, 9001, '电热水壶 1.5L', 301, '九成新', 'consign', NULL, 45.00,
   '铁道校区', '铁道校区宿舍区', '宿舍可用电热水壶，功能正常。', 2, 42, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 3 DAY), '10:05:00'), 'offer', 0, 'order', 9011),
  (9132, 9004, '折叠书桌 60cm', 301, '八成新', 'consign', NULL, 60.00,
   '校本部', '校本部宿舍区', '可折叠，适合宿舍阅读。', 2, 37, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '15:50:00'), 'offer', 0, 'order', 9012),

  -- 2.6 捐赠物品：已通过（status=3）、待审（status=2 且锁定给 donation）、已驳回（status=1）
  (9201, 6, '课外读物套装（10 册）', 2, '八成新', 'exchange', NULL, 0.00,
   '校本部', '校本部图书馆', '课外读物十册，用于公益捐赠演示。', 3, 20, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 6 DAY), '10:30:00'), 'offer', 0, NULL, NULL),
  (9202, 9001, '宿舍闲置衣物一袋', 5, '九成新', 'exchange', NULL, 0.00,
   '新校区', '新校区宿舍区', '宿舍闲置衣物一袋，用于公益捐赠演示。', 3, 18, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 8 DAY), '11:10:00'), 'offer', 0, NULL, NULL),
  (9203, 9002, '旧书与文具套装', 2, '八成新', 'exchange', NULL, 0.00,
   '铁道校区', '铁道校区图书馆', '旧书与文具套装，用于公益捐赠演示。', 3, 22, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 12 DAY), '09:50:00'), 'offer', 0, NULL, NULL),
  (9204, 9003, '毛绒玩具与摆件', 7, '九成新', 'exchange', NULL, 0.00,
   '校本部', '校本部活动中心', '毛绒玩具与摆件，用于公益捐赠演示。', 3, 15, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 16 DAY), '14:15:00'), 'offer', 0, NULL, NULL),
  (9205, 9004, '运动护具与跳绳', 4, '八成新', 'exchange', NULL, 0.00,
   '新校区', '新校区体育馆', '运动护具与跳绳，用于公益捐赠演示。', 3, 17, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 22 DAY), '10:40:00'), 'offer', 0, NULL, NULL),
  (9206, 5, '旧台灯与小风扇', 3, '八成新', 'exchange', NULL, 0.00,
   '铁道校区', '铁道校区宿舍区', '旧台灯与小风扇，用于公益捐赠演示。', 3, 14, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 28 DAY), '15:00:00'), 'offer', 0, NULL, NULL),
  (9207, 5, '待审捐赠：图书一箱', 2, '八成新', 'exchange', NULL, 0.00,
   '校本部', '校本部图书馆', '待审核捐赠：图书一箱。', 2, 0, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '10:25:00'), 'offer', 0, 'donation', 9307),
  (9208, 6, '待审捐赠：冬衣一批', 5, '九成新', 'exchange', NULL, 0.00,
   '新校区', '新校区宿舍区', '待审核捐赠：冬衣一批。', 2, 0, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 3 DAY), '16:00:00'), 'offer', 0, 'donation', 9308),
  (9209, 9004, '捐赠驳回：旧鞋服', 5, '八成新', 'exchange', NULL, 0.00,
   '铁道校区', '铁道校区宿舍区', '捐赠申请已驳回，物品已退回在售。', 1, 12, 0,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 5 DAY), '09:30:00'), 'offer', 0, NULL, NULL)
ON DUPLICATE KEY UPDATE
  `owner_id` = VALUES(`owner_id`),
  `title` = VALUES(`title`),
  `category_id` = VALUES(`category_id`),
  `condition_level` = VALUES(`condition_level`),
  `trade_mode` = VALUES(`trade_mode`),
  `expect_item` = VALUES(`expect_item`),
  `price` = VALUES(`price`),
  `campus` = VALUES(`campus`),
  `trade_place` = VALUES(`trade_place`),
  `description` = VALUES(`description`),
  `status` = VALUES(`status`),
  `view_count` = VALUES(`view_count`),
  `is_deleted` = VALUES(`is_deleted`),
  `create_time` = VALUES(`create_time`),
  `listing_kind` = VALUES(`listing_kind`),
  `allow_skill` = VALUES(`allow_skill`),
  `lock_kind` = VALUES(`lock_kind`),
  `lock_ref_id` = VALUES(`lock_ref_id`);

-- ---------------------------------------------------------------------------
-- 3. 流转单：6 条已完成（goods×3、cash×2、skill×1）、2 条进行中、2 条超时违约
-- ---------------------------------------------------------------------------
INSERT INTO `exchange_order`
  (`id`, `order_no`, `item_id`, `from_user_id`, `to_user_id`, `trade_mode`, `offer_item_id`,
   `order_status`, `appoint_time`, `appoint_place`, `finish_time`, `close_reason`, `create_time`,
   `deal_price`, `settlement`, `service_provider_id`, `service_terms`, `service_due`, `service_delivery`,
   `service_progress`, `appoint_version`)
VALUES
  -- 3.1 已完成订单
  (9001, 'DEMO-C-9001', 9121, 5, 6, 'exchange', 9127, 3,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 5 DAY), '12:00:00'), '校本部二食堂门口',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 5 DAY), '15:00:00'), NULL,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 7 DAY), '09:00:00'), 0.00, 'goods',
   NULL, NULL, NULL, NULL, 0, 1),
  (9002, 'DEMO-C-9002', 9122, 9001, 9004, 'consign', NULL, 3,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 8 DAY), '13:00:00'), '校本部宿舍区',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 8 DAY), '16:00:00'), NULL,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 10 DAY), '10:00:00'), 75.00, 'cash',
   NULL, NULL, NULL, NULL, 0, 1),
  (9003, 'DEMO-C-9003', 9123, 6, 9001, 'exchange', 9128, 3,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 12 DAY), '14:00:00'), '铁道校区图书馆',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 12 DAY), '17:00:00'), NULL,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 14 DAY), '10:00:00'), 0.00, 'goods',
   NULL, NULL, NULL, NULL, 0, 1),
  (9004, 'DEMO-C-9004', 9124, 9002, 9003, 'exchange', NULL, 3,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '14:00:00'), '新校区艺术楼',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '16:30:00'), NULL,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 3 DAY), '09:00:00'), 0.00, 'skill',
   9002, '摄影入门与后期处理辅导 2 次（每次 60 分钟）',
   TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 5 DAY), '18:00:00'), '线上 + 线下面授', 2, 1),
  (9005, 'DEMO-C-9005', 9125, 9004, 9002, 'exchange', 9129, 3,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 18 DAY), '12:00:00'), '校本部图书馆',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 18 DAY), '15:00:00'), NULL,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 20 DAY), '09:00:00'), 0.00, 'goods',
   NULL, NULL, NULL, NULL, 0, 1),
  (9006, 'DEMO-C-9006', 9126, 6, 9004, 'consign', NULL, 3,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 1 DAY), '14:00:00'), '校本部南门',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 1 DAY), '16:40:00'), NULL,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '09:00:00'), 35.00, 'cash',
   NULL, NULL, NULL, NULL, 0, 1),

  -- 3.2 进行中的订单（等待面交 / 已确认未预约）
  (9011, 'DEMO-O-9011', 9131, 6, 9001, 'consign', NULL, 2,
   TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '18:00:00'), '铁道校区图书馆门口',
   NULL, NULL, TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 1 DAY), '09:00:00'), 45.00, 'cash',
   NULL, NULL, NULL, NULL, 0, 1),
  (9012, 'DEMO-O-9012', 9132, 5, 9004, 'consign', NULL, 1,
   NULL, NULL, NULL, NULL, TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 1 DAY), '10:30:00'), 60.00, 'cash',
   NULL, NULL, NULL, NULL, 0, 0),

  -- 3.3 超时违约订单（履约日期 = appoint_time + 24h，见 stat_daily 回填）
  (9021, 'DEMO-B-9021', 9105, 5, 9003, 'consign', NULL, 5,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 4 DAY), '18:00:00'), '新校区图书馆',
   NULL, '超时未面交，系统自动关闭', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 5 DAY), '09:00:00'),
   100.00, 'cash', NULL, NULL, NULL, NULL, 0, 1),
  (9022, 'DEMO-B-9022', 9110, 6, 9003, 'consign', NULL, 5,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 8 DAY), '10:00:00'), '新校区教学楼',
   NULL, '超时未面交，系统自动关闭', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 10 DAY), '09:00:00'),
   45.00, 'cash', NULL, NULL, NULL, NULL, 0, 1)
ON DUPLICATE KEY UPDATE
  `order_no` = VALUES(`order_no`),
  `item_id` = VALUES(`item_id`),
  `from_user_id` = VALUES(`from_user_id`),
  `to_user_id` = VALUES(`to_user_id`),
  `trade_mode` = VALUES(`trade_mode`),
  `offer_item_id` = VALUES(`offer_item_id`),
  `order_status` = VALUES(`order_status`),
  `appoint_time` = VALUES(`appoint_time`),
  `appoint_place` = VALUES(`appoint_place`),
  `finish_time` = VALUES(`finish_time`),
  `close_reason` = VALUES(`close_reason`),
  `create_time` = VALUES(`create_time`),
  `deal_price` = VALUES(`deal_price`),
  `settlement` = VALUES(`settlement`),
  `service_provider_id` = VALUES(`service_provider_id`),
  `service_terms` = VALUES(`service_terms`),
  `service_due` = VALUES(`service_due`),
  `service_delivery` = VALUES(`service_delivery`),
  `service_progress` = VALUES(`service_progress`),
  `appoint_version` = VALUES(`appoint_version`);

-- ---------------------------------------------------------------------------
-- 4. 捐赠记录：6 条已实收、2 条待审、1 条驳回
-- ---------------------------------------------------------------------------
INSERT INTO `donation`
  (`id`, `item_id`, `donor_id`, `club_id`, `audit_status`, `audit_user`, `audit_time`, `audit_remark`,
   `certificate_no`, `create_time`, `received_qty`, `distributed_qty`, `distributed_at`, `verify_token`,
   `declared_qty`, `distribution_log`)
VALUES
  (9301, 9201, 6, 2, 1, 'admin', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '15:00:00'),
   '现场清点无误，已实收入库', 'DEMO-CERT-0001', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 4 DAY), '10:00:00'),
   10, 6, TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 1 DAY), '11:00:00'), NULL, 12, NULL),
  (9302, 9202, 9001, 3, 1, 'admin', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 4 DAY), '15:30:00'),
   '现场清点无误，已实收入库', 'DEMO-CERT-0002', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 6 DAY), '10:00:00'),
   5, 0, NULL, NULL, 6, NULL),
  (9303, 9203, 9002, 4, 1, 'admin', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 7 DAY), '14:30:00'),
   '现场清点无误，已实收入库', 'DEMO-CERT-0003', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 9 DAY), '10:00:00'),
   8, 3, TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '16:00:00'), NULL, 10, NULL),
  (9304, 9204, 9003, 2, 1, 'admin', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 12 DAY), '11:00:00'),
   '现场清点无误，已实收入库', 'DEMO-CERT-0004', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 14 DAY), '10:00:00'),
   4, 4, TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 5 DAY), '10:00:00'), NULL, 4, NULL),
  (9305, 9205, 9004, 3, 1, 'admin', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 18 DAY), '15:00:00'),
   '现场清点无误，已实收入库', 'DEMO-CERT-0005', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 20 DAY), '10:00:00'),
   6, 2, TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 3 DAY), '09:30:00'), NULL, 8, NULL),
  (9306, 9206, 5, 4, 1, 'admin', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 24 DAY), '14:00:00'),
   '现场清点无误，已实收入库', 'DEMO-CERT-0006', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 26 DAY), '10:00:00'),
   3, 0, NULL, NULL, 3, NULL),
  (9307, 9207, 5, 2, 0, NULL, NULL, NULL, NULL,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 2 DAY), '10:25:00'), NULL, 0, NULL, NULL, 5, NULL),
  (9308, 9208, 6, 3, 0, NULL, NULL, NULL, NULL,
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 3 DAY), '16:00:00'), NULL, 0, NULL, NULL, 3, NULL),
  (9309, 9209, 9004, 4, 2, 'admin', TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 3 DAY), '14:00:00'),
   '物品不符合接收范围，已退回上架', NULL, TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 5 DAY), '09:30:00'),
   NULL, 0, NULL, NULL, 2, NULL)
ON DUPLICATE KEY UPDATE
  `item_id` = VALUES(`item_id`),
  `donor_id` = VALUES(`donor_id`),
  `club_id` = VALUES(`club_id`),
  `audit_status` = VALUES(`audit_status`),
  `audit_user` = VALUES(`audit_user`),
  `audit_time` = VALUES(`audit_time`),
  `audit_remark` = VALUES(`audit_remark`),
  `certificate_no` = VALUES(`certificate_no`),
  `create_time` = VALUES(`create_time`),
  `received_qty` = VALUES(`received_qty`),
  `distributed_qty` = VALUES(`distributed_qty`),
  `distributed_at` = VALUES(`distributed_at`),
  `verify_token` = VALUES(`verify_token`),
  `declared_qty` = VALUES(`declared_qty`),
  `distribution_log` = VALUES(`distribution_log`);

-- ---------------------------------------------------------------------------
-- 5. 活动与报名（相对当天生成，答辩时始终有进行中/即将开始的活动）
-- ---------------------------------------------------------------------------
INSERT INTO `activity`
  (`id`, `owner_id`, `title`, `description`, `campus`, `start_time`, `end_time`, `capacity`,
   `joined_count`, `status`, `create_time`)
VALUES
  (9401, 2, '期末换物集市 · 新校区', '期末复习季，带上闲置教材、文具和小电器，现场见物换物。',
   '新校区', DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 10 DAY), 60, 0, 0, NOW()),
  (9402, 3, '毕业季宿舍好物交换周', '台灯、收纳、小家电和宿舍日用品集中流转，让好物继续留在校园。',
   '本部', DATE_ADD(NOW(), INTERVAL 3 DAY), DATE_ADD(NOW(), INTERVAL 12 DAY), 80, 0, 0, NOW()),
  (9403, 4, '旧书漂流与共读夜', '带一本读过的旧书来交换，现场设置共读与分享环节。',
   '铁道', DATE_ADD(NOW(), INTERVAL 7 DAY), DATE_ADD(NOW(), INTERVAL 14 DAY), 40, 0, 0, NOW()),
  (9404, 2, '周末摄影器材互换', '相机、三脚架、补光灯与摄影配件现场交流互换。',
   '新校区', DATE_ADD(NOW(), INTERVAL 2 DAY), DATE_ADD(NOW(), INTERVAL 5 DAY), 30, 0, 0, NOW())
ON DUPLICATE KEY UPDATE
  `owner_id` = VALUES(`owner_id`),
  `title` = VALUES(`title`),
  `description` = VALUES(`description`),
  `campus` = VALUES(`campus`),
  `start_time` = VALUES(`start_time`),
  `end_time` = VALUES(`end_time`),
  `capacity` = VALUES(`capacity`),
  `status` = VALUES(`status`);

-- uk_activity_user(activity_id,user_id) 保证重复执行不重复占座
INSERT IGNORE INTO `activity_join` (`activity_id`, `user_id`, `create_time`)
VALUES
  (9401, 5, NOW()), (9401, 6, NOW()), (9401, 9001, NOW()), (9401, 9002, NOW()), (9401, 9003, NOW()),
  (9402, 5, NOW()), (9402, 6, NOW()), (9402, 9001, NOW()), (9402, 9004, NOW()),
  (9403, 6, NOW()), (9403, 9002, NOW()), (9403, 9003, NOW()),
  (9404, 5, NOW()), (9404, 9001, NOW());

-- 按实际报名行重算 joined_count，避免演示脚本重跑把运行时报名覆盖掉
UPDATE `activity` a
LEFT JOIN (
  SELECT `activity_id`, COUNT(*) AS joined
  FROM `activity_join`
  WHERE `activity_id` IN (9401, 9402, 9403, 9404)
  GROUP BY `activity_id`
) j ON j.`activity_id` = a.`id`
SET a.`joined_count` = COALESCE(j.joined, 0)
WHERE a.`id` IN (9401, 9402, 9403, 9404);

-- ---------------------------------------------------------------------------
-- 6. 已完成订单的履约评价（也是 good_review 信用流水的事实来源）
-- ---------------------------------------------------------------------------
INSERT INTO `review`
  (`id`, `order_id`, `from_user_id`, `to_user_id`, `score`, `content`, `tags`, `create_time`)
VALUES
  (9501, 9001, 5, 6, 5, '物品与描述一致，面交过程顺畅。', '物品相符,沟通顺畅',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 5 DAY), '16:00:00')),
  (9502, 9002, 9001, 9004, 4, '台灯亮度不错，交易很准时。', '准时,性价比高',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 8 DAY), '17:00:00')),
  (9503, 9003, 6, 9001, 5, '教材和笔记整理得很整齐，换物体验很好。', '物品相符,沟通顺畅',
   TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 12 DAY), '18:00:00'))
ON DUPLICATE KEY UPDATE
  `order_id` = VALUES(`order_id`),
  `from_user_id` = VALUES(`from_user_id`),
  `to_user_id` = VALUES(`to_user_id`),
  `score` = VALUES(`score`),
  `content` = VALUES(`content`),
  `tags` = VALUES(`tags`),
  `create_time` = VALUES(`create_time`);

-- ---------------------------------------------------------------------------
-- 7. 信用流水：审核通过 publish(+2)、核销完成 finish(+5)、收到好评 good_review(+3)
--    uk_credit_event(user_id, event_key) 去重；INSERT IGNORE 保留已有真实流水。
-- ---------------------------------------------------------------------------
-- 7.1 审核通过（与 ItemAuditService 的 event_key 口径一致：publish:<itemId>）
INSERT IGNORE INTO `credit_log`
  (`user_id`, `change_value`, `reason_type`, `ref_id`, `remark`, `create_time`, `event_key`)
SELECT i.`owner_id`, 2, 'publish', i.`id`, '物品审核通过（演示数据）',
       DATE_ADD(i.`create_time`, INTERVAL 1 HOUR), CONCAT('publish:', i.`id`)
FROM `item` i
WHERE i.`id` BETWEEN 9101 AND 9209
  AND i.`status` <> 0;

-- 7.2 核销完成（与 CreditEvent.eventKeyFor 的口径一致）
INSERT IGNORE INTO `credit_log`
  (`user_id`, `change_value`, `reason_type`, `ref_id`, `remark`, `create_time`, `event_key`)
SELECT o.`from_user_id`, 5, 'finish', o.`id`, '流转单核销完成（演示数据）', o.`finish_time`,
       CONCAT('finish:order:', o.`id`, ':user:', o.`from_user_id`)
FROM `exchange_order` o
WHERE o.`id` BETWEEN 9001 AND 9006 AND o.`order_status` = 3
UNION ALL
SELECT o.`to_user_id`, 5, 'finish', o.`id`, '流转单核销完成（演示数据）', o.`finish_time`,
       CONCAT('finish:order:', o.`id`, ':user:', o.`to_user_id`)
FROM `exchange_order` o
WHERE o.`id` BETWEEN 9001 AND 9006 AND o.`order_status` = 3;

-- 7.3 收到好评（与 CreditArchiveService 的 event_key 口径一致：review:<orderId>:<fromUserId>）
INSERT IGNORE INTO `credit_log`
  (`user_id`, `change_value`, `reason_type`, `ref_id`, `remark`, `create_time`, `event_key`)
SELECT r.`to_user_id`, 3, 'good_review', r.`order_id`, '收到履约好评（演示数据）', r.`create_time`,
       CONCAT('review:', r.`order_id`, ':', r.`from_user_id`)
FROM `review` r
WHERE r.`id` IN (9501, 9502, 9503);

-- ---------------------------------------------------------------------------
-- 8. 按 App 同一口径回填最近 31 天的 stat_daily（含今天；重跑覆盖不累加）
--    口径：发布按 item.create_time，完成按 finish_time(status=3)，捐赠按 audit_time(1)，
--    违约按 appoint_time + 24h（与 CloseOrderTask 的 24h 同源）。
-- ---------------------------------------------------------------------------
SET @stat_from = DATE_SUB(CURDATE(), INTERVAL 31 DAY);
SET @stat_to = DATE_ADD(CURDATE(), INTERVAL 1 DAY);

INSERT INTO `stat_daily`
  (`stat_date`, `campus`, `item_count`, `completed_order_count`, `donation_count`, `breach_count`)
SELECT stat_date, campus,
       SUM(item_count) AS item_count,
       SUM(completed_order_count) AS completed_order_count,
       SUM(donation_count) AS donation_count,
       SUM(breach_count) AS breach_count
FROM (
  SELECT DATE(i.`create_time`) AS stat_date, COALESCE(i.`campus`, '其他') AS campus,
         COUNT(*) AS item_count, 0 AS completed_order_count, 0 AS donation_count, 0 AS breach_count
  FROM `item` i
  WHERE i.`create_time` >= @stat_from AND i.`create_time` < @stat_to
  GROUP BY DATE(i.`create_time`), COALESCE(i.`campus`, '其他')

  UNION ALL

  SELECT DATE(o.`finish_time`), COALESCE(i.`campus`, '其他'), 0, COUNT(*), 0, 0
  FROM `exchange_order` o
  INNER JOIN `item` i ON i.`id` = o.`item_id`
  WHERE o.`order_status` = 3
    AND o.`finish_time` >= @stat_from AND o.`finish_time` < @stat_to
  GROUP BY DATE(o.`finish_time`), COALESCE(i.`campus`, '其他')

  UNION ALL

  SELECT DATE(d.`audit_time`), COALESCE(i.`campus`, '其他'), 0, 0, COUNT(*), 0
  FROM `donation` d
  INNER JOIN `item` i ON i.`id` = d.`item_id`
  WHERE d.`audit_status` = 1
    AND d.`audit_time` >= @stat_from AND d.`audit_time` < @stat_to
  GROUP BY DATE(d.`audit_time`), COALESCE(i.`campus`, '其他')

  UNION ALL

  SELECT DATE(DATE_ADD(o.`appoint_time`, INTERVAL 24 HOUR)), COALESCE(i.`campus`, '其他'), 0, 0, 0, COUNT(*)
  FROM `exchange_order` o
  INNER JOIN `item` i ON i.`id` = o.`item_id`
  WHERE o.`order_status` = 5
    AND o.`appoint_time` IS NOT NULL
    AND o.`appoint_time` >= DATE_SUB(@stat_from, INTERVAL 24 HOUR)
    AND o.`appoint_time` < DATE_SUB(@stat_to, INTERVAL 24 HOUR)
  GROUP BY DATE(DATE_ADD(o.`appoint_time`, INTERVAL 24 HOUR)), COALESCE(i.`campus`, '其他')
) x
GROUP BY stat_date, campus
ON DUPLICATE KEY UPDATE
  `item_count` = VALUES(`item_count`),
  `completed_order_count` = VALUES(`completed_order_count`),
  `donation_count` = VALUES(`donation_count`),
  `breach_count` = VALUES(`breach_count`),
  `update_time` = CURRENT_TIMESTAMP;

-- 演示数据完成。可用以下查询核对：
-- SELECT * FROM stat_daily WHERE stat_date >= DATE_SUB(CURDATE(), INTERVAL 7 DAY) ORDER BY stat_date, campus;
-- SELECT COUNT(*) AS pending_items FROM item WHERE id BETWEEN 9113 AND 9115 AND status = 0;
-- SELECT COUNT(*) AS pending_donations FROM donation WHERE id IN (9307, 9308) AND audit_status = 0;
