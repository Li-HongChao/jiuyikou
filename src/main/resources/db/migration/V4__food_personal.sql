-- =============================================================
-- V4__food_personal.sql
-- 食物库支持「个人食材」：
--   1. 用户自定义的新食材写入 t_food，但标记为个人食材，归属到具体用户；
--   2. 公共食物库接口只返回 is_personal = 0 的数据，避免个人食材污染公共库。
-- =============================================================

ALTER TABLE t_food
  ADD COLUMN owner_user_id BIGINT UNSIGNED NULL COMMENT '归属用户ID（个人食材；公共食材为 NULL）',
  ADD COLUMN is_personal  TINYINT NOT NULL DEFAULT 0 COMMENT '0 公共 / 1 个人',
  ADD KEY idx_owner (owner_user_id);
