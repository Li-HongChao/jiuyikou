package com.jiuyikou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jiuyikou.entity.Food;
import org.apache.ibatis.annotations.Mapper;

/**
 * 食材 Mapper（MyBatis-Plus BaseMapper 提供 CRUD + 分页）
 */
@Mapper
public interface FoodMapper extends BaseMapper<Food> {
}
