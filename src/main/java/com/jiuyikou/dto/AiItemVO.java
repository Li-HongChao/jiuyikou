package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 食材条目（拍照识别 / 菜品明细共用） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiItemVO {

    private String name;

    /** 克重 */
    private Integer grams;

    private Integer kcal;

    /**
     * 热量来源：db = 用 t_food 每 100g 热量乘克重算的；ai = 库里没匹配上、模型估的。
     * 菜品明细场景（match-by-dish）为 null，因为那里的热量本来就来自库。
     */
    private String kcalSource;

    /** 保留 3 参构造：菜品明细那条链路不需要 kcalSource，不想为了加字段改一堆调用点 */
    public AiItemVO(String name, Integer grams, Integer kcal) {
        this(name, grams, kcal, null);
    }
}