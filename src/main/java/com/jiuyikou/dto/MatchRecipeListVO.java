package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 由菜寻餐响应（外层包 recipes，与前端契约一致） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchRecipeListVO {

    private List<MatchRecipeVO> recipes;
}