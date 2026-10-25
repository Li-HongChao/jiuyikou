package com.jiuyikou.dto;

import com.jiuyikou.entity.User;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 用户档案响应（对齐契约 3.1 User，裁剪内部字段）
 */
@Data
public class UserVO {

    private Long id;

    private String nickname;

    /** 头像 URL */
    private String avatar;

    /** 性别 0未知/1男/2女 */
    private Integer gender;

    /** 出生日期 yyyy-MM-dd */
    private LocalDate birthDate;

    /** 身高 cm */
    private Integer height;

    /** 体重 kg */
    private BigDecimal weight;

    /** 目标体重 kg */
    private BigDecimal targetWeight;

    /** 活动水平 */
    private String activityLevel;

    /** 每日总消耗 kcal */
    private Integer tdee;

    /** 目标摄入 kcal */
    private Integer goalIntake;

    /** 执行模式 */
    private String mode;

    /** 手机号（脱敏展示） */
    private String phone;

    /** 注册时间 yyyy-MM-dd HH:mm:ss */
    private String createdAt;

    public static UserVO from(User u) {
        UserVO vo = new UserVO();
        vo.setId(u.getId());
        vo.setNickname(u.getNickname());
        vo.setAvatar(u.getAvatarUrl());
        vo.setGender(u.getGender());
        vo.setBirthDate(u.getBirthDate());
        vo.setHeight(u.getHeight());
        vo.setWeight(u.getWeight());
        vo.setTargetWeight(u.getTargetWeight());
        vo.setActivityLevel(u.getActivityLevel());
        vo.setTdee(u.getTdee());
        vo.setGoalIntake(u.getGoalIntake());
        vo.setMode(u.getMode());
        vo.setPhone(maskPhone(u.getPhone()));
        vo.setCreatedAt(u.getCreateTime() == null ? null
                : u.getCreateTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        return vo;
    }

    /** 手机号脱敏：138****8000（非标准长度原样返回，兼容 dev 号） */
    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
