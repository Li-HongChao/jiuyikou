package com.jiuyikou.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改个人食材（部分更新：传什么改什么）
 *
 * 三个字段都可空，但不能全空——全空说明前端没带任何变更，直接报 400 比静默返回原值更容易排错。
 */
@Data
public class FoodPersonalUpdateReq {

    @Size(max = 64, message = "食材名不能超过 64 个字符")
    private String foodName;

    @Min(value = 1, message = "每100g热量必须大于 0")
    @Max(value = 900, message = "每100g热量不能超过 900kcal")
    private Integer kcalPer100g;

    @Size(max = 16, message = "展示单位不能超过 16 个字符")
    private String displayUnit;
}