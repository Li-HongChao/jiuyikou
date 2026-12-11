package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 购物清单明细（t_shopping_item）
 *
 * food_name / weight_g / kcal 都是快照：食材库改了名或改了热量，
 * 已经写进清单的条目不该跟着变（用户按这个去买菜）。
 */
@Data
@TableName("t_shopping_item")
public class ShoppingItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long groupId;

    /** 关联食材 ID（可空，手写食材没有） */
    private Long foodId;

    private String foodName;

    /** 克重 g */
    private Integer weightG;

    /** 热量 kcal（0 表示未知） */
    private Integer kcal;

    /** 0 需购买 / 1 已买 */
    private Integer bought;

    private Integer sortOrder;
}