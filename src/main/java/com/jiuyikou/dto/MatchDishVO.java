package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 由餐寻菜（菜名 → 食材清单） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchDishVO {

    private String id;

    private String name;

    /** 一句话描述（餐次 + 热量口径） */
    private String desc;

    private Integer kcal;

    private List<AiItemVO> items;
}