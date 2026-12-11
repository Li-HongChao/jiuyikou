package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 菜品（t_dish）
 *
 * total_calorie 是「整菜一份」的热量，不是每 100g，
 * 所以由餐寻菜时直接拿它展示，不再按克重折算。
 */
@Data
@TableName("t_dish")
public class Dish {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String dishName;

    /** 适配餐次 breakfast/lunch/dinner/snack，可空 */
    private String category;

    private Integer totalCalorie;

    private BigDecimal protein;

    private BigDecimal carb;

    private BigDecimal fat;

    private String imageUrl;

    /** system 预置 / ai 生成 */
    private String sourceType;

    private Integer isEnable;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}