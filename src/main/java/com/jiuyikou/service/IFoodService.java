package com.jiuyikou.service;

import com.jiuyikou.dto.FoodPersonalCreateReq;
import com.jiuyikou.dto.FoodPersonalUpdateReq;
import com.jiuyikou.dto.FoodVO;
import com.jiuyikou.dto.PageResult;

import java.util.List;

/**
 * 食物库服务：公共食物只读（带缓存）+ 个人食材增删改查
 */
public interface IFoodService {

    /** 公共食物列表（分类 + 名称搜索 + 分页） */
    PageResult<FoodVO> list(String category, String keyword, long page, long size);

    /** 食物详情（个人食材做归属校验） */
    FoodVO detail(Long id);

    /** 创建个人食材（同用户同名直接返回已有） */
    FoodVO createPersonal(Long userId, FoodPersonalCreateReq req);

    /** 修改个人食材（仅归属用户；改名撞车返回 40900） */
    FoodVO updatePersonal(Long userId, Long id, FoodPersonalUpdateReq req);

    /** 删除个人食材（仅归属用户；软删除，保留历史记录引用） */
    void deletePersonal(Long userId, Long id);

    /** 我的个人食材列表 */
    List<FoodVO> listMy(Long userId);
}