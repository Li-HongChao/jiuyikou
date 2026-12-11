package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 由菜寻餐（手头食材 → 菜谱） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchRecipeVO {

    private String name;

    /** 手头已有的食材（命中） */
    private List<String> matched;

    /** 还缺的食材 */
    private List<String> missing;

    /** 整菜热量 kcal */
    private Integer kcal;

    private String tips;
}