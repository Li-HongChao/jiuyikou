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
}