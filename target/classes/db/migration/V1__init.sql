-- =============================================================
-- V1__init.sql
-- 就一口 · 数据库初始结构（对齐 API 契约 v1.1 / 原型 v0.9）
-- 说明：
--   1. 业务表之间不建物理外键，统一通过索引 + 应用层保证引用关系
--      （软删除场景下外键约束会带来迁移/恢复成本，个人项目优先灵活性）。
--   2. 饮食/运动记录分表存储（t_diet_record / t_sport_record），
--      由后端聚合层合并为统一 Record 返回，前端无感知。
--   3. 营养素字段（protein/carb/fat）为 v1 预留，可空，接口返回 null，
--      功能随下版本设计。
--   4. 会员（t_member_info）、AI 额度（t_ai_quota）、AI 日志（t_ai_call_log）
--      本版本仅建表，接口下版本暴露。
--   5. 初始数据仅含确定口径项：运动库（MET 已确认）、食物库（原型示例 18 项）。
--      菜品（t_dish）克重口径需人工确认（原型含"1片/1根/200ml"等非克单位），
--      待确认后由后续 seed 脚本导入，不在本迁移预置。
-- =============================================================

-- -------------------------------------------------------------
-- 1. 用户
-- -------------------------------------------------------------
CREATE TABLE t_user (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '用户ID',
  openid         VARCHAR(64)  NOT NULL                COMMENT '微信 openid（唯一标识）',
  unionid        VARCHAR(64)  NULL                    COMMENT '微信 unionid（跨应用，可空）',
  nickname       VARCHAR(32)  NULL                    COMMENT '昵称',
  avatar_url     VARCHAR(512) NULL                    COMMENT '头像 URL',
  gender         TINYINT      NOT NULL DEFAULT 0      COMMENT '性别 0未知/1男/2女（TDEE 计算）',
  birth_date     DATE         NULL                    COMMENT '出生日期（TDEE 计算年龄）',
  height         INT          NULL                    COMMENT '身高 cm',
  weight         DECIMAL(4,1) NULL                    COMMENT '当前体重 kg',
  target_weight  DECIMAL(4,1) NULL                    COMMENT '目标体重 kg',
  activity_level VARCHAR(16)  NULL                    COMMENT '活动水平 sedentary/light/moderate/high',
  tdee           INT          NULL                    COMMENT '每日总消耗 kcal（后端计算）',
  goal_intake    INT          NULL                    COMMENT '目标摄入 kcal',
  mode           VARCHAR(16)  NOT NULL DEFAULT 'standard' COMMENT '执行模式 relaxed/standard/strict（提示词入参）',
  status         TINYINT      NOT NULL DEFAULT 1      COMMENT '状态 1正常/0禁用',
  deleted        TINYINT      NOT NULL DEFAULT 0      COMMENT '软删除 0否/1是',
  create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  UNIQUE KEY uk_openid (openid),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';

-- -------------------------------------------------------------
-- 2. 会员信息（v1 仅建表，接口下版本）
-- -------------------------------------------------------------
CREATE TABLE t_member_info (
  id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id      BIGINT UNSIGNED NOT NULL                COMMENT '用户ID',
  member_type  VARCHAR(16)     NOT NULL DEFAULT 'normal' COMMENT '会员类型 normal/vip',
  start_time   DATETIME        NULL                    COMMENT '生效时间',
  expire_time  DATETIME        NULL                    COMMENT '到期时间',
  create_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  UNIQUE KEY uk_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='会员信息表（1:1 用户）';

-- -------------------------------------------------------------
-- 3. 体重打卡（身体历史快照，仅存体重）
-- -------------------------------------------------------------
CREATE TABLE t_user_body_snapshot (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id       BIGINT UNSIGNED NOT NULL                COMMENT '用户ID',
  snapshot_date DATE            NOT NULL                COMMENT '打卡日期',
  weight        DECIMAL(4,1)    NOT NULL                COMMENT '体重 kg',
  create_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  UNIQUE KEY uk_user_date (user_id, snapshot_date),
  KEY idx_date (snapshot_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='体重打卡表';

-- -------------------------------------------------------------
-- 4. 食材库（食物库接口数据源，带版本缓存）
-- -------------------------------------------------------------
CREATE TABLE t_food (
  id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  food_name       VARCHAR(64)  NOT NULL                COMMENT '食材名',
  category        VARCHAR(16)  NOT NULL                COMMENT '分类 staple/protein/vegetable',
  kcal_per_100g   INT          NOT NULL DEFAULT 0      COMMENT '每100g热量 kcal',
  protein_per_100g DECIMAL(5,1) NULL                    COMMENT '每100g蛋白质 g（v1 预留）',
  carb_per_100g   DECIMAL(5,1) NULL                    COMMENT '每100g碳水 g（v1 预留）',
  fat_per_100g    DECIMAL(5,1) NULL                    COMMENT '每100g脂肪 g（v1 预留）',
  display_unit    VARCHAR(16)  NOT NULL DEFAULT '100g' COMMENT '展示单位',
  image_url       VARCHAR(512) NULL                    COMMENT '图片 URL',
  is_enable       TINYINT      NOT NULL DEFAULT 1      COMMENT '启用 1/0',
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（食物库版本 = MAX(update_time)，驱动前端缓存）',
  KEY idx_category (category),
  KEY idx_update_time (update_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='食材库';

-- -------------------------------------------------------------
-- 5. 菜品（预置示例 + AI 确认菜谱沉淀）
-- -------------------------------------------------------------
CREATE TABLE t_dish (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  dish_name     VARCHAR(64)  NOT NULL                COMMENT '菜品名',
  category      VARCHAR(16)  NULL                    COMMENT '适配餐次 breakfast/lunch/dinner/snack（可空）',
  total_calorie INT          NOT NULL DEFAULT 0      COMMENT '整菜基准热量 kcal（按份，非每100g）',
  protein       DECIMAL(5,1) NULL                    COMMENT '蛋白质 g（v1 预留）',
  carb          DECIMAL(5,1) NULL                    COMMENT '碳水 g（v1 预留）',
  fat           DECIMAL(5,1) NULL                    COMMENT '脂肪 g（v1 预留）',
  image_url     VARCHAR(512) NULL                    COMMENT '图片 URL',
  source_type   VARCHAR(16)  NOT NULL DEFAULT 'system' COMMENT '来源 system 预置 / ai 生成',
  is_enable     TINYINT      NOT NULL DEFAULT 1      COMMENT '启用 1/0',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  KEY idx_source (source_type),
  KEY idx_name (dish_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='菜品表';

-- -------------------------------------------------------------
-- 6. 菜品-食材明细（快照冗余：食材库热量变化不影响历史菜谱热量）
-- -------------------------------------------------------------
CREATE TABLE t_dish_item (
  id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  dish_id    BIGINT UNSIGNED NOT NULL                COMMENT '菜品ID',
  food_id    BIGINT UNSIGNED NULL                    COMMENT '关联食材ID（AI 生成食材可空）',
  food_name  VARCHAR(64)     NOT NULL                COMMENT '食材名（快照）',
  weight_g   INT             NOT NULL DEFAULT 0      COMMENT '克重 g（数值，前端拼单位）',
  kcal       INT             NOT NULL DEFAULT 0      COMMENT '该食材热量 kcal',
  sort_order INT             NOT NULL DEFAULT 0      COMMENT '排序',
  KEY idx_dish (dish_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='菜品-食材明细表';

-- -------------------------------------------------------------
-- 7. 运动字典（MET 口径：消耗 = MET × 体重kg × 时长h）
-- -------------------------------------------------------------
CREATE TABLE t_sport_lib (
  id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  sport_name  VARCHAR(32)  NOT NULL                COMMENT '运动名',
  category    VARCHAR(16)  NULL                    COMMENT '分类（有氧/无氧，可空）',
  met         DECIMAL(3,1) NOT NULL                COMMENT 'MET 值',
  is_enable   TINYINT      NOT NULL DEFAULT 1      COMMENT '启用 1/0',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  KEY idx_name (sport_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='运动字典';

-- -------------------------------------------------------------
-- 8. 饮食主记录（分表之一，聚合层合并返回）
-- -------------------------------------------------------------
CREATE TABLE t_diet_record (
  id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id     BIGINT UNSIGNED NOT NULL                COMMENT '用户ID',
  record_date DATE            NOT NULL                COMMENT '记录日期（支持补录历史）',
  record_time TIME            NOT NULL DEFAULT '00:00:00' COMMENT '记录时间',
  meal_type   VARCHAR(16)     NOT NULL                COMMENT '餐次 breakfast/lunch/dinner/snack',
  snack_tag   VARCHAR(16)     NULL                    COMMENT '加餐子标签 snack 零食/fruit 水果/drink 饮品',
  source_type VARCHAR(16)     NOT NULL DEFAULT 'manual' COMMENT '来源 manual/scan/match_dish/match_food',
  name        VARCHAR(64)     NOT NULL                COMMENT '菜品名',
  total_kcal  INT             NOT NULL DEFAULT 0      COMMENT '总热量 kcal（勾选子项之和）',
  image_url   VARCHAR(512)    NULL                    COMMENT '识别原图 URL（可空）',
  ai_log_id   BIGINT UNSIGNED NULL                    COMMENT '关联 AI 调用日志（溯源）',
  is_deleted  TINYINT         NOT NULL DEFAULT 0      COMMENT '软删除 0否/1是',
  create_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  KEY idx_user_date (user_id, record_date),
  KEY idx_meal (meal_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='饮食记录表';

-- -------------------------------------------------------------
-- 9. 饮食明细（子项：菜品-食材，支持勾选与食材统计）
-- -------------------------------------------------------------
CREATE TABLE t_diet_item (
  id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  record_id  BIGINT UNSIGNED NOT NULL                COMMENT '饮食记录ID',
  food_id    BIGINT UNSIGNED NULL                    COMMENT '关联食材ID（可空）',
  food_name  VARCHAR(64)     NOT NULL                COMMENT '食材名（快照）',
  weight_g   INT             NOT NULL DEFAULT 0      COMMENT '克重 g',
  kcal       INT             NOT NULL DEFAULT 0      COMMENT '该食材热量 kcal',
  protein    DECIMAL(5,1)    NULL                    COMMENT '蛋白质 g（v1 预留）',
  carb       DECIMAL(5,1)    NULL                    COMMENT '碳水 g（v1 预留）',
  fat        DECIMAL(5,1)    NULL                    COMMENT '脂肪 g（v1 预留）',
  sort_order INT             NOT NULL DEFAULT 0      COMMENT '排序',
  KEY idx_record (record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='饮食明细表';

-- -------------------------------------------------------------
-- 10. 运动记录（分表之二，聚合层合并返回）
-- -------------------------------------------------------------
CREATE TABLE t_sport_record (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id        BIGINT UNSIGNED NOT NULL                COMMENT '用户ID',
  record_date    DATE            NOT NULL                COMMENT '记录日期',
  record_time    TIME            NOT NULL DEFAULT '00:00:00' COMMENT '记录时间',
  sport_id       BIGINT UNSIGNED NULL                    COMMENT '关联运动字典ID（自定义运动可空）',
  sport_name     VARCHAR(32)     NOT NULL                COMMENT '运动名（快照）',
  duration_min   INT             NOT NULL DEFAULT 0      COMMENT '时长 分钟',
  met            DECIMAL(3,1)    NOT NULL                COMMENT 'MET 值（计算时快照）',
  weight_snapshot DECIMAL(4,1)   NOT NULL                COMMENT '计算时体重快照 kg',
  consume_kcal   INT             NOT NULL DEFAULT 0      COMMENT '消耗 kcal（后端计算）',
  source_type    VARCHAR(16)     NOT NULL DEFAULT 'manual' COMMENT '来源 manual/scan/match_dish/match_food',
  ai_log_id      BIGINT UNSIGNED NULL                    COMMENT '关联 AI 调用日志（溯源）',
  is_deleted     TINYINT         NOT NULL DEFAULT 0      COMMENT '软删除 0否/1是',
  create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  KEY idx_user_date (user_id, record_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='运动记录表';

-- -------------------------------------------------------------
-- 11. 购物清单组（纯采购职能，与记录解耦）
-- -------------------------------------------------------------
CREATE TABLE t_shopping_group (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id        BIGINT UNSIGNED NOT NULL                COMMENT '用户ID',
  list_name      VARCHAR(64)     NOT NULL                COMMENT '菜名',
  source_dish_id BIGINT UNSIGNED NULL                    COMMENT '来源菜品ID（由餐寻菜加清单）',
  added_date     DATE            NOT NULL                COMMENT '加入日期（组头展示/归档）',
  create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='购物清单组';

-- -------------------------------------------------------------
-- 12. 购物清单明细
-- -------------------------------------------------------------
CREATE TABLE t_shopping_item (
  id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  group_id   BIGINT UNSIGNED NOT NULL                COMMENT '清单组ID',
  food_id    BIGINT UNSIGNED NULL                    COMMENT '关联食材ID（可空）',
  food_name  VARCHAR(64)     NOT NULL                COMMENT '食材名（快照）',
  weight_g   INT             NOT NULL DEFAULT 0      COMMENT '克重 g',
  kcal       INT             NOT NULL DEFAULT 0      COMMENT '热量 kcal',
  bought     TINYINT         NOT NULL DEFAULT 0      COMMENT '0需购买/1已买（点击切换，已买删除线置灰）',
  sort_order INT             NOT NULL DEFAULT 0      COMMENT '排序',
  KEY idx_group (group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='购物清单明细';

-- -------------------------------------------------------------
-- 13. AI 调用日志（成本统计 + 排障 + 审计 + 训练数据来源）
-- -------------------------------------------------------------
CREATE TABLE t_ai_call_log (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id       BIGINT UNSIGNED NOT NULL                COMMENT '用户ID',
  request_id    VARCHAR(64)     NOT NULL                COMMENT '业务请求ID（幂等/溯源）',
  scene         VARCHAR(32)     NOT NULL                COMMENT '场景 scan/match_by_food/match_by_dish/prompt',
  model_provider VARCHAR(32)    NULL                    COMMENT '模型供应商',
  model_level   VARCHAR(32)     NULL                    COMMENT '模型档位',
  input_tokens  INT             NULL                    COMMENT '输入 tokens',
  output_tokens INT             NULL                    COMMENT '输出 tokens',
  total_tokens  INT             NULL                    COMMENT '总 tokens',
  latency_ms    INT             NULL                    COMMENT '耗时 ms',
  call_status   TINYINT         NOT NULL DEFAULT 1      COMMENT '1成功/0失败',
  request_json  JSON            NULL                    COMMENT '请求快照（图片存URL，不存二进制）',
  response_json JSON            NULL                    COMMENT '响应快照',
  error_code    VARCHAR(32)     NULL                    COMMENT '错误码（失败时）',
  create_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  KEY idx_user_time (user_id, create_time),
  KEY idx_scene (scene)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 调用日志';

-- -------------------------------------------------------------
-- 14. AI 额度（每日限额，控成本；version 乐观锁防并发超限）
-- -------------------------------------------------------------
CREATE TABLE t_ai_quota (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id           BIGINT UNSIGNED NOT NULL                COMMENT '用户ID',
  quota_date        DATE            NOT NULL                COMMENT '额度日期',
  daily_total_limit INT             NOT NULL DEFAULT 20     COMMENT '每日调用上限',
  used_count        INT             NOT NULL DEFAULT 0      COMMENT '已用次数',
  version           INT             NOT NULL DEFAULT 0      COMMENT '乐观锁版本',
  create_time       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_time       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  UNIQUE KEY uk_user_date (user_id, quota_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 调用额度表';

-- =============================================================
-- 初始数据（口径已确认部分）
-- =============================================================

-- 运动库：8 项，MET 与原型一致（消耗 = MET × 体重kg × 时长h）
INSERT INTO t_sport_lib (sport_name, category, met) VALUES
  ('跑步',     '有氧', 8.0),
  ('快走',     '有氧', 4.3),
  ('骑行',     '有氧', 6.0),
  ('跳绳',     '有氧', 11.0),
  ('力量训练', '无氧', 5.0),
  ('游泳',     '有氧', 6.0),
  ('球类运动', '有氧', 7.0),
  ('瑜伽',     '无氧', 3.0);

-- 食物库：原型示例 18 项（kcal/100g）
INSERT INTO t_food (food_name, category, kcal_per_100g, display_unit) VALUES
  ('米饭',     'staple',    116, '100g'),
  ('全麦面包', 'staple',    246, '100g'),
  ('燕麦片',   'staple',    338, '100g'),
  ('蒸玉米',   'staple',    112, '100g'),
  ('红薯',     'staple',     86, '100g'),
  ('荞麦面',   'staple',    145, '100g'),
  ('鸡胸肉',   'protein',   133, '100g'),
  ('水煮蛋',   'protein',   144, '100g'),
  ('三文鱼',   'protein',   208, '100g'),
  ('瘦牛肉',   'protein',   125, '100g'),
  ('豆腐',     'protein',    82, '100g'),
  ('虾仁',     'protein',    93, '100g'),
  ('西兰花',   'vegetable',  36, '100g'),
  ('生菜',     'vegetable',  15, '100g'),
  ('黄瓜',     'vegetable',  16, '100g'),
  ('番茄',     'vegetable',  18, '100g'),
  ('苹果',     'vegetable',  53, '100g'),
  ('香蕉',     'vegetable',  93, '100g');
