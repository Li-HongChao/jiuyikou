package com.jiuyikou.dto;

import com.jiuyikou.entity.Food;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 食物库视图对象
 *
 * 与实体解耦：视图字段结构变化只改这里，前端契约保持稳定。
 */
@Data
public class FoodVO {

    private Long id;
    private String foodName;
    private String category;
    private Integer kcalPer100g;
    private BigDecimal proteinPer100g;
    private BigDecimal carbPer100g;
    private BigDecimal fatPer100g;
    private String displayUnit;
    private String imageUrl;

    /** 0 公共 / 1 个人 */
    private Integer isPersonal;

    public static FoodVO from(Food food) {
        FoodVO vo = new FoodVO();
        vo.setId(food.getId());
        vo.setFoodName(food.getFoodName());
        vo.setCategory(food.getCategory());
        vo.setKcalPer100g(food.getKcalPer100g());
        vo.setProteinPer100g(food.getProteinPer100g());
        vo.setCarbPer100g(food.getCarbPer100g());
        vo.setFatPer100g(food.getFatPer100g());
        vo.setDisplayUnit(food.getDisplayUnit());
        vo.setImageUrl(food.getImageUrl());
        vo.setIsPersonal(food.getIsPersonal());
        return vo;
    }
}
