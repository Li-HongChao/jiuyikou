package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 饮食明细（t_diet_item）
 *
 * 功能：一条饮食记录下的食材快照列表。食材名/克重/热量按录入时落库，
 *      后续食物库数据变化不影响历史记录。
 */
@Data
@TableName("t_diet_item")
public class DietItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属饮食记录ID */
    private Long recordId;

    /** 关联食材库ID（自定义/手动录入可为空） */
    private Long foodId;

    /** 食材名（快照） */
    private String foodName;

    /** 克重 g */
    private Integer weightG;

    /** 该食材热量 kcal */
    private Integer kcal;

    /** 蛋白质 g（预留，可空） */
    private BigDecimal protein;

    /** 碳水 g（预留，可空） */
    private BigDecimal carb;

    /** 脂肪 g（预留，可空） */
    private BigDecimal fat;

    /** 排序 */
    private Integer sortOrder;

    /**
     * 热量来源：db = 按食材库算的；est = 该食材库中无条目，按类别估算。
     * 前端对 est 项要显示「估算」标记。
     */
    private String kcalSource;
}
