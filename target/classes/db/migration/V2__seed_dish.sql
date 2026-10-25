-- =============================================================
-- V2__seed_dish.sql
-- 就一口 · 预置菜品 seed（原型 DISHES 6 道，克重统一换算为克）
-- 换算依据：
--   * 热量 = kcal_per_100g × weight_g ÷ 100（百克标准，GB 28050 口径）
--   * 非克单位换算（估算值，来自原型热量反推 + 常见份量）：
--       全麦面包 1片 ≈ 50g（常见切片）→ 246×0.5=123
--       鸡蛋 1个 ≈ 50g（标准鸡蛋可食部）→ 144×0.5=72
--       牛奶 200ml ≈ 200g（密度≈1g/ml）→ 54×2=108
--       香蕉 1根 ≈ 84g（93×0.84≈78，原型反推）
--   * 调味料（食用油/油醋汁）计入明细但不参与购物清单主选（food 分类 other）
-- 总量核对：6 道菜合计热量与原型一致（687/386/494/680/530/355）
-- =============================================================

-- 1) 补食材库：菜品用到的食材（kcal/100g 由原型菜谱反推，标注）
INSERT INTO t_food (food_name, category, kcal_per_100g, display_unit) VALUES
  ('花生米',   'protein',    600, '100g'),  -- 坚果类通用值
  ('圣女果',   'vegetable',   18, '100g'),  -- 原型 60g=11kcal 反推
  ('油醋汁',   'other',      200, '100g'),  -- 原型 20g=40kcal 反推
  ('挂面',     'staple',     350, '100g'),  -- 原型 100g=350kcal
  ('糙米',     'staple',     348, '100g'),  -- 原型 100g=348kcal
  ('芦笋',     'vegetable',   20, '100g'),  -- 原型 100g=20kcal
  ('青椒',     'vegetable',   22, '100g'),  -- 原型 80g=18kcal 反推
  ('洋葱',     'vegetable',   40, '100g'),  -- 原型 50g=20kcal 反推
  ('牛奶',     'other',       54, '100g'),  -- 原型 200ml=108kcal 反推
  ('食用油',   'other',      900, '100g');  -- 原型 5g=45kcal 反推

-- 2) 预置菜品（id 固定 1-6，便于明细引用）
INSERT INTO t_dish (id, dish_name, category, total_calorie, source_type) VALUES
  (1, '宫保鸡丁',   'lunch',   687, 'system'),
  (2, '鸡胸肉沙拉', 'lunch',   386, 'system'),
  (3, '番茄鸡蛋面', 'lunch',   494, 'system'),
  (4, '三文鱼糙米饭', 'dinner', 680, 'system'),
  (5, '青椒牛肉饭', 'lunch',   530, 'system'),
  (6, '香蕉燕麦碗', 'breakfast', 355, 'system');

-- 3) 菜品-食材明细（food_id 关联食材库；food_name 为快照）
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '鸡胸肉', 200, 266, 1 FROM t_dish d, t_food f
  WHERE d.dish_name='宫保鸡丁' AND f.food_name='鸡胸肉';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '花生米', 30, 180, 2 FROM t_dish d, t_food f
  WHERE d.dish_name='宫保鸡丁' AND f.food_name='花生米';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '黄瓜', 50, 9, 3 FROM t_dish d, t_food f
  WHERE d.dish_name='宫保鸡丁' AND f.food_name='黄瓜';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '米饭', 200, 232, 4 FROM t_dish d, t_food f
  WHERE d.dish_name='宫保鸡丁' AND f.food_name='米饭';

INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '鸡胸肉', 150, 200, 1 FROM t_dish d, t_food f
  WHERE d.dish_name='鸡胸肉沙拉' AND f.food_name='鸡胸肉';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '生菜', 80, 12, 2 FROM t_dish d, t_food f
  WHERE d.dish_name='鸡胸肉沙拉' AND f.food_name='生菜';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '圣女果', 60, 11, 3 FROM t_dish d, t_food f
  WHERE d.dish_name='鸡胸肉沙拉' AND f.food_name='圣女果';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '油醋汁', 20, 40, 4 FROM t_dish d, t_food f
  WHERE d.dish_name='鸡胸肉沙拉' AND f.food_name='油醋汁';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '全麦面包', 50, 123, 5 FROM t_dish d, t_food f
  WHERE d.dish_name='鸡胸肉沙拉' AND f.food_name='全麦面包';

INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '挂面', 100, 350, 1 FROM t_dish d, t_food f
  WHERE d.dish_name='番茄鸡蛋面' AND f.food_name='挂面';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '番茄', 150, 27, 2 FROM t_dish d, t_food f
  WHERE d.dish_name='番茄鸡蛋面' AND f.food_name='番茄';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '水煮蛋', 50, 72, 3 FROM t_dish d, t_food f
  WHERE d.dish_name='番茄鸡蛋面' AND f.food_name='水煮蛋';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '食用油', 5, 45, 4 FROM t_dish d, t_food f
  WHERE d.dish_name='番茄鸡蛋面' AND f.food_name='食用油';

INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '三文鱼', 150, 312, 1 FROM t_dish d, t_food f
  WHERE d.dish_name='三文鱼糙米饭' AND f.food_name='三文鱼';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '糙米', 100, 348, 2 FROM t_dish d, t_food f
  WHERE d.dish_name='三文鱼糙米饭' AND f.food_name='糙米';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '芦笋', 100, 20, 3 FROM t_dish d, t_food f
  WHERE d.dish_name='三文鱼糙米饭' AND f.food_name='芦笋';

INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '瘦牛肉', 150, 188, 1 FROM t_dish d, t_food f
  WHERE d.dish_name='青椒牛肉饭' AND f.food_name='瘦牛肉';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '青椒', 80, 18, 2 FROM t_dish d, t_food f
  WHERE d.dish_name='青椒牛肉饭' AND f.food_name='青椒';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '洋葱', 50, 20, 3 FROM t_dish d, t_food f
  WHERE d.dish_name='青椒牛肉饭' AND f.food_name='洋葱';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '米饭', 200, 232, 4 FROM t_dish d, t_food f
  WHERE d.dish_name='青椒牛肉饭' AND f.food_name='米饭';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '食用油', 8, 72, 5 FROM t_dish d, t_food f
  WHERE d.dish_name='青椒牛肉饭' AND f.food_name='食用油';

INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '燕麦片', 50, 169, 1 FROM t_dish d, t_food f
  WHERE d.dish_name='香蕉燕麦碗' AND f.food_name='燕麦片';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '牛奶', 200, 108, 2 FROM t_dish d, t_food f
  WHERE d.dish_name='香蕉燕麦碗' AND f.food_name='牛奶';
INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, sort_order)
SELECT d.id, f.id, '香蕉', 84, 78, 3 FROM t_dish d, t_food f
  WHERE d.dish_name='香蕉燕麦碗' AND f.food_name='香蕉';
