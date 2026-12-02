package com.jiuyikou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jiuyikou.entity.DietItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 饮食明细 Mapper（BaseMapper 提供 CRUD）
 */
@Mapper
public interface DietItemMapper extends BaseMapper<DietItem> {
}
