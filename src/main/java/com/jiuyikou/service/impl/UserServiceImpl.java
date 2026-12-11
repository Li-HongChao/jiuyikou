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
            // 只在从未设过目标时才补默认值。
            // 目标摄入是减脂的核心参数，静默变化比"帮用户优化"更危险：
            // 用户手工设的、以及系统以前补的，都属于既成目标，改体重只重算 TDEE，目标不动。
            // 想跟随体重就显式调 recalcGoal()。
            if (user.getGoalIntake() == null && tdee != null) {
                user.setGoalIntake(CalorieCalculator.defaultGoalIntake(tdee));
            }
        }

        userMapper.updateById(user);
        return UserVO.from(user);
    }

    @Override
    public UserVO recalcGoal(Long userId) {
        User user = requireUser(userId);
        Integer tdee = CalorieCalculator.calcTdee(
                user.getGender(), user.getBirthDate(), user.getHeight(), user.getWeight(), user.getActivityLevel());
        if (tdee == null) {
            // 资料不全时宁可报错，也别拿半套数据算出一个假目标
            throw new BizException(ErrorCode.BAD_REQUEST, "档案不完整，请先补齐性别、生日、身高、体重与活动量");
        }
        user.setTdee(tdee);
        user.setGoalIntake(CalorieCalculator.defaultGoalIntake(tdee));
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
