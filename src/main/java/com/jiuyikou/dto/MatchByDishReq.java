package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 由餐寻菜请求 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchByDishReq {

    /** 菜名关键词，最长 32 字符 */
    private String keyword;
}