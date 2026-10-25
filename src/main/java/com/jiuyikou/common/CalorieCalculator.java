package com.jiuyikou.common;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 热量计算口径（对齐 API 契约第 5 章）
 * TDEE = BMR × 活动系数；BMR 用 Mifflin-St Jeor 公式
 */
public final class CalorieCalculator {

    /** 目标摄入下限保护 */
    public static final int MIN_GOAL_INTAKE = 1200;

    private CalorieCalculator() {
    }

    /**
     * 计算 TDEE；资料不完整（性别未知/缺生日/缺身高体重/活动水平非法）返回 null，不硬算
     */
    public static Integer calcTdee(Integer gender, LocalDate birthDate, Integer height,
                                   BigDecimal weight, String activityLevel) {
        if (gender == null || gender == 0 || birthDate == null || height == null
                || weight == null || activityLevel == null) {
            return null;
        }
        double factor = switch (activityLevel) {
            case "sedentary" -> 1.2;
            case "light" -> 1.375;
            case "moderate" -> 1.55;
            case "high" -> 1.725;
            default -> 0;
        };
        if (factor == 0) {
            return null;
        }
        int age = (int) ChronoUnit.YEARS.between(birthDate, LocalDate.now());
        if (age < 0) {
            return null;
        }
        // Mifflin-St Jeor：男 +5，女 -161；性别未知已在上方拦截
        double bmr = 10 * weight.doubleValue() + 6.25 * height - 5 * age
                + (gender == 1 ? 5 : -161);
        return (int) Math.round(bmr * factor);
    }

    /**
     * 默认目标摄入 = TDEE - 500（减脂缺口），下限保护
     */
    public static Integer defaultGoalIntake(Integer tdee) {
        if (tdee == null) {
            return null;
        }
        return Math.max(tdee - 500, MIN_GOAL_INTAKE);
    }
}
