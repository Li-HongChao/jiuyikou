package com.jiuyikou.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 加入购物清单请求（整菜一起加）
 *
 * 同菜名重复加入返回 40900，前端提示「已在购物清单中」。
 */
@Data
public class ShoppingCreateReq {

    @NotBlank(message = "清单名不能为空")
    @Size(max = 64, message = "清单名不能超过 64 个字符")
    private String name;

    /** 来源菜品 ID（由餐寻菜加清单时带上，手动创建为空） */
    private Long sourceDishId;

    @NotEmpty(message = "items 不能为空")
    @Size(max = 50, message = "单个清单最多 50 项")
    @Valid
    private List<Item> items;

    @Data
    public static class Item {

        @NotBlank(message = "食材名不能为空")
        @Size(max = 64, message = "食材名不能超过 64 个字符")
        private String name;

        /** 克重 g（0 表示未知） */
        @Min(value = 0, message = "克重不能为负")
        @Max(value = 5000, message = "克重不能超过 5000g")
        private Integer grams;

        /** 热量 kcal（0 表示未知） */
        @Min(value = 0, message = "热量不能为负")
        @Max(value = 5000, message = "热量不能超过 5000kcal")
        private Integer kcal;

        /** 关联食材 ID（可空） */
        private Long foodId;
    }
}