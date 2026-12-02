package com.jiuyikou.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建个人食材请求
 *
 * 使用场景：录入饮食时，食材在公共食物库中不存在，前端二次确认后创建个人食材。
 * 个人食材 isPersonal = 1、ownerUserId = 当前用户，不会出现在公共食物库列表中。
 */
@Data
public class FoodPersonalCreateReq {

    /** 食材名 */
    @NotBlank(message = "食材名不能为空")
    @Size(max = 64, message = "食材名不能超过 64 个字符")
    private String foodName;

    /** 每 100g 热量 kcal */
    @NotNull(message = "kcalPer100g 不能为空")
    @Min(value = 1, message = "每100g热量必须大于 0")
    @Max(value = 900, message = "每100g热量不能超过 900kcal")
    private Integer kcalPer100g;

    /** 展示单位（可选，默认 100g） */
    @Size(max = 16, message = "展示单位不能超过 16 个字符")
    private String displayUnit;
}
