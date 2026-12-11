package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 由菜寻餐请求 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchByFoodReq {

    /** 手头食材名，最多 20 个 */
    private List<String> foods;

    /** 餐次，可空：空则不按餐次过滤 */
    private String meal;
}