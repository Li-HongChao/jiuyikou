package com.jiuyikou.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalTime;
import java.util.List;

/**
 * 编辑饮食记录请求（软需 4.2.4「编辑饮食记录」）
 *
 * 说明：
 * 1. 编辑为「整条替换」，只允许改 餐次 / 时间 / 名称 / 明细；
 * 2. 记录日期 recordDate 不允许修改；
 * 3. 明细只传 食材ID + 克重，热量由后端实时计算。
 */
@Data
public class RecordUpdateReq {

    /** 餐次：breakfast / lunch / dinner / snack */
    @NotBlank(message = "mealType 不能为空")
    private String mealType;

    /** 记录时间（不传则保持原值） */
    private LocalTime recordTime;

    /** 加餐子标签（可选） */
    private String snackTag;

    /** 记录名称，不传则取第一个食材名 */
    @Size(max = 64, message = "记录名称不能超过 64 个字符")
    private String name;

    /** 明细列表（必填，整条替换，1~50 项） */
    @NotEmpty(message = "items 不能为空")
    @Size(max = 50, message = "单条记录最多 50 个食材")
    @Valid
    private List<Item> items;

    /**
     * 单条明细：常规情况只传食材ID与克重。
     * 菜品里有库中查不到的食材时，改传 foodName + estKcal（V1.6 起支持）。
     */
    @Data
    public static class Item {

        /** 食材ID（公共或当前用户的个人食材）；为空表示未入库食材，走估算 */
        private Long foodId;

        /** 食材名（foodId 为空时必填，作为明细快照） */
        @Size(max = 64, message = "食材名不能超过 64 个字符")
        private String foodName;

        /** 估算热量 kcal，仅 foodId 为空时生效 */
        @Min(value = 0, message = "估算热量不能为负")
        @Max(value = 5000, message = "估算热量不能超过 5000")
        private Integer estKcal;

        /** 克重 g（1~5000） */
        @NotNull(message = "克重不能为空")
        @Min(value = 1, message = "克重必须大于 0")
        @Max(value = 5000, message = "克重不能超过 5000g")
        private Integer weightG;

        /** 排序（可选） */
        private Integer sortOrder;
    }
}
