package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 食材库（t_food）
 *
 * 分类：staple 主食 / protein 蛋白 / vegetable 蔬菜 / other 调味
 * 个人食材：isPersonal = 1，ownerUserId 记录归属用户；公共食物库只返回 isPersonal = 0。
 * 营养字段 protein/carb/fat 为 v1 预留（可空），接口原样返回 null，不编造数据。
 */
@Data
@TableName("t_food")
public class Food {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String foodName;

    private String category;

    @TableField("kcal_per_100g")
    private Integer kcalPer100g;

    @TableField("protein_per_100g")
    private BigDecimal proteinPer100g;

    @TableField("carb_per_100g")
    private BigDecimal carbPer100g;

    @TableField("fat_per_100g")
    private BigDecimal fatPer100g;

    private String displayUnit;

    private String imageUrl;

    private Integer isEnable;

    /** 归属用户ID（个人食材；公共食材为 null） */
    private Long ownerUserId;

    /** 0 公共 / 1 个人 */
    private Integer isPersonal;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
