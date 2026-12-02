package com.jiuyikou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jiuyikou.entity.DietRecord;
import org.apache.ibatis.annotations.Mapper;

/**
 * 饮食主记录 Mapper（BaseMapper 提供 CRUD 与逻辑删除）
 */
@Mapper
public interface DietRecordMapper extends BaseMapper<DietRecord> {
}
