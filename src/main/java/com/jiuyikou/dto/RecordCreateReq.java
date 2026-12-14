package com.jiuyikou.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 新增饮食记录请求（软需 4.2.4「添加饮食记录」）
 *
 * 明细只接收 食材ID + 克重，热量由后端按食材库 kcal/100g 实时计算。
 */
@Data
public class RecordCreateReq {

    /** 记录日期，不传默认今天；不允许未来日期 */
    private LocalDate recordDate;

    /** 记录时间，不传默认当前时间 */
    private LocalTime recordTime;

    /** 餐次：breakfast / lunch / dinner / snack */
    @NotBlank(message = "mealType 不能为空")
    private String mealType;

    /** 加餐子标签：snack / fruit / drink（可选） */
    private String snackTag;

    /** 记录名称，不传则取第一个食材名 */
    @Size(max = 64, message = "记录名称不能超过 64 个字符")
    private String name;

    /**
     * 图片地址（可选）：直接回传 scan 返回的 imageUrl 即可。
     * 服务端只接受本图床签发的地址，其它来源会被丢弃，不影响记录创建。
     */
    @Size(max = 500, message = "图片地址过长")
    private String imageUrl;

    /** 明细列表（必填，1~50 项） */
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

        /**
         * 食材ID（公共或当前用户的个人食材）。
         * 允许为空：菜品明细里的估算项没有对应食材，热量由 estKcal 带入。
         */
        private Long foodId;

        /** 食材名（foodId 为空时必填，作为明细快照） */
        @Size(max = 64, message = "食材名不能超过 64 个字符")
        private String foodName;

        /**
         * 估算热量 kcal。
         * 仅 foodId 为空时生效；foodId 有值时忽略，热量一律以食材库为准。
         */
        @Min(value = 0, message = "估算热量不能为负")
        @Max(value = 5000, message = "估算热量不能超过 5000")
        private Integer estKcal;

        /** 克重 g（1~5000） */
        @NotNull(message = "克重不能为空")
        @Min(value = 1, message = "克重必须大于 0")
        @Max(value = 5000, message = "克重不能超过 5000g")
        private Integer weightG;

        /** 排序（可选，默认按数组顺序） */
        private Integer sortOrder;
    }
}
