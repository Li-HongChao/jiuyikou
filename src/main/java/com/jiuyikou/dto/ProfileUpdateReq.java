package com.jiuyikou.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 更新档案请求（契约：全部可选，传什么改什么）
 *
 * 字段上下限对齐软需 3.1.1：
 *   身高 120–250cm / 体重 30–300kg / 年龄 12–65 岁（年龄在 Service 层按出生日期校验）。
 */
@Data
public class ProfileUpdateReq {

    @Size(max = 32, message = "昵称不能超过 32 个字符")
    private String nickname;

    /** 性别 0未知/1男/2女 */
    @Min(value = 0, message = "gender 只能是 0/1/2")
    @Max(value = 2, message = "gender 只能是 0/1/2")
    private Integer gender;

    /** 出生日期 yyyy-MM-dd（不能是未来；年龄范围在 Service 层校验） */
    @Past(message = "出生日期不能是未来")
    private LocalDate birthDate;

    /** 身高 cm */
    @Min(value = 120, message = "身高不能低于 120cm")
    @Max(value = 250, message = "身高不能高于 250cm")
    private Integer height;

    /** 体重 kg */
    @DecimalMin(value = "30", message = "体重不能低于 30kg")
    @DecimalMax(value = "300", message = "体重不能高于 300kg")
    private BigDecimal weight;

    /** 目标体重 kg */
    @DecimalMin(value = "30", message = "目标体重不能低于 30kg")
    @DecimalMax(value = "300", message = "目标体重不能高于 300kg")
    private BigDecimal targetWeight;

    /** 活动水平 sedentary/light/moderate/high */
    @Pattern(regexp = "sedentary|light|moderate|high", message = "activityLevel 枚举不合法")
    private String activityLevel;

    /** 用户自定义目标摄入（不传则默认 TDEE-500） */
    @Min(value = 500, message = "目标摄入不能低于 500kcal")
    @Max(value = 6000, message = "目标摄入不能高于 6000kcal")
    private Integer goalIntake;

    /** 执行模式 relaxed/standard/strict（提示词入参） */
    @Pattern(regexp = "relaxed|standard|strict", message = "mode 枚举不合法")
    private String mode;
}
