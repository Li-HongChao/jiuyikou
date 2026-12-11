package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 由餐寻菜响应（外层包 dishes，与前端契约一致） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchDishListVO {

    private List<MatchDishVO> dishes;
}