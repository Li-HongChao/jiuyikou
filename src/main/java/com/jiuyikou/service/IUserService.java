package com.jiuyikou.service;

import com.jiuyikou.dto.ProfileUpdateReq;
import com.jiuyikou.dto.UserVO;

/**
 * 用户服务：档案查询与更新（TDEE 重算）
 */
public interface IUserService {

    /** 当前用户完整档案 */
    UserVO me(Long userId);

    /** 更新档案（传什么改什么）；身高/体重/性别/生日/活动水平变更后重算 TDEE */
    UserVO updateProfile(Long userId, ProfileUpdateReq req);

    /**
     * 按当前档案重算目标摄入（TDEE-500，下限 1200）
     *
     * 目标摄入一旦有值就不再自动覆盖，需要跟随体重变化时由用户显式触发这个动作。
     */
    UserVO recalcGoal(Long userId);
}
