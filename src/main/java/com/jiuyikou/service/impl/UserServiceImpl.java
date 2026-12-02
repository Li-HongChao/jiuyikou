package com.jiuyikou.service.impl;

import com.jiuyikou.common.BizException;
import com.jiuyikou.common.CalorieCalculator;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.dto.ProfileUpdateReq;
import com.jiuyikou.dto.UserVO;
import com.jiuyikou.entity.User;
import com.jiuyikou.mapper.UserMapper;
import com.jiuyikou.service.IUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 用户档案实现
 * TDEE 触发重算：gender/birthDate/height/weight/activityLevel 任一变更
 * goalIntake：用户本次传了用用户值，否则跟随 TDEE 默认（TDEE-500）
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements IUserService {

    private final UserMapper userMapper;

    @Override
    public UserVO me(Long userId) {
        User user = requireUser(userId);
        return UserVO.from(user);
    }

    @Override
    public UserVO updateProfile(Long userId, ProfileUpdateReq req) {
        User user = requireUser(userId);

        boolean recalc = false;
        if (req.getNickname() != null) {
            user.setNickname(req.getNickname());
        }
        if (req.getGender() != null) {
            user.setGender(req.getGender());
            recalc = true;
        }
        if (req.getBirthDate() != null) {
            user.setBirthDate(req.getBirthDate());
            recalc = true;
        }
        if (req.getHeight() != null) {
            user.setHeight(req.getHeight());
            recalc = true;
        }
        if (req.getWeight() != null) {
            user.setWeight(req.getWeight());
            recalc = true;
        }
        if (req.getTargetWeight() != null) {
            user.setTargetWeight(req.getTargetWeight());
        }
        if (req.getActivityLevel() != null) {
            user.setActivityLevel(req.getActivityLevel());
            recalc = true;
        }
        boolean customGoal = req.getGoalIntake() != null;
        if (customGoal) {
            user.setGoalIntake(req.getGoalIntake());
        }
        if (req.getMode() != null) {
            user.setMode(req.getMode());
        }

        if (recalc || customGoal) {
            Integer tdee = CalorieCalculator.calcTdee(
                    user.getGender(), user.getBirthDate(), user.getHeight(), user.getWeight(), user.getActivityLevel());
            if (tdee != null) {
                user.setTdee(tdee);
            }
            if (!customGoal && tdee != null) {
                user.setGoalIntake(CalorieCalculator.defaultGoalIntake(tdee));
            }
        }

        userMapper.updateById(user);
        return UserVO.from(user);
    }

    private User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }
}
