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

import java.time.LocalDate;
import java.time.Period;

/**
 * 用户档案实现
 * TDEE 触发重算：gender/birthDate/height/weight/activityLevel 任一变更
 * goalIntake：用户本次传了用用户值，否则跟随 TDEE 默认（TDEE-500）
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements IUserService {

    /** 允许的年龄区间（软需 3.1.1） */
    private static final int MIN_AGE = 12;
    private static final int MAX_AGE = 65;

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
            validateAge(req.getBirthDate());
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

    /** 年龄必须在 12-65 岁之间（软需 3.1.1 基础身体信息约束） */
    private void validateAge(LocalDate birthDate) {
        if (birthDate.isAfter(LocalDate.now())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "出生日期不能是未来");
        }
        int age = Period.between(birthDate, LocalDate.now()).getYears();
        if (age < MIN_AGE || age > MAX_AGE) {
            throw new BizException(ErrorCode.BAD_REQUEST, "年龄需在 " + MIN_AGE + "-" + MAX_AGE + " 岁之间");
        }
    }

    private User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }
}
