-- =============================================================
-- V3__auth_phone.sql
-- 三端统一账号模型（对齐 API 契约 v1.2）
--   账号模型：手机号 = 账号主标识；微信 openid = 登录凭证
--   1. openid 改可空（手机号通道用户无 openid）
--   2. 新增 phone 字段 + 唯一索引（同手机号命中同一账号）
--   3. 微信登录强制解析手机号（wx.getPhoneNumber），
--      库中存在同手机号 → 登录该账号并绑定 openid；
--      不存在 → 建号（phone + openid 并存）
-- =============================================================

ALTER TABLE t_user
  MODIFY COLUMN openid VARCHAR(64) NULL COMMENT '微信 openid（登录凭证，手机号用户可空）',
  ADD COLUMN phone VARCHAR(20) NULL COMMENT '手机号（账号主标识，微信登录也需解析手机号）' AFTER openid,
  ADD UNIQUE KEY uk_phone (phone);
