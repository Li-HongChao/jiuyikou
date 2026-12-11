package com.jiuyikou.dto;

import com.jiuyikou.entity.ShoppingItem;
import lombok.Data;

/** 购物清单明细视图对象（字段名对齐前端：name / grams） */
@Data
public class ShoppingItemVO {

    private Long id;

    private String name;

    private Integer grams;

    private Integer kcal;

    /** false = 需购买，true = 已买 */
    private Boolean bought;

    public static ShoppingItemVO from(ShoppingItem i) {
        ShoppingItemVO vo = new ShoppingItemVO();
        vo.setId(i.getId());
        vo.setName(i.getFoodName());
        vo.setGrams(i.getWeightG());
        vo.setKcal(i.getKcal());
        vo.setBought(i.getBought() != null && i.getBought() == 1);
        return vo;
    }
}