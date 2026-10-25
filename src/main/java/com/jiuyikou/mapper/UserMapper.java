package com.jiuyikou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jiuyikou.entity.User;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户 Mapper（MyBatis-Plus BaseMapper 提供 CRUD）
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {
}
