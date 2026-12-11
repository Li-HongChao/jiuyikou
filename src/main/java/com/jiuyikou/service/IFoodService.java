package com.jiuyikou.service;

import com.jiuyikou.dto.FoodPersonalCreateReq;
import com.jiuyikou.dto.FoodVO;
import com.jiuyikou.dto.PageResult;

import java.util.List;

/**
 * 食物库服务（P1：只读 + 个人食材）
 */
public interface IFoodService {

    /** 公共食物列表（分类可选 + 名称模糊搜索 + 分页），只返回 is_personal = 0 */
    PageResult<FoodVO> list(String category, String keyword, long page, long size);

    /** 食物详情（公共或个人食材均可查） */
    FoodVO detail(Long id);

    /** 创建个人食材（同名个人食材已存在时直接返回已有的） */
    FoodVO createPersonal(Long userId, FoodPersonalCreateReq req);

    /** 查询当前用户的个人食材 */
    List<FoodVO> listMy(Long userId);
}
