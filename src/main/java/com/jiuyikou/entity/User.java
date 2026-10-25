package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 用户表（t_user）
 * 账号模型：phone = 账号主标识；openid = 微信登录凭证（可空）
 */
@Data
@TableName("t_user")
public class User {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 微信 openid（登录凭证，手机号用户可空） */
    private String openid;

    /** 手机号（账号主标识，唯一） */
    private String phone;

    private String nickname;

    private String avatarUrl;

    /** 性别 0未知/1男/2女（TDEE 计算） */
    private Integer gender;

    /** 出生日期（TDEE 计算年龄） */
    private LocalDate birthDate;

    /** 身高 cm */
    private Integer height;

    /** 当前体重 kg */
    private BigDecimal weight;

    /** 目标体重 kg */
    private BigDecimal targetWeight;

    /** 活动水平 sedentary/light/moderate/high */
    private String activityLevel;

    /** 每日总消耗 kcal（后端计算） */
    private Integer tdee;

    /** 目标摄入 kcal */
    private Integer goalIntake;

    /** 执行模式 relaxed/standard/strict（提示词入参） */
    private String mode;

    /** 状态 1正常/0禁用 */
    private Integer status;

    /** 软删除 0否/1是 */
    @TableLogic
    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
