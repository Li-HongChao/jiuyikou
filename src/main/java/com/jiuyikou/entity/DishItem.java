package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 菜品-食材明细（t_dish_item）
 *
 * food_id 可空：AI 生成的食材不一定在 t_food 里，
 * 所以 food_name 存快照，展示时以它为准。
 */
@Data
@TableName("t_dish_item")
public class DishItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long dishId;

    private Long foodId;

    private String foodName;

    private Integer weightG;

    private Integer kcal;

    private Integer sortOrder;

    /** 单位说明快照，如「1 个 ≈ 50g」，前端显示在食材名下方小字 */
    private String unitDesc;

    /** 克重来源：recipe = 菜谱原文给的；unit_conv = 由单位折算而来 */
    private String weightSource;

    /** 估算热量：kcalStatus=est 时才有值，否则为 null */
    private Integer estKcal;

    /** db = 食材库真实热量；est = 类别估算 */
    private String kcalStatus;
}