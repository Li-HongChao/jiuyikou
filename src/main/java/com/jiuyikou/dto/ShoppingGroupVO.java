package com.jiuyikou.dto;

import com.jiuyikou.entity.ShoppingGroup;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/** 购物清单组视图对象 */
@Data
public class ShoppingGroupVO {

    private Long id;

    private String name;

    private LocalDate addedDate;

    private List<ShoppingItemVO> items;

    public static ShoppingGroupVO from(ShoppingGroup g, List<ShoppingItemVO> items) {
        ShoppingGroupVO vo = new ShoppingGroupVO();
        vo.setId(g.getId());
        vo.setName(g.getListName());
        vo.setAddedDate(g.getAddedDate());
        vo.setItems(items);
        return vo;
    }
}