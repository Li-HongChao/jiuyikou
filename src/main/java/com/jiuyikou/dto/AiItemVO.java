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
}