package com.jiuyikou.service;

import com.jiuyikou.dto.ShoppingCreateReq;
import com.jiuyikou.dto.ShoppingGroupVO;
import com.jiuyikou.dto.ShoppingItemVO;

import java.util.List;

/** 购物清单服务 */
public interface IShoppingService {

    /** 全部清单，按加入日期倒序 */
    List<ShoppingGroupVO> list(Long userId);

    /** 加入整菜（同名重复 → 40900） */
    ShoppingGroupVO create(Long userId, ShoppingCreateReq req);

    /** 标记已买 / 取消已买 */
    ShoppingItemVO updateItem(Long userId, Long groupId, Long itemId, boolean bought);

    /** 删除整组（连同明细） */
    void delete(Long userId, Long groupId);
}