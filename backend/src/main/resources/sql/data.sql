-- 校园闲置互助流转平台（Campus Loop · 中南蓝集）可重入初始化数据脚本 (V1.5)
-- 说明：所有演示账号初始密码均为 123456（BCrypt 强度 10 散列）
--
-- 可重入包装（公共基础模块对齐新增；演示数据内容未变）：
--   1. 前置 SET NAMES utf8mb4：Windows 客户端默认 gbk，缺此句会以 gbk 解析本文件，
--      导致 ERROR 1406 Data too long for column 'real_name'，中文全部写入失败；
--   2. 前置 USE `campus_loop`：可与 schema.sql 一样直接执行 mysql < sql/data.sql；
--   3. 全部写入均为 INSERT ... ON DUPLICATE KEY UPDATE，可重复执行不报错。

SET NAMES utf8mb4;
USE `campus_loop`;

-- 1. 演示账号（1 名管理员 + 3 个公益社团 + 2 名已认证学生）
INSERT INTO `user` (`id`, `username`, `password`, `real_name`, `role`, `student_no`, `college`, `campus`, `credit_score`, `auth_status`, `status`, `contact`, `campus_email`, `auth_pending`)
VALUES
  (1, 'admin', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '系统管理员', 'admin', NULL, '信息与网络中心', '本部', 100, 1, 1, 'admin@csu.edu.cn', 'admin@csu.edu.cn', 0),
  (2, 'club01', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '中南大学爱心社', 'club', NULL, '校团委公益社团', '本部', 100, 1, 1, 'love-club@csu.edu.cn', 'love-club@csu.edu.cn', 0),
  (3, 'club02', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '中南绿芽环保社', 'club', NULL, '校团委公益社团', '新校区', 100, 1, 1, 'green-club@csu.edu.cn', 'green-club@csu.edu.cn', 0),
  (4, 'club03', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '中南青年志愿者协会', 'club', NULL, '校团委公益社团', '铁道', 100, 1, 1, 'youth-vol@csu.edu.cn', 'youth-vol@csu.edu.cn', 0),
  (5, 'student01', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '瑞同学', 'student', '8204240101', '计算机学院', '新校区', 96, 1, 1, 'QQ: 10086001', '8204240101@csu.edu.cn', 0),
  (6, 'student02', '$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK', '林同学', 'student', '8204240102', '建筑与艺术学院', '本部', 92, 1, 1, 'QQ: 10086002', '8204240102@csu.edu.cn', 0)
ON DUPLICATE KEY UPDATE
  `real_name` = VALUES(`real_name`),
  `role` = VALUES(`role`),
  `campus` = VALUES(`campus`),
  `auth_status` = VALUES(`auth_status`),
  `status` = VALUES(`status`);

-- 2. 8 大一级分类与常用二级分类
INSERT INTO `category` (`id`, `category_name`, `parent_id`, `sort_no`, `is_show`)
VALUES
  (1, '数码电子', 0, 1, 1),
  (2, '教材资料', 0, 2, 1),
  (3, '宿舍生活', 0, 3, 1),
  (4, '运动户外', 0, 4, 1),
  (5, '服饰鞋包', 0, 5, 1),
  (6, '出行交通', 0, 6, 1),
  (7, '文创娱乐', 0, 7, 1),
  (8, '其他闲置', 0, 8, 1),
  (101, '平板与笔记本', 1, 1, 1),
  (102, '摄影与外设', 1, 2, 1),
  (201, '公共课教材', 2, 1, 1),
  (202, '考研真题笔记', 2, 2, 1),
  (301, '台灯与小家电', 3, 1, 1),
  (302, '收纳与日用', 3, 2, 1),
  (401, '球拍与健身', 4, 1, 1),
  (601, '校园单车配件', 6, 1, 1)
ON DUPLICATE KEY UPDATE
  `category_name` = VALUES(`category_name`),
  `parent_id` = VALUES(`parent_id`),
  `sort_no` = VALUES(`sort_no`),
  `is_show` = VALUES(`is_show`);

-- 3. 2 条演示换物集市活动
INSERT INTO `activity` (`id`, `owner_id`, `title`, `description`, `campus`, `start_time`, `end_time`, `capacity`, `joined_count`, `status`)
VALUES
  (1, 2, '期末教材漂流与笔记本互换周', '面向全校开放的教材与复习笔记交换专场，携带八成新以上教材即可现场互换或捐赠。', '新校区', '2026-12-01 09:00:00', '2026-12-20 21:00:00', 80, 0, 0),
  (2, 3, '毕业季宿舍好物以物易物集市', '集中流转台灯、收纳架、摄影三脚架与乐器等宿舍高频闲置物品，现场可核销面交。', '本部', '2026-12-05 10:00:00', '2026-12-25 20:00:00', 50, 0, 0)
ON DUPLICATE KEY UPDATE
  `title` = VALUES(`title`),
  `campus` = VALUES(`campus`),
  `end_time` = VALUES(`end_time`),
  `capacity` = VALUES(`capacity`),
  `status` = VALUES(`status`);
