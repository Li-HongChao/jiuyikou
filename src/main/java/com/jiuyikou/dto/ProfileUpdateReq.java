package com.jiuyikou.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 更新档案请求（契约：全部可选，传什么改什么）
 */
@Data
public class ProfileUpdateReq {

    private String nickname;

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

    /** 活动水平 sedentary/light/moderate/high */
    @Pattern(regexp = "sedentary|light|moderate|high", message = "activityLevel 枚举不合法")
    private String activityLevel;

    /** 用户自定义目标摄入（不传则默认 TDEE-500） */
    private Integer goalIntake;

    /** 执行模式 relaxed/standard/strict（提示词入参） */
    @Pattern(regexp = "relaxed|standard|strict", message = "mode 枚举不合法")
    private String mode;
}
