package com.jiuyikou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jiuyikou.entity.ShoppingItem;
import org.apache.ibatis.annotations.Mapper;

/** 购物清单明细 Mapper */
@Mapper
public interface ShoppingItemMapper extends BaseMapper<ShoppingItem> {
}