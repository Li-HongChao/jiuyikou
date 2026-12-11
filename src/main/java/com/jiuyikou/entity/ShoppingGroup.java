package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 购物清单组（t_shopping_group）
 *
 * 一个组 = 一道菜的食材清单，纯采购职能，与饮食记录解耦：
 * 买菜打勾不会生成记录，记录也不会自动进清单。
 */
@Data
@TableName("t_shopping_group")
public class ShoppingGroup {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 菜名 */
    private String listName;

    /** 来源菜品 ID（由餐寻菜加清单时记录，可空） */
    private Long sourceDishId;

    /** 加入日期（组头展示 / 历史归档） */
    private LocalDate addedDate;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}