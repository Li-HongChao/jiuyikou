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
}
