package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 购物清单列表响应（外层包一层 groups，方便以后加分页/统计字段） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ShoppingListVO {

    private List<ShoppingGroupVO> groups;
}